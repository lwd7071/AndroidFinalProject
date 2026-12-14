package vn.edu.lwd7071.androidfinalproject.data.local.entity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "conversations")
public record ConversationEntity(@PrimaryKey @NonNull String id, @NonNull String type,
        @Nullable String title, @Nullable String avatarUrl, @Nullable String peerUserId,
        @Nullable String lastMessageText, @Nullable String lastMessageType,
        @Nullable String lastMessageSenderId, long lastMessageAt, @Nullable Long myLastReadAt,
        int unreadCount, boolean isRemoteCreated, @Nullable String lastMessageId,
        @NonNull @androidx.room.Embedded(prefix = "appearance_")
        vn.edu.lwd7071.androidfinalproject.model.ConversationAppearance appearance,
        @Nullable String inviteCode) {
    @androidx.room.Ignore
    public ConversationEntity(@NonNull String id, @NonNull String type,
            @Nullable String title, @Nullable String avatarUrl, @Nullable String peerUserId,
            @Nullable String lastMessageText, @Nullable String lastMessageType,
            @Nullable String lastMessageSenderId, long lastMessageAt, @Nullable Long myLastReadAt,
            int unreadCount, boolean isRemoteCreated, @Nullable String lastMessageId,
            @NonNull vn.edu.lwd7071.androidfinalproject.model.ConversationAppearance appearance) {
        this(id, type, title, avatarUrl, peerUserId, lastMessageText, lastMessageType, lastMessageSenderId,
                lastMessageAt, myLastReadAt, unreadCount, isRemoteCreated, lastMessageId, appearance, null);
    }
    @androidx.room.Ignore
    public ConversationEntity(@NonNull String id, @NonNull String type, @Nullable String title,
            @Nullable String avatarUrl, @Nullable String peerUserId, @Nullable String lastMessageText,
            @Nullable String lastMessageType, @Nullable String lastMessageSenderId, long lastMessageAt,
            @Nullable Long myLastReadAt, int unreadCount, boolean isRemoteCreated) {
        this(id, type, title, avatarUrl, peerUserId, lastMessageText, lastMessageType, lastMessageSenderId,
                lastMessageAt, myLastReadAt, unreadCount, isRemoteCreated, null,
                vn.edu.lwd7071.androidfinalproject.model.ConversationAppearance.DEFAULT);
    }
}
