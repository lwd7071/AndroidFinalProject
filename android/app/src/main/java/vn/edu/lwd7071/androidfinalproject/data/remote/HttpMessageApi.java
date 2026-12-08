package vn.edu.lwd7071.androidfinalproject.data.remote;

import org.json.JSONException;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import vn.edu.lwd7071.androidfinalproject.data.local.ChatAttachmentFile;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.MessageEntity;

/** Client of the TV4 message endpoint. Firebase Admin is only used by the server. */
public final class HttpMessageApi implements MessageApi {
    private final URL endpoint;

    public HttpMessageApi(String baseUrl) {
        this(baseUrl, false);
    }

    public HttpMessageApi(String baseUrl, boolean allowLocalFixture) {
        endpoint = endpoint(baseUrl, allowLocalFixture, "messages");
    }

    static URL endpoint(String baseUrl, boolean allowLocalFixture, String path) {
        try {
            URI base = URI.create(baseUrl.trim());
            boolean loopbackFixture = allowLocalFixture && "http".equalsIgnoreCase(base.getScheme())
                    && "10.0.2.2".equals(base.getHost()) && base.getPort() == 8089;
            if (!("https".equalsIgnoreCase(base.getScheme()) || loopbackFixture) || base.getHost() == null
                    || base.getUserInfo() != null || base.getQuery() != null || base.getFragment() != null) {
                return null;
            }
            return new URL(base.toString().replaceAll("/+$", "") + "/api/" + path);
        } catch (IllegalArgumentException | MalformedURLException invalid) {
            return null;
        }
    }

    @Override public boolean configured() {
        return endpoint != null;
    }

    @Override public Reply send(String token, MessageEntity message, String peerUserId) throws IOException {
        if (endpoint == null) throw new IOException("Missing HTTPS message API URL");
        HttpURLConnection connection = (HttpURLConnection) endpoint.openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(15_000);
            connection.setDoOutput(true);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            JSONObject json = new JSONObject();
            json.put("conversationId", message.conversationId());
            json.put("clientId", message.clientId());
            json.put("type", message.type());
            if ("IMAGE".equals(message.type()) || "FILE".equals(message.type())) {
                if (message.localMediaPath() == null || !Files.isRegularFile(Paths.get(message.localMediaPath()))) {
                    return new Reply(400, null);
                }
                var path = Paths.get(message.localMediaPath());
                if (Files.size(path) > ChatAttachmentFile.MAX_BYTES) return new Reply(400, null);
                connection.setRequestProperty("X-Convo-Media", "1");
                json.put("fileName", message.fileName());
                json.put("content", android.util.Base64.encodeToString(Files.readAllBytes(path), android.util.Base64.NO_WRAP));
            } else json.put("text", message.text());
            if (message.replyToId() != null) json.put("replyToId", message.replyToId());
            if (peerUserId != null) json.put("peerUserId", peerUserId);
            byte[] body = json.toString().getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(body.length);
            try (var stream = connection.getOutputStream()) {
                stream.write(body);
            }
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) return new Reply(status, null);
            try (InputStream stream = connection.getInputStream()) {
                JSONObject receipt = new JSONObject(readReceipt(stream));
                Object created = receipt.get("createdAtEpochMs");
                if (!message.clientId().equals(receipt.optString("clientId"))
                        || !message.conversationId().equals(receipt.optString("conversationId"))
                        || !(created instanceof Number) || ((Number) created).longValue() < 0) {
                    throw new IOException("Invalid message receipt");
                }
                return new Reply(status, ((Number) created).longValue());
            }
        } catch (JSONException invalid) {
            throw new IOException("Invalid message API response", invalid);
        } finally {
            connection.disconnect();
        }
    }

    static String readReceipt(InputStream stream) throws IOException {
        return readJson(stream, 16_384);
    }

    static String readJson(InputStream stream, int limit) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[1024];
        int count;
        while ((count = stream.read(chunk)) != -1) {
            if (buffer.size() + count > limit) throw new IOException("Message receipt is too large");
            buffer.write(chunk, 0, count);
        }
        return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
    }
}
