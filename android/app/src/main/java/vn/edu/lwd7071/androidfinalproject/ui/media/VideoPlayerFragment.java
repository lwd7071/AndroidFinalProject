package vn.edu.lwd7071.androidfinalproject.ui.media;

import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.SeekBar;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import java.io.File;
import java.util.Locale;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentVideoPlayerBinding;

/** Video player screen with manual play, rotation position retention, and error recovery (UI_SPEC §6.4). */
public final class VideoPlayerFragment extends Fragment {
    private FragmentVideoPlayerBinding binding;
    private VideoPlayerViewModel model;
    private View hostToolbar;
    private boolean prepared;
    private boolean seeking;
    private int durationMs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (binding == null || !prepared) return;
            int current = binding.videoPlayerView.getCurrentPosition();
            if (!seeking) {
                binding.videoPlayerSeek.setProgress(current);
                updateTimeLabel(current, durationMs);
            }
            if (binding.videoPlayerView.isPlaying()) {
                model.setPositionMs(current);
                handler.postDelayed(this, 250);
            }
        }
    };

    public VideoPlayerFragment() { super(R.layout.fragment_video_player); }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding = FragmentVideoPlayerBinding.bind(view);
        model = new ViewModelProvider(this).get(VideoPlayerViewModel.class);
        var args = VideoPlayerFragmentArgs.fromBundle(requireArguments());
        String title = args.getTitle();
        if (title != null && !title.trim().isEmpty()) {
            binding.videoPlayerTitle.setText(title.trim());
        }
        binding.videoPlayerBack.setOnClickListener(v -> NavHostFragment.findNavController(this).popBackStack());
        binding.videoPlayerRetry.setOnClickListener(v -> loadVideo(args.getVideoUri()));
        binding.videoPlayerToggle.setOnClickListener(v -> togglePlayback());
        binding.videoPlayerSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && prepared) updateTimeLabel(progress, durationMs);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { seeking = true; }
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                seeking = false;
                if (prepared && binding != null) {
                    binding.videoPlayerView.seekTo(seekBar.getProgress());
                    model.setPositionMs(seekBar.getProgress());
                }
            }
        });
        loadVideo(args.getVideoUri());
    }

    @Override public void onResume() {
        super.onResume();
        hostToolbar = requireActivity().findViewById(R.id.toolbar);
        if (hostToolbar != null) hostToolbar.setVisibility(View.GONE);
    }

    @Override public void onPause() {
        handler.removeCallbacks(ticker);
        if (binding != null && prepared) {
            model.setPositionMs(binding.videoPlayerView.getCurrentPosition());
            if (binding.videoPlayerView.isPlaying()) binding.videoPlayerView.pause();
            updatePlayButton(false);
        }
        if (hostToolbar != null) hostToolbar.setVisibility(View.VISIBLE);
        super.onPause();
    }

    @Override public void onStop() {
        handler.removeCallbacks(ticker);
        if (binding != null) binding.videoPlayerView.stopPlayback();
        prepared = false;
        super.onStop();
    }

    private void loadVideo(@Nullable String rawUri) {
        if (binding == null) return;
        prepared = false;
        handler.removeCallbacks(ticker);
        if (rawUri == null || rawUri.trim().isEmpty()) {
            showError();
            return;
        }
        Uri uri = resolveUri(rawUri.trim());
        if (uri == null) {
            showError();
            return;
        }
        showLoading();
        binding.videoPlayerView.setOnPreparedListener(player -> {
            if (binding == null) return;
            prepared = true;
            durationMs = Math.max(0, player.getDuration());
            binding.videoPlayerSeek.setMax(durationMs);
            int saved = Math.min(model.positionMs(), durationMs);
            if (saved > 0) binding.videoPlayerView.seekTo(saved);
            binding.videoPlayerSeek.setProgress(saved);
            updateTimeLabel(saved, durationMs);
            // Do not auto-play when opening (UI_SPEC §6.4).
            updatePlayButton(false);
            showContent();
        });
        binding.videoPlayerView.setOnCompletionListener(player -> {
            if (binding == null) return;
            handler.removeCallbacks(ticker);
            model.setPositionMs(0);
            binding.videoPlayerSeek.setProgress(0);
            updateTimeLabel(0, durationMs);
            updatePlayButton(false);
        });
        binding.videoPlayerView.setOnErrorListener((player, what, extra) -> {
            if (binding != null) showError();
            return true;
        });
        binding.videoPlayerView.setVideoURI(uri);
    }

    @Nullable private static Uri resolveUri(String raw) {
        if (raw.startsWith("https://") || raw.startsWith("http://") || raw.startsWith("content://")) {
            return Uri.parse(raw);
        }
        File file = new File(raw);
        return file.isFile() ? Uri.fromFile(file) : null;
    }

    private void togglePlayback() {
        if (binding == null || !prepared) return;
        if (binding.videoPlayerView.isPlaying()) {
            binding.videoPlayerView.pause();
            model.setPositionMs(binding.videoPlayerView.getCurrentPosition());
            handler.removeCallbacks(ticker);
            updatePlayButton(false);
        } else {
            binding.videoPlayerView.start();
            updatePlayButton(true);
            handler.post(ticker);
        }
    }

    private void updatePlayButton(boolean playing) {
        binding.videoPlayerToggle.setImageResource(playing ? R.drawable.ic_media_pause : R.drawable.ic_media_play);
        binding.videoPlayerToggle.setContentDescription(getString(playing ? R.string.media_pause : R.string.media_play));
    }

    private void updateTimeLabel(int currentMs, int totalMs) {
        binding.videoPlayerTime.setText(String.format(Locale.US, "%s / %s", formatMs(currentMs), formatMs(totalMs)));
    }

    static String formatMs(int ms) {
        int seconds = Math.max(0, ms) / 1000;
        return String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60);
    }

    private void showLoading() {
        binding.videoPlayerProgress.setVisibility(View.VISIBLE);
        binding.videoPlayerError.setVisibility(View.GONE);
        binding.videoPlayerControls.setVisibility(View.GONE);
    }

    private void showContent() {
        binding.videoPlayerProgress.setVisibility(View.GONE);
        binding.videoPlayerError.setVisibility(View.GONE);
        binding.videoPlayerControls.setVisibility(View.VISIBLE);
    }

    private void showError() {
        binding.videoPlayerProgress.setVisibility(View.GONE);
        binding.videoPlayerError.setVisibility(View.VISIBLE);
        binding.videoPlayerControls.setVisibility(View.GONE);
    }

    @Override public void onDestroyView() {
        handler.removeCallbacks(ticker);
        binding = null;
        super.onDestroyView();
    }
}
