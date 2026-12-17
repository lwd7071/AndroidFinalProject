package vn.edu.lwd7071.androidfinalproject.core;

import android.content.Context;
import android.content.SharedPreferences;

/** Manages biometric/device-credential lock state and background timeout rules. */
public final class AppLockManager {
    public static int allowedAuthenticators(int sdkVersion) {
        var biometric = sdkVersion >= android.os.Build.VERSION_CODES.R
                ? androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
                : androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK;
        return biometric | androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL;
    }
    public static final long TIMEOUT_IMMEDIATE_MS = 0L;
    public static final long TIMEOUT_ONE_MINUTE_MS = 60_000L;
    public static final long TIMEOUT_FIVE_MINUTES_MS = 300_000L;

    public interface Store {
        boolean isEnabled();
        void setEnabled(boolean value);
        long timeoutMs();
        void setTimeoutMs(long value);
        long backgroundAtMs();
        void setBackgroundAtMs(long value);
    }

    private final Store store;
    private boolean unlockedInSession;

    public AppLockManager(Store store) {
        this.store = store;
    }

    public static AppLockManager create(Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences("security_app_lock", Context.MODE_PRIVATE);
        return new AppLockManager(new Store() {
            @Override public boolean isEnabled() { return prefs.getBoolean("enabled", false); }
            @Override public void setEnabled(boolean value) { prefs.edit().putBoolean("enabled", value).apply(); }
            @Override public long timeoutMs() { return prefs.getLong("timeout_ms", TIMEOUT_ONE_MINUTE_MS); }
            @Override public void setTimeoutMs(long value) { prefs.edit().putLong("timeout_ms", value).apply(); }
            @Override public long backgroundAtMs() { return prefs.getLong("bg_at_ms", -1L); }
            @Override public void setBackgroundAtMs(long value) { prefs.edit().putLong("bg_at_ms", value).apply(); }
        });
    }

    public boolean isEnabled() {
        return store.isEnabled();
    }

    public void setEnabled(boolean enabled) {
        store.setEnabled(enabled);
        if (!enabled) {
            unlockedInSession = false;
            store.setBackgroundAtMs(-1L);
        }
    }

    public long timeoutMs() {
        return store.timeoutMs();
    }

    public void setTimeoutMs(long timeoutMs) {
        store.setTimeoutMs(Math.max(0L, timeoutMs));
    }

    public void onBackground(long nowMs) {
        if (!store.isEnabled()) return;
        store.setBackgroundAtMs(nowMs);
    }

    public void onUnlocked(long nowMs) {
        unlockedInSession = true;
        store.setBackgroundAtMs(-1L);
    }

    public boolean shouldRequireUnlock(long nowMs) {
        if (!store.isEnabled()) return false;
        if (!unlockedInSession) return true;
        long bgAt = store.backgroundAtMs();
        if (bgAt < 0L) return false;
        long elapsed = nowMs - bgAt;
        if (elapsed >= store.timeoutMs()) {
            unlockedInSession = false;
            return true;
        }
        return false;
    }
}
