package vn.edu.lwd7071.androidfinalproject.data.remote;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import org.json.JSONObject;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public final class ConversationApi {
    private final FirebaseAuth auth;
    private final URL endpoint;

    public ConversationApi(FirebaseAuth auth, String baseUrl, boolean allowLocalFixture, String route) {
        this.auth = auth;
        endpoint = HttpMessageApi.endpoint(baseUrl, allowLocalFixture, route);
    }

    public byte[] wallpaper(String id, String assetId, FirebaseUser account) throws Exception {
        return download(id, "assetId", assetId, account, "image/jpeg", 1_000_000);
    }

    public byte[] attachment(String id, String clientId, FirebaseUser account, boolean image) throws Exception {
        return download(id, "clientId", clientId, account, image ? "image/" : null,
                vn.edu.lwd7071.androidfinalproject.data.local.ChatAttachmentFile.MAX_BYTES);
    }

    public String mediaUrl(String id, String clientId, FirebaseUser account) throws Exception {
        String token = token(account);
        var uri = android.net.Uri.parse(endpoint.toString()).buildUpon()
                .appendQueryParameter("id", id).appendQueryParameter("clientId", clientId).build();
        var connection = (HttpURLConnection) new URL(uri.toString()).openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(15_000);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            if (connection.getResponseCode() != 200) throw new IOException("Media unavailable");
            try (var stream = connection.getInputStream()) {
                String url = new JSONObject(HttpMessageApi.readJson(stream, 8192)).getString("url");
                var target = java.net.URI.create(url);
                if (account != auth.getCurrentUser() || !"https".equals(target.getScheme())
                        || !"api.cloudinary.com".equals(target.getHost()) || target.getUserInfo() != null) {
                    throw new IOException("Invalid media URL or session");
                }
                return url;
            }
        } finally {
            connection.disconnect();
        }
    }

    private byte[] download(String id, String parameter, String value, FirebaseUser account, String contentType,
            int maxBytes) throws Exception {
        String token = token(account);
        var uri = android.net.Uri.parse(endpoint.toString()).buildUpon()
                .appendQueryParameter("id", id).appendQueryParameter(parameter, value).build();
        var connection = (HttpURLConnection) new URL(uri.toString()).openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(15_000);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            if (connection.getResponseCode() != 200 || !matchesContentType(connection.getContentType(), contentType)) {
                throw new IOException("Asset unavailable");
            }
            try (var stream = connection.getInputStream(); var bytes = new java.io.ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                for (int n; (n = stream.read(buffer)) != -1;) {
                    if (bytes.size() + n > maxBytes) throw new IOException("Asset too large");
                    bytes.write(buffer, 0, n);
                }
                if (account != auth.getCurrentUser()) throw new IOException("Session changed");
                return bytes.toByteArray();
            }
        } finally {
            connection.disconnect();
        }
    }

    private static boolean matchesContentType(String actual, String expected) {
        if (actual == null) return false;
        if (expected != null) return actual.startsWith(expected);
        return actual.equals("application/octet-stream") || actual.equals("audio/mp4") || actual.equals("video/mp4");
    }

    private String token(FirebaseUser account) throws Exception {
        if (endpoint == null || account == null || account != auth.getCurrentUser()) {
            throw new IOException("Conversation service unavailable");
        }
        String token = ChatRemote.waitFor(account.getIdToken(false)).getToken();
        if (token == null || account != auth.getCurrentUser()) throw new IOException("Session changed");
        return token;
    }

    public JSONObject post(JSONObject body) throws Exception {
        return post(body, auth.getCurrentUser());
    }

    public JSONObject post(JSONObject body, FirebaseUser account) throws Exception {
        return post(body, account, 15_000);
    }

    public JSONObject post(JSONObject body, FirebaseUser account, int readTimeoutMs) throws Exception {
        String token = token(account);
        HttpURLConnection connection = (HttpURLConnection) endpoint.openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(readTimeoutMs);
            connection.setDoOutput(true);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            try (var stream = connection.getOutputStream()) {
                stream.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int status = connection.getResponseCode();
            try (var stream = status == 200 ? connection.getInputStream() : connection.getErrorStream()) {
                if (stream == null) throw new IOException("Conversation service returned " + status);
                JSONObject result = new JSONObject(HttpMessageApi.readJson(stream, 131_072));
                if (status != 200) throw new IOException(result.optString("code", "TEMPORARY_UNAVAILABLE"));
                if (account != auth.getCurrentUser()) throw new IOException("Session changed");
                return result;
            }
        } finally {
            connection.disconnect();
        }
    }
}
