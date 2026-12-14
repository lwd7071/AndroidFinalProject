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

    @Test public void mediaShareContentHandlesLocationUrlAndFileName() {
        var location = new ChatViewModel.Message("loc-1", "Khu CNC", false, ChatViewModel.Status.SENT,
                "LOCATION", null, null, null, null, 10.8411, 106.8099);
        assertTrue(location.isMedia());
        assertEquals("Khu CNC — https://maps.google.com/?q=10.841100,106.809900", location.shareContent());

        var video = new ChatViewModel.Message("vid-1", "Clip", true, ChatViewModel.Status.SENT,
                "VIDEO", "https://cdn.example/clip.mp4", "clip.mp4", 1024L, 5000L, null, null);
        assertTrue(video.isMedia());
        assertEquals("https://cdn.example/clip.mp4", video.shareContent());

        var file = new ChatViewModel.Message("file-1", "report", true, ChatViewModel.Status.SENT,
                "FILE", null, "report.pdf", 2048L, null, null, null);
        assertTrue(file.isMedia());
        assertEquals("report.pdf", file.shareContent());
    }
}
