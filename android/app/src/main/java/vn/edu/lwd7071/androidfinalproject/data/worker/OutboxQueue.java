package vn.edu.lwd7071.androidfinalproject.data.worker;

public interface OutboxQueue {
    void enqueue(String uid, String clientId);
    default void enqueue(String uid, String conversationId, String clientId) {
        enqueue(uid, clientId);
    }
    void cancel(String uid);
}
