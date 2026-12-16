package vn.edu.lwd7071.androidfinalproject.data.repository;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.util.Base64;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.net.HttpURLConnection;

import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.core.AppExecutors;

/** Prepares a bounded JPEG and sends it to the authenticated profile endpoint. */
public final class AvatarMediaRepository {
    private final Context context;
    private final FirebaseAuth auth;
    private final AppExecutors executors;

    public AvatarMediaRepository(Context context, FirebaseAuth auth, AppExecutors executors) {
        this.context = context.getApplicationContext();
        this.auth = auth;
        this.executors = executors;
    }

    public void upload(Uri source, ResultCallback<Void> callback) {
        var user = auth.getCurrentUser();
        if (user == null) { callback.onResult(new ApiResult.Failure<>("UNAUTHENTICATED", "")); return; }
        executors.networkIO().execute(() -> {
            ApiResult<Void> result;
            byte[] jpeg;
            try { jpeg = prepare(source); }
            catch (Exception invalid) { deliver(callback, new ApiResult.Failure<>("INVALID_AVATAR", "")); return; }
            try {
                var token = Tasks.await(user.getIdToken(false), 10, TimeUnit.SECONDS).getToken();
                var current = auth.getCurrentUser();
                result = current != null && user.getUid().equals(current.getUid()) && token != null
                        ? upload(jpeg, token) : new ApiResult.Failure<>("UNAUTHENTICATED", "");
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                result = new ApiResult.Failure<>("UNAVAILABLE", "");
            } catch (Exception error) { result = new ApiResult.Failure<>("UNAVAILABLE", ""); }
            deliver(callback, result);
        });
    }

    private byte[] prepare(Uri source) throws Exception {
        var glide = com.bumptech.glide.Glide.with(context);
        var target = glide.asBitmap().load(source).fitCenter().disallowHardwareConfig().submit(512, 512);
        try (var output = new ByteArrayOutputStream()) {
            Bitmap bitmap = target.get(10, TimeUnit.SECONDS);
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output) || output.size() > 512 * 1024) {
                throw new IllegalArgumentException("Invalid avatar size");
            }
            return output.toByteArray();
        } finally { glide.clear(target); }
    }

    private ApiResult<Void> upload(byte[] jpeg, String token) throws Exception {
        URI base = URI.create(BuildConfig.MESSAGE_API_BASE_URL);
        boolean fixture = BuildConfig.PHASE2_LOCAL_API && "http://10.0.2.2:8089".equals(base.toString());
        if ((!fixture && !"https".equals(base.getScheme())) || base.getHost() == null || base.getUserInfo() != null) {
            return new ApiResult.Failure<>("AVATAR_NOT_CONFIGURED", "");
        }
        var connection = (HttpURLConnection) base.resolve("/api/profile-avatar").toURL().openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(20_000);
            connection.setDoOutput(true);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Content-Type", "application/json");
            byte[] body = new JSONObject().put("jpeg", Base64.encodeToString(jpeg, Base64.NO_WRAP))
                    .toString().getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(body.length);
            try (var output = connection.getOutputStream()) { output.write(body); }
            return switch (connection.getResponseCode()) {
                case 200 -> new ApiResult.Success<>(null);
                case 400 -> new ApiResult.Failure<>("INVALID_AVATAR", "");
                case 404 -> new ApiResult.Failure<>("AVATAR_NOT_CONFIGURED", "");
                case 401, 403 -> new ApiResult.Failure<>("AVATAR_SIGN_IN", "");
                default -> new ApiResult.Failure<>("UNAVAILABLE", "");
            };
        } finally { connection.disconnect(); }
    }

    private void deliver(ResultCallback<Void> callback, ApiResult<Void> result) {
        executors.mainThread().execute(() -> callback.onResult(result));
    }
}
