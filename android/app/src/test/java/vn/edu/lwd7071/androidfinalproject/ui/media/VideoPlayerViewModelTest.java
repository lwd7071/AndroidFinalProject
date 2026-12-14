package vn.edu.lwd7071.androidfinalproject.ui.media;

import static org.junit.Assert.assertEquals;

import androidx.lifecycle.SavedStateHandle;
import org.junit.Test;

public final class VideoPlayerViewModelTest {
    @Test public void savesAndClampsPlaybackPositionAcrossRecreation() {
        var saved = new SavedStateHandle();
        var model = new VideoPlayerViewModel(saved);
        assertEquals(0, model.positionMs());
        model.setPositionMs(12_500);
        assertEquals(12_500, model.positionMs());
        model.setPositionMs(-500);
        assertEquals(0, model.positionMs());
    }

    @Test public void formatsDurationInMinutesAndSeconds() {
        assertEquals("0:00", VideoPlayerFragment.formatMs(0));
        assertEquals("0:09", VideoPlayerFragment.formatMs(9_000));
        assertEquals("1:05", VideoPlayerFragment.formatMs(65_000));
    }
}
