package vn.edu.lwd7071.androidfinalproject.ui.notification;

import androidx.annotation.NonNull;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import timber.log.Timber;

public final class ChatMessagingService extends FirebaseMessagingService {
    @Override public void onNewToken(@NonNull String token) {
        ((ChatApplication) getApplication()).container().refreshPushToken();
    }

    @Override public void onMessageReceived(@NonNull RemoteMessage message) {
        var data = message.getData();
        if ("GROUP_CALL".equals(data.get("type"))) {
            if (vn.edu.lwd7071.androidfinalproject.BuildConfig.GROUP_VIDEO_CALLS) {
                try {
                    vn.edu.lwd7071.androidfinalproject.ui.call.CallNotifier.verifyGroup(
                            this, data.get("conversationId"), data.get("callId"));
                } catch (Exception unavailable) {
                    Timber.tag("ChatMessagingService").d("Could not verify incoming group call");
                }
            }
            return;
        }
        if ("CALL".equals(data.get("type"))) {
            String callId = data.get("callId");
            String uid = com.google.firebase.auth.FirebaseAuth.getInstance().getUid();
            if (callId != null && uid != null) {
                try {
                    var call = com.google.android.gms.tasks.Tasks.await(
                            com.google.firebase.firestore.FirebaseFirestore.getInstance()
                                    .collection("calls").document(callId)
                                    .get(com.google.firebase.firestore.Source.SERVER),
                            5, java.util.concurrent.TimeUnit.SECONDS);
                    var deadline = call.getTimestamp("expiresAt");
                    if (call.exists() && uid.equals(call.getString("recipientUid"))
                            && "RINGING".equals(call.getString("state"))
                            && deadline != null && deadline.toDate().getTime() > System.currentTimeMillis()) {
                        vn.edu.lwd7071.androidfinalproject.ui.call.CallNotifier.show(
                                this, callId, call.getString("kind"));
                    }
                } catch (Exception unavailable) {
                    Timber.tag("ChatMessagingService").d("Could not verify incoming call");
                }
            }
            return;
        }
        try {
            MessageNotifier.receive((ChatApplication) getApplication(), data.get("conversationId"), data.get("clientId"));
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
        } catch (Exception unavailable) {
            Timber.tag("ChatMessagingService").d("Could not verify incoming message");
        }
    }
}
