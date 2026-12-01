package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.os.Handler;
import android.os.Looper;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.ViewModel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import vn.edu.lwd7071.androidfinalproject.core.UiState;
import vn.edu.lwd7071.androidfinalproject.data.repository.InboxRepository;
import vn.edu.lwd7071.androidfinalproject.model.InboxItem;

/** Demo-only text interaction. No message is written to Room or sent to a server. */
public final class ChatViewModel extends ViewModel {
    public enum Status { SENDING, SENT, FAILED }
    public record Message(String id, String text, boolean outgoing, Status status) {}
    public record Screen(String title, boolean found, boolean demo, List<Message> messages) {}

    private final String conversationId;
    private final boolean demo;
    private final SavedStateHandle saved;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Message> messages;
    private final MediatorLiveData<Screen> screen = new MediatorLiveData<>();
    private String title;
    private boolean found;

    public ChatViewModel(String conversationId, boolean demo, InboxRepository inbox,
                         SavedStateHandle saved) {
        this.conversationId = conversationId;
        this.demo = demo;
        this.saved = saved;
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
    }

    public LiveData<Screen> screen() { return screen; }
    public String draft() { String value = saved.get("draft"); return value == null ? "" : value; }
    public void setDraft(String draft) { saved.set("draft", draft); }
    public boolean canSend(String input) { return demo && conversationId.startsWith("demo-direct-")
            && found && valid(input); }
    static boolean valid(String input) { return input != null && !input.trim().isEmpty()
            && input.trim().length() <= 4000; }

    public void send(String input) {
        if (!canSend(input)) return;
        Message message = new Message(UUID.randomUUID().toString(), input.trim(), true, Status.SENDING);
        messages.add(message);
        setDraft("");
        render();
        handler.postDelayed(() -> settle(message.id()), 500);
    }

    public void retry(String id) {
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
        handler.removeCallbacksAndMessages(null);
    }
}
