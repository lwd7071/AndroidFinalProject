package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import androidx.annotation.Nullable;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Pure helper for @mention query extraction, Vietnamese-insensitive filtering, replacement, and highlighting. */
final class MentionFormatter {
    record Replacement(String text, int cursor) {}

    private MentionFormatter() {}

    @Nullable static String extractQuery(@Nullable String text, int cursor) {
        if (text == null || cursor <= 0 || cursor > text.length()) return null;
        int at = findActiveAt(text, cursor);
        if (at < 0) return null;
        return text.substring(at + 1, cursor);
    }

    private static int findActiveAt(String text, int cursor) {
        for (int i = cursor - 1; i >= 0; i--) {
            char ch = text.charAt(i);
            if (ch == '@') {
                return (i == 0 || Character.isWhitespace(text.charAt(i - 1))) ? i : -1;
            }
            if (Character.isWhitespace(ch)) return -1;
        }
        return -1;
    }

    static List<String> filterNames(List<String> names, @Nullable String query) {
        String needle = normalize(query);
        var result = new ArrayList<String>();
        for (String name : names) {
            if (name == null || name.trim().isEmpty()) continue;
            if (needle.isEmpty() || normalize(name).contains(needle)) {
                result.add(name.trim());
            }
        }
        return result;
    }

    static Replacement replaceMention(String text, int cursor, String name) {
        int safeCursor = Math.max(0, Math.min(cursor, text.length()));
        int at = findActiveAt(text, safeCursor);
        if (at < 0) return new Replacement(text, safeCursor);
        String insertion = "@" + name.trim() + " ";
        String updated = text.substring(0, at) + insertion + text.substring(safeCursor);
        return new Replacement(updated, at + insertion.length());
    }

    static List<int[]> findMentionSpans(@Nullable String text, List<String> memberNames) {
        var spans = new ArrayList<int[]>();
        if (text == null || text.isEmpty() || memberNames == null || memberNames.isEmpty()) return spans;
        for (String raw : memberNames) {
            if (raw == null || raw.trim().isEmpty()) continue;
            String token = "@" + raw.trim();
            int index = text.indexOf(token);
            while (index >= 0) {
                int end = index + token.length();
                boolean boundaryBefore = index == 0 || Character.isWhitespace(text.charAt(index - 1));
                boolean boundaryAfter = end == text.length() || !Character.isLetterOrDigit(text.charAt(end));
                if (boundaryBefore && boundaryAfter) spans.add(new int[]{index, end});
                index = text.indexOf(token, end);
            }
        }
        return spans;
    }

    static CharSequence highlight(String text, List<String> memberNames, int accentColor) {
        var spans = findMentionSpans(text, memberNames);
        if (spans.isEmpty()) return text;
        var styled = new SpannableString(text);
        for (int[] range : spans) {
            styled.setSpan(new ForegroundColorSpan(accentColor), range[0], range[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            styled.setSpan(new StyleSpan(Typeface.BOLD), range[0], range[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return styled;
    }

    private static String normalize(@Nullable String value) {
        if (value == null) return "";
        String decomposed = Normalizer.normalize(value.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{InCombiningDiacriticalMarks}+", "").replace('đ', 'd');
    }
}
