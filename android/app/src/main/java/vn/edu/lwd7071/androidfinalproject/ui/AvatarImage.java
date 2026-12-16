package vn.edu.lwd7071.androidfinalproject.ui;

import android.net.Uri;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.Nullable;
import com.bumptech.glide.Glide;
import java.net.URI;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.R;

public final class AvatarImage {
    private static final String FIXTURE_PREFIX = "http://10.0.2.2:8089/fixture/profile_avatars/";

    private AvatarImage() {}

    public static boolean hasAvatar(@Nullable String url) {
        return isAllowedUrl(url, BuildConfig.PHASE2_LOCAL_API);
    }

    static boolean isAllowedUrl(@Nullable String url, boolean localFixtureAllowed) {
        if (url == null || url.isBlank()) return false;
        if (localFixtureAllowed && url.startsWith(FIXTURE_PREFIX)) return true;
        try {
            URI parsed = URI.create(url);
            return "https".equals(parsed.getScheme()) && "res.cloudinary.com".equals(parsed.getHost());
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    public static void bind(ImageView view, @Nullable String url) {
        Uri uri = hasAvatar(url) ? Uri.parse(url) : null;
        Glide.with(view).load(uri).circleCrop().fallback(R.drawable.avatar_default)
                .placeholder(R.drawable.avatar_default).error(R.drawable.avatar_default).into(view);
    }

    /** Renders a circular avatar photo when available, or falls back to the letter initial badge. */
    public static void bindWithInitial(
            ImageView imageView, TextView initialView, @Nullable String url, String initial) {
        initialView.setText(initial);
        if (hasAvatar(url)) {
            initialView.setVisibility(View.GONE);
            imageView.setVisibility(View.VISIBLE);
            bind(imageView, url);
        } else {
            Glide.with(imageView).clear(imageView);
            imageView.setVisibility(View.GONE);
            initialView.setVisibility(View.VISIBLE);
        }
    }
}
