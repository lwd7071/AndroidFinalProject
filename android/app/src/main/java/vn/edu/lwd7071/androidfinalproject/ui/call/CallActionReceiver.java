package vn.edu.lwd7071.androidfinalproject.ui.call;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import java.util.concurrent.Executors;

public final class CallActionReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        String callId = intent.getStringExtra(CallActivity.CALL_ID);
        if (callId == null) return;
        context.getSystemService(NotificationManager.class).cancel(callId.hashCode());
        var pending = goAsync();
        Executors.newSingleThreadExecutor().execute(() -> {
            try { CallApi.action("decline", callId); }
            catch (Exception ignored) {}
            finally { pending.finish(); }
        });
    }
}
