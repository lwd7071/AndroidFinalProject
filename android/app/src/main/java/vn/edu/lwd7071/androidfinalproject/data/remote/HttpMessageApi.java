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
import vn.edu.lwd7071.androidfinalproject.core.MediaFileHelper;
import vn.edu.lwd7071.androidfinalproject.data.local.ChatAttachmentFile;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.MessageEntity;

/** Client of the TV4 message endpoint. Firebase Admin is only used by the server. */
public final class HttpMessageApi implements MessageApi {
    private final URL endpoint;
    private final URL mediaEndpoint;

    public HttpMessageApi(String baseUrl) {
        this(baseUrl, false);
    }

    public HttpMessageApi(String baseUrl, boolean allowLocalFixture) {
        this(endpoint(baseUrl, allowLocalFixture, "messages"),
                endpoint(baseUrl, allowLocalFixture, "media-upload"));
    }

    HttpMessageApi(URL endpoint, URL mediaEndpoint) {
        this.endpoint = endpoint;
        this.mediaEndpoint = mediaEndpoint;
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
        try {
            JSONObject json = new JSONObject();
            json.put("conversationId", message.conversationId());
            json.put("clientId", message.clientId());
            json.put("type", message.type());
            boolean inlineMedia = "IMAGE".equals(message.type()) || "FILE".equals(message.type());
            boolean signedMedia = "AUDIO".equals(message.type()) || "VIDEO".equals(message.type());
            if (inlineMedia) {
                if (message.localMediaPath() == null || !Files.isRegularFile(Paths.get(message.localMediaPath()))) {
                    return new Reply(400, null);
                }
                var path = Paths.get(message.localMediaPath());
                if (Files.size(path) > ChatAttachmentFile.MAX_BYTES) return new Reply(400, null);
                json.put("fileName", message.fileName());
                json.put("content", android.util.Base64.encodeToString(Files.readAllBytes(path), android.util.Base64.NO_WRAP));
            } else if ("LOCATION".equals(message.type())) {
                json.put("latitude", message.latitude());
                json.put("longitude", message.longitude());
            } else if (signedMedia) {
                json.put("fileName", message.fileName());
                json.put("fileSize", message.fileSize());
            } else if ("POLL".equals(message.type()) && message.pollData() != null) {
                var poll = new JSONObject(message.pollData());
                var payloadPoll = new JSONObject();
                payloadPoll.put("question", poll.getString("question"));
                payloadPoll.put("options", poll.getJSONArray("options"));
                json.put("poll", payloadPoll);
            } else json.put("text", message.text());
            if (message.replyToId() != null) json.put("replyToId", message.replyToId());
            if (message.forwardedFrom() != null) json.put("forwardedFrom", message.forwardedFrom());
            if (peerUserId != null) json.put("peerUserId", peerUserId);
            return signedMedia ? sendSignedMedia(token, message, peerUserId, json)
                    : post(token, message, json, inlineMedia);
        } catch (JSONException invalid) {
            throw new IOException("Invalid message API JSON", invalid);
        }
    }

    private Reply sendSignedMedia(String token, MessageEntity message, String peerUserId, JSONObject json)
            throws IOException, JSONException {
        Long size = message.fileSize();
        if (size == null || size <= 0 || size > MediaFileHelper.MAX_MEDIA_BYTES) return new Reply(400, null);

        // Vercel can finalize a signed asset using the client ID and Room metadata alone.
        // Try this before touching the staged file, even if the app lost the upload response.
        Reply existing = post(token, message, json, false);
        // The deployed API reports a missing signed asset as INVALID_PAYLOAD.
        if (existing.status() != 400 || !"INVALID_PAYLOAD".equals(existing.errorCode())
                || message.mediaUrl() != null || mediaEndpoint == null || message.localMediaPath() == null) {
            return existing;
        }
        var file = Paths.get(message.localMediaPath());
        if (!Files.isRegularFile(file) || Files.size(file) != size) return existing;

        var ticket = new JSONObject()
                .put("conversationId", message.conversationId())
                .put("clientId", message.clientId())
                .put("type", message.type())
                .put("fileSize", size);
        if (peerUserId != null) ticket.put("peerUserId", peerUserId);
        Reply failure = SignedMediaUpload.upload(mediaEndpoint, token, ticket, file);
        return failure != null ? failure : post(token, message, json, false);
    }

    private Reply post(String token, MessageEntity message, JSONObject json, boolean inlineMedia)
            throws IOException, JSONException {
        HttpURLConnection connection = (HttpURLConnection) endpoint.openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(15_000);
            connection.setDoOutput(true);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            if (inlineMedia) connection.setRequestProperty("X-Convo-Media", "1");
            byte[] body = json.toString().getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(body.length);
            try (var stream = connection.getOutputStream()) {
                stream.write(body);
            }
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) {
                return new Reply(status, null, readErrorCode(connection.getErrorStream()));
            }
            try (InputStream stream = connection.getInputStream()) {
                JSONObject receipt = new JSONObject(readReceipt(stream));
                long epochMs = validateReceipt(message.clientId(), message.conversationId(),
                        receipt.opt("clientId"), receipt.opt("conversationId"),
                        receipt.opt("createdAtEpochMs"), receipt.opt("created"));
                return new Reply(status, epochMs, null);
            }
        } finally {
            connection.disconnect();
        }
    }

    static long validateReceipt(String expectedClientId, String expectedConversationId,
            Object clientId, Object conversationId, Object createdAtEpochMs, Object created) throws IOException {
        if (expectedClientId == null || !expectedClientId.equals(clientId)
                || expectedConversationId == null || !expectedConversationId.equals(conversationId)
                || !(created instanceof Boolean)
                || !(createdAtEpochMs instanceof Integer || createdAtEpochMs instanceof Long)) {
            throw new IOException("Invalid message receipt");
        }
        long epochMs = ((Number) createdAtEpochMs).longValue();
        if (epochMs < 0) throw new IOException("Invalid message receipt");
        return epochMs;
    }

    private static String readErrorCode(InputStream stream) {
        if (stream == null) return null;
        try (InputStream in = stream) {
            Object raw = new JSONObject(readReceipt(in)).opt("code");
            if (raw instanceof String text) {
                String code = text.trim();
                if (!code.isEmpty()) return code;
            }
            return null;
        } catch (IOException | JSONException ignored) {
            return null;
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
