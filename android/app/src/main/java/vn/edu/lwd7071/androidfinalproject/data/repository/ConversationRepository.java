package vn.edu.lwd7071.androidfinalproject.data.repository;

import vn.edu.lwd7071.androidfinalproject.model.User;

public interface ConversationRepository {
    void getOrCreateDirectConversation(User peer, ResultCallback<String> callback);
    void markAsRead(String conversationId, String visibleClientId, ResultCallback<Void> callback);
    void syncAll(ResultCallback<Void> callback);
}
