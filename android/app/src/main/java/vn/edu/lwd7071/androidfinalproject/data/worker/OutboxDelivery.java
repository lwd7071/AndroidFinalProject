package vn.edu.lwd7071.androidfinalproject.data.worker;

import java.io.IOException;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.MessageEntity;
import vn.edu.lwd7071.androidfinalproject.data.remote.MessageApi;

public final class OutboxDelivery {
    public static final int MAX_ATTEMPTS = 3;

    public enum Status { SENT, FAILED, RETRY }
    public record Decision(Status status, Long receiptMillis, MessageEntity confirmed, Integer rejection) {}

    public interface Attempt {
        MessageApi.Reply send(boolean refreshToken) throws IOException, InterruptedException;
        MessageEntity findConfirmation() throws IOException, InterruptedException;
    }

    private OutboxDelivery() {}

    public static Decision deliver(int previousAttempts, Attempt attempt) throws InterruptedException {
        if (previousAttempts >= MAX_ATTEMPTS) return verify(attempt, null);
        try {
            MessageApi.Reply response = attempt.send(false);
            if (response.status() == 401) response = attempt.send(true);
            if (response.createdAtMillis() != null) {
                return new Decision(Status.SENT, response.createdAtMillis(), null, null);
            }
            int status = response.status();
            if (status >= 400 && status < 500 && status != 408 && status != 425 && status != 429) {
                return previousAttempts == 0 ? new Decision(Status.FAILED, null, null, status)
                        : verify(attempt, status);
            }
        } catch (IOException temporary) {
            // The server may have committed before the transport failed.
        }
        return previousAttempts + 1 >= MAX_ATTEMPTS ? verify(attempt, null)
                : new Decision(Status.RETRY, null, null, null);
    }

    public static Decision verify(Attempt attempt, Integer rejection) throws InterruptedException {
        try {
            MessageEntity confirmed = attempt.findConfirmation();
            return confirmed == null ? new Decision(Status.FAILED, null, null, rejection)
                    : new Decision(Status.SENT, null, confirmed, null);
        } catch (IOException unavailable) {
            // An unreachable server is not proof that the message is missing.
            return new Decision(Status.RETRY, null, null, rejection);
        }
    }
}
