package vn.edu.lwd7071.androidfinalproject.data.worker;

public interface OutboxQueue {
    void enqueue(String uid, String clientId);
    void cancel(String uid);
}
