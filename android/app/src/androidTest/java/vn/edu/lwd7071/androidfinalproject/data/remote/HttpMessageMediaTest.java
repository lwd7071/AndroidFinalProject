package vn.edu.lwd7071.androidfinalproject.data.remote;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.MessageEntity;

@RunWith(AndroidJUnit4.class)
public final class HttpMessageMediaTest {
    @Test public void uploadedAudioAndVideoCanBeSentAfterRestartWithoutReadingTheStagedFile() throws Exception {
        for (String type : new String[]{"AUDIO", "VIDEO"}) {
            String clientId = UUID.randomUUID().toString();
            String fileName = type.equals("AUDIO") ? "voice.m4a" : "clip.mp4";
            var pending = new MessageEntity(clientId, "room", "sender", "Sender", type,
                    fileName, null, "/missing/staged/" + fileName, fileName, 2048L, null,
                    null, null, null, 1L, null, "SENDING", 1);
            var request = new ByteArrayOutputStream();
            String receipt = new JSONObject().put("clientId", clientId).put("conversationId", "room")
                    .put("createdAtEpochMs", 42).put("created", true).toString();
            var api = new HttpMessageApi(stub(200, receipt, request), null);

            var reply = api.send("test-token", pending, null);

            assertEquals(type, 200, reply.status());
            assertEquals(Long.valueOf(42), reply.createdAtMillis());
            var payload = new JSONObject(request.toString(StandardCharsets.UTF_8.name()));
            assertEquals(clientId, payload.getString("clientId"));
            assertEquals(fileName, payload.getString("fileName"));
            assertEquals(2048L, payload.getLong("fileSize"));
            assertTrue(payload.isNull("content"));
        }
    }

    @Test public void missingMediaCanRequestNewUploadButTransientFailureDoesNotUpload() throws Exception {
        var cache = InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir();
        var file = Files.createTempFile(cache.toPath(), "video", ".mp4");
        try {
            Files.write(file, new byte[]{1, 2, 3});
            String clientId = UUID.randomUUID().toString();
            var pending = new MessageEntity(clientId, "room", "sender", "Sender", "VIDEO",
                    "clip.mp4", null, file.toString(), "clip.mp4", 3L, null,
                    null, null, null, 1L, null, "SENDING", 0);
            var ticket = new ByteArrayOutputStream();
            URL signer = stub(429, "", ticket);
            var unavailable = new HttpMessageApi(
                    stub(503, "{\"code\":\"TEMPORARY_UNAVAILABLE\"}", new ByteArrayOutputStream()), signer);
            assertEquals(503, unavailable.send("test-token", pending, "peer").status());
            assertEquals(0, ticket.size());

            var missing = new HttpMessageApi(
                    stub(400, "{\"code\":\"INVALID_PAYLOAD\"}", new ByteArrayOutputStream()), signer);
            assertEquals(429, missing.send("test-token", pending, "peer").status());
            var request = new JSONObject(ticket.toString(StandardCharsets.UTF_8.name()));
            assertEquals(clientId, request.getString("clientId"));
            assertEquals("peer", request.getString("peerUserId"));
            assertEquals(3L, request.getLong("fileSize"));
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private static URL stub(int status, String response, OutputStream request) throws Exception {
        return new URL(null, "https://message.test/api/messages", new URLStreamHandler() {
            @Override protected HttpURLConnection openConnection(URL url) {
                return new HttpURLConnection(url) {
                    @Override public OutputStream getOutputStream() { return request; }
                    @Override public int getResponseCode() { return status; }
                    @Override public InputStream getInputStream() {
                        return new ByteArrayInputStream(response.getBytes(StandardCharsets.UTF_8));
                    }
                    @Override public InputStream getErrorStream() { return getInputStream(); }
                    @Override public void connect() {}
                    @Override public void disconnect() {}
                    @Override public boolean usingProxy() { return false; }
                };
            }
        });
    }
}
