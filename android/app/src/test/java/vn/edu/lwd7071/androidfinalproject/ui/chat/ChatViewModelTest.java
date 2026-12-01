package vn.edu.lwd7071.androidfinalproject.ui.chat;

import static org.junit.Assert.*;
import org.junit.Test;

public final class ChatViewModelTest {
    @Test public void demoRoomsHaveSeparateMessagesAndRetryCandidate() {
        var mai = ChatViewModel.demoMessages("demo-direct-mai", true);
        var an = ChatViewModel.demoMessages("demo-direct-an", true);
        assertEquals(3, mai.size());
        assertEquals(2, an.size());
        assertEquals(ChatViewModel.Status.FAILED, mai.get(2).status());
        assertTrue(mai.stream().noneMatch(message -> message.id().startsWith("an-")));
        assertTrue(an.stream().noneMatch(message -> message.id().startsWith("mai-")));
        assertTrue(ChatViewModel.demoMessages("demo-direct-mai", false).isEmpty());
    }

    @Test public void textMustBeNonBlankAndAtMostFourThousandCharacters() {
        assertFalse(ChatViewModel.valid(" \n "));
        assertTrue(ChatViewModel.valid("  Hello  "));
        assertTrue(ChatViewModel.valid("x".repeat(4000)));
        assertFalse(ChatViewModel.valid("x".repeat(4001)));
    }
}
