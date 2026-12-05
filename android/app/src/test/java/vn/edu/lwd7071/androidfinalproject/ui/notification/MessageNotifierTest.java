package vn.edu.lwd7071.androidfinalproject.ui.notification;

import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class MessageNotifierTest {
    @Test public void filtersPermissionSelfAndTheRecipientsForegroundRoom() {
        assertTrue(MessageNotifier.shouldPost("alice", "bob", "room", true, "alice", "other"));
        assertTrue(MessageNotifier.shouldPost("alice", "bob", "room", true, "other-account", "room"));
        assertFalse(MessageNotifier.shouldPost("alice", "bob", "room", false, null, null));
        assertFalse(MessageNotifier.shouldPost("alice", "alice", "room", true, null, null));
        assertFalse(MessageNotifier.shouldPost("alice", "bob", "room", true, "alice", "room"));
        assertFalse(MessageNotifier.shouldPost(null, "bob", "room", true, null, null));
    }

    @Test public void rejectsMissingAndPathLikePayloadIds() {
        assertTrue(MessageNotifier.isDocumentId("direct_alice_bob"));
        for (String id : new String[]{null, "", " ", ".", "..", "room/messages/id"}) {
            assertFalse(MessageNotifier.isDocumentId(id));
        }
    }
}
