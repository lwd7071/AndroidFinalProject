package vn.edu.lwd7071.androidfinalproject.ui.call;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import vn.edu.lwd7071.androidfinalproject.R;

public final class CallService extends Service {
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String callId = intent == null ? null : intent.getStringExtra(CallActivity.CALL_ID);
        String group = intent == null ? null : intent.getStringExtra(CallActivity.CONVERSATION_ID);
        String kind = intent == null ? null : intent.getStringExtra(CallActivity.KIND);
        var open = new Intent(this, group != null ? GroupCallActivity.class : CallActivity.class)
                .putExtra(CallActivity.CALL_ID, callId).putExtra(CallActivity.KIND, kind);
        if (group != null) open.putExtra(CallActivity.CONVERSATION_ID, group)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        var action = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notice = new NotificationCompat.Builder(this, "calls")
                .setSmallIcon(R.drawable.ic_call_phone).setContentTitle(getString(R.string.convo_incoming_call))
                .setContentText(getString(R.string.convo_call_in_progress)).setContentIntent(action).setOngoing(true).build();
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            int serviceType = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
            if ("VIDEO".equals(kind)) {
                serviceType |= ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA;
            }
            startForeground(201, notice, serviceType);
        } else {
            startForeground(201, notice);
        }
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Nullable @Override public IBinder onBind(Intent intent) { return null; }
}
