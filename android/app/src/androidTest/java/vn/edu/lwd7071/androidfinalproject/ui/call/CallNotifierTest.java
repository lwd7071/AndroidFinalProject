package vn.edu.lwd7071.androidfinalproject.ui.call;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationManager;
import android.os.Build;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.Arrays;
import org.junit.Test;
import org.junit.runner.RunWith;
import vn.edu.lwd7071.androidfinalproject.R;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class CallNotifierTest {
    @Test public void incomingCallOffersAnswerDeclineAndLockScreenIntent() {
        var context = ApplicationProvider.getApplicationContext();
        var manager = context.getSystemService(NotificationManager.class);
        String callId = "call-notifier-test";
        int id = callId.hashCode();
        if (Build.VERSION.SDK_INT >= 33) {
            InstrumentationRegistry.getInstrumentation().getUiAutomation().grantRuntimePermission(
                    context.getPackageName(), Manifest.permission.POST_NOTIFICATIONS);
        }
        try {
            CallNotifier.show(context, callId, "VIDEO");
            Notification notification = Arrays.stream(manager.getActiveNotifications())
                    .filter(item -> item.getId() == id).findFirst().orElseThrow().getNotification();
            assertEquals(Notification.CATEGORY_CALL, notification.category);
            assertNotNull(notification.fullScreenIntent);
            assertEquals(2, notification.actions.length);
            assertEquals(context.getString(R.string.convo_call_decline), notification.actions[0].title.toString());
            assertEquals(context.getString(R.string.convo_call_accept), notification.actions[1].title.toString());
            assertTrue(notification.actions[0].actionIntent.isImmutable());
            assertTrue(notification.actions[1].actionIntent.isImmutable());
        } finally {
            manager.cancel(id);
        }
    }
}
