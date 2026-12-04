package vn.edu.lwd7071.androidfinalproject.data.worker;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.MessageEntity;
import vn.edu.lwd7071.androidfinalproject.data.remote.MessageApi;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public final class OutboxDeliveryTest {
    private static final class FakeApi implements OutboxDelivery.Attempt {
        final List<Integer> responses = new ArrayList<>();
        final List<Boolean> tokenRefreshes = new ArrayList<>();
        MessageEntity onServer;
        boolean canRead = true;
        int lookups;

        FakeApi(Integer... responses) { this.responses.addAll(Arrays.asList(responses)); }

        @Override public MessageApi.Reply send(boolean refreshToken) throws IOException {
            tokenRefreshes.add(refreshToken);
            int status = responses.remove(0);
            if (status == 0) throw new IOException("timeout");
            return new MessageApi.Reply(status, status == 200 ? 1000L : null);
        }

        @Override public MessageEntity findConfirmation() throws IOException {
            lookups++;
            if (!canRead) throw new IOException("offline");
            return onServer;
        }
    }

    @Test public void refreshesTokenOnceAndReturnsReceipt() throws Exception {
        var api = new FakeApi(401, 200);
        var result = OutboxDelivery.deliver(0, api);
        assertEquals(OutboxDelivery.Status.SENT, result.status());
        assertEquals(Long.valueOf(1000), result.receiptMillis());
        assertEquals(Arrays.asList(false, true), api.tokenRefreshes);
    }

    @Test public void stopsPermanentFailuresEvenAfterRefreshing() throws Exception {
        for (int status : new int[] {400, 401, 403, 409}) {
            var api = new FakeApi(401, status);
            var result = OutboxDelivery.deliver(0, api);
            assertEquals(OutboxDelivery.Status.FAILED, result.status());
            assertEquals(Integer.valueOf(status), result.rejection());
            assertEquals(2, api.tokenRefreshes.size());
            assertEquals(0, api.lookups);
        }
    }

    @Test public void timeoutAfterCommitUsesServerConfirmation() throws Exception {
        var api = new FakeApi(0, 0, 0);
        api.onServer = new MessageEntity("same-id", "room", "an", "An", "TEXT", "Hello",
                null, null, null, null, null, null, null, null, 1000, 1000L, "SENT", 0, 1_000_000L);
        assertEquals(OutboxDelivery.Status.RETRY, OutboxDelivery.deliver(0, api).status());
        assertEquals(OutboxDelivery.Status.RETRY, OutboxDelivery.deliver(1, api).status());
        var result = OutboxDelivery.deliver(2, api);
        assertEquals("same-id", result.confirmed().clientId());
        assertEquals(OutboxDelivery.Status.SENT, result.status());
        assertEquals(1, api.lookups);
    }

    @Test public void gatewayAndRateLimitResponsesRetryWithSameAttempt() throws Exception {
        for (int status : new int[] {429, 500, 502, 504}) {
            var api = new FakeApi(status, 200);
            assertEquals(OutboxDelivery.Status.RETRY, OutboxDelivery.deliver(0, api).status());
            assertEquals(OutboxDelivery.Status.SENT, OutboxDelivery.deliver(1, api).status());
        }
    }

    @Test public void gatewayErrorAfterFinalCommitChecksForTheMessage() throws Exception {
        var api = new FakeApi(502);
        api.onServer = new MessageEntity("same-id", "room", "an", "An", "TEXT", "Hello",
                null, null, null, null, null, null, null, null, 1000, 1000L, "SENT", 0, 1_000_000L);
        var result = OutboxDelivery.deliver(2, api);
        assertEquals(OutboxDelivery.Status.SENT, result.status());
        assertEquals(api.onServer, result.confirmed());
        assertEquals(1, api.lookups);
    }

    @Test public void rejectionAfterAnAmbiguousAttemptKeepsItsCodeWhileConfirmationIsUnavailable() throws Exception {
        var api = new FakeApi(409);
        api.canRead = false;
        var deferred = OutboxDelivery.deliver(1, api);
        assertEquals(OutboxDelivery.Status.RETRY, deferred.status());
        assertEquals(Integer.valueOf(409), deferred.rejection());

        api.canRead = true;
        var verified = OutboxDelivery.verify(api, deferred.rejection());
        assertEquals(OutboxDelivery.Status.FAILED, verified.status());
        assertEquals(Integer.valueOf(409), verified.rejection());
        assertEquals(1, api.tokenRefreshes.size());
    }

    @Test public void finalRetryDoesNotResubmitWhileConfirmationIsUnavailable() throws Exception {
        var api = new FakeApi(503);
        api.canRead = false;
        assertEquals(OutboxDelivery.Status.RETRY, OutboxDelivery.deliver(2, api).status());
        assertEquals(OutboxDelivery.Status.RETRY, OutboxDelivery.deliver(3, api).status());
        api.canRead = true;
        var result = OutboxDelivery.deliver(4, api);
        assertEquals(OutboxDelivery.Status.FAILED, result.status());
        assertNull(result.confirmed());
        assertEquals(1, api.tokenRefreshes.size());
        assertEquals(3, api.lookups);
    }
}
