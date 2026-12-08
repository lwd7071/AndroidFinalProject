package vn.edu.lwd7071.androidfinalproject.data.local.entity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.PrimaryKey;

@Entity(tableName = "chat_sync_state", foreignKeys = @ForeignKey(entity = ConversationEntity.class,
        parentColumns = "id", childColumns = "conversationId", onDelete = ForeignKey.CASCADE))
public record ChatSyncState(@PrimaryKey @NonNull String conversationId,
        @Nullable String catchUpClientId, @Nullable Long lastReadMicros, @Nullable String lastReadClientId,
        @Nullable Long updateMicros, @Nullable String updateClientId) {
    @androidx.room.Ignore
    public ChatSyncState(@NonNull String conversationId, @Nullable String catchUpClientId,
            @Nullable Long lastReadMicros, @Nullable String lastReadClientId) {
        this(conversationId, catchUpClientId, lastReadMicros, lastReadClientId, null, null);
    }
}
