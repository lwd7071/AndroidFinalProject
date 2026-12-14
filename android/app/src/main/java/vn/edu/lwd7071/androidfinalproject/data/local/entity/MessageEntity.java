package vn.edu.lwd7071.androidfinalproject.data.local.entity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName = "messages", indices = @Index({"conversationId", "createdAt"}),
        foreignKeys = @ForeignKey(entity = ConversationEntity.class, parentColumns = "id",
                childColumns = "conversationId", onDelete = ForeignKey.CASCADE))
public record MessageEntity(@PrimaryKey @NonNull String clientId, @NonNull String conversationId,
        @NonNull String senderId, @NonNull String senderName, @NonNull String type,
        @Nullable String text, @Nullable String mediaUrl, @Nullable String localMediaPath,
        @Nullable String fileName, @Nullable Long fileSize, @Nullable String mimeType,
        @Nullable Long durationMs, @Nullable Double latitude, @Nullable Double longitude,
        long createdAt, @Nullable Long serverCreatedAt, @NonNull String status,
        @ColumnInfo(defaultValue = "0") int retryCount, @Nullable Long serverOrderMicros,
        @Nullable Integer rejectionHttpStatus, @ColumnInfo(defaultValue = "0") long version,
        @Nullable Long editedAt, @Nullable Long unsentAt, @Nullable String replyToId,
        @Nullable String recipientIds, @Nullable String reactions, @Nullable Long pinnedAt,
        @Nullable String forwardedFrom, @Nullable String pollData) {
    @Ignore
    public MessageEntity(@NonNull String clientId, @NonNull String conversationId, @NonNull String senderId,
            @NonNull String senderName, @NonNull String type, @Nullable String text, @Nullable String mediaUrl,
            @Nullable String localMediaPath, @Nullable String fileName, @Nullable Long fileSize,
            @Nullable String mimeType, @Nullable Long durationMs, @Nullable Double latitude, @Nullable Double longitude,
            long createdAt, @Nullable Long serverCreatedAt, @NonNull String status, int retryCount,
            @Nullable Long serverOrderMicros, @Nullable Integer rejectionHttpStatus, long version,
            @Nullable Long editedAt, @Nullable Long unsentAt, @Nullable String replyToId,
            @Nullable String recipientIds, @Nullable String reactions, @Nullable Long pinnedAt) {
        this(clientId, conversationId, senderId, senderName, type, text, mediaUrl, localMediaPath,
                fileName, fileSize, mimeType, durationMs, latitude, longitude, createdAt,
                serverCreatedAt, status, retryCount, serverOrderMicros, rejectionHttpStatus, version,
                editedAt, unsentAt, replyToId, recipientIds, reactions, pinnedAt, null, null);
    }
    @Ignore
    public MessageEntity(@NonNull String clientId, @NonNull String conversationId, @NonNull String senderId,
            @NonNull String senderName, @NonNull String type, @Nullable String text, @Nullable String mediaUrl,
            @Nullable String localMediaPath, @Nullable String fileName, @Nullable Long fileSize,
            @Nullable String mimeType, @Nullable Long durationMs, @Nullable Double latitude, @Nullable Double longitude,
            long createdAt, @Nullable Long serverCreatedAt, @NonNull String status, int retryCount,
            @Nullable Long serverOrderMicros, @Nullable Integer rejectionHttpStatus, long version,
            @Nullable Long editedAt, @Nullable Long unsentAt, @Nullable String replyToId) {
        this(clientId, conversationId, senderId, senderName, type, text, mediaUrl, localMediaPath,
                fileName, fileSize, mimeType, durationMs, latitude, longitude, createdAt,
                serverCreatedAt, status, retryCount, serverOrderMicros, rejectionHttpStatus, version,
                editedAt, unsentAt, replyToId, null, null, null);
    }
    @Ignore
    public MessageEntity(@NonNull String clientId, @NonNull String conversationId,
            @NonNull String senderId, @NonNull String senderName, @NonNull String type,
            @Nullable String text, @Nullable String mediaUrl, @Nullable String localMediaPath,
            @Nullable String fileName, @Nullable Long fileSize, @Nullable String mimeType,
            @Nullable Long durationMs, @Nullable Double latitude, @Nullable Double longitude,
            long createdAt, @Nullable Long serverCreatedAt, @NonNull String status, int retryCount,
            @Nullable Long serverOrderMicros, @Nullable Integer rejectionHttpStatus) {
        this(clientId, conversationId, senderId, senderName, type, text, mediaUrl, localMediaPath,
                fileName, fileSize, mimeType, durationMs, latitude, longitude, createdAt,
                serverCreatedAt, status, retryCount, serverOrderMicros, rejectionHttpStatus, 0, null, null, null);
    }
    @Ignore
    public MessageEntity(@NonNull String clientId, @NonNull String conversationId,
            @NonNull String senderId, @NonNull String senderName, @NonNull String type,
            @Nullable String text, @Nullable String mediaUrl, @Nullable String localMediaPath,
            @Nullable String fileName, @Nullable Long fileSize, @Nullable String mimeType,
            @Nullable Long durationMs, @Nullable Double latitude, @Nullable Double longitude,
            long createdAt, @Nullable Long serverCreatedAt, @NonNull String status, int retryCount,
            @Nullable Long serverOrderMicros) {
        this(clientId, conversationId, senderId, senderName, type, text, mediaUrl, localMediaPath,
                fileName, fileSize, mimeType, durationMs, latitude, longitude, createdAt,
                serverCreatedAt, status, retryCount, serverOrderMicros, null);
    }

    @Ignore
    public MessageEntity(@NonNull String clientId, @NonNull String conversationId,
            @NonNull String senderId, @NonNull String senderName, @NonNull String type,
            @Nullable String text, @Nullable String mediaUrl, @Nullable String localMediaPath,
            @Nullable String fileName, @Nullable Long fileSize, @Nullable String mimeType,
            @Nullable Long durationMs, @Nullable Double latitude, @Nullable Double longitude,
            long createdAt, @Nullable Long serverCreatedAt, @NonNull String status, int retryCount) {
        this(clientId, conversationId, senderId, senderName, type, text, mediaUrl, localMediaPath,
                fileName, fileSize, mimeType, durationMs, latitude, longitude, createdAt,
                serverCreatedAt, status, retryCount, null);
    }
}
