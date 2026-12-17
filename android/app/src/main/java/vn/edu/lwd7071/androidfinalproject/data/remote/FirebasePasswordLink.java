package vn.edu.lwd7071.androidfinalproject.data.remote;

import android.net.Uri;

import org.json.JSONObject;

import java.io.IOException;
import java.net.URL;
import java.util.concurrent.Executor;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;

import vn.edu.lwd7071.androidfinalproject.BuildConfig;

public final class FirebasePasswordLink {
    public static final class Failure extends Exception {
        public Failure(String code) { super(code); }
    }

    private FirebasePasswordLink() {}

    public static Task<Void> link(Executor network, String apiKey, String idToken,
            String uid, String email, String password) {
        return Tasks.call(network, () -> {
            if (apiKey == null || apiKey.isBlank() || idToken == null || idToken.isBlank()) {
                throw new Failure("UNAUTHENTICATED");
            }
            String origin = BuildConfig.USE_FIREBASE_EMULATORS
                    ? "http://10.0.2.2:9099/identitytoolkit.googleapis.com"
                    : "https://identitytoolkit.googleapis.com";
            var endpoint = new URL(origin + "/v1/accounts:signUp?key=" + Uri.encode(apiKey));
            var payload = new JSONObject().put("idToken", idToken)
                    .put("email", email).put("password", password).put("returnSecureToken", true);
            SafetyApi.Response response;
            try {
                response = SafetyApi.post(endpoint, null, payload);
            } catch (IOException error) {
                throw new Failure("ERROR_NETWORK_REQUEST_FAILED");
            }
            if (response.isSuccess() && response.body() != null && uid.equals(response.body().optString("localId"))) {
                return null;
            }
            var error = response.body() == null ? null : response.body().optJSONObject("error");
            String code = error == null ? "" : error.optString("message").split(" : ", 2)[0];
            throw new Failure(switch (code) {
                case "WEAK_PASSWORD", "PASSWORD_DOES_NOT_MEET_REQUIREMENTS" -> "ERROR_WEAK_PASSWORD";
                case "EMAIL_EXISTS", "FEDERATED_USER_ID_ALREADY_LINKED" -> "ERROR_EMAIL_ALREADY_IN_USE";
                case "INVALID_ID_TOKEN", "TOKEN_EXPIRED", "CREDENTIAL_TOO_OLD_LOGIN_AGAIN" -> "ERROR_REQUIRES_RECENT_LOGIN";
                case "TOO_MANY_ATTEMPTS_TRY_LATER" -> "ERROR_TOO_MANY_REQUESTS";
                case "OPERATION_NOT_ALLOWED" -> "ERROR_OPERATION_NOT_ALLOWED";
                default -> "INTERNAL";
            });
        });
    }
}
