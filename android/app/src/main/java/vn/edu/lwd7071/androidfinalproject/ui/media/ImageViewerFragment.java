package vn.edu.lwd7071.androidfinalproject.ui.media;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;
import com.google.android.material.snackbar.Snackbar;
import java.io.File;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentImageViewerBinding;

/** Fullscreen dark image viewer using Glide, preserving aspect ratio and toolbar toggle (UI_SPEC §6.3). */
public final class ImageViewerFragment extends Fragment {
    enum SourceType { DRAWABLE, URI, LOCAL_FILE, REPOSITORY, INVALID }

    private static final String STATE_TOOLBAR_VISIBLE = "toolbarVisible";

    private FragmentImageViewerBinding binding;
    private boolean toolbarVisible = true;
    private View hostToolbar;

    public ImageViewerFragment() { super(R.layout.fragment_image_viewer); }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding = FragmentImageViewerBinding.bind(view);
        if (savedInstanceState != null) {
            toolbarVisible = savedInstanceState.getBoolean(STATE_TOOLBAR_VISIBLE, true);
        }
        var args = ImageViewerFragmentArgs.fromBundle(requireArguments());
        String title = args.getTitle();
        String subtitle = args.getSubtitle();
        String shareText = args.getShareText();

        binding.imageViewerTitle.setText(title == null || title.trim().isEmpty()
                ? getString(R.string.media_image_title) : title.trim());
        if (subtitle != null && !subtitle.trim().isEmpty()) {
            binding.imageViewerSubtitle.setText(subtitle.trim());
            binding.imageViewerSubtitle.setVisibility(View.VISIBLE);
        }
        if (shareText != null && !shareText.trim().isEmpty()) {
            binding.imageViewerShare.setVisibility(View.VISIBLE);
            binding.imageViewerShare.setOnClickListener(v -> share(shareText.trim()));
        }
        binding.imageViewerBack.setOnClickListener(v -> NavHostFragment.findNavController(this).popBackStack());
        binding.imageViewerPhoto.setOnClickListener(v -> {
            toolbarVisible = !toolbarVisible;
            binding.imageViewerToolbar.setVisibility(toolbarVisible ? View.VISIBLE : View.GONE);
        });
        binding.imageViewerToolbar.setVisibility(toolbarVisible ? View.VISIBLE : View.GONE);
        binding.imageViewerRetry.setOnClickListener(v -> loadImage(args));
        loadImage(args);
    }

    @Override public void onResume() {
        super.onResume();
        hostToolbar = requireActivity().findViewById(R.id.toolbar);
        if (hostToolbar != null) hostToolbar.setVisibility(View.GONE);
    }

    @Override public void onPause() {
        if (hostToolbar != null) hostToolbar.setVisibility(View.VISIBLE);
        super.onPause();
    }

    private void loadImage(ImageViewerFragmentArgs args) {
        if (binding == null) return;
        SourceType source = resolveSource(
                args.getDrawableRes(), args.getLocalPath(), args.getConversationId(), args.getClientId());
        switch (source) {
            case DRAWABLE -> {
                Glide.with(this)
                        .load(args.getDrawableRes())
                        .fitCenter()
                        .into(binding.imageViewerPhoto);
                showContent();
            }
            case URI -> {
                showLoading();
                loadWithGlide(Uri.parse(args.getLocalPath().trim()));
            }
            case LOCAL_FILE -> {
                File file = new File(args.getLocalPath().trim());
                if (!file.isFile()) {
                    showError();
                    return;
                }
                showLoading();
                loadWithGlide(file);
            }
            case REPOSITORY -> loadFromRepository(args.getConversationId(), args.getClientId());
            case INVALID -> showError();
        }
    }

    private void loadFromRepository(String conversationId, String clientId) {
        var app = (ChatApplication) requireActivity().getApplication();
        var repo = app.container().chat();
        if (repo == null) {
            showError();
            return;
        }
        showLoading();
        var currentBinding = binding;
        var account = app.container().auth().getCurrentUser();
        repo.downloadAttachment(conversationId, clientId, true, app, null, result -> {
            if (binding == null || binding != currentBinding
                    || app.container().auth().getCurrentUser() != account) return;
            if (!(result instanceof ApiResult.Success<byte[]> loaded) || loaded.value().length == 0) {
                showError();
                return;
            }
            loadWithGlide(loaded.value());
        });
    }

    private void loadWithGlide(Object model) {
        var currentBinding = binding;
        if (currentBinding == null) return;
        Glide.with(this)
                .load(model)
                .fitCenter()
                .listener(new RequestListener<>() {
                    @Override public boolean onLoadFailed(
                            @Nullable GlideException e,
                            @Nullable Object m,
                            @NonNull Target<Drawable> target,
                            boolean isFirstResource) {
                        if (binding != null && binding == currentBinding) showError();
                        return false;
                    }

                    @Override public boolean onResourceReady(
                            @NonNull Drawable resource,
                            @NonNull Object m,
                            Target<Drawable> target,
                            @NonNull DataSource dataSource,
                            boolean isFirstResource) {
                        if (binding != null && binding == currentBinding) showContent();
                        return false;
                    }
                })
                .into(currentBinding.imageViewerPhoto);
    }

    static SourceType resolveSource(
            int drawableRes,
            @Nullable String localPath,
            @Nullable String conversationId,
            @Nullable String clientId) {
        if (drawableRes != 0) return SourceType.DRAWABLE;
        if (localPath != null && !localPath.trim().isEmpty()) {
            String trimmed = localPath.trim();
            if (trimmed.startsWith("https://")
                    || trimmed.startsWith("http://")
                    || trimmed.startsWith("content://")
                    || trimmed.startsWith("file://")) {
                return SourceType.URI;
            }
            return SourceType.LOCAL_FILE;
        }
        if (conversationId != null && !conversationId.trim().isEmpty()
                && clientId != null && !clientId.trim().isEmpty()) {
            return SourceType.REPOSITORY;
        }
        return SourceType.INVALID;
    }

    private void showLoading() {
        binding.imageViewerProgress.setVisibility(View.VISIBLE);
        binding.imageViewerError.setVisibility(View.GONE);
        binding.imageViewerPhoto.setVisibility(View.VISIBLE);
    }

    private void showContent() {
        binding.imageViewerProgress.setVisibility(View.GONE);
        binding.imageViewerError.setVisibility(View.GONE);
        binding.imageViewerPhoto.setVisibility(View.VISIBLE);
    }

    private void showError() {
        binding.imageViewerProgress.setVisibility(View.GONE);
        binding.imageViewerError.setVisibility(View.VISIBLE);
        binding.imageViewerPhoto.setVisibility(View.GONE);
    }

    private void share(String text) {
        Intent share = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
        try {
            startActivity(Intent.createChooser(share, getText(R.string.chat_share)));
        } catch (ActivityNotFoundException missing) {
            if (binding != null) {
                Snackbar.make(binding.getRoot(), R.string.chat_share_unavailable, Snackbar.LENGTH_SHORT).show();
            }
        }
    }

    @Override public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_TOOLBAR_VISIBLE, toolbarVisible);
    }

    @Override public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
