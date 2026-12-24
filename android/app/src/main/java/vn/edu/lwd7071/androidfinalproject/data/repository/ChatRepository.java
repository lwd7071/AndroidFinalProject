package vn.edu.lwd7071.androidfinalproject.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;
import androidx.lifecycle.Transformations;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;

import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.core.AppExecutors;
import vn.edu.lwd7071.androidfinalproject.core.NetworkMonitor;
import vn.edu.lwd7071.androidfinalproject.data.local.ChatAttachmentFile;
import vn.edu.lwd7071.androidfinalproject.data.local.ChatDatabase;
import vn.edu.lwd7071.androidfinalproject.data.local.dao.ConversationDao.GroupSummaryRange;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ChatSyncState;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.MessageEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.UserEntity;
import vn.edu.lwd7071.androidfinalproject.data.remote.ChatRemote;
import vn.edu.lwd7071.androidfinalproject.data.remote.ChatRemote.Position;
import vn.edu.lwd7071.androidfinalproject.data.remote.ConversationApi;
import vn.edu.lwd7071.androidfinalproject.data.remote.MessageApi;
import vn.edu.lwd7071.androidfinalproject.data.worker.OutboxDelivery;
import vn.edu.lwd7071.androidfinalproject.data.worker.OutboxQueue;
import vn.edu.lwd7071.androidfinalproject.data.worker.WorkScheduler;
import vn.edu.lwd7071.androidfinalproject.model.User;
import timber.log.Timber;

public final class ChatRepository implements ConversationRepository, MessageRepository {
    public enum Refresh { IDLE, REFRESHING, FAILED }

    private record Session(FirebaseUser user) {
        String uid() { return user.getUid(); }
    }
    private record Pending(MessageEntity message, ConversationEntity room) {}

    private final ChatDatabase db;
    private final SharedPreferences privateReadMarkers;
    private final FirebaseAuth auth;
    private final ChatRemote remote;
    private final MessageApi api;
    private final OutboxQueue work;
    private final Executor disk;
    private final Executor main;
    private final Executor network;
    // Serialize catch-up, pagination and read-marker requests without blocking Room writers.
    private final Executor sync = Executors.newSingleThreadExecutor();
    private final MutableLiveData<Refresh> refresh = new MutableLiveData<>(Refresh.IDLE);
    private final List<ResultCallback<Void>> queuedRefresh = new ArrayList<>();
    private volatile Session session;
    private ListenerRegistration roomsListener;
    private ListenerRegistration preferencesListener;
    private Session syncing;
    private boolean syncAgain;

    public ChatRepository(Context context, FirebaseAuth auth, ChatRemote remote, ChatDatabase db,
            AppExecutors executors, MessageApi api) {
        this(auth, remote, db, executors, api, new WorkScheduler(context),
                context.getSharedPreferences("private_chat_read_markers", Context.MODE_PRIVATE));
        new NetworkMonitor(context, () -> main.execute(() -> {
            if (session != null) syncAll(null);
        }));
    }

    ChatRepository(FirebaseAuth auth, ChatRemote remote, ChatDatabase db, AppExecutors executors,
            MessageApi api, OutboxQueue work) {
        this(auth, remote, db, executors, api, work, null);
    }

    ChatRepository(FirebaseAuth auth, ChatRemote remote, ChatDatabase db, AppExecutors executors,
            MessageApi api, OutboxQueue work, SharedPreferences privateReadMarkers) {
        this.auth = auth;
        this.remote = remote;
        this.db = db;
        this.privateReadMarkers = privateReadMarkers;
        this.api = api;
        disk = executors.diskIO();
        main = executors.mainThread();
        network = executors.networkIO();
        this.work = work;
    }

    public void setSession(FirebaseUser user) {
        Session before = session;
        if (before != null && user != null && before.uid().equals(user.getUid())) return;
        session = user == null ? null : new Session(user);
        if (roomsListener != null) roomsListener.remove();
        roomsListener = null;
        if (preferencesListener != null) preferencesListener.remove();
        preferencesListener = null;
        syncing = null;
        syncAgain = false;
        var abandoned = new ArrayList<>(queuedRefresh);
        queuedRefresh.clear();
        for (var callback : abandoned) reply(callback, failure("SESSION_CHANGED"));
        refresh.setValue(Refresh.IDLE);
        if (before != null) work.cancel(before.uid());

        Session owner = session;
        if (owner == null) return;
        preferencesListener = remote.watchPreferences(owner.uid(), rows -> disk.execute(() -> {
            if (!current(owner)) return;
            db.runInTransaction(() -> {
                db.conversations().clearPreferences();
                db.conversations().upsertPreferences(rows);
                for (String id : db.conversations().remoteIds()) recount(owner, state(id));
            });
        }));
        roomsListener = remote.watchRooms(owner.uid(), () -> {
            if (current(owner)) syncAll(null);
        });
        disk.execute(() -> {
            if (!current(owner) || !api.configured()) return;
            for (MessageEntity row : db.messages().pending(owner.uid())) {
                if (!current(owner)) return;
                schedule(owner, row.conversationId(), row.clientId());
            }
        });
        syncAll(null);
    }

    public LiveData<Refresh> refreshState() { return refresh; }
    public boolean canDeliver() { return api.configured(); }
    public boolean hasSession() { return current(session); }

    private boolean current(Session owner) {
        FirebaseUser active = auth.getCurrentUser();
        return owner != null && owner == session && active != null && owner.uid().equals(active.getUid());
    }

    static String directId(String first, String second) {
        return first.compareTo(second) < 0 ? "direct_" + first + "_" + second : "direct_" + second + "_" + first;
    }

    public void getOrCreateSavedMessages(String title, ResultCallback<String> callback) {
        Session owner = session;
        disk.execute(() -> {
            if (!current(owner)) {
                reply(callback, failure("SESSION_CHANGED"));
                return;
            }
            try {
                String uid = owner.uid();
                String id = directId(uid, uid);
                db.conversations().insertIfAbsent(new ConversationEntity(id, "DIRECT", title,
                        null, uid, null, null, null, 0, null, 0, false));
                replyFor(owner, callback, new ApiResult.Success<>(id));
            } catch (RuntimeException storage) {
                reply(callback, failure("STORAGE_ERROR"));
            }
        });
    }

