package vn.edu.lwd7071.androidfinalproject.data.remote;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import vn.edu.lwd7071.androidfinalproject.model.User;

/** HTTP client for /api/safety (block/unblock/report) and /api/user-search. */
public final class SafetyApi {
    public record Response(int status, @Nullable String code, @Nullable JSONObject body) {
        public boolean isSuccess() { return status >= 200 && status < 300; }
    }

    private final URL safetyEndpoint;
    private final URL userSearchEndpoint;

    public SafetyApi(String baseUrl, boolean allowLocalFixture) {
        this.safetyEndpoint = HttpMessageApi.endpoint(baseUrl, allowLocalFixture, "safety");
        this.userSearchEndpoint = HttpMessageApi.endpoint(baseUrl, allowLocalFixture, "user-search");
    }

    public boolean configured() {
        return safetyEndpoint != null && userSearchEndpoint != null;
    }

    public Response block(String token, String targetUid) throws IOException {
        JSONObject payload = new JSONObject();
        try {
            payload.put("action", "block");
            payload.put("targetUid", targetUid);
        } catch (JSONException ignored) {}
        return post(safetyEndpoint, token, payload);
    }

    public Response unblock(String token, String targetUid) throws IOException {
        JSONObject payload = new JSONObject();
        try {
            payload.put("action", "unblock");
            payload.put("targetUid", targetUid);
        } catch (JSONException ignored) {}
        return post(safetyEndpoint, token, payload);
    }

    public Response report(String token, String targetUid, String reason,
            @Nullable String details, @Nullable String conversationId) throws IOException {
        JSONObject payload = new JSONObject();
        try {
            payload.put("action", "report");
            payload.put("targetUid", targetUid);
            payload.put("reason", reason);
            if (details != null && !details.isBlank()) payload.put("details", details.trim());
            if (conversationId != null && !conversationId.isBlank()) payload.put("conversationId", conversationId);
        } catch (JSONException ignored) {}
        return post(safetyEndpoint, token, payload);
    }

    public List<User> searchUsersByName(String token, String query) throws IOException {
        JSONObject payload = new JSONObject();
        try { payload.put("query", query); } catch (JSONException ignored) {}
        Response res = post(userSearchEndpoint, token, payload);
        if (!res.isSuccess() || res.body() == null) {
            throw new IOException(res.code() != null ? res.code() : "HTTP_" + res.status());
        }
        JSONArray array = res.body().optJSONArray("users");
        List<User> users = new ArrayList<>();
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) continue;
                String uid = item.optString("uid", "");
                String name = item.optString("displayName", "");
                if (uid.isEmpty() || name.isEmpty()) continue;
                String avatar = item.isNull("avatarUrl") ? null : item.optString("avatarUrl", null);
                // Name search intentionally omits phone numbers to protect PII.
                users.add(new User(uid, null, "", name, avatar, 0L));
            }
        }
        return users;
    }

    static Response post(@Nullable URL url, @Nullable String token, JSONObject payload) throws IOException {
        if (url == null) throw new IOException("API_NOT_CONFIGURED");
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(10_000);
            conn.setReadTimeout(15_000);
            conn.setDoOutput(true);
            if (token != null) conn.setRequestProperty("Authorization", "Bearer " + token);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            byte[] body = payload.toString().getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(body.length);
            try (var out = conn.getOutputStream()) {
                out.write(body);
            }
            int status = conn.getResponseCode();
            InputStream stream = status >= 200 && status < 300 ? conn.getInputStream() : conn.getErrorStream();
            JSONObject json = readJson(stream);
            String code = json != null ? json.optString("code", null) : null;
            return new Response(status, code, json);
        } finally {
            conn.disconnect();
        }
    }

    @Nullable
    private static JSONObject readJson(@Nullable InputStream stream) {
        if (stream == null) return null;
        try (InputStream in = stream; var out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > 256 * 1024) break;
            }
            return new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
        } catch (IOException | JSONException ignored) {
            return null;
        }
    }
}
