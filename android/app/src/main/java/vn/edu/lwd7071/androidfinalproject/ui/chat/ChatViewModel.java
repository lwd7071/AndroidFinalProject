package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.os.Handler;
import android.os.Looper;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.Transformations;
import androidx.lifecycle.ViewModel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.core.UiState;
import vn.edu.lwd7071.androidfinalproject.data.repository.ChatRepository;
import vn.edu.lwd7071.androidfinalproject.data.repository.InboxRepository;
import vn.edu.lwd7071.androidfinalproject.model.InboxItem;

public final class ChatViewModel extends ViewModel {
    private static final int PAGE_SIZE = 50;
    public enum Status { PENDING, SENDING, SENT, DELIVERED, READ, FAILED }
    public record Message(String id, String text, boolean outgoing, Status status, boolean confirmed,
                          Integer rejectionHttpStatus, DemoAttachment attachment, long version,
                          Long editedAt, Long unsentAt, String replyToId, long createdAt,
                          String quoteText, boolean quoteUnsent, String systemActor,
                          Long serverMicros, String recipientIds, int expectedReaders, List<String> readers,
                          String reactions, Long pinnedAt, String senderName, String type,
                          String mediaUrl, String localMediaPath, String fileName, Long fileSize,
                          String mimeType, Long durationMs, Double latitude, Double longitude,
                          String forwardedFrom, String pollData) {
        Message(String id, String text, boolean outgoing, Status status, boolean confirmed,
                Integer rejectionHttpStatus, DemoAttachment attachment) {
            this(id, text, outgoing, status, confirmed, rejectionHttpStatus, attachment, 0, null, null, null, 0,
                    null, false, null, null, null, 0, Collections.emptyList(), null, null, null, "TEXT",
                    null, null, null, null, null, null, null, null, null, null);
        }
        Message(String id, String text, boolean outgoing, Status status) {
            this(id, text, outgoing, status, false, null, null);
        }
        Message(String id, String text, boolean outgoing, Status status, String type,
                String mediaUrl, String fileName, Long fileSize, Long durationMs,
                Double latitude, Double longitude) {
            this(id, text, outgoing, status, true, null, null, 0, null, null, null, 0,
                    null, false, null, null, null, 0, Collections.emptyList(), null, null, null, type,
                    mediaUrl, null, fileName, fileSize, null, durationMs, latitude, longitude, null, null);
        }

        boolean hasAttachment() { return unsentAt == null && ("IMAGE".equals(type) || "FILE".equals(type)); }

        boolean isMedia() {
            return unsentAt == null && ("IMAGE".equals(type) || "FILE".equals(type)
                    || "AUDIO".equals(type) || "VIDEO".equals(type) || "LOCATION".equals(type));
        }

        String shareContent() {
            if ("LOCATION".equals(type) && latitude != null && longitude != null) {
                String mapLink = String.format(java.util.Locale.US,
                        "https://maps.google.com/?q=%.6f,%.6f", latitude, longitude);
                return text != null && !text.trim().isEmpty() ? text.trim() + " — " + mapLink : mapLink;
            }
            if (mediaUrl != null && (mediaUrl.startsWith("https://") || mediaUrl.startsWith("http://"))) {
                return mediaUrl;
            }
            if (fileName != null && !fileName.trim().isEmpty()) return fileName.trim();
            return text == null ? "" : text.trim();
        }
    }
    public record Screen(String title, boolean found, boolean demo, List<Message> messages) {}

    private final String conversationId;
    private final boolean demo;
    private final SavedStateHandle saved;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Message> messages;
    private final MediatorLiveData<Screen> screen = new MediatorLiveData<>();
    private final MutableLiveData<Integer> errors = new MutableLiveData<>();
    private final ChatRepository repository;
    private final MutableLiveData<Integer> visibleLimit;
    private String title;
    private List<vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationMemberEntity> members =
            Collections.emptyList();
    private boolean found;
    private boolean sending;
    private boolean loadingOlder;
    private String oldestExhaustedId;
    private boolean marking;
    private String nextVisible;
    private Runnable stopWatch;
    private final MutableLiveData<String> jumpTarget = new MutableLiveData<>();
    private final java.util.Map<List<Object>, String> mutationIds = new java.util.HashMap<>();

