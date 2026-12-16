package vn.edu.lwd7071.androidfinalproject.model;

public record InboxItem(String conversationId, String title, String preview, String senderName,
        long lastMessageAt, int unreadCount, boolean archived, long pinnedAtMs, long muteUntilMs,
        String type, String avatarUrl) {
    public InboxItem(String conversationId, String title, String preview, String senderName,
            long lastMessageAt, int unreadCount, boolean archived, long pinnedAtMs, long muteUntilMs, String type) {
        this(conversationId, title, preview, senderName, lastMessageAt, unreadCount, archived,
                pinnedAtMs, muteUntilMs, type, null);
    }

    public InboxItem(String conversationId, String title, String preview, String senderName,
            long lastMessageAt, int unreadCount, boolean archived, long pinnedAtMs, long muteUntilMs) {
        this(conversationId, title, preview, senderName, lastMessageAt, unreadCount, archived, pinnedAtMs, muteUntilMs,
                senderName != null ? "GROUP" : "DIRECT", null);
    }

    public InboxItem(String conversationId, String title, String preview, String senderName,
            long lastMessageAt, int unreadCount) {
        this(conversationId, title, preview, senderName, lastMessageAt, unreadCount, false, 0, 0);
    }

    public boolean muted(long time) { return muteUntilMs == -1 || muteUntilMs > time; }
    public boolean isGroup() { return "GROUP".equals(type); }
}
