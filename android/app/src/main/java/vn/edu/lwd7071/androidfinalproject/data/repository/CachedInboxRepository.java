package vn.edu.lwd7071.androidfinalproject.data.repository;

import android.content.Context;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.Transformations;
import java.util.List;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.UiState;
import vn.edu.lwd7071.androidfinalproject.data.local.dao.ConversationDao;
import vn.edu.lwd7071.androidfinalproject.model.InboxItem;

public final class CachedInboxRepository implements InboxRepository {
    private final ConversationDao dao;
    private final Context context;
    private ChatRepository chat;

    public CachedInboxRepository(ConversationDao dao, Context context) {
        this.dao = dao;
        this.context = context;
    }

    public void setChat(ChatRepository chat) { this.chat = chat; }

    @Override public boolean canRefresh() { return chat != null; }

    @Override public void refresh() { if (chat != null) chat.syncAll(null); }

    @Override
    public LiveData<UiState<List<InboxItem>>> observeInbox() {
        MediatorLiveData<UiState<List<InboxItem>>> result = new MediatorLiveData<>();
        result.setValue(new UiState.Loading<>());
        LiveData<List<InboxItem>> snapshot = Transformations.map(dao.observeInboxRows(),
                rows -> rows.stream().map(row -> {
                    var conversation = row.conversation();
                    boolean group = "GROUP".equals(conversation.type());
                    String title = group ? conversation.title()
                            : (conversation.title() != null && !conversation.title().isEmpty()
                                    ? conversation.title() : row.peerName());
                    String preview = row.hiddenPreview() ? null : conversation.lastMessageText();
                    if (preview != null && "LOCATION".equals(conversation.lastMessageType()) && preview.isEmpty()) {
                        preview = context.getString(R.string.chat_location_bubble);
                    } else if (preview != null && "AUDIO".equals(conversation.lastMessageType())) {
                        preview = context.getString(R.string.chat_audio_bubble);
                    }
                    return new InboxItem(conversation.id(), title, preview, group ? row.senderName() : null,
                            conversation.lastMessageAt(), conversation.unreadCount(), row.archived(),
                            row.pinnedAtMs(), row.muteUntilMs(), conversation.type(),
                            group ? conversation.avatarUrl() : row.peerAvatarUrl());
                }).collect(java.util.stream.Collectors.collectingAndThen(
                        java.util.stream.Collectors.toList(), java.util.Collections::unmodifiableList)));
        result.addSource(snapshot, rows -> render(result, rows));
        if (chat != null) result.addSource(chat.refreshState(), state -> render(result, snapshot.getValue()));
        return result;
    }

    private void render(MediatorLiveData<UiState<List<InboxItem>>> result, List<InboxItem> rows) {
        var state = chat == null ? ChatRepository.Refresh.IDLE : chat.refreshState().getValue();
        if (state == ChatRepository.Refresh.FAILED) {
            result.setValue(rows == null || rows.isEmpty() ? new UiState.Error<>("SYNC_FAILED")
                    : new UiState.Stale<>(rows, "SYNC_FAILED"));
        } else if (rows == null) {
            result.setValue(new UiState.Loading<>());
        } else if (state == ChatRepository.Refresh.REFRESHING) {
            result.setValue(new UiState.Refreshing<>(rows));
        } else result.setValue(new UiState.Content<>(rows));
    }
}
