package vn.edu.lwd7071.androidfinalproject.ui.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class VoiceRecordingFormatTest {
    @Test public void formatsElapsedTimeClampedAtTwoMinutes() {
        assertEquals("00:00", ChatVoiceRecording.formatTimer(0));
        assertEquals("00:05", ChatVoiceRecording.formatTimer(5_400));
        assertEquals("01:05", ChatVoiceRecording.formatTimer(65_000));
        assertEquals("02:00", ChatVoiceRecording.formatTimer(125_000));
    }

    @Test public void requiresAtLeastOneSecondAndNonEmptyFile() {
        assertFalse(ChatVoiceRecording.isUsableDuration(999, 1024));
        assertFalse(ChatVoiceRecording.isUsableDuration(1500, 0));
        assertTrue(ChatVoiceRecording.isUsableDuration(1000, 128));
    }
}
