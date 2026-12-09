package vn.edu.lwd7071.androidfinalproject.data.remote;

import java.util.Objects;
import java.util.function.Consumer;

/** Serializes installation-token ownership changes. All calls are on the main thread. */
public final class PushRegistration {
    public interface Gateway {
        String previousOwner();
        void rememberOwner(String uid);
        void revokeToken(Consumer<Boolean> finished);
        void getToken(Consumer<String> finished);
        void publish(String uid, String token, Consumer<Boolean> finished);
        void retry(Runnable action);
    }

    private final Gateway gateway;
    private String owner;
    private boolean running;
    private boolean signedOut;
    private long generation;

    public PushRegistration(Gateway gateway) { this.gateway = gateway; }

    public void setOwner(String uid) {
        if (!Objects.equals(owner, uid) || signedOut) {
            signedOut = false;
            owner = uid;
            refresh();
        }
    }

    public void signedOut() {
        owner = null;
        signedOut = true;
        refresh();
    }

    public void refresh() {
        generation++;
        if (!running) reconcile();
    }

    private void reconcile() {
        String previous = gateway.previousOwner();
        if (owner == null && (!signedOut || previous == null)) return;
        running = true;
        long request = generation;
        String uid = owner;
        if (previous != null && !previous.equals(uid)) {
            gateway.revokeToken(success -> {
                if (success) gateway.rememberOwner(null);
                running = false;
                if (success || request != generation) reconcile();
                else retry(request);
            });
            return;
        }
        gateway.getToken(token -> {
            if (request != generation || token == null || token.trim().isEmpty()) {
                finish(request, false);
                return;
            }
            // Persist before starting the write: an offline or interrupted write has an uncertain outcome.
            gateway.rememberOwner(uid);
            gateway.publish(uid, token, success -> finish(request, success));
        });
    }

    private void finish(long request, boolean success) {
        running = false;
        if (request != generation) reconcile();
        else if (!success) retry(request);
    }

    private void retry(long request) {
        gateway.retry(() -> {
            if (request == generation && !running) reconcile();
        });
    }
}
