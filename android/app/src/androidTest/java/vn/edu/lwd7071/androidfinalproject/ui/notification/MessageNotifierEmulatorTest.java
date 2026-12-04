package vn.edu.lwd7071.androidfinalproject.ui.notification;

import android.Manifest;
import android.app.NotificationManager;
import android.os.Build;
import android.os.SystemClock;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.Arrays;
import java.util.function.BooleanSupplier;
import org.junit.Test;
import org.junit.runner.RunWith;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.data.remote.ChatRemote;
import vn.edu.lwd7071.androidfinalproject.ui.MainActivity;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

@RunWith(AndroidJUnit4.class)
public final class MessageNotifierEmulatorTest {
    @Test public void verifiedDuplicateUpdatesOneNotificationAndTapOpensItsConversation() throws Exception {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATORS && !BuildConfig.DEMO_INBOX
                && "true".equals(InstrumentationRegistry.getArguments().getString("phase2Fixture")));
        String room = "phase2-fixture-room";
        String clientId = "m100";
        ChatApplication app = ApplicationProvider.getApplicationContext();
        if (Build.VERSION.SDK_INT >= 33) {
            InstrumentationRegistry.getInstrumentation().getUiAutomation().grantRuntimePermission(
                    app.getPackageName(), Manifest.permission.POST_NOTIFICATIONS);
        }
        var auth = app.container().auth();
        var manager = app.getSystemService(NotificationManager.class);
        var user = ChatRemote.waitFor(auth.signInWithEmailAndPassword("phase2-sync@example.test",
                "phase2-emulator-only")).getUser();
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            await(() -> app.container().chat().hasSession());
            manager.cancel(clientId, 0);
            MessageNotifier.receive(app, room, clientId);
            MessageNotifier.receive(app, room, clientId);
            await(() -> Arrays.stream(manager.getActiveNotifications()).anyMatch(n -> clientId.equals(n.getTag())));
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            var matches = Arrays.stream(manager.getActiveNotifications()).filter(n -> clientId.equals(n.getTag())).toArray();
            assertEquals(1, matches.length);
            var posted = (android.service.notification.StatusBarNotification) matches[0];
            if (Build.VERSION.SDK_INT >= 31) assertTrue(posted.getNotification().contentIntent.isImmutable());
            posted.getNotification().contentIntent.send();
            await(() -> MessageNotifier.foregroundMatches(user.getUid(), room));
            manager.cancel(clientId, 0);
            MessageNotifier.receive(app, room, clientId);
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            assertEquals(0, Arrays.stream(manager.getActiveNotifications()).filter(n -> clientId.equals(n.getTag())).count());
        } finally {
            auth.signOut();
            manager.cancel(clientId, 0);
        }
    }

    private static void await(BooleanSupplier condition) {
        long deadline = SystemClock.elapsedRealtime() + 20_000;
        while (!condition.getAsBoolean() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(100);
        assertTrue(condition.getAsBoolean());
    }
}
