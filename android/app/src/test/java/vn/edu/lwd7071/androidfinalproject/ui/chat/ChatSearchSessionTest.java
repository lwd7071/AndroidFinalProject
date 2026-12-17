package vn.edu.lwd7071.androidfinalproject.ui.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;
import vn.edu.lwd7071.androidfinalproject.data.repository.ChatRepository;

public final class ChatSearchSessionTest {
    @Test public void resetsOnNewQueryOrScopeAndAppendsOnPagination() {
        var session = new ChatSearchSession();
        assertFalse(session.prepare("   ", false));

        assertTrue(session.prepare("hello", false));
        session.append(new ChatRepository.SearchPage(
                List.of(new ChatRepository.SearchHit("m1", "hello world", 0, 5)),
                10, "cursor-1"));
        assertEquals(1, session.hits().size());
        assertEquals("cursor-1", session.cursor());
        assertEquals(10, session.scanned());

        // Cùng query + cùng scope + còn cursor -> nối tiếp kết quả.
        assertTrue(session.prepare("hello", false));
        session.append(new ChatRepository.SearchPage(
                List.of(new ChatRepository.SearchHit("m2", "say hello", 4, 9)),
                8, null));
        assertEquals(2, session.hits().size());
        assertEquals(18, session.scanned());
        assertFalse(session.hasMore());

        // Đổi sang tìm trên thiết bị -> reset sạch kết quả cũ.
        assertTrue(session.prepare("hello", true));
        assertTrue(session.hits().isEmpty());
        assertEquals(0, session.scanned());
    }

    @Test public void clampsHighlightRangeSafely() {
        assertEquals(new ChatSearchSession.Range(2, 5), ChatSearchSession.clampRange(10, 2, 5));
        assertEquals(new ChatSearchSession.Range(0, 4), ChatSearchSession.clampRange(4, -3, 12));
        assertEquals(new ChatSearchSession.Range(0, 0), ChatSearchSession.clampRange(5, 4, 2));
    }
}
