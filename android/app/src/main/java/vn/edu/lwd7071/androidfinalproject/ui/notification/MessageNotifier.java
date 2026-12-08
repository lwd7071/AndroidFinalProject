package vn.edu.lwd7071.androidfinalproject.ui.notification;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.navigation.NavDeepLinkBuilder;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Source;
import java.util.List;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.PermissionRequester;
import vn.edu.lwd7071.androidfinalproject.data.remote.ChatRemote;
import vn.edu.lwd7071.androidfinalproject.ui.MainActivity;

public final class MessageNotifier {
    private record Foreground(String uid, String conversationId) {}
    private static volatile Foreground foreground;

    private MessageNotifier() {}

    public static void enter(ChatApplication app, String conversationId) {
        String uid = currentUid(app);
        if (uid != null) foreground = new Foreground(uid, conversationId);
    }

    public static void leave(String conversationId) {
        Foreground open = foreground;
        if (open != null && open.conversationId().equals(conversationId)) foreground = null;
    }

    static boolean foregroundMatches(String uid, String conversationId) {
        Foreground open = foreground;
        return open != null && uid.equals(open.uid()) && conversationId.equals(open.conversationId());
    }

    static String currentUid(ChatApplication app) {
        if (BuildConfig.DEMO_INBOX || !app.container().isFirebaseConfigured()) return null;
        var user = app.container().auth().getCurrentUser();
        return user == null ? null : user.getUid();
    }

    static boolean isDocumentId(String id) {
        return id != null && !id.trim().isEmpty() && id.length() <= 300 && !id.contains("/")
                && !id.equals(".") && !id.equals("..");
    }

    static boolean canRead(ChatApplication app, String uid, String conversationId) throws Exception {
        if (!uid.equals(currentUid(app)) || !isDocumentId(conversationId)) return false;
        var doc = ChatRemote.waitFor(app.container().firestore().collection("conversations")
                .document(conversationId).get(Source.SERVER));
        return doc.get("participantIds") instanceof List<?> members && members.contains(uid)
                && uid.equals(currentUid(app));
    }

    static boolean shouldPost(String uid, String senderUid, String conversationId, boolean allowed,
            String activeUid, String activeConversation) {
        return allowed && uid != null && senderUid != null && !uid.equals(senderUid)
                && !(uid.equals(activeUid) && conversationId.equals(activeConversation));
    }

    static PendingIntent openConversation(ChatApplication app, String uid, String conversationId) {
        var args = new MessageNotificationFragmentArgs.Builder(conversationId, uid).build();
        var stack = new NavDeepLinkBuilder(app).setComponentName(MainActivity.class)
                .setGraph(R.navigation.main_nav).setDestination(R.id.messageNotificationFragment, args.toBundle())
                .createTaskStackBuilder();
        stack.editIntentAt(stack.getIntentCount() - 1).setData(new android.net.Uri.Builder()
                .scheme("chat-notification").appendPath(uid).appendPath(conversationId).build());
        return stack.getPendingIntent(0, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @SuppressLint("MissingPermission")
    static void receive(ChatApplication app, String conversationId, String clientId) throws Exception {
        if (!isDocumentId(conversationId) || !isDocumentId(clientId)) return;
        String uid = currentUid(app);
        if (uid == null || !notificationsAllowed(app)) return;
        // Firestore permits this direct server read only for members of the parent conversation.
        DocumentSnapshot message = new ChatRemote(app.container().firestore()).cursor(conversationId, clientId);
        if (message == null || message.get("unsentAt") != null || "SYSTEM".equals(message.getString("type"))) return;
        var preference = ChatRemote.waitFor(app.container().firestore().collection("users").document(uid)
                .collection("conversationPrefs").document(conversationId).get(Source.SERVER));
        Long muted = preference.getLong("muteUntilMs");
        if (muted != null && (muted == -1 || muted > System.currentTimeMillis())) return;
        String sender = message.get("senderId") instanceof String value ? value : null;
        app.container().executors().mainThread().execute(() -> {
            Foreground open = foreground;
            if (!uid.equals(currentUid(app)) || !shouldPost(uid, sender, conversationId,
                    notificationsAllowed(app), open == null ? null : open.uid(),
                    open == null ? null : open.conversationId())) return;
            var notification = new NotificationCompat.Builder(app, "messages")
                    .setSmallIcon(R.drawable.ic_inbox).setContentTitle(app.getString(R.string.notification_new_message))
                    .setContentIntent(openConversation(app, uid, conversationId))
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setAutoCancel(true).build();
            app.getSystemService(NotificationManager.class).notify(clientId, 0, notification);
        });
    }

    private static boolean notificationsAllowed(ChatApplication app) {
        return app.getSystemService(NotificationManager.class).areNotificationsEnabled()
                && (Build.VERSION.SDK_INT < 33 || PermissionRequester.hasPermission(app, Manifest.permission.POST_NOTIFICATIONS));
    }
}
