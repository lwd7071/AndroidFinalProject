package vn.edu.lwd7071.androidfinalproject.data.repository;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import java.util.List;
import vn.edu.lwd7071.androidfinalproject.core.UiState;
import vn.edu.lwd7071.androidfinalproject.data.local.dao.ConversationDao;
import vn.edu.lwd7071.androidfinalproject.model.InboxItem;

public final class CachedInboxRepository implements InboxRepository {
    private final ConversationDao dao;

    public CachedInboxRepository(ConversationDao dao) {
        this.dao = dao;
    }

    @Override
    public LiveData<UiState<List<InboxItem>>> observeInbox() {
        MediatorLiveData<UiState<List<InboxItem>>> result = new MediatorLiveData<>();
        result.setValue(new UiState.Loading<>());
        result.addSource(dao.observeInboxRows(), rows -> result.setValue(new UiState.Content<>(
                rows.stream().map(row -> {
                    var conversation = row.conversation();
                    boolean group = "GROUP".equals(conversation.type());
                    return new InboxItem(conversation.id(), group ? conversation.title() : row.peerName(),
                            conversation.lastMessageText(), group ? row.senderName() : null,
                            conversation.lastMessageAt(), conversation.unreadCount());
                }).collect(java.util.stream.Collectors.collectingAndThen(
                        java.util.stream.Collectors.toList(), java.util.Collections::unmodifiableList)))));
        return result;
    }
}
