package vn.edu.lwd7071.androidfinalproject.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "conversation_prefs")
public record ConversationPreference(@PrimaryKey @NonNull String id, boolean archived,
                                     long pinnedAtMs, long muteUntilMs, long hideBeforeMicros) {}
