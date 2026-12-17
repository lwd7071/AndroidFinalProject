package vn.edu.lwd7071.androidfinalproject.ui.chat;

import static org.junit.Assert.assertEquals;

import java.util.List;
import org.junit.Test;
import vn.edu.lwd7071.androidfinalproject.model.InboxItem;

public final class ForwardTargetFilterTest {
    @Test public void filtersConversationsCaseInsensitivelyAndHandlesBlankQueries() {
        var rooms = List.of(
                new InboxItem("c1", "Mai", "Hi", null, 1000L, 0, false, 0, 0, "DIRECT"),
                new InboxItem("c2", "Đội Android", "Code", "An", 2000L, 1, false, 0, 0, "GROUP"),
                new InboxItem("c3", null, "", null, 500L, 0, false, 0, 0, "DIRECT"));

        assertEquals(3, ForwardTargetSheet.filterTargets(rooms, "  ").size());
        var android = ForwardTargetSheet.filterTargets(rooms, "android");
        assertEquals(1, android.size());
        assertEquals("c2", android.get(0).conversationId());
    }
}
