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
    public enum Status { SENDING, SENT, FAILED }
    public record Message(String id, String text, boolean outgoing, Status status, boolean confirmed,
                          Integer rejectionHttpStatus) {
        Message(String id, String text, boolean outgoing, Status status) {
            this(id, text, outgoing, status, false, null);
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
    private boolean found;
    private boolean sending;
    private boolean loadingOlder;
    private String oldestExhaustedId;
    private boolean marking;
    private String nextVisible;
    private Runnable stopWatch;

    public ChatViewModel(String conversationId, boolean demo, InboxRepository inbox,
                         SavedStateHandle saved, ChatRepository repository) {
        this.conversationId = conversationId;
        this.demo = demo;
        this.saved = saved;
        this.repository = repository;
        visibleLimit = saved.getLiveData("visibleLimit", PAGE_SIZE);
        this.messages = demoMessages(conversationId, demo);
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
        if (repository != null) screen.addSource(Transformations.switchMap(visibleLimit,
                limit -> repository.observeMessages(conversationId, limit)), rows -> {
            messages.clear();
            for (var row : rows) {
                messages.add(new Message(row.clientId(), row.text(), row.outgoing(), Status.valueOf(row.status()),
                        row.serverConfirmed(), row.rejectionHttpStatus()));
            }
            render();
        });
    }

    public LiveData<Screen> screen() { return screen; }
    public String draft() { String value = saved.get("draft"); return value == null ? "" : value; }
    public void setDraft(String draft) { saved.set("draft", draft); }
    LiveData<Integer> errors() { return errors; }
    boolean composerAvailable() { return found && (demo && conversationId.startsWith("demo-direct-")
            || repository != null && repository.canDeliver()); }
    public boolean canSend(String input) { return composerAvailable() && !sending && valid(input); }
    static boolean valid(String input) { return input != null && !input.trim().isEmpty()
            && input.trim().length() <= 4000; }

    public void send(String input, Runnable onSaved) {
        if (!canSend(input)) return;
        if (repository != null) {
            sending = true;
            render();
            repository.sendText(conversationId, input, result -> {
                sending = false;
                if (result instanceof ApiResult.Success<?>) {
                    if (input.equals(draft())) setDraft("");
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
        screen.setValue(new Screen(title, found, demo, Collections.unmodifiableList(new ArrayList<>(messages))));
    }

    static List<Message> demoMessages(String id, boolean demo) {
        List<Message> rows = new ArrayList<>();
        if (!demo) return rows;
        if ("demo-direct-mai".equals(id)) {
            rows.add(new Message("mai-1", "Chào bạn, mình đã xem bản thiết kế.", false, Status.SENT));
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