    @Override public void getOrCreateDirectConversation(User peer, ResultCallback<String> callback) {
        Session owner = session;
        disk.execute(() -> {
            if (!current(owner)) {
                reply(callback, failure("SESSION_CHANGED"));
                return;
            }
            if (peer.uid().equals(owner.uid())) {
                reply(callback, failure("INVALID_PEER"));
                return;
            }
            try {
                String id = directId(owner.uid(), peer.uid());
                db.runInTransaction(() -> {
                    if (db.users().find(peer.uid()) == null) {
                        db.users().upsert(new UserEntity(peer.uid(), null, peer.phone(),
                                peer.displayName(), peer.avatarUrl(), peer.updatedAt()));
                    }
                    db.conversations().insertIfAbsent(new ConversationEntity(id, "DIRECT", null,
                            null, peer.uid(), null, null, null, 0, null, 0, false));
                });
                replyFor(owner, callback, new ApiResult.Success<>(id));
            } catch (RuntimeException storage) {
                reply(callback, failure("STORAGE_ERROR"));
            }
        });
    }

    @Override public LiveData<List<Message>> observeMessages(String conversationId, int limit) {
        Session owner = session;
        return Transformations.map(db.messages().observeMessages(conversationId, limit), rows -> {
            var messages = new ArrayList<Message>();
            if (!current(owner)) return messages;
            for (var entry : rows) {
                var row = entry.message();
                messages.add(new Message(row.clientId(), row.text(), row.type(),
                        owner.uid().equals(row.senderId()),
                        "SENDING".equals(row.status()) && row.retryCount() == 0 ? "PENDING" : row.status(),
                        row.serverOrderMicros() != null,
                        row.rejectionHttpStatus(), row.version(), row.editedAt(), row.unsentAt(), row.replyToId(), row.createdAt(),
                        entry.quoteText(), entry.quoteUnsentAt() != null, row.senderName(), row.serverOrderMicros(),
                        row.recipientIds(), row.reactions(), row.pinnedAt(),
                        row.mediaUrl(), row.localMediaPath(), row.fileName(), row.fileSize(),
                        row.mimeType(), row.durationMs(), row.latitude(), row.longitude(),
                        row.forwardedFrom(), row.pollData()));
            }
            return messages;
        });
    }

    public LiveData<List<vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationMemberEntity>> observeMembers(String id) {
        Session owner = session;
        return Transformations.map(db.conversations().observeMembers(id), rows ->
                current(owner) ? rows : java.util.Collections.emptyList());
    }

    public LiveData<vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationPreference> observePreference(String id) {
        Session owner = session;
        return Transformations.map(db.conversations().observePreference(id), row -> current(owner) ? row : null);
    }

    public LiveData<ChatSyncState> observeSyncState(String id) {
        Session owner = session;
        return Transformations.map(db.conversations().observeSyncState(id), row -> current(owner) ? row : null);
    }

    public LiveData<GroupSummaryRange> observeGroupSummaryRange(String id) {
        Session owner = session;
        return Transformations.map(db.conversations().observeGroupSummaryRange(id), row -> current(owner) ? row : null);
    }

    public LiveData<List<MessageEntity>> observePinned(String id) {
        Session owner = session;
        return Transformations.map(db.messages().pinned(id), rows ->
                current(owner) ? rows : java.util.Collections.emptyList());
    }

    public LiveData<ConversationEntity> observeConversation(String id) {
        Session owner = session;
        return Transformations.map(db.conversations().observe(id), row -> current(owner) ? row : null);
    }

    public LiveData<Boolean> observeGroupAdmin(String id) {
        Session owner = session;
        if (!current(owner)) return new MutableLiveData<>(false);
        return Transformations.map(db.conversations().observeRole(id, owner.uid()),
                role -> current(owner) && "ADMIN".equals(role));
    }

    public record SearchHit(String id, String text, int start, int end) {}
    public record SearchPage(List<SearchHit> matches, int scanned, String after) {}

    public record SummaryItem(String text, String messageId) {}
    public record UnreadSummary(List<SummaryItem> highlights, List<SummaryItem> decisions,
            List<SummaryItem> actionItems, int messageCount, boolean truncated) {}

    public void summarizeUnread(String id, String after, String through,
            ResultCallback<UnreadSummary> callback) {
        Session owner = session;
        network.execute(() -> {
            if (!current(owner)) { reply(callback, failure("SESSION_CHANGED")); return; }
            try {
                var body = new org.json.JSONObject().put("id", id).put("after", after)
                        .put("through", through).put("language", "vi");
                var server = new ConversationApi(auth,
                        vn.edu.lwd7071.androidfinalproject.BuildConfig.MESSAGE_API_BASE_URL,
                        vn.edu.lwd7071.androidfinalproject.BuildConfig.PHASE2_LOCAL_API, "chat-summary");
                var result = server.post(body, owner.user(), 25_000);
                replyFor(owner, callback, new ApiResult.Success<>(new UnreadSummary(
                        summaryItems(result, "highlights"), summaryItems(result, "decisions"),
                        summaryItems(result, "actionItems"), result.getInt("messageCount"),
                        result.getBoolean("truncated"))));
            } catch (Exception error) {
                if (error instanceof InterruptedException) Thread.currentThread().interrupt();
                String code = "SUMMARY_RATE_LIMITED".equals(error.getMessage()) ? "SUMMARY_RATE_LIMITED"
                        : "SUMMARY_RANGE_EXPIRED".equals(error.getMessage()) ? "SUMMARY_RANGE_EXPIRED" : "UNAVAILABLE";
                replyFor(owner, callback, failure(code));
            }
        });
    }

    private static List<SummaryItem> summaryItems(org.json.JSONObject result, String section)
            throws org.json.JSONException {
        var items = result.optJSONArray(section);
        if (items == null) return java.util.Collections.emptyList();
        var values = new ArrayList<SummaryItem>(items.length());
        for (int i = 0; i < items.length(); i++) {
            var item = items.getJSONObject(i);
            values.add(new SummaryItem(item.getString("text"), item.getString("messageId")));
        }
        return values;
    }

