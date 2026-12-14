package vn.edu.lwd7071.androidfinalproject.ui.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.List;
import org.junit.Test;

public final class MentionFormatterTest {
    @Test public void extractsQueryOnlyAfterLeadingOrWhitespaceAtSign() {
        assertEquals("ba", MentionFormatter.extractQuery("Chào @ba", 8));
        assertEquals("", MentionFormatter.extractQuery("Hello @", 7));
        assertEquals("An", MentionFormatter.extractQuery("@An", 3));
        assertNull(MentionFormatter.extractQuery("user@example.com", 10));
        assertNull(MentionFormatter.extractQuery("No mention here", 15));
    }

    @Test public void filtersVietnameseNamesCaseAndAccentInsensitively() {
        var members = List.of("Mai", "Bảo", "Nguyễn An");
        assertEquals(List.of("Bảo"), MentionFormatter.filterNames(members, "bao"));
        assertEquals(List.of("Nguyễn An"), MentionFormatter.filterNames(members, "nguyen"));
        assertEquals(members, MentionFormatter.filterNames(members, ""));
    }

    @Test public void replacesActiveMentionTokenAndFindsHighlightSpans() {
        var replaced = MentionFormatter.replaceMention("Chào @ba", 8, "Bảo");
        assertEquals("Chào @Bảo ", replaced.text());
        assertEquals(10, replaced.cursor());

        var spans = MentionFormatter.findMentionSpans("Hỏi @Bảo và @Mai nhé", List.of("Bảo", "Mai"));
        assertEquals(2, spans.size());
        assertEquals(4, spans.get(0)[0]);
        assertEquals(8, spans.get(0)[1]);
        assertEquals(12, spans.get(1)[0]);
        assertEquals(16, spans.get(1)[1]);
    }
}