    public ChatViewModel(String conversationId, boolean demo, InboxRepository inbox,
                         SavedStateHandle saved, ChatRepository repository) {
        this.conversationId = conversationId;
        this.demo = demo;
        this.saved = saved;
        this.repository = repository;
        visibleLimit = saved.getLiveData("visibleLimit", PAGE_SIZE);
        this.messages = demoMessages(conversationId, demo);
        if (repository != null && !saved.contains("draft") && !saved.contains("replyToId")) {
            repository.readDraft(conversationId, result -> {
                if (result instanceof ApiResult.Success<vn.edu.lwd7071.androidfinalproject.data.local.entity.ChatDraft> success
                        && success.value() != null && !saved.contains("draft") && !saved.contains("replyToId")) {
                    saved.set("replyToId", success.value().replyToId());
                    saved.set("draft", success.value().body());
                    render();
                }
            });
        }
        render();
        screen.addSource(inbox.observeInbox(), state -> {
            List<InboxItem> rows = null;
            if (state instanceof UiState.Content<List<InboxItem>> content) rows = content.data();
            if (state instanceof UiState.Stale<List<InboxItem>> stale) rows = stale.data();
            if (state instanceof UiState.Refreshing<List<InboxItem>> refreshing) rows = refreshing.data();
            if (rows != null) {
                found = false;
                for (InboxItem row : rows) {
                    if (conversationId.equals(row.conversationId())) {
                        found = true;
                        title = row.title();
                        break;
                    }
                }
                render();
            }
        });
        if (repository != null) screen.addSource(repository.observeMembers(conversationId), rows -> {
            members = rows;
            render();
        });
        if (repository != null) screen.addSource(Transformations.switchMap(visibleLimit,
                limit -> repository.observeMessages(conversationId, limit)), rows -> {
            messages.clear();
            for (var row : rows) {
                messages.add(new Message(row.clientId(), row.text(), row.outgoing(), Status.valueOf(row.status()),
                        row.serverConfirmed(), row.rejectionHttpStatus(), null, row.version(),
                        row.editedAt(), row.unsentAt(), row.replyToId(), row.createdAt(), row.quoteText(), row.quoteUnsent(),
                        "SYSTEM".equals(row.type()) ? row.senderName() : null,
                        row.serverMicros(), row.recipientIds(), 0, Collections.emptyList(), row.reactions(), row.pinnedAt(),
                        row.senderName(), row.type(), row.mediaUrl(), row.localMediaPath(), row.fileName(),
                        row.fileSize(), row.mimeType(), row.durationMs(), row.latitude(), row.longitude(),
                        row.forwardedFrom(), row.pollData()));
            }
            render();
        });
    }

    public LiveData<Screen> screen() { return screen; }
    ChatRepository repository() { return repository; }
    String memberName(String uid) {
        for (var member : members) if (uid.equals(member.userId())) return member.displayName();
        return "";
    }
    List<String> memberNames() {
        var names = new ArrayList<String>();
        for (var member : members) {
            if (member.displayName() != null && !member.displayName().trim().isEmpty()) {
                names.add(member.displayName().trim());
            }
        }
        return names;
    }
    public String draft() { String value = saved.get("draft"); return value == null ? "" : value; }
    LiveData<String> draftChanges() { return saved.getLiveData("draft"); }
    public void setDraft(String draft) {
        if (java.util.Objects.equals(saved.get("draft"), draft)) return;
        saved.set("draft", draft);
        persistDraft();
    }

    private void persistDraft() {
        if (repository != null) repository.saveDraft(conversationId, draft(), replyToId());
    }
    LiveData<Integer> errors() { return errors; }
    boolean composerAvailable() { return found && (demo && conversationId.startsWith("demo-direct-")
            || repository != null && repository.canDeliver()); }
    public boolean canSend(String input) { return composerAvailable() && !sending && valid(input); }
    static boolean valid(String input) { return input != null && !input.trim().isEmpty()
            && input.trim().length() <= 4000; }

    String replyToId() { return saved.get("replyToId"); }
    void setReplyTo(String id) { saved.set("replyToId", id); persistDraft(); render(); }
    LiveData<String> jumpTarget() { return jumpTarget; }
    void clearJump() { jumpTarget.setValue(null); }

