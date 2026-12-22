package vn.edu.lwd7071.androidfinalproject.data.remote;

import org.json.JSONObject;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

final class SignedMediaUpload {
    private static final byte[] M4A_BRAND = "M4A ".getBytes(StandardCharsets.US_ASCII);

    private SignedMediaUpload() {}

    static MessageApi.Reply upload(URL endpoint, String token, JSONObject request, Path file)
            throws IOException, org.json.JSONException {
        var signer = (HttpURLConnection) endpoint.openConnection();
        JSONObject ticket;
        try {
            configure(signer);
            signer.setRequestProperty("Authorization", "Bearer " + token);
            signer.setRequestProperty("Content-Type", "application/json");
            try (var out = signer.getOutputStream()) {
                out.write(request.toString().getBytes(StandardCharsets.UTF_8));
            }
            int status = signer.getResponseCode();
            if (status != 200) return new MessageApi.Reply(status, null);
            try (var in = signer.getInputStream()) {
                ticket = new JSONObject(HttpMessageApi.readJson(in, 16_384));
            }
        } finally {
            signer.disconnect();
        }

        URI target = URI.create(ticket.getString("uploadUrl"));
        if (!"https".equals(target.getScheme()) || !"api.cloudinary.com".equals(target.getHost())
                || target.getUserInfo() != null || !target.getPath().matches("/v1_1/[a-zA-Z0-9_-]+/video/upload")) {
            throw new IOException("Invalid signed upload destination");
        }
        String boundary = UUID.randomUUID().toString();
        StringBuilder preamble = new StringBuilder();
        JSONObject fields = ticket.getJSONObject("fields");
        for (var keys = fields.keys(); keys.hasNext();) {
            String key = keys.next();
            String value = fields.getString(key);
            if (!key.matches("[a-z_]+") || !value.matches("[a-zA-Z0-9_,.-]+")) throw new IOException("Invalid upload field");
            preamble.append("--").append(boundary).append("\r\nContent-Disposition: form-data; name=\"")
                    .append(key).append("\"\r\n\r\n").append(value).append("\r\n");
        }
        boolean audio = "AUDIO".equals(request.getString("type"));
        preamble.append("--").append(boundary).append("\r\nContent-Disposition: form-data; name=\"file\"; filename=\"")
                .append(audio ? "voice.m4a" : "video.mp4").append("\"\r\nContent-Type: ")
                .append(audio ? "audio/mp4" : "video/mp4").append("\r\n\r\n");
        byte[] head = preamble.toString().getBytes(StandardCharsets.UTF_8);
        byte[] end = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII);
        var upload = (HttpURLConnection) target.toURL().openConnection();
        try {
            configure(upload);
            upload.setReadTimeout(60_000);
            upload.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
            upload.setFixedLengthStreamingMode(head.length + Files.size(file) + end.length);
            try (var out = upload.getOutputStream()) {
                out.write(head);
                writeUploadFile(file, out, audio);
                out.write(end);
            }
            int status = upload.getResponseCode();
            if (status == 200 || status == 201 || status == 409) return null;
            return new MessageApi.Reply(status == 420 ? 429 : status, null);
        } finally {
            upload.disconnect();
        }
    }

    static void writeUploadFile(Path file, OutputStream out, boolean audio) throws IOException {
        byte[] header = new byte[12];
        if (!audio || Files.size(file) < header.length) {
            Files.copy(file, out);
            return;
        }

        try (var in = new DataInputStream(Files.newInputStream(file))) {
            in.readFully(header);
            // MediaRecorder brands its audio-only AAC container as mp42. Cloudinary's signed
            // voice upload requires M4A. Update the major brand without changing size or AAC data.
            if ("ftypmp42".equals(new String(header, 4, 8, StandardCharsets.US_ASCII))) {
                System.arraycopy(M4A_BRAND, 0, header, 8, M4A_BRAND.length);
            }
            out.write(header);
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
        }
    }

    private static void configure(HttpURLConnection connection) throws java.net.ProtocolException {
        connection.setRequestMethod("POST");
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(15_000);
        connection.setDoOutput(true);
    }
}
