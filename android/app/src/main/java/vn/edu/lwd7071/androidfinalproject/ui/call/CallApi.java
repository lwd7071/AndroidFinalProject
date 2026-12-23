package vn.edu.lwd7071.androidfinalproject.ui.call;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import java.io.ByteArrayOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;

final class CallApi {
    private CallApi() {}

    static JSONObject send(JSONObject body) throws Exception {
        var user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) throw new IllegalStateException("Signed out");
        String token = Tasks.await(user.getIdToken(false), 15, TimeUnit.SECONDS).getToken();
        var connection = (HttpURLConnection) new URL(BuildConfig.MESSAGE_API_BASE_URL + "/api/calls")
                .openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(15000);
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setRequestProperty("Authorization", "Bearer " + token);
        try {
            try (var output = connection.getOutputStream()) {
                output.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int status = connection.getResponseCode();
            try (var stream = status < 400 ? connection.getInputStream() : connection.getErrorStream()) {
                if (stream == null) throw new IllegalStateException("CALL_FAILED");
                var bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int read;
                while ((read = stream.read(buffer)) != -1) bytes.write(buffer, 0, read);
                var result = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
                if (status >= 400) {
                    throw new IllegalStateException(result.optString("code", "CALL_FAILED"));
                }
                return result;
            }
        } finally {
            connection.disconnect();
        }
    }

    static JSONObject action(String action, String callId) throws Exception {
        return send(new JSONObject().put("action", action).put("callId", callId));
    }

    static JSONObject group(String action, String conversationId, String callId) throws Exception {
        return send(new JSONObject().put("action", action).put("conversationId", conversationId).put("callId", callId));
    }
}
