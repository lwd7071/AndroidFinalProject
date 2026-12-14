package vn.edu.lwd7071.androidfinalproject.ui.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.util.List;
import java.util.Map;
import org.junit.Test;

public final class PollParserTest {
    @Test public void countsVotesAndComputesPercentagesSafely() {
        var poll = PollParser.summarize("Ăn gì trưa nay?",
                List.of("Phở", "Cơm tấm", "Bún bò"),
                Map.of("alice", 0, "bob", 1, "carol", 0),
                "bob");
        assertNotNull(poll);
        assertEquals("Ăn gì trưa nay?", poll.question());
        assertEquals(3, poll.totalVotes());
        assertEquals(Integer.valueOf(1), poll.myVote());
        assertEquals(2, poll.options().get(0).votes());
        assertEquals(67, poll.options().get(0).percent());
        assertEquals(1, poll.options().get(1).votes());
        assertEquals(33, poll.options().get(1).percent());
        assertEquals(0, poll.options().get(2).votes());
        assertEquals(0, poll.options().get(2).percent());
    }

    @Test public void handlesZeroVotesAndSanitizesDistinctOptions() {
        var clean = PollParser.sanitizeOptions(List.of(" 9h ", " 14h ", "", "9h"));
        assertEquals(List.of("9h", "14h"), clean);
        assertNull(PollParser.sanitizeOptions(List.of("Only one")));

        var empty = PollParser.summarize("Họp lúc mấy giờ?", clean, Map.of(), "alice");
        assertNotNull(empty);
        assertEquals(0, empty.totalVotes());
        assertEquals(0, empty.options().get(0).percent());
        assertNull(empty.myVote());
    }
}
