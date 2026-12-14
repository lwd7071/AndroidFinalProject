package vn.edu.lwd7071.androidfinalproject.data.remote;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldPath;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.Source;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

import vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationMemberEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.MessageEntity;

public final class ChatRemote {
    public static final int PAGE_SIZE = 50;
    private final FirebaseFirestore firestore;

    public record Position(long micros, String clientId) implements Comparable<Position> {
        @Override public int compareTo(Position other) {
            int time = Long.compare(micros, other.micros);
            if (time != 0) return time;
            // Old timestamp-only markers treat all messages at that timestamp as read.
            if (clientId == null) return other.clientId == null ? 0 : 1;
            return other.clientId == null ? -1 : clientId.compareTo(other.clientId);
        }
    }

    public record RoomHeader(ConversationEntity room, List<ConversationMemberEntity> members, Position read) {}
    public record Page(List<MessageEntity> rows, DocumentSnapshot cursor) {
        public boolean hasMore() { return rows.size() == PAGE_SIZE; }
    }

    public ChatRemote(FirebaseFirestore firestore) {
        this.firestore = firestore;
    }

    public static <T> T waitFor(Task<T> task) throws ExecutionException, InterruptedException, TimeoutException {
        return Tasks.await(task, 15, TimeUnit.SECONDS);
    }

    private DocumentReference room(String id) {
        return firestore.collection("conversations").document(id);
    }

    private CollectionReference messages(String id) {
        return room(id).collection("messages");
    }

    private Query userRooms(String uid) {
        return firestore.collection("conversations").whereArrayContains("participantIds", uid);
    }

    private Query ordered(String id, Query.Direction direction) {
        return messages(id).orderBy("createdAt", direction).orderBy(FieldPath.documentId(), direction);
    }

