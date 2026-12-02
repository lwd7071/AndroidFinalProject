package vn.edu.lwd7071.androidfinalproject.data.repository;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class DirectConversationIdTest {
    @Test public void bothSidesGetTheSameRoom() {
        assertEquals("direct_an_bao", ChatRepository.directId("an", "bao"));
        assertEquals(ChatRepository.directId("an", "bao"), ChatRepository.directId("bao", "an"));
    }
}
