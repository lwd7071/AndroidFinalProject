package vn.edu.lwd7071.androidfinalproject.ui.media;

import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.ViewModel;

/** Holds video playback position across configuration changes (UI_SPEC §6.4). */
public final class VideoPlayerViewModel extends ViewModel {
    private static final String KEY_POSITION_MS = "positionMs";
    private final SavedStateHandle saved;

    public VideoPlayerViewModel(SavedStateHandle saved) {
        this.saved = saved;
    }

    public long positionMs() {
        Long value = saved.get(KEY_POSITION_MS);
        return value == null ? 0L : Math.max(0L, value);
    }

    public void setPositionMs(long positionMs) {
        saved.set(KEY_POSITION_MS, Math.max(0L, positionMs));
    }
}
