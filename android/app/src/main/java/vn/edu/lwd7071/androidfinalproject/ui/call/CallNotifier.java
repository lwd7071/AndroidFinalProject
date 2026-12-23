package vn.edu.lwd7071.androidfinalproject.ui.call;

import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import androidx.core.app.NotificationCompat;
import vn.edu.lwd7071.androidfinalproject.R;

public final class CallNotifier {
    private CallNotifier() {}

    public static void show(Context context, String callId, String kind) {
        show(context, callId, kind, null, null, 45_000);
    }

    public static void verifyGroup(Context context, String conversationId, String callId) throws Exception {
        if (callId == null || conversationId == null) return;
        var invite = CallApi.group("groupInvite", conversationId, callId);
        show(context, callId, "VIDEO", conversationId, invite.optString("title"), invite.getLong("remainingMs"));
    }

    private static void show(Context context, String callId, String kind, String group, String title, long remainingMs) {
        if (callId == null) return;
        Class<?> screen = group == null ? CallActivity.class : GroupCallActivity.class;
        var openCall = new Intent(context, screen).putExtra(CallActivity.CALL_ID, callId)
                .putExtra(CallActivity.KIND, kind);
        var answer = new Intent(context, screen).putExtra(CallActivity.CALL_ID, callId)
                .putExtra(CallActivity.KIND, kind).putExtra(CallActivity.ACCEPT, true);
        var decline = new Intent(context, CallActionReceiver.class).putExtra(CallActivity.CALL_ID, callId);
        if (group != null) {
            openCall.putExtra(CallActivity.CONVERSATION_ID, group);
            answer.putExtra(CallActivity.CONVERSATION_ID, group);
            decline.putExtra(CallActivity.CONVERSATION_ID, group);
        }
        int id = callId.hashCode();
        var open = PendingIntent.getActivity(context, id, openCall,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        var accept = PendingIntent.getActivity(context, id + 1, answer,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        var reject = PendingIntent.getBroadcast(context, id, decline,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        var notification = new NotificationCompat.Builder(context, "calls")
                .setSmallIcon(R.drawable.ic_call_phone).setContentTitle(context.getString(
                        group == null ? R.string.convo_incoming_call : R.string.convo_group_video_call))
                .setContentText(title == null || title.isBlank() ? context.getString(R.string.convo_tap_to_answer) : title)
                .setCategory(NotificationCompat.CATEGORY_CALL).setPriority(NotificationCompat.PRIORITY_MAX)
                .setTimeoutAfter(remainingMs)
                .setAutoCancel(false).setOngoing(true)
                .setContentIntent(open).setFullScreenIntent(open, true)
                .addAction(0, context.getString(R.string.convo_call_decline), reject)
                .addAction(0, context.getString(R.string.convo_call_accept), accept).build();
        context.getSystemService(NotificationManager.class).notify(id, notification);
    }
}
