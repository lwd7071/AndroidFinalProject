package vn.edu.lwd7071.androidfinalproject.model;

public record InboxItem(String conversationId, String title, String preview, String senderName,
        long lastMessageAt, int unreadCount) {}
