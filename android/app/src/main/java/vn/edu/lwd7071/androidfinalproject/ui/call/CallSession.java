package vn.edu.lwd7071.androidfinalproject.ui.call;

import android.os.Handler;
import android.os.Looper;

public final class CallSession {
    private static volatile String activeCallId;

    private CallSession() {}

    static void track(String callId) { activeCallId = callId; }

    static void clear(String callId) {
        if (callId != null && callId.equals(activeCallId)) activeCallId = null;
    }

    public static void endBeforeSignOut(Runnable signOut) {
        String callId = activeCallId;
        if (callId == null) {
            signOut.run();
            return;
        }
        new Thread(() -> {
            try { CallApi.action("end", callId); }
            catch (Exception ignored) {}
            new Handler(Looper.getMainLooper()).post(signOut);
        }, "ConvoEndCallForSignOut").start();
    }
}
