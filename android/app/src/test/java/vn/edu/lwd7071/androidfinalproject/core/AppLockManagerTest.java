package vn.edu.lwd7071.androidfinalproject.core;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class AppLockManagerTest {
    private static final class InMemoryStore implements AppLockManager.Store {
        private boolean enabled;
        private long timeoutMs;
        private long backgroundAtMs = -1L;

        @Override public boolean isEnabled() { return enabled; }
        @Override public void setEnabled(boolean value) { enabled = value; }
        @Override public long timeoutMs() { return timeoutMs; }
        @Override public void setTimeoutMs(long value) { timeoutMs = value; }
        @Override public long backgroundAtMs() { return backgroundAtMs; }
        @Override public void setBackgroundAtMs(long value) { backgroundAtMs = value; }
    }

    @Test
    public void disabledLockNeverRequiresUnlock() {
        var manager = new AppLockManager(new InMemoryStore());
        manager.onBackground(1_000L);
        assertFalse(manager.shouldRequireUnlock(100_000L));
    }

    @Test
    public void enabledLockRespectsTimeoutAndUnlockReset() {
        var manager = new AppLockManager(new InMemoryStore());
        manager.setEnabled(true);
        manager.setTimeoutMs(60_000L);

        // First launch requires unlock when enabled.
        assertTrue(manager.shouldRequireUnlock(1_000L));
        manager.onUnlocked(1_000L);
        assertFalse(manager.shouldRequireUnlock(1_500L));

        // Returning within timeout stays unlocked.
        manager.onBackground(10_000L);
        assertFalse(manager.shouldRequireUnlock(40_000L));

        // Returning after timeout requires unlock again.
        assertTrue(manager.shouldRequireUnlock(70_001L));
        manager.onUnlocked(70_001L);
        assertFalse(manager.shouldRequireUnlock(70_500L));
    }

    @Test
    public void immediateTimeoutLocksOnAnyBackgroundReturn() {
        var manager = new AppLockManager(new InMemoryStore());
        manager.setEnabled(true);
        manager.setTimeoutMs(0L);
        manager.onUnlocked(1_000L);

        manager.onBackground(2_000L);
        assertTrue(manager.shouldRequireUnlock(2_001L));
    }
}