    void jumpTo(String id) {
        if (repository == null) return;
        repository.positionOf(conversationId, id, result -> {
            if (result instanceof ApiResult.Success<Integer> success) {
                visibleLimit.setValue(Math.max(visibleLimit.getValue(), success.value() + 1));
                jumpTarget.setValue(id);
            } else notifyError();
        });
    }

    void changeMessage(Message message, String action, String text, Runnable onSaved) {
        if (repository == null || !message.confirmed() || message.unsentAt() != null) return;
        var key = java.util.Arrays.<Object>asList(message.id(), action, text == null ? "" : text, message.version());
        String operationId = mutationIds.computeIfAbsent(key, unused -> UUID.randomUUID().toString());
        repository.changeMessage(conversationId, message.id(), action, text, message.version(), operationId,
                result -> {
                    if (result instanceof ApiResult.Success<?>) {
                        mutationIds.remove(key);
                        onSaved.run();
                    } else notifyError();
                });
    }

    public void send(String input, Runnable onSaved) {
        if (!canSend(input)) return;
        if (repository != null) {
            sending = true;
            render();
            String reply = replyToId();
            repository.sendText(conversationId, input, reply, result -> {
                sending = false;
                if (result instanceof ApiResult.Success<?>) {
                    if (java.util.Objects.equals(reply, replyToId())) saved.set("replyToId", null);
                    if (input.equals(draft())) setDraft("");
                    else persistDraft();
                    onSaved.run();
                } else notifyError();
                render();
            });
            return;
        }
        Message message = new Message(UUID.randomUUID().toString(), input.trim(), true, Status.SENDING);
        messages.add(message);
        setDraft("");
        render();
        onSaved.run();
        handler.postDelayed(() -> settle(message.id()), 500);
    }

    public void retry(String id) {
        if (repository != null) {
            repository.retry(id, result -> { if (result instanceof ApiResult.Failure<?>) notifyError(); });
            return;
        }
        if (!demo || !found || !conversationId.startsWith("demo-direct-")) return;
        for (int i = 0; i < messages.size(); i++) {
            Message message = messages.get(i);
            if (message.id().equals(id) && message.status() == Status.FAILED) {
                messages.set(i, new Message(id, message.text(), true, Status.SENDING));
                render();
                handler.postDelayed(() -> settle(id), 500);
                return;
            }
        }
    }

    void loadOlder() {
        if (repository == null || loadingOlder || !found || messages.isEmpty()) return;
        String oldestVisibleId = messages.get(0).id();
        if (oldestVisibleId.equals(oldestExhaustedId)) return;
        loadingOlder = true;
        int currentLimit = visibleLimit.getValue();
        repository.loadOlder(conversationId, currentLimit, result -> {
            loadingOlder = false;
            if (result instanceof ApiResult.Success<Boolean> success) {
                if (success.value()) visibleLimit.setValue(currentLimit + PAGE_SIZE);
                else oldestExhaustedId = oldestVisibleId;
            }
            else notifyError();
        });
    }

    void markVisible(String id) {
        if (repository == null) return;
        if (marking) {
            nextVisible = id;
            return;
        }
        marking = true;
        repository.markAsRead(conversationId, id, result -> {
            marking = false;
            String next = nextVisible;
            nextVisible = null;
            if (next != null && !id.equals(next) && stopWatch != null) markVisible(next);
        });
    }

    void rememberPosition(String id, int offset) {
        saved.set("anchorId", id);
        saved.set("anchorOffset", offset);
    }

    String anchorId() { return saved.get("anchorId"); }
    int anchorOffset() {
        Integer offset = saved.get("anchorOffset");
        return offset == null ? 0 : offset;
    }

    void startWatching() {
        if (repository != null && stopWatch == null) stopWatch = repository.watchLatest(conversationId);
    }

    void stopWatching() {
        if (stopWatch != null) stopWatch.run();
        stopWatch = null;
        nextVisible = null;
    }

    private void notifyError() {
        Integer previous = errors.getValue();
        errors.setValue(previous == null ? 1 : previous + 1);
    }

    private void settle(String id) {
        for (int i = 0; i < messages.size(); i++) {
            Message message = messages.get(i);
            if (message.id().equals(id) && message.status() == Status.SENDING) {
                messages.set(i, new Message(id, message.text(), true, Status.SENT));
                render();
                return;
            }
        }
    }

