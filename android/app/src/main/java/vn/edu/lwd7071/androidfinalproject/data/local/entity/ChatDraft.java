package vn.edu.lwd7071.androidfinalproject.data.local.entity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.ForeignKey;

@Entity(tableName = "chat_drafts", primaryKeys = {"conversationId", "uid"},
        foreignKeys = @ForeignKey(entity = ConversationEntity.class, parentColumns = "id",
                childColumns = "conversationId", onDelete = ForeignKey.CASCADE))
public record ChatDraft(@NonNull String conversationId, @NonNull String uid,
                        @NonNull String body, @Nullable String replyToId) {}
