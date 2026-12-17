package vn.edu.lwd7071.androidfinalproject.data.remote;

import org.json.JSONObject;

import java.io.IOException;
import java.net.URL;
import java.util.concurrent.Executor;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;

public final class UsernameApi {
    public static final class Failure extends Exception {
        public Failure(String code) { super(code); }
    }

    private final URL endpoint;
    private final Executor network;

    public UsernameApi(String baseUrl, boolean allowLocalFixture, Executor network) {
        endpoint = HttpMessageApi.endpoint(baseUrl, allowLocalFixture, "username");
        this.network = network;
    }

    public boolean configured() { return endpoint != null; }

    public Task<String> signIn(String username, String password) {
        return request("signIn", null, username, password, "customToken");
    }

    public Task<String> read(String token) {
        return request("read", token, null, null, "username");
    }

    public Task<String> save(String token, String username) {
        return request("save", token, username, null, "username");
    }

    private Task<String> request(String action, String token, String username, String password, String field) {
        return Tasks.call(network, () -> {
            if (!configured()) throw new Failure("ERROR_OPERATION_NOT_ALLOWED");
            var payload = new JSONObject().put("action", action).put("username", username).put("password", password);
            SafetyApi.Response response;
            try {
                response = SafetyApi.post(endpoint, token, payload);
            } catch (IOException error) {
                throw new Failure("ERROR_NETWORK_REQUEST_FAILED");
            }
            if (!response.isSuccess() || response.body() == null) {
                throw new Failure(response.code() == null ? "ERROR_OPERATION_NOT_ALLOWED" : response.code());
            }
            return response.body().isNull(field) ? "" : response.body().optString(field, "");
        });
    }
}
