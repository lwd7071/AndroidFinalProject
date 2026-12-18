package vn.edu.lwd7071.androidfinalproject.ui.media;

import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.navigation.fragment.NavHostFragment;
import java.io.File;
import java.util.Locale;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentVideoPlayerBinding;

/** Media3 ExoPlayer video screen with manual play, rotation position retention, and error recovery (UI_SPEC §6.4). */
@OptIn(markerClass = UnstableApi.class)
public final class VideoPlayerFragment extends Fragment {
    private FragmentVideoPlayerBinding binding;
    private VideoPlayerViewModel model;
    private ExoPlayer player;
    private View hostToolbar;
    @Nullable private String rawVideoUri;
    @Nullable private String conversationId;
    @Nullable private String clientId;
    private int loadVersion;

    private final Player.Listener playerListener = new Player.Listener() {
        @Override public void onPlaybackStateChanged(int playbackState) {
            if (binding == null) return;
            if (playbackState == Player.STATE_BUFFERING) {
                showLoading();
            } else if (playbackState == Player.STATE_READY) {
                if (player != null) {
                    long clamped = clampResumePosition(model.positionMs(), player.getDuration());
                    model.setPositionMs(clamped);
                }
                showContent();
            } else if (playbackState == Player.STATE_ENDED) {
                model.setPositionMs(0L);
            }
        }

        @Override public void onPlayerError(@NonNull PlaybackException error) {
            if (binding != null) showError();
        }
    };

    public VideoPlayerFragment() { super(R.layout.fragment_video_player); }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding = FragmentVideoPlayerBinding.bind(view);
        model = new ViewModelProvider(this).get(VideoPlayerViewModel.class);
        var args = VideoPlayerFragmentArgs.fromBundle(requireArguments());
        rawVideoUri = args.getVideoUri();
        conversationId = args.getConversationId();
        clientId = args.getClientId();
        if (args.getAudio()) {
            binding.videoPlayerTitle.setText(R.string.chat_attach_audio);
            binding.videoPlayerView.setControllerHideOnTouch(false);
            binding.videoPlayerView.setControllerShowTimeoutMs(0);
        }
        String title = args.getTitle();
        if (title != null && !title.trim().isEmpty()) {
            binding.videoPlayerTitle.setText(title.trim());
        }
        binding.videoPlayerBack.setOnClickListener(v -> NavHostFragment.findNavController(this).popBackStack());
        binding.videoPlayerRetry.setOnClickListener(v -> initializePlayer());
    }

    @Override public void onStart() {
        super.onStart();
        initializePlayer();
    }

    @Override public void onResume() {
        super.onResume();
        hostToolbar = requireActivity().findViewById(R.id.toolbar);
        if (hostToolbar != null) hostToolbar.setVisibility(View.GONE);
    }

    @Override public void onPause() {
        if (player != null) {
            model.setPositionMs(player.getCurrentPosition());
            player.pause();
        }
        if (hostToolbar != null) hostToolbar.setVisibility(View.VISIBLE);
        super.onPause();
    }

    @Override public void onStop() {
        loadVersion++;
        releasePlayer();
        super.onStop();
    }

    private void initializePlayer() {
        if (binding == null) return;
        int version = ++loadVersion;
        releasePlayer();
        if (clientId != null && conversationId != null) {
            var app = (vn.edu.lwd7071.androidfinalproject.ChatApplication) requireActivity().getApplication();
            var repository = app.container().chat();
            if (repository == null) {
                showError();
                return;
            }
            showLoading();
            repository.mediaPlaybackUrl(conversationId, clientId, result -> {
                if (binding == null || loadVersion != version) return;
                if (result instanceof vn.edu.lwd7071.androidfinalproject.core.ApiResult.Success<String> success) {
                    createPlayer();
                    player.setMediaItem(MediaItem.fromUri(success.value()));
                    preparePlayer();
                } else loadBinary(repository, app, version);
            });
            return;
        }
        Uri uri = resolveUri(rawVideoUri);
        if (uri == null) {
            showError();
            return;
        }
        showLoading();
        createPlayer();
        player.setMediaItem(MediaItem.fromUri(uri));
        preparePlayer();
    }

    private void loadBinary(vn.edu.lwd7071.androidfinalproject.data.repository.ChatRepository repository,
            vn.edu.lwd7071.androidfinalproject.ChatApplication app, int version) {
        repository.downloadAttachment(conversationId, clientId, false, app, null, result -> {
                if (binding == null || loadVersion != version) return;
                if (result instanceof vn.edu.lwd7071.androidfinalproject.core.ApiResult.Success<byte[]> success) {
                    var source = new androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(
                            () -> new androidx.media3.datasource.ByteArrayDataSource(success.value()))
                            .createMediaSource(MediaItem.fromUri("memory:///chat-media.mp4"));
                    createPlayer();
                    player.setMediaSource(source);
                    preparePlayer();
                } else showError();
            });
    }

    private void createPlayer() {
        player = new ExoPlayer.Builder(requireContext()).build();
        player.addListener(playerListener);
        binding.videoPlayerView.setPlayer(player);
    }

    private void preparePlayer() {
        // Do not auto-play when opening (UI_SPEC §6.4).
        player.setPlayWhenReady(false);
        long saved = model.positionMs();
        if (saved > 0L) player.seekTo(saved);
        player.prepare();
    }

    private void releasePlayer() {
        if (player != null) {
            model.setPositionMs(player.getCurrentPosition());
            player.removeListener(playerListener);
            if (binding != null) binding.videoPlayerView.setPlayer(null);
            player.release();
            player = null;
        }
    }

    @Nullable private static Uri resolveUri(@Nullable String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return null;
        if (isSupportedStreamScheme(trimmed)) {
            return Uri.parse(trimmed);
        }
        File file = new File(trimmed);
        return file.isFile() ? Uri.fromFile(file) : null;
    }

    static boolean isSupportedStreamScheme(@Nullable String raw) {
        if (raw == null) return false;
        String trimmed = raw.trim();
        return trimmed.startsWith("https://")
                || trimmed.startsWith("http://")
                || trimmed.startsWith("content://")
                || trimmed.startsWith("file://");
    }

    static long clampResumePosition(long savedMs, long durationMs) {
        long nonNegative = Math.max(0L, savedMs);
        return durationMs > 0L ? Math.min(nonNegative, durationMs) : nonNegative;
    }

    static String formatMs(long ms) {
        long seconds = Math.max(0L, ms) / 1000L;
        return String.format(Locale.US, "%d:%02d", seconds / 60L, seconds % 60L);
    }

    private void showLoading() {
        binding.videoPlayerProgress.setVisibility(View.VISIBLE);
        binding.videoPlayerError.setVisibility(View.GONE);
        binding.videoPlayerView.setVisibility(View.VISIBLE);
    }

    private void showContent() {
        binding.videoPlayerProgress.setVisibility(View.GONE);
        binding.videoPlayerError.setVisibility(View.GONE);
        binding.videoPlayerView.setVisibility(View.VISIBLE);
        if (binding.videoPlayerView.getControllerShowTimeoutMs() == 0) binding.videoPlayerView.showController();
    }

    private void showError() {
        binding.videoPlayerProgress.setVisibility(View.GONE);
        binding.videoPlayerError.setVisibility(View.VISIBLE);
        binding.videoPlayerView.setVisibility(View.GONE);
    }

    @Override public void onDestroyView() {
        releasePlayer();
        binding = null;
        super.onDestroyView();
    }
}