    public ListenerRegistration watchPreferences(String uid,
            Consumer<List<vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationPreference>> callback) {
        return firestore.collection("users").document(uid).collection("conversationPrefs")
                .addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE, (snapshot, error) -> {
                    if (snapshot == null || snapshot.getMetadata().isFromCache()) return;
                    var rows = new ArrayList<vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationPreference>();
                    for (var doc : snapshot.getDocuments()) {
                        var pinned = doc.getLong("pinnedAtMs");
                        var mute = doc.getLong("muteUntilMs");
                        var cutoff = doc.getLong("hideBeforeMicros");
                        rows.add(new vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationPreference(
                                doc.getId(), Boolean.TRUE.equals(doc.getBoolean("archived")),
                                pinned == null ? 0 : pinned, mute == null ? 0 : mute, cutoff == null ? 0 : cutoff));
                    }
                    callback.accept(rows);
                });
    }

    public ListenerRegistration watchRooms(String uid, Runnable onChange) {
        return userRooms(uid).addSnapshotListener((snapshot, error) -> {
            if (snapshot != null && !snapshot.getMetadata().isFromCache()
                    && !snapshot.getDocumentChanges().isEmpty()) onChange.run();
        });
    }

    public ListenerRegistration watchHidden(String id, String uid,
            Consumer<List<vn.edu.lwd7071.androidfinalproject.data.local.entity.HiddenMessage>> callback) {
        return firestore.collection("users").document(uid).collection("conversationPrefs").document(id)
                .collection("hidden").addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE, (snapshot, error) -> {
                    if (snapshot == null || snapshot.getMetadata().isFromCache()) return;
                    var rows = new ArrayList<vn.edu.lwd7071.androidfinalproject.data.local.entity.HiddenMessage>();
                    for (var doc : snapshot.getDocuments()) rows.add(
                            new vn.edu.lwd7071.androidfinalproject.data.local.entity.HiddenMessage(id, doc.getId()));
                    callback.accept(rows);
                });
    }

    public void typing(String id, String uid) {
        firestore.runTransaction(transaction -> {
            var document = room(id).collection("typing").document(uid);
            var current = transaction.get(document);
            var at = current.getTimestamp("at");
            if (at == null || System.currentTimeMillis() - at.toDate().getTime() >= 2500) {
                var fields = new java.util.HashMap<String, Object>();
                fields.put("at", com.google.firebase.firestore.FieldValue.serverTimestamp());
                transaction.set(document, fields);
            }
            return null;
        });
    }

    public ListenerRegistration watchTyping(String id, String uid,
            Consumer<java.util.Map<String, Long>> callback) {
        return room(id).collection("typing").addSnapshotListener((snapshot, error) -> {
            var times = new java.util.HashMap<String, Long>();
            if (snapshot != null && !snapshot.getMetadata().isFromCache()) {
                for (var doc : snapshot.getDocuments()) {
                    var at = doc.getTimestamp("at");
                    if (!doc.getId().equals(uid) && at != null) times.put(doc.getId(), at.toDate().getTime());
                }
            }
            callback.accept(times);
        });
    }

    public ListenerRegistration watchLatest(String id, Consumer<List<MessageEntity>> onChange) {
        return ordered(id, Query.Direction.DESCENDING).limit(PAGE_SIZE).addSnapshotListener((snapshot, error) -> {
            if (snapshot != null && !snapshot.getMetadata().isFromCache()) {
                var rows = new ArrayList<MessageEntity>();
                for (DocumentSnapshot item : snapshot.getDocuments()) {
                    if (!item.getMetadata().hasPendingWrites()) rows.add(message(item, id));
                }
                onChange.accept(rows);
            }
        });
    }

    public List<RoomHeader> rooms(String uid) throws Exception {
        var result = new ArrayList<RoomHeader>();
        for (DocumentSnapshot doc : waitFor(userRooms(uid).get(Source.SERVER)).getDocuments()) {
            result.add(header(doc, uid));
        }
        return result;
    }

    public DocumentSnapshot cursor(String conversationId, String clientId) throws Exception {
        if (clientId == null) return null;
        DocumentSnapshot document = waitFor(messages(conversationId).document(clientId).get(Source.SERVER));
        return document.exists() ? document : null;
    }

    public Page page(String id, DocumentSnapshot cursor, Query.Direction direction) throws Exception {
        Query query = ordered(id, direction);
        if (cursor != null) query = query.startAfter(cursor);
        var docs = waitFor(query.limit(PAGE_SIZE).get(Source.SERVER)).getDocuments();
        var rows = new ArrayList<MessageEntity>();
        for (DocumentSnapshot doc : docs) rows.add(message(doc, id));
        return new Page(rows, docs.isEmpty() ? cursor : docs.get(docs.size() - 1));
    }

    public Page updatedPage(String id, Position after) throws Exception {
        Query query = messages(id).orderBy("updatedAt").orderBy(FieldPath.documentId());
        if (after != null) query = query.startAfter(timestamp(after.micros()), after.clientId());
        var docs = waitFor(query.limit(PAGE_SIZE).get(Source.SERVER)).getDocuments();
        var rows = new ArrayList<MessageEntity>();
        for (var doc : docs) rows.add(message(doc, id));
        return new Page(rows, docs.isEmpty() ? null : docs.get(docs.size() - 1));
    }

    public static Position updatePosition(DocumentSnapshot doc) {
        return new Position(micros(Objects.requireNonNull(doc.getTimestamp("updatedAt"))), doc.getId());
    }

    public MessageEntity findConfirmation(MessageEntity pending, String uid) throws Exception {
        // A document-ID query for a missing DIRECT isn't a reliable membership check.
        var accessible = waitFor(userRooms(uid).get(Source.SERVER)).getDocuments();
        if (accessible.stream().noneMatch(room -> room.getId().equals(pending.conversationId()))) return null;
        DocumentSnapshot doc = cursor(pending.conversationId(), pending.clientId());
        if (doc == null) return null;
        MessageEntity confirmed = message(doc, pending.conversationId());
        if (!uid.equals(confirmed.senderId()) || !pending.type().equals(confirmed.type())
                || !Objects.equals(pending.text(), confirmed.text())
                || !Objects.equals(pending.replyToId(), confirmed.replyToId())) return null;
        return confirmed;
    }

    public Position markRead(String conversationId, String uid, MessageEntity seen) throws Exception {
        return mark(conversationId, uid, seen, "lastReadAt", "lastReadIds");
    }

    public Position markDelivered(String id, String uid, MessageEntity seen) throws Exception {
        return mark(id, uid, seen, "lastDeliveredAt", "lastDeliveredIds");
    }

    private Position mark(String conversationId, String uid, MessageEntity seen, String times, String ids) throws Exception {
        DocumentReference parent = room(conversationId);
        return waitFor(firestore.runTransaction(transaction -> {
            DocumentSnapshot header = transaction.get(parent);
            Position previous = marker(header, uid, times, ids);
            Position next = new Position(seen.serverOrderMicros(), seen.clientId());
            if (previous != null && next.compareTo(previous) <= 0) return previous;
            long seconds = Math.floorDiv(next.micros(), 1_000_000L);
            int nanos = (int) Math.floorMod(next.micros(), 1_000_000L) * 1000;
            transaction.update(parent, FieldPath.of(times, uid), new Timestamp(seconds, nanos),
                    FieldPath.of(ids, uid), next.clientId());
            return next;
        }));
    }

    private static RoomHeader header(DocumentSnapshot doc, String uid) {
        List<?> participants = doc.get("participantIds") instanceof List<?> values ? values : java.util.Collections.emptyList();
        List<?> admins = doc.get("adminIds") instanceof List<?> values ? values : java.util.Collections.emptyList();
        Map<?, ?> names = map(doc.get("memberNames"));
        Map<?, ?> avatars = map(doc.get("memberAvatars"));
        String type = Objects.requireNonNull(doc.getString("type"), "Missing conversation type");
        String peer = null;
        var members = new ArrayList<ConversationMemberEntity>();
        for (Object value : participants) {
            if (!(value instanceof String member)) continue;
            if ("DIRECT".equals(type) && !uid.equals(member)) peer = member;
            String name = names.get(member) instanceof String text ? text : "";
            String avatar = avatars.get(member) instanceof String text ? text : null;
            Position read = marker(doc, member, "lastReadAt", "lastReadIds");
            Position delivered = marker(doc, member, "lastDeliveredAt", "lastDeliveredIds");
            members.add(new ConversationMemberEntity(doc.getId(), member,
                    admins.contains(member) ? "ADMIN" : "MEMBER", name, avatar,
                    read == null ? null : read.micros(), read == null ? null : read.clientId(),
                    delivered == null ? null : delivered.micros(), delivered == null ? null : delivered.clientId()));
        }
        Position read = marker(doc, uid, "lastReadAt", "lastReadIds");
        Timestamp last = doc.getTimestamp("lastMessageAt");
        long lastAt = last == null ? 0 : last.toDate().getTime();
        return new RoomHeader(new ConversationEntity(doc.getId(), type, doc.getString("title"),
                doc.getString("avatarUrl"), peer, doc.getString("lastMessageText"),
                doc.getString("lastMessageType"), doc.getString("lastMessageSenderId"), lastAt,
                read == null ? null : read.micros() / 1000, 0, true, doc.getString("lastMessageId"), appearance(doc)), members, read);
    }

    private static vn.edu.lwd7071.androidfinalproject.model.ConversationAppearance appearance(DocumentSnapshot doc) {
        String preset = doc.getString("appearance.themePresetId");
        String wallpaper = doc.getString("appearance.wallpaper");
        String policy = doc.getString("appearance.policy");
        Long version = doc.getLong("appearance.version");
        return new vn.edu.lwd7071.androidfinalproject.model.ConversationAppearance(
                preset == null ? "DEFAULT" : preset, wallpaper == null ? "DEFAULT" : wallpaper,
                policy == null ? "MEMBERS" : policy, version == null ? 0 : version,
                doc.getString("appearance.assetId"));
    }

    private static Position marker(DocumentSnapshot doc, String uid, String times, String ids) {
        Object stamp = map(doc.get(times)).get(uid);
        Object id = map(doc.get(ids)).get(uid);
        return stamp instanceof Timestamp time ? new Position(micros(time), id instanceof String s ? s : null) : null;
    }

    private static Map<?, ?> map(Object value) {
        return value instanceof Map<?, ?> map ? map : java.util.Collections.emptyMap();
    }

    private static MessageEntity message(DocumentSnapshot doc, String id) {
        Timestamp created = Objects.requireNonNull(doc.getTimestamp("createdAt"), "Missing message timestamp");
        long time = created.toDate().getTime();
        String sender = Objects.requireNonNull(doc.getString("senderId"), "Missing sender UID");
        String type = Objects.requireNonNull(doc.getString("type"), "Missing message type");
        String name = doc.getString("senderName");
        return new MessageEntity(doc.getId(), id, sender, name == null ? "" : name, type,
                doc.getString("text"), doc.getString("mediaUrl"), null, doc.getString("fileName"),
                doc.getLong("fileSize"), doc.getString("mimeType"), doc.getLong("durationMs"),
                doc.getDouble("latitude"), doc.getDouble("longitude"), time, time, "SENT", 0,
                micros(created), null, doc.getLong("version") == null ? 0 : doc.getLong("version"),
                millis(doc.getTimestamp("editedAt")), millis(doc.getTimestamp("unsentAt")),
                doc.getString("replyToId"),
                doc.get("recipientIds") instanceof List<?> recipients ? new org.json.JSONArray(recipients).toString() : null,
                doc.get("reactions") instanceof Map<?, ?> reactions ? new org.json.JSONObject(reactions).toString() : null,
                millis(doc.getTimestamp("pinnedAt")),
                doc.getString("forwardedFrom"),
                doc.get("poll") instanceof Map<?, ?> poll ? new org.json.JSONObject(poll).toString() : null);
    }

    private static Long millis(Timestamp time) {
        return time == null ? null : time.toDate().getTime();
    }

    private static Timestamp timestamp(long micros) {
        return new Timestamp(Math.floorDiv(micros, 1_000_000L), (int) Math.floorMod(micros, 1_000_000L) * 1000);
    }

    private static long micros(Timestamp time) {
        return time.getSeconds() * 1_000_000L + time.getNanoseconds() / 1000;
    }
}
