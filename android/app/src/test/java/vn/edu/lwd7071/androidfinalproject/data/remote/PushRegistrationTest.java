package vn.edu.lwd7071.androidfinalproject.data.remote;

import org.junit.Test;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import static org.junit.Assert.*;

public final class PushRegistrationTest {
    @Test public void loginAndRefreshUpdateOnlyCurrentInstallationOwner() {
        var fake = new Fake();
        var registration = new PushRegistration(fake);
        registration.setOwner("alice");
        fake.token.accept("first");
        registration.refresh();
        fake.token.accept("refreshed");
        assertEquals(List.of("alice:first", "alice:refreshed"), fake.writes);
        assertNull(fake.revoke);
    }

    @Test public void delayedTokenCannotPublishAfterSignOutOrUnderAnotherUid() {
        var fake = new Fake();
        var registration = new PushRegistration(fake);
        registration.setOwner("alice");
        registration.setOwner(null);
        registration.setOwner("bob");
        fake.token.accept("stale callback");
        fake.token.accept("current");
        assertEquals(List.of("bob:current"), fake.writes);
    }

    @Test public void offlineSwitchRetriesRevocationBeforePublishingToAnotherAccount() {
        var fake = new Fake();
        fake.previous = "alice";
        var registration = new PushRegistration(fake);
        registration.setOwner("bob");
        fake.revoke.accept(false);
        assertNull(fake.token);
        assertEquals("alice", fake.previous);
        fake.retries.remove().run();
        fake.revoke.accept(true);
        fake.token.accept("replacement");
        assertEquals(List.of("bob:replacement"), fake.writes);
        assertEquals("bob", fake.previous);
    }

    @Test public void scheduledRetryDoesNotReregisterAfterSignOut() {
        var fake = new Fake();
        var registration = new PushRegistration(fake);
        registration.setOwner("alice");
        fake.token.accept(null);
        registration.setOwner(null);
        fake.token = null;
        fake.retries.remove().run();
        assertNull(fake.token);
        assertTrue(fake.writes.isEmpty());
    }

    @Test public void offlineLogoutRevokesOnRetryEvenWithoutAnotherLogin() {
        var fake = new Fake();
        fake.previous = "alice";
        var registration = new PushRegistration(fake);
        registration.signedOut();
        fake.revoke.accept(false);
        fake.retries.remove().run();
        fake.revoke.accept(true);
        assertNull(fake.previous);
        assertNull(fake.token);
        assertTrue(fake.writes.isEmpty());
    }

    private static final class Fake implements PushRegistration.Gateway {
        String previous;
        Consumer<String> token;
        Consumer<Boolean> revoke;
        final List<String> writes = new ArrayList<>();
        final ArrayDeque<Runnable> retries = new ArrayDeque<>();
        @Override public String previousOwner() { return previous; }
        @Override public void rememberOwner(String uid) { previous = uid; }
        @Override public void revokeToken(Consumer<Boolean> done) { revoke = done; }
        @Override public void getToken(Consumer<String> done) { token = done; }
        @Override public void publish(String uid, String token, Consumer<Boolean> done) {
            writes.add(uid + ":" + token);
            done.accept(true);
        }
        @Override public void retry(Runnable action) { retries.add(action); }
    }
}
