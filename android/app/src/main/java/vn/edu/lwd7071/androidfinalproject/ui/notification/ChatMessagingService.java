package vn.edu.lwd7071.androidfinalproject.ui.notification;

import android.util.Log;
import androidx.annotation.NonNull;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;

public final class ChatMessagingService extends FirebaseMessagingService {
    @Override public void onNewToken(@NonNull String token) {
        ((ChatApplication) getApplication()).container().registerPushToken(token);
    }

    @Override public void onMessageReceived(@NonNull RemoteMessage message) {
        var data = message.getData();
        try {
            MessageNotifier.receive((ChatApplication) getApplication(), data.get("conversationId"), data.get("clientId"));
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
        } catch (Exception unavailable) {
            Log.d("ChatMessagingService", "Could not verify incoming message");
        }
    }
}
