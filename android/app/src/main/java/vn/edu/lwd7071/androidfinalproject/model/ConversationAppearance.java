package vn.edu.lwd7071.androidfinalproject.model;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;

public record ConversationAppearance(
        @NonNull @ColumnInfo(defaultValue = "'DEFAULT'") String preset,
        @NonNull @ColumnInfo(defaultValue = "'DEFAULT'") String wallpaper,
        @NonNull @ColumnInfo(defaultValue = "'MEMBERS'") String policy,
        @ColumnInfo(defaultValue = "0") long version, String assetId) {
    public static final ConversationAppearance DEFAULT = new ConversationAppearance("DEFAULT", "DEFAULT", "MEMBERS", 0, null);
}