    private void render() {
        var timeline = new ArrayList<Message>();
        for (var message : messages) timeline.add(withReceipts(message));
        screen.setValue(new Screen(title, found, demo, Collections.unmodifiableList(timeline)));
    }

    private Message withReceipts(Message message) {
        if (!message.outgoing() || message.status() != Status.SENT || message.serverMicros() == null
                || message.recipientIds() == null || message.unsentAt() != null) return message;
        var readers = new ArrayList<String>();
        var recipients = new java.util.HashSet<String>();
        try {
            var ids = new org.json.JSONArray(message.recipientIds());
            for (int i = 0; i < ids.length(); i++) recipients.add(ids.getString(i));
        } catch (org.json.JSONException invalid) { return message; }
        int eligible = 0;
        int delivered = 0;
        var target = new vn.edu.lwd7071.androidfinalproject.data.remote.ChatRemote.Position(
                message.serverMicros(), message.id());
        for (var member : members) {
            if (!recipients.contains(member.userId())) continue;
            eligible++;
            boolean read = member.readMicros() != null
                    && new vn.edu.lwd7071.androidfinalproject.data.remote.ChatRemote.Position(
                            member.readMicros(), member.readId()).compareTo(target) >= 0;
            if (read) readers.add(member.displayName());
            if (read || member.deliveredMicros() != null
                    && new vn.edu.lwd7071.androidfinalproject.data.remote.ChatRemote.Position(
                            member.deliveredMicros(), member.deliveredId()).compareTo(target) >= 0) delivered++;
        }
        Status status = eligible == 0 ? Status.SENT : readers.size() == eligible ? Status.READ
                : delivered == eligible ? Status.DELIVERED : Status.SENT;
        return new Message(message.id(), message.text(), message.outgoing(), status, message.confirmed(),
                message.rejectionHttpStatus(), message.attachment(), message.version(), message.editedAt(),
                message.unsentAt(), message.replyToId(), message.createdAt(), message.quoteText(), message.quoteUnsent(),
                message.systemActor(), message.serverMicros(), message.recipientIds(), eligible, Collections.unmodifiableList(readers),
                message.reactions(), message.pinnedAt(), message.senderName(), message.type(),
                message.mediaUrl(), message.localMediaPath(), message.fileName(), message.fileSize(),
                message.mimeType(), message.durationMs(), message.latitude(), message.longitude(),
                message.forwardedFrom(), message.pollData());
    }

    static List<Message> demoMessages(String id, boolean demo) {
        List<Message> rows = new ArrayList<>();
        if (!demo) return rows;
        if ("demo-group".equals(id)) {
            // Demo Phase 3 media bubbles placed before demo attachments so existing bottom-stacked tests stay intact.
            rows.add(new Message("demo-media-audio", "Ghi âm cuộc họp", false, Status.SENT,
                    "AUDIO", null, "meeting-note.m4a", 96_000L, 14_000L, null, null));
            rows.add(new Message("demo-media-video", "Demo giao diện", true, Status.SENT,
                    "VIDEO", null, "convo-demo.mp4", 2_400_000L, 42_000L, null, null));
            rows.add(new Message("demo-media-location", "Khu Công nghệ cao TP.HCM", false, Status.SENT,
                    "LOCATION", null, null, null, null, 10.8411, 106.8099));
            for (DemoAttachment attachment : DemoAttachment.values()) {
                rows.add(new Message("demo-attachment-" + attachment.name(), null, false,
                        Status.SENT, false, null, attachment));
            }
        } else if ("demo-direct-mai".equals(id)) {
            rows.add(new Message("mai-1", "Chào bạn, mình đã xem bản thiết kế.", false, Status.SENT, true, null, null));
            rows.add(new Message("mai-2", "Cảm ơn Mai! Mình gửi bản cập nhật nhé.", true, Status.SENT));
            rows.add(new Message("mai-3", "Tin nhắn này cần gửi lại.", true, Status.FAILED));
        } else if ("demo-direct-an".equals(id)) {
            rows.add(new Message("an-1", "Bạn rảnh chiều mai không?", false, Status.SENT));
            rows.add(new Message("an-2", "Mình rảnh sau 3 giờ.", true, Status.SENT));
        }
        return rows;
    }

    @Override protected void onCleared() {
        stopWatching();
        handler.removeCallbacksAndMessages(null);
    }
}
