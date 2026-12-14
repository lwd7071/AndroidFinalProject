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

    public int positionMs() {
        Integer value = saved.get(KEY_POSITION_MS);
        return value == null ? 0 : Math.max(0, value);
    }

    public void setPositionMs(int positionMs) {
        saved.set(KEY_POSITION_MS, Math.max(0, positionMs));
    }
}
