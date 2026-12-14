package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.content.Context;
import androidx.annotation.Nullable;
import vn.edu.lwd7071.androidfinalproject.R;

/** Formats online / relative last-seen status for 1-1 chat headers. */
public final class PresenceFormatter {
    public enum Kind { ONLINE, JUST_NOW, MINUTES, HOURS, DAYS, UNKNOWN }
    public record Display(Kind kind, long value) {}

    private PresenceFormatter() {}

    public static Display classify(boolean online, @Nullable Long lastSeenMs, long nowMs) {
        if (online) return new Display(Kind.ONLINE, 0);
        if (lastSeenMs == null || lastSeenMs <= 0) return new Display(Kind.UNKNOWN, 0);
        long diff = Math.max(0L, nowMs - lastSeenMs);
        if (diff < 60_000L) return new Display(Kind.JUST_NOW, 0);
        long minutes = diff / 60_000L;
        if (minutes < 60L) return new Display(Kind.MINUTES, minutes);
        long hours = minutes / 60L;
        if (hours < 24L) return new Display(Kind.HOURS, hours);
        return new Display(Kind.DAYS, hours / 24L);
    }

    @Nullable public static String label(Context context, boolean online, @Nullable Long lastSeenMs) {
        var display = classify(online, lastSeenMs, System.currentTimeMillis());
        return switch (display.kind()) {
            case ONLINE -> context.getString(R.string.presence_online);
            case JUST_NOW -> context.getString(R.string.presence_just_now);
            case MINUTES -> context.getString(R.string.presence_minutes_ago, display.value());
            case HOURS -> context.getString(R.string.presence_hours_ago, display.value());
            case DAYS -> context.getString(R.string.presence_days_ago, display.value());
            case UNKNOWN -> null;
        };
    }
}
