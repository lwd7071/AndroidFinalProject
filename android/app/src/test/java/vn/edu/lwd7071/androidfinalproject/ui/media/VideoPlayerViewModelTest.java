package vn.edu.lwd7071.androidfinalproject.ui.media;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.lifecycle.SavedStateHandle;
import org.junit.Test;

public final class VideoPlayerViewModelTest {
    @Test public void savesAndClampsPlaybackPositionAcrossRecreation() {
        var saved = new SavedStateHandle();
        var model = new VideoPlayerViewModel(saved);
        assertEquals(0L, model.positionMs());
        model.setPositionMs(12_500L);
        assertEquals(12_500L, model.positionMs());
        model.setPositionMs(-500L);
        assertEquals(0L, model.positionMs());
    }

    @Test public void formatsDurationInMinutesAndSeconds() {
        assertEquals("0:00", VideoPlayerFragment.formatMs(0));
        assertEquals("0:09", VideoPlayerFragment.formatMs(9_000));
        assertEquals("1:05", VideoPlayerFragment.formatMs(65_000));
    }

    @Test public void recognizesSupportedMediaSchemes() {
        assertTrue(VideoPlayerFragment.isSupportedStreamScheme("https://cdn.example.com/clip.mp4"));
        assertTrue(VideoPlayerFragment.isSupportedStreamScheme("http://10.0.2.2:8080/video.mp4"));
        assertTrue(VideoPlayerFragment.isSupportedStreamScheme("content://media/external/video/1"));
        assertTrue(VideoPlayerFragment.isSupportedStreamScheme("file:///storage/emulated/0/a.mp4"));
        assertFalse(VideoPlayerFragment.isSupportedStreamScheme(null));
        assertFalse(VideoPlayerFragment.isSupportedStreamScheme(""));
        assertFalse(VideoPlayerFragment.isSupportedStreamScheme("javascript:alert(1)"));
    }

    @Test public void clampsResumePositionAgainstDuration() {
        assertEquals(0L, VideoPlayerFragment.clampResumePosition(-100L, 30_000L));
        assertEquals(12_000L, VideoPlayerFragment.clampResumePosition(12_000L, 30_000L));
        assertEquals(30_000L, VideoPlayerFragment.clampResumePosition(45_000L, 30_000L));
        assertEquals(12_000L, VideoPlayerFragment.clampResumePosition(12_000L, -1L));
    }
}