    public void searchMessages(String id, String query, String after, boolean cached,
            ResultCallback<SearchPage> callback) {
        Session owner = session;
        (cached ? disk : network).execute(() -> {
            try {
                if (!current(owner)) { reply(callback, failure("SESSION_CHANGED")); return; }
                var matches = new ArrayList<SearchHit>();
                int scanned;
                String next;
                if (cached) {
                    int offset = after == null ? 0 : Integer.parseInt(after);
                    var rows = db.messages().searchCache(id, offset);
                    scanned = rows.size();
                    next = scanned == 100 ? String.valueOf(offset + scanned) : null;
                    String needle = normalizeSearch(query);
                    for (var row : rows) {
                        var match = cachedHit(row.clientId(), row.text(), needle);
                        if (match != null) matches.add(match);
                    }
                } else {
                    var body = new org.json.JSONObject().put("id", id).put("query", query).put("after", after);
                    var result = new vn.edu.lwd7071.androidfinalproject.data.remote.ConversationApi(auth,
                            vn.edu.lwd7071.androidfinalproject.BuildConfig.MESSAGE_API_BASE_URL,
                            vn.edu.lwd7071.androidfinalproject.BuildConfig.PHASE2_LOCAL_API, "message-search")
                            .post(body, owner.user());
                    scanned = result.getInt("scanned");
                    next = result.isNull("after") ? null : result.getString("after");
                    var array = result.getJSONArray("matches");
                    for (int i = 0; i < array.length(); i++) {
                        var row = array.getJSONObject(i);
                        matches.add(new SearchHit(row.getString("id"), row.getString("text"), row.getInt("start"), row.getInt("end")));
                    }
                }
                replyFor(owner, callback, new ApiResult.Success<>(new SearchPage(matches, scanned, next)));
            } catch (Exception unavailable) {
                if (unavailable instanceof InterruptedException) Thread.currentThread().interrupt();
                replyFor(owner, callback, failure("UNAVAILABLE"));
            }
        });
    }

    private static final java.util.regex.Pattern MARKS = java.util.regex.Pattern.compile("\\p{M}+");

    private static String normalizeSearch(String value) {
        return MARKS.matcher(java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
                .toLowerCase(java.util.Locale.ROOT)).replaceAll("").replace('đ', 'd');
    }

    private static SearchHit cachedHit(String id, String text, String needle) {
        if (needle.isEmpty()) return null;
        var normalized = new StringBuilder();
        var offsets = new ArrayList<Integer>();
        for (int i = 0; i < text.length();) {
            int next = i + Character.charCount(text.codePointAt(i));
            String token = normalizeSearch(text.substring(i, next));
            normalized.append(token);
            for (int j = 0; j < token.length(); j++) offsets.add(i);
            i = next;
        }
        int match = normalized.indexOf(needle);
        if (match < 0) return null;
        int start = offsets.get(match);
        int end = match + needle.length() < offsets.size() ? offsets.get(match + needle.length()) : text.length();
        int prefix = Math.max(0, start - 24);
        return new SearchHit(id, text.substring(prefix, Math.min(text.length(), end + 32)), start - prefix, end - prefix);
    }

    public void changePreference(String id, String action, Object value, ResultCallback<Void> callback) {
        Session owner = session;
        network.execute(() -> {
            try {
                if (!current(owner)) { reply(callback, failure("SESSION_CHANGED")); return; }
                var body = new org.json.JSONObject().put("id", id).put("action", action)
                        .put("value", value).put("operationId", UUID.randomUUID().toString());
                new vn.edu.lwd7071.androidfinalproject.data.remote.ConversationApi(auth,
                        vn.edu.lwd7071.androidfinalproject.BuildConfig.MESSAGE_API_BASE_URL,
                        vn.edu.lwd7071.androidfinalproject.BuildConfig.PHASE2_LOCAL_API, "conversation-preferences")
                        .post(body, owner.user());
                replyFor(owner, callback, new ApiResult.Success<>(null));
            } catch (Exception unavailable) {
                if (unavailable instanceof InterruptedException) Thread.currentThread().interrupt();
                replyFor(owner, callback, failure("UNAVAILABLE"));
            }
        });
    }

    public void changeAppearance(String id, String preset, String wallpaper, String policy, String assetId,
            long version, String operationId, ResultCallback<Void> callback) {
        Session owner = session;
        network.execute(() -> {
            try {
                if (!current(owner)) { reply(callback, failure("SESSION_CHANGED")); return; }
                var body = new org.json.JSONObject().put("id", id).put("themePresetId", preset)
                        .put("wallpaper", wallpaper).put("policy", policy).put("assetId", assetId).put("expectedVersion", version)
                        .put("operationId", operationId);
                new vn.edu.lwd7071.androidfinalproject.data.remote.ConversationApi(auth,
                        vn.edu.lwd7071.androidfinalproject.BuildConfig.MESSAGE_API_BASE_URL,
                        vn.edu.lwd7071.androidfinalproject.BuildConfig.PHASE2_LOCAL_API, "appearance").post(body, owner.user());
                main.execute(() -> { if (current(owner)) syncAll(callback); });
            } catch (Exception unavailable) {
                if (unavailable instanceof InterruptedException) Thread.currentThread().interrupt();
                replyFor(owner, callback, failure("UNAVAILABLE"));
            }
        });
    }

