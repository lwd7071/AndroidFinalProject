package vn.edu.lwd7071.androidfinalproject.ui.chat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import vn.edu.lwd7071.androidfinalproject.data.repository.ChatRepository;

/** Trạng thái phân trang và chuẩn hóa vùng highlight khi tìm kiếm tin nhắn. */
final class ChatSearchSession {
    record Range(int start, int end) {}

    private final List<ChatRepository.SearchHit> hits = new ArrayList<>();
    private String query;
    private String cursor;
    private boolean local;
    private int scanned;

    boolean prepare(String rawQuery, boolean localOnly) {
        String trimmed = rawQuery == null ? "" : rawQuery.trim();
        if (trimmed.isEmpty()) return false;
        if (!trimmed.equals(query) || local != localOnly || cursor == null) {
            hits.clear();
            query = trimmed;
            local = localOnly;
            cursor = null;
            scanned = 0;
        }
        return true;
    }

    void append(ChatRepository.SearchPage page) {
        if (page == null) return;
        cursor = page.after();
        scanned += page.scanned();
        if (page.matches() != null) hits.addAll(page.matches());
    }

    String query() { return query; }
    String cursor() { return cursor; }
    boolean local() { return local; }
    int scanned() { return scanned; }
    boolean hasMore() { return cursor != null; }
    List<ChatRepository.SearchHit> hits() { return Collections.unmodifiableList(hits); }

    static Range clampRange(int length, int rawStart, int rawEnd) {
        int safeLen = Math.max(0, length);
        int start = Math.max(0, Math.min(rawStart, safeLen));
        int end = Math.max(start, Math.min(rawEnd, safeLen));
        if (end <= start) return new Range(0, 0);
        return new Range(start, end);
    }
}
