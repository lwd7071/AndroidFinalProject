package vn.edu.lwd7071.androidfinalproject.ui.chat;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import org.junit.Test;

public final class SwipeToReplyPolicyTest {
    @Test public void allowsReplyOnlyForConfirmedNonSystemActiveMessages() {
        var confirmedText = new ChatViewModel.Message("m1", "Hello", false, ChatViewModel.Status.SENT,
                true, null, null);
        assertTrue(SwipeToReplyCallback.canReply(confirmedText));

        var pendingText = new ChatViewModel.Message("m2", "Sending", true, ChatViewModel.Status.SENDING,
                false, null, null);
        assertFalse(SwipeToReplyCallback.canReply(pendingText));

        var unsent = new ChatViewModel.Message("m3", null, true, ChatViewModel.Status.SENT, true, null, null,
                1, null, 1_000L, null, 1_000L, null, false, null, 1_000L, null, 0, Collections.emptyList(),
                null, null, "An", "TEXT", null, null, null, null, null, null, null, null, null, null);
        assertFalse(SwipeToReplyCallback.canReply(unsent));

        var system = new ChatViewModel.Message("m4", null, false, ChatViewModel.Status.SENT, true, null, null,
                0, null, null, null, 1_000L, null, false, "An", 1_000L, null, 0, Collections.emptyList(),
                null, null, "An", "SYSTEM", null, null, null, null, null, null, null, null, null, null);
        assertFalse(SwipeToReplyCallback.canReply(system));

        assertFalse(SwipeToReplyCallback.canReply(null));
    }
}
