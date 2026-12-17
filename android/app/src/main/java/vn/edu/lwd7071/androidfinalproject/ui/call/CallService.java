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
        var open = new Intent(this, CallActivity.class).putExtra(CallActivity.CALL_ID, callId);
        var action = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notice = new NotificationCompat.Builder(this, "calls")
                .setSmallIcon(R.drawable.ic_call_phone).setContentTitle(getString(R.string.convo_incoming_call))
                .setContentText(getString(R.string.convo_call_in_progress)).setContentIntent(action).setOngoing(true).build();
        int serviceType = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
        if (intent != null && "VIDEO".equals(intent.getStringExtra(CallActivity.KIND))) {
            serviceType |= ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA;
        }
        if (android.os.Build.VERSION.SDK_INT >= 29) startForeground(201, notice, serviceType);
        else startForeground(201, notice);
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Nullable @Override public IBinder onBind(Intent intent) { return null; }
}
