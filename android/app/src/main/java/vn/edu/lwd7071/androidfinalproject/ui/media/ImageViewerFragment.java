package vn.edu.lwd7071.androidfinalproject.ui.media;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import com.google.android.material.snackbar.Snackbar;
import java.io.File;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentImageViewerBinding;

/** Fullscreen dark image viewer preserving aspect ratio and toolbar toggle (UI_SPEC §6.3). */
public final class ImageViewerFragment extends Fragment {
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
        showLoading();
        if (args.getDrawableRes() != 0) {
            binding.imageViewerPhoto.setImageResource(args.getDrawableRes());
            showContent();
            return;
        }
        String localPath = args.getLocalPath();
        if (localPath != null && !localPath.isEmpty()) {
            loadLocalFile(localPath);
            return;
        }
        String conversationId = args.getConversationId();
        String clientId = args.getClientId();
        var app = (ChatApplication) requireActivity().getApplication();
        var repo = app.container().chat();
        if (repo == null || conversationId == null || conversationId.isEmpty()
                || clientId == null || clientId.isEmpty()) {
            showError();
            return;
        }
        var currentBinding = binding;
        var account = app.container().auth().getCurrentUser();
        repo.downloadAttachment(conversationId, clientId, true, app, null, result -> {
            if (binding == null || binding != currentBinding) return;
            if (!(result instanceof ApiResult.Success<byte[]> loaded)) {
                showError();
                return;
            }
            app.container().executors().diskIO().execute(() -> {
                Bitmap bitmap = decodeBounded(loaded.value());
                app.container().executors().mainThread().execute(() -> {
                    if (binding == null || binding != currentBinding
                            || app.container().auth().getCurrentUser() != account) return;
                    if (bitmap == null) showError();
                    else {
                        binding.imageViewerPhoto.setImageBitmap(bitmap);
                        showContent();
                    }
                });
            });
        });
    }

    private void loadLocalFile(String path) {
        var app = (ChatApplication) requireActivity().getApplication();
        var currentBinding = binding;
        app.container().executors().diskIO().execute(() -> {
            File file = new File(path);
            Bitmap bitmap = file.isFile() ? decodeBoundedFile(file.getPath()) : null;
            app.container().executors().mainThread().execute(() -> {
                if (binding == null || binding != currentBinding) return;
                if (bitmap == null) showError();
                else {
                    binding.imageViewerPhoto.setImageBitmap(bitmap);
                    showContent();
                }
            });
        });
    }

    private static Bitmap decodeBounded(byte[] bytes) {
        var options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 1600) options.inSampleSize *= 2;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
    }

    private static Bitmap decodeBoundedFile(String path) {
        var options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, options);
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 1600) options.inSampleSize *= 2;
        return BitmapFactory.decodeFile(path, options);
    }

    private void showLoading() {
        binding.imageViewerProgress.setVisibility(View.VISIBLE);
        binding.imageViewerError.setVisibility(View.GONE);
        binding.imageViewerPhoto.setVisibility(View.INVISIBLE);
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
