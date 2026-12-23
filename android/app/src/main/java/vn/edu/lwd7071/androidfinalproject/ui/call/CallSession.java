package vn.edu.lwd7071.androidfinalproject.ui.call;

import android.os.Handler;
import android.os.Looper;

public final class CallSession {
    private record Session(String callId, String conversationId) {}
    private static volatile Session active;

    private CallSession() {}

    static void track(String callId) { trackGroup(callId, null); }
    static void trackGroup(String callId, String conversationId) { active = new Session(callId, conversationId); }

    static void clear(String callId) {
        var session = active;
        if (session != null && session.callId().equals(callId)) active = null;
    }

    public static void endBeforeSignOut(Runnable signOut) {
        var session = active;
        if (session == null) {
            signOut.run();
            return;
        }
        new Thread(() -> {
            try {
                if (session.conversationId() == null) CallApi.action("end", session.callId());
                else CallApi.group("groupLeave", session.conversationId(), session.callId());
            }
            catch (Exception ignored) {}
            new Handler(Looper.getMainLooper()).post(signOut);
        }, "ConvoEndCallForSignOut").start();
    }
}
