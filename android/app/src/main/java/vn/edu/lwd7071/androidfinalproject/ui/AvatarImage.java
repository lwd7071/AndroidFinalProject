package vn.edu.lwd7071.androidfinalproject.ui;

import android.widget.ImageView;
import com.bumptech.glide.Glide;
import vn.edu.lwd7071.androidfinalproject.R;

public final class AvatarImage {
    private AvatarImage() {}

    public static void bind(ImageView view, String url) {
        var uri = url == null ? null : android.net.Uri.parse(url);
        boolean fixture = vn.edu.lwd7071.androidfinalproject.BuildConfig.PHASE2_LOCAL_API && url != null
                && url.startsWith("http://10.0.2.2:8089/fixture/profile_avatars/");
        if (!fixture && (uri == null || !"https".equals(uri.getScheme()) || !"res.cloudinary.com".equals(uri.getHost()))) uri = null;
        Glide.with(view).load(uri).circleCrop().fallback(R.drawable.avatar_default)
                .placeholder(R.drawable.avatar_default).error(R.drawable.avatar_default).into(view);
    }
}
