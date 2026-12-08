package vn.edu.lwd7071.androidfinalproject.model;

public record InboxItem(String conversationId, String title, String preview, String senderName,
        long lastMessageAt, int unreadCount, boolean archived, long pinnedAtMs, long muteUntilMs) {
    public InboxItem(String conversationId, String title, String preview, String senderName,
            long lastMessageAt, int unreadCount) {
        this(conversationId, title, preview, senderName, lastMessageAt, unreadCount, false, 0, 0);
    }

    public boolean muted(long time) { return muteUntilMs == -1 || muteUntilMs > time; }
}