    public void uploadWallpaper(String id, String operationId, byte[] bytes, ResultCallback<String> callback) {
        Session owner = session;
        network.execute(() -> {
            try {
                if (!current(owner)) { reply(callback, failure("SESSION_CHANGED")); return; }
                var body = new org.json.JSONObject().put("id", id).put("operationId", operationId)
                        .put("image", android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP));
                String assetId = wallpaperApi().post(body, owner.user()).getString("assetId");
                replyFor(owner, callback, new ApiResult.Success<>(assetId));
            } catch (Exception unavailable) {
                if (unavailable instanceof InterruptedException) Thread.currentThread().interrupt();
                replyFor(owner, callback, failure("UNAVAILABLE"));
            }
        });
    }

    public void loadWallpaper(String id, String assetId, ResultCallback<android.graphics.Bitmap> callback) {
        Session owner = session;
        network.execute(() -> {
            try {
                if (!current(owner)) { reply(callback, failure("SESSION_CHANGED")); return; }
                byte[] bytes = wallpaperApi().wallpaper(id, assetId, owner.user());
                android.graphics.Bitmap bitmap = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                replyFor(owner, callback, bitmap == null ? failure("UNAVAILABLE") : new ApiResult.Success<>(bitmap));
            } catch (Exception unavailable) {
                if (unavailable instanceof InterruptedException) Thread.currentThread().interrupt();
                replyFor(owner, callback, failure("UNAVAILABLE"));
            }
        });
    }

    private vn.edu.lwd7071.androidfinalproject.data.remote.ConversationApi wallpaperApi() {
        return new vn.edu.lwd7071.androidfinalproject.data.remote.ConversationApi(auth,
                vn.edu.lwd7071.androidfinalproject.BuildConfig.MESSAGE_API_BASE_URL,
                vn.edu.lwd7071.androidfinalproject.BuildConfig.PHASE2_LOCAL_API, "wallpaper");
    }

    public void readDraft(String id,
            ResultCallback<vn.edu.lwd7071.androidfinalproject.data.local.entity.ChatDraft> callback) {
        Session owner = session;
        disk.execute(() -> {
            if (!current(owner)) { reply(callback, failure("SESSION_CHANGED")); return; }
            replyFor(owner, callback, new ApiResult.Success<>(db.conversations().draft(id, owner.uid())));
        });
    }

    public void saveDraft(String id, String text, String replyToId) {
        Session owner = session;
        disk.execute(() -> {
            if (!current(owner) || db.conversations().find(id) == null) return;
            if (text.isEmpty() && replyToId == null) db.conversations().removeDraft(id, owner.uid());
            else db.conversations().saveDraft(new vn.edu.lwd7071.androidfinalproject.data.local.entity.ChatDraft(
                    id, owner.uid(), text, replyToId));
        });
    }

    public Runnable watchTyping(String id, java.util.function.Consumer<java.util.Map<String, Long>> callback) {
        Session owner = session;
        if (!current(owner)) return () -> {};
        var listener = remote.watchTyping(id, owner.uid(), times -> {
            if (current(owner)) callback.accept(times);
        });
        return listener::remove;
    }

    public void signalTyping(String id) {
        Session owner = session;
        if (current(owner)) remote.typing(id, owner.uid());
    }

    public Runnable watchLatest(String id) {
        Session owner = session;
        if (!current(owner)) return () -> {};
        LiveData<Boolean> room = db.conversations().observeRemoteCreated(id);
        class Watch implements Observer<Boolean> {
            private ListenerRegistration listener;
            private ListenerRegistration hidden;

            @Override public void onChanged(Boolean remoteCreated) {
                if (Boolean.TRUE.equals(remoteCreated) && current(owner)) {
                    if (hidden == null) hidden = remote.watchHidden(id, owner.uid(), rows -> disk.execute(() -> {
                        if (!current(owner) || db.conversations().find(id) == null) return;
                        db.runInTransaction(() -> {
                            db.messages().clearHidden(id);
                            db.messages().insertHidden(rows);
                            recount(owner, state(id));
                        });
                    }));
                    if (listener == null) listener = remote.watchLatest(id, rows -> disk.execute(() -> {
                        if (!current(owner) || db.conversations().find(id) == null) return;
                        db.runInTransaction(() -> {
                            for (var row : rows) db.messages().upsertByClientId(row);
                        });
                    }));
                } else detach();
            }

            void detach() {
                if (listener != null) listener.remove();
                listener = null;
                if (hidden != null) hidden.remove();
                hidden = null;
            }
        }
        var watch = new Watch();
        room.observeForever(watch);
        return () -> {
            room.removeObserver(watch);
            watch.detach();
        };
    }

    @Override public void sendText(String conversationId, String text, ResultCallback<String> callback) {
        sendText(conversationId, text, null, callback);
    }

    public void sendText(String conversationId, String text, String replyToId, ResultCallback<String> callback) {
        sendText(conversationId, text, replyToId, null, callback);
    }

    public void forwardText(String conversationId, String text, String forwardedFrom, ResultCallback<String> callback) {
        String source = forwardedFrom == null ? null : forwardedFrom.trim();
        if (source != null && source.isEmpty()) source = null;
        if (source != null && source.length() > 80) source = source.substring(0, 80);
        sendText(conversationId, text, null, source, callback);
    }

    private void sendText(String conversationId, String text, String replyToId, String forwardedFrom,
            ResultCallback<String> callback) {
        String body = text == null ? "" : text.trim();
        if (body.isEmpty() || body.length() > 4000) {
            reply(callback, failure("INVALID_PAYLOAD"));
            return;
        }
        enqueueMessage(conversationId, body, "TEXT", replyToId, forwardedFrom, null, null, null, null, callback);
    }

    public void sendAttachment(Context context, String conversationId, Uri uri, String type, String replyToId,
            ResultCallback<String> callback) {
        enqueueMessage(conversationId, null, type, replyToId, null, null, context, uri, null, callback);
    }

    public void sendLocation(String conversationId, android.location.Location location, String replyToId,
            ResultCallback<String> callback) {
        enqueueMessage(conversationId, "", "LOCATION", replyToId, null, null, null, null,
                new android.location.Location(location), callback);
    }

    public void sendPoll(String conversationId, String question, String pollJson, ResultCallback<String> callback) {
        String q = question == null ? "" : question.trim();
        if (q.isEmpty() || pollJson == null || pollJson.trim().isEmpty()) {
            reply(callback, failure("INVALID_PAYLOAD"));
            return;
        }
        enqueueMessage(conversationId, q, "POLL", null, null, pollJson, null, null, null, callback);
    }

    private void enqueueMessage(String conversationId, String text, String type, String replyToId,
            String forwardedFrom, String pollData, Context context, Uri source, android.location.Location location,
            ResultCallback<String> callback) {
        if (!api.configured()) {
            reply(callback, failure("API_UNCONFIGURED"));
            return;
        }
        Session owner = session;
        disk.execute(() -> {
            if (!current(owner)) {
                reply(callback, failure("SESSION_CHANGED"));
                return;
            }
            ChatAttachmentFile.Staged staged = null;
            boolean saved = false;
            try {
                var room = db.conversations().find(conversationId);
                UserEntity sender = db.users().find(owner.uid());
                if (room == null || sender == null) {
                    reply(callback, failure("CONVERSATION_UNAVAILABLE"));
                    return;
                }
                String id = UUID.randomUUID().toString();
                if (source != null) {
                    int limit = "AUDIO".equals(type) || "VIDEO".equals(type)
                            ? vn.edu.lwd7071.androidfinalproject.core.MediaFileHelper.MAX_MEDIA_BYTES
                            : ChatAttachmentFile.MAX_BYTES;
                    staged = ChatAttachmentFile.stage(context, owner.uid(), id, source, limit);
                }
                if (!current(owner)) {
                    reply(callback, failure("SESSION_CHANGED"));
                    return;
                }
                String body = staged == null ? text : staged.name();
                String path = staged == null ? null : staged.file().getPath();
                Long size = staged == null ? null : staged.bytes();
                String mimeType = "AUDIO".equals(type) ? "audio/mp4" : "VIDEO".equals(type) ? "video/mp4" : null;
                if (mimeType != null) ChatAttachmentFile.validatePlayable(staged.file(), body, mimeType);
                Double latitude = location == null ? null : location.getLatitude();
                Double longitude = location == null ? null : location.getLongitude();
                long now = System.currentTimeMillis();
                db.runInTransaction(() -> {
                    db.messages().insertIfAbsent(new MessageEntity(id, conversationId, owner.uid(),
                            sender.displayName(), type, body, null, path, source == null ? null : body, size,
                            mimeType, null, latitude, longitude,
                            now, null, "SENDING", 0, null, null, 0, null, null, replyToId, null, null, null, forwardedFrom, pollData));
                    if (!room.isRemoteCreated()) db.conversations().updatePreview(conversationId, owner.uid(), body, now);
                });
                saved = true;
                schedule(owner, conversationId, id);
                replyFor(owner, callback, new ApiResult.Success<>(id));
            } catch (IOException unreadable) {
                reply(callback, failure("INVALID_ATTACHMENT"));
            } catch (RuntimeException storage) {
                reply(callback, failure("STORAGE_ERROR"));
            } finally {
                if (!saved && staged != null) ChatAttachmentFile.discard(staged.file().getPath());
            }
        });
    }

    public void mediaPlaybackUrl(String conversationId, String clientId, ResultCallback<String> callback) {
        Session owner = session;
        network.execute(() -> {
            try {
                var playback = new ConversationApi(auth, vn.edu.lwd7071.androidfinalproject.BuildConfig.MESSAGE_API_BASE_URL,
                        vn.edu.lwd7071.androidfinalproject.BuildConfig.PHASE2_LOCAL_API, "chat-media");
                String url = playback.mediaUrl(conversationId, clientId, owner.user());
                replyFor(owner, callback, new ApiResult.Success<>(url));
            } catch (Exception unavailable) {
                replyFor(owner, callback, failure("ATTACHMENT_UNAVAILABLE"));
            }
        });
    }

    public void downloadAttachment(String conversationId, String clientId, boolean image, Context context,
            Uri destination, ResultCallback<byte[]> callback) {
        Session owner = session;
        network.execute(() -> {
            try {
                if (!current(owner)) return;
                var api = new ConversationApi(auth, vn.edu.lwd7071.androidfinalproject.BuildConfig.MESSAGE_API_BASE_URL,
                        vn.edu.lwd7071.androidfinalproject.BuildConfig.PHASE2_LOCAL_API, "chat-media");
                byte[] bytes = api.attachment(conversationId, clientId, owner.user(), image);
                if (!current(owner)) return;
                if (destination != null) {
                    try (var output = context.getContentResolver().openOutputStream(destination, "wt")) {
                        if (output == null) throw new IOException("Destination unavailable");
                        output.write(bytes);
                    }
                }
                replyFor(owner, callback, new ApiResult.Success<>(destination == null ? bytes : null));
            } catch (Exception unavailable) {
                replyFor(owner, callback, failure("ATTACHMENT_UNAVAILABLE"));
            }
        });
    }

    public void changeMessage(String conversationId, String clientId, String action, String text,
            long version, String operationId, ResultCallback<Void> callback) {
        Session owner = session;
        network.execute(() -> {
            try {
                if (!current(owner)) { reply(callback, failure("SESSION_CHANGED")); return; }
                var body = new org.json.JSONObject().put("id", conversationId).put("clientId", clientId)
                        .put("action", action).put("text", text).put("expectedVersion", version)
                        .put("operationId", operationId);
                new vn.edu.lwd7071.androidfinalproject.data.remote.ConversationApi(auth,
                        vn.edu.lwd7071.androidfinalproject.BuildConfig.MESSAGE_API_BASE_URL,
                        vn.edu.lwd7071.androidfinalproject.BuildConfig.PHASE2_LOCAL_API, "message-actions")
                        .post(body, owner.user());
                replyFor(owner, callback, new ApiResult.Success<>(null));
                syncMissedMessages(conversationId, null);
            } catch (Exception unavailable) {
                if (unavailable instanceof InterruptedException) Thread.currentThread().interrupt();
                replyFor(owner, callback, failure("UNAVAILABLE"));
            }
        });
    }

    public void positionOf(String id, String clientId, ResultCallback<Integer> callback) {
        Session owner = session;
        sync.execute(() -> {
            try {
                if (!current(owner)) { reply(callback, failure("SESSION_CHANGED")); return; }
                if (onDisk(() -> db.messages().find(clientId)) == null) {
                    catchUp(owner, id);
                    catchUpUpdates(owner, id);
                }
                Integer position = onDisk(() -> {
                    if (!current(owner)) return null;
                    var row = db.messages().find(clientId);
                    if (row == null || !row.conversationId().equals(id)
                            || row.unsentAt() != null || row.serverOrderMicros() == null
                            || !db.messages().visible(id, clientId)) return null;
                    return db.messages().countNewer(id, row.serverOrderMicros(), clientId);
                });
                replyFor(owner, callback, position != null ? new ApiResult.Success<>(position) : failure("UNAVAILABLE"));
            } catch (Exception unavailable) {
                replyFor(owner, callback, failure("UNAVAILABLE"));
            }
        });
    }

    @Override public void retry(String clientId, ResultCallback<Void> callback) {
        Session owner = session;
        if (!current(owner) || !api.configured()) {
            reply(callback, failure("UNAVAILABLE"));
            return;
        }
        sync.execute(() -> {
            try {
                MessageEntity row = onDisk(() -> current(owner) ? db.messages().find(clientId) : null);
                if (row == null || !owner.uid().equals(row.senderId()) || !"FAILED".equals(row.status())
                        || row.rejectionHttpStatus() != null) {
                    replyFor(owner, callback, failure("MESSAGE_UNAVAILABLE"));
                    return;
                }
                MessageEntity found = null;
                try {
                    if (current(owner)) found = remote.findConfirmation(row, owner.uid());
                } catch (InterruptedException interrupted) {
                    throw interrupted;
                } catch (Exception unavailable) {
                    // The retry is still safe with the original clientId.
                }
                MessageEntity confirmed = found;
                onDisk(() -> {
                    if (!current(owner)) return null;
                    if (confirmed != null) db.messages().upsertByClientId(confirmed);
                    else if (db.messages().requeue(clientId, owner.uid()) > 0) {
                        schedule(owner, row.conversationId(), clientId);
                    }
                    return null;
                });
                replyFor(owner, callback, new ApiResult.Success<>(null));
            } catch (Exception error) {
                replyFor(owner, callback, failure("UNAVAILABLE"));
            }
        });
    }

    /** Returns true when WorkManager should retry. */
    public boolean deliver(String uid, String clientId) {
        Session owner = session;
        if (!api.configured()) return false;
        if (!current(owner)) {
            FirebaseUser user = auth.getCurrentUser();
            return user != null && uid.equals(user.getUid());
        }
        if (!uid.equals(owner.uid())) return false;
        try {
            Pending pending = onDisk(() -> {
                if (!current(owner)) return null;
                MessageEntity row = db.messages().find(clientId);
                if (row == null || !uid.equals(row.senderId()) || !"SENDING".equals(row.status())) return null;
                ConversationEntity room = db.conversations().find(row.conversationId());
                if (room == null) return null;
                if (row.rejectionHttpStatus() == null && row.retryCount() < OutboxDelivery.MAX_ATTEMPTS) {
                    db.messages().recordAttempt(clientId, uid, row.retryCount() + 1);
                }
                return new Pending(row, room);
            });
            if (pending == null || !current(owner)) return false;

            MessageEntity row = pending.message();
            var attempt = new OutboxDelivery.Attempt() {
                @Override public MessageApi.Reply send(boolean refreshToken) throws IOException, InterruptedException {
                    try {
                        if (!current(owner)) throw new InterruptedException();
                        String token = ChatRemote.waitFor(owner.user().getIdToken(refreshToken)).getToken();
                        if (!current(owner) || Thread.currentThread().isInterrupted()) throw new InterruptedException();
                        if (token == null) return new MessageApi.Reply(401, null);
                        return api.send(token, row, "DIRECT".equals(pending.room().type())
                                && !pending.room().isRemoteCreated() ? pending.room().peerUserId() : null);
                    } catch (InterruptedException cancelled) {
                        throw cancelled;
                    } catch (Exception unavailable) {
                        throw new IOException(unavailable);
                    }
                }

                @Override public MessageEntity findConfirmation() throws IOException, InterruptedException {
                    try {
                        if (!current(owner)) throw new InterruptedException();
                        return remote.findConfirmation(row, uid);
                    } catch (InterruptedException cancelled) {
                        throw cancelled;
                    } catch (Exception unavailable) {
                        throw new IOException(unavailable);
                    }
                }
            };
            OutboxDelivery.Decision decision = row.rejectionHttpStatus() == null
                    ? OutboxDelivery.deliver(row.retryCount(), attempt)
                    : OutboxDelivery.verify(attempt, row.rejectionHttpStatus());
            if (!current(owner)) return false;
            boolean retry = decision.status() == OutboxDelivery.Status.RETRY;
            if (retry && decision.rejection() == null) return true;
            onDisk(() -> {
                if (!current(owner)) return null;
                if (decision.confirmed() != null) db.messages().upsertByClientId(decision.confirmed());
                else if (decision.status() == OutboxDelivery.Status.SENT) {
                    db.messages().acknowledge(clientId, uid, decision.receiptMillis());
                } else db.messages().recordFailure(clientId, uid, retry ? "SENDING" : "FAILED",
                        decision.rejection());
                return null;
            });
            if (decision.status() == OutboxDelivery.Status.SENT) {
                ChatAttachmentFile.discard(row.localMediaPath());
                main.execute(() -> { if (current(owner)) syncAll(null); });
            }
            return retry;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return current(owner);
        } catch (Exception unavailable) {
            return current(owner);
        }
    }

    @Override public void syncAll(ResultCallback<Void> callback) {
        Session owner = session;
        if (!current(owner)) {
            reply(callback, failure("SESSION_CHANGED"));
            return;
        }
        if (callback != null) queuedRefresh.add(callback);
        if (syncing == owner) {
            syncAgain = true;
            return;
        }
        syncing = owner;
        var callbacks = new ArrayList<>(queuedRefresh);
        queuedRefresh.clear();
        refresh.setValue(Refresh.REFRESHING);
        sync.execute(() -> {
            boolean success = syncRooms(owner);
            main.execute(() -> {
                for (var cb : callbacks) replyFor(owner, cb, success
                        ? new ApiResult.Success<>(null) : failure("UNAVAILABLE"));
                if (!current(owner) || syncing != owner) return;
                syncing = null;
                boolean again = syncAgain;
                syncAgain = false;
                refresh.setValue(success ? Refresh.IDLE : Refresh.FAILED);
                if (again) syncAll(null);
            });
        });
    }

    private boolean syncRooms(Session owner) {
        try {
            if (!current(owner)) return false;
            List<ChatRemote.RoomHeader> rooms = remote.rooms(owner.uid());
            onDisk(() -> {
                if (!current(owner)) return null;
                db.runInTransaction(() -> applyHeaders(owner.uid(), rooms));
                return null;
            });
            boolean success = true;
            for (var header : rooms) {
                if (!current(owner)) return false;
                try {
                    catchUp(owner, header.room().id());
                    catchUpUpdates(owner, header.room().id());
                } catch (Exception roomError) {
                    Timber.tag("ChatRepository").w(roomError, "Room sync failed for %s", header.room().id());
                    success = false;
                }
            }
            return success;
        } catch (Exception unavailable) {
            Timber.tag("ChatRepository").w(unavailable, "Inbox sync failed");
            return false;
        }
    }

    private void applyHeaders(String uid, List<ChatRemote.RoomHeader> headers) {
        var active = new HashSet<String>();
        for (var header : headers) {
            ConversationEntity row = header.room();
            active.add(row.id());
            var previous = db.conversations().find(row.id());
            ChatSyncState old = state(row.id());
            Position marker = laterReadPosition(old, header.read());
            marker = laterReadPosition(marker, privateReadPosition(uid, row.id()));
            db.conversations().upsert(new ConversationEntity(row.id(), row.type(), row.title(), row.avatarUrl(),
                    row.peerUserId(), row.lastMessageText(), row.lastMessageType(), row.lastMessageSenderId(),
                    row.lastMessageAt(), marker == null ? null : marker.micros() / 1000,
                    previous == null ? 0 : previous.unreadCount(),
                    true, row.lastMessageId(), row.appearance()));
            db.conversations().clearMembers(row.id());
            for (var member : header.members()) db.conversations().upsertMember(member);
            db.conversations().upsertSyncState(new ChatSyncState(row.id(), old.catchUpClientId(),
                    marker == null ? null : marker.micros(), marker == null ? null : marker.clientId(),
                    old.updateMicros(), old.updateClientId()));
        }
        for (String id : db.conversations().remoteIds()) {
            if (!active.contains(id)) db.conversations().delete(id);
        }
    }

    private static Position laterReadPosition(ChatSyncState local, Position remote) {
        Position current = local.lastReadMicros() == null ? null
                : new Position(local.lastReadMicros(), local.lastReadClientId());
        return laterReadPosition(current, remote);
    }

    private static Position laterReadPosition(Position current, Position other) {
        return current != null && (other == null || current.compareTo(other) > 0) ? current : other;
    }

    private String readKey(String uid, String id) {
        return Uri.encode(uid) + "/" + Uri.encode(id);
    }

    private Position privateReadPosition(String uid, String id) {
        if (privateReadMarkers == null) return null;
        String saved = privateReadMarkers.getString(readKey(uid, id), null);
        if (saved == null) return null;
        int separator = saved.indexOf(':');
        if (separator < 1) return null;
        try {
            return new Position(Long.parseLong(saved.substring(0, separator)), saved.substring(separator + 1));
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    private void savePrivateReadPosition(String uid, String id, Position mark) {
        if (privateReadMarkers == null) return;
        // Persist the private read position before acknowledging the update.
        boolean persisted = privateReadMarkers.edit()
                .putString(readKey(uid, id), mark.micros() + ":" + mark.clientId()).commit();
        if (!persisted) Timber.tag("ChatRepository").w("Could not persist private read position");
    }

    @Override public void syncMissedMessages(String id, ResultCallback<Void> callback) {
        Session owner = session;
        sync.execute(() -> {
            try {
                var row = onDisk(() -> current(owner) ? db.conversations().find(id) : null);
                if (row != null && row.isRemoteCreated()) {
                    catchUp(owner, id);
                    catchUpUpdates(owner, id);
                }
                replyFor(owner, callback, new ApiResult.Success<>(null));
            } catch (Exception unavailable) {
                replyFor(owner, callback, failure("UNAVAILABLE"));
            }
        });
    }

    private void catchUp(Session owner, String id) throws Exception {
        if (!current(owner)) return;
        String checkpoint = onDisk(() -> current(owner) ? state(id).catchUpClientId() : null);
        if (!current(owner)) return;
        var cursor = remote.cursor(id, checkpoint);
        do {
            if (!current(owner)) return;
            var page = remote.page(id, cursor, Query.Direction.ASCENDING);
            cursor = page.cursor();
            String last = cursor == null ? null : cursor.getId();
            onDisk(() -> {
                if (!current(owner) || db.conversations().find(id) == null) return null;
                db.runInTransaction(() -> {
                    for (var message : page.rows()) db.messages().upsertByClientId(message);
                    ChatSyncState old = state(id);
                    var advanced = new ChatSyncState(id, last, old.lastReadMicros(), old.lastReadClientId(),
                            old.updateMicros(), old.updateClientId());
                    db.conversations().upsertSyncState(advanced);
                    if (!page.hasMore()) recount(owner, advanced);
                });
                return null;
            });
            if (!page.hasMore()) {
                confirmDelivery(owner, id);
                return;
            }
        } while (true);
    }

    private void confirmDelivery(Session owner, String id) throws Exception {
        var delivery = onDisk(() -> {
            if (!current(owner)) return null;
            var state = state(id);
            if (state.catchUpClientId() == null) return null;
            var last = db.messages().find(state.catchUpClientId());
            var self = db.conversations().member(id, owner.uid());
            if (last == null || last.serverOrderMicros() == null || self == null) return null;
            if (self.deliveredMicros() != null
                    && position(last).compareTo(new Position(self.deliveredMicros(), self.deliveredId())) <= 0) return null;
            return last;
        });
        if (delivery != null && current(owner)) remote.markDelivered(id, owner.uid(), delivery);
    }

    private void catchUpUpdates(Session owner, String id) throws Exception {
        var previous = onDisk(() -> current(owner) ? state(id) : null);
        if (previous == null) return;
        Position cursor = previous.updateMicros() == null ? null
                : new Position(previous.updateMicros(), previous.updateClientId());
        while (current(owner)) {
            var page = remote.updatedPage(id, cursor);
            if (page.cursor() == null) return;
            Position last = ChatRemote.updatePosition(page.cursor());
            onDisk(() -> {
                if (!current(owner) || db.conversations().find(id) == null) return null;
                db.runInTransaction(() -> {
                    var old = state(id);
                    for (var row : page.rows()) db.messages().upsertByClientId(row);
                    var advanced = new ChatSyncState(id, old.catchUpClientId(), old.lastReadMicros(),
                            old.lastReadClientId(), last.micros(), last.clientId());
                    db.conversations().upsertSyncState(advanced);
                    recount(owner, advanced);
                });
                return null;
            });
            if (!page.hasMore()) return;
            cursor = last;
        }
    }

    @Override public void loadOlder(String id, int visibleLimit, ResultCallback<Boolean> callback) {
        Session owner = session;
        sync.execute(() -> {
            try {
                var room = onDisk(() -> current(owner) ? db.conversations().find(id) : null);
                if (room != null && onDisk(() -> current(owner)
                        && db.messages().countInConversation(id) > visibleLimit)) {
                    replyFor(owner, callback, new ApiResult.Success<>(true));
                    return;
                }
                if (room == null || !room.isRemoteCreated()) {
                    replyFor(owner, callback, new ApiResult.Success<>(false));
                    return;
                }
                String oldest = onDisk(() -> current(owner) ? db.messages().oldestConfirmedId(id) : null);
                if (!current(owner)) { reply(callback, failure("SESSION_CHANGED")); return; }
                var page = remote.page(id, remote.cursor(id, oldest), Query.Direction.DESCENDING);
                onDisk(() -> {
                    if (!current(owner) || db.conversations().find(id) == null) return null;
                    db.runInTransaction(() -> {
                        for (var row : page.rows()) db.messages().upsertByClientId(row);
                    });
                    return null;
                });
                boolean expanded = onDisk(() -> current(owner) && db.messages().countInConversation(id) > visibleLimit);
                replyFor(owner, callback, new ApiResult.Success<>(expanded));
            } catch (Exception unavailable) {
                replyFor(owner, callback, failure("UNAVAILABLE"));
            }
        });
    }

    private volatile boolean sendReadReceipts = true;

    public void setSendReadReceipts(boolean enabled) {
        this.sendReadReceipts = enabled;
    }

    @Override public void markAsRead(String id, String visibleClientId, ResultCallback<Void> callback) {
        Session owner = session;
        sync.execute(() -> {
            try {
                MessageEntity seen = onDisk(() -> {
                    if (!current(owner)) return null;
                    ChatSyncState state = state(id);
                    if (state.catchUpClientId() == null) return null;
                    MessageEntity row = db.messages().find(visibleClientId);
                    MessageEntity latestSynced = db.messages().find(state.catchUpClientId());
                    if (row == null || !row.conversationId().equals(id) || row.serverOrderMicros() == null
                            || latestSynced == null || latestSynced.serverOrderMicros() == null) return null;
                    Position next = position(row);
                    if (next.compareTo(position(latestSynced)) > 0) return null;
                    if (state.lastReadMicros() != null
                            && next.compareTo(new Position(state.lastReadMicros(), state.lastReadClientId())) <= 0) return null;
                    return row;
                });
                if (seen != null && current(owner)) {
                    // Only publish read receipt to Firestore if privacy setting allows it.
                    Position mark = sendReadReceipts
                            ? remote.markRead(id, owner.uid(), seen)
                            : position(seen);
                    Position saved = onDisk(() -> {
                        if (!current(owner) || db.conversations().find(id) == null) return null;
                        final Position[] effective = new Position[1];
                        db.runInTransaction(() -> {
                            var previous = state(id);
                            Position latest = laterReadPosition(previous, mark);
                            effective[0] = latest;
                            var next = new ChatSyncState(id, previous.catchUpClientId(), latest.micros(),
                                    latest.clientId(), previous.updateMicros(), previous.updateClientId());
                            db.conversations().upsertSyncState(next);
                            recount(owner, next);
                        });
                        return effective[0];
                    });
                    if (saved != null) savePrivateReadPosition(owner.uid(), id, saved);
                }
                replyFor(owner, callback, new ApiResult.Success<>(null));
            } catch (Exception unavailable) {
                replyFor(owner, callback, failure("UNAVAILABLE"));
            }
        });
    }

    private static Position position(MessageEntity row) {
        return new Position(row.serverOrderMicros(), row.clientId());
    }

    private ChatSyncState state(String id) {
        ChatSyncState row = db.conversations().syncState(id);
        return row != null ? row : new ChatSyncState(id, null, null, null);
    }

    private void recount(Session owner, ChatSyncState state) {
        MessageEntity upper = state.catchUpClientId() == null ? null : db.messages().find(state.catchUpClientId());
        int count = upper == null ? 0 : db.messages().unread(state.conversationId(), owner.uid(),
                state.lastReadMicros(), state.lastReadClientId(), upper.serverOrderMicros(), upper.clientId());
        db.conversations().updateUnread(state.conversationId(), count,
                state.lastReadMicros() == null ? null : state.lastReadMicros() / 1000);
    }

    private <T> T onDisk(Callable<T> job) throws Exception {
        FutureTask<T> task = new FutureTask<>(job);
        disk.execute(task);
        return task.get();
    }

    private void schedule(Session owner, String conversationId, String id) {
        if (!current(owner)) return;
        try {
            work.enqueue(owner.uid(), conversationId, id);
        } catch (IllegalStateException unavailable) {
            Timber.tag("ChatRepository").w("Outbox enqueue failed. The pending row is available for recovery.");
        }
    }

    private static <T> ApiResult<T> failure(String code) { return new ApiResult.Failure<>(code, code); }

    private <T> void reply(ResultCallback<T> callback, ApiResult<T> result) {
        if (callback != null) main.execute(() -> callback.onResult(result));
    }

    private <T> void replyFor(Session owner, ResultCallback<T> callback, ApiResult<T> result) {
        if (callback != null) main.execute(() -> callback.onResult(current(owner) ? result : failure("SESSION_CHANGED")));
    }
}
