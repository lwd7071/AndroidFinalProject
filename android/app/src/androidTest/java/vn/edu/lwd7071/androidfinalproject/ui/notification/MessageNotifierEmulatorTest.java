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


    @Test public void staleNotificationAfterSignOutOpensLogin() throws Exception {
        verifyStaleNotification("phase2-fixture-room", "m100", R.id.loginFragment, (app, uid) ->
                signOut(app));
    }

    @Test public void staleNotificationAfterAccountSwitchOpensInbox() throws Exception {
        verifyStaleNotification("phase2-fixture-room", "m100", R.id.inboxFragment, (app, uid) -> {
            signOut(app);
            signIn(app, "phase2-peer@example.test");
        });
    }

    @Test public void staleNotificationAfterLosingRoomAccessOpensInbox() throws Exception {
        verifyStaleNotification("phase2-notification-revoked", "notice-000", R.id.inboxFragment, (app, uid) -> {
            String room = "phase2-notification-revoked";
            var firestore = app.container().firestore();
            var before = ChatRemote.waitFor(firestore.collection("conversations").document(room)
                    .get(com.google.firebase.firestore.Source.SERVER));
            var ids = new org.json.JSONArray();
            for (var id : (java.util.List<?>) before.get("participantIds")) {
                if (!uid.equals(id)) ids.put(new org.json.JSONObject().put("stringValue", id));
            }
            // Only the local emulator admin can seed membership changes without going through Vercel.
            var url = new java.net.URL("http://10.0.2.2:8080/v1/projects/demo-android-final-project/"
                    + "databases/(default)/documents/conversations/" + room + "?updateMask.fieldPaths=participantIds");
            var connection = (java.net.HttpURLConnection) url.openConnection();
            try {
                connection.setRequestMethod("PATCH");
                connection.setConnectTimeout(5_000);
                connection.setReadTimeout(5_000);
                connection.setDoOutput(true);
                connection.setRequestProperty("Authorization", "Bearer owner");
                connection.setRequestProperty("Content-Type", "application/json");
                var values = new org.json.JSONObject().put("values", ids);
                var fields = new org.json.JSONObject().put("participantIds",
                        new org.json.JSONObject().put("arrayValue", values));
                try (var stream = connection.getOutputStream()) {
                    stream.write(new org.json.JSONObject().put("fields", fields).toString()
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
                assertEquals(200, connection.getResponseCode());
            } finally {
                connection.disconnect();
            }
        });
    }

    private interface SessionChange {
        void apply(ChatApplication app, String uid) throws Exception;
    }

    private static void verifyStaleNotification(String room, String clientId, int destination,
            SessionChange change) throws Exception {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATORS && !BuildConfig.DEMO_INBOX
                && "true".equals(InstrumentationRegistry.getArguments().getString("phase2Fixture")));
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        ChatApplication app = ApplicationProvider.getApplicationContext();
        var manager = app.getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.getUiAutomation().grantRuntimePermission(
                    app.getPackageName(), Manifest.permission.POST_NOTIFICATIONS);
        }
        signOut(app);
        String uid = signIn(app, "phase2-sync@example.test");
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            await(() -> currentDestination(null) == R.id.inboxFragment);
            manager.cancel(clientId, 0);
            MessageNotifier.receive(app, room, clientId);
            await(() -> Arrays.stream(manager.getActiveNotifications()).anyMatch(n -> clientId.equals(n.getTag())));
            var intent = Arrays.stream(manager.getActiveNotifications())
                    .filter(n -> clientId.equals(n.getTag())).findFirst().orElseThrow()
                    .getNotification().contentIntent;
            change.apply(app, uid);
            await(() -> currentDestination(null) == destination);
            intent.send();
            await(() -> currentDestination(room) == destination);
            assertTrue(!MessageNotifier.foregroundMatches(uid, room));
            String current = MessageNotifier.currentUid(app);
            assertTrue(current == null || !MessageNotifier.foregroundMatches(current, room));
        } finally {
            manager.cancel(clientId, 0);
            signOut(app);
        }
    }

    private static void signOut(ChatApplication app) throws Exception {
        var completed = new java.util.concurrent.ArrayBlockingQueue<Boolean>(1);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                app.container().accounts().signOut(result -> completed.offer(
                        result instanceof vn.edu.lwd7071.androidfinalproject.core.ApiResult.Success<?>)));
        assertEquals(Boolean.TRUE, completed.poll(20, java.util.concurrent.TimeUnit.SECONDS));
    }

    private static String signIn(ChatApplication app, String email) throws Exception {
        return ChatRemote.waitFor(app.container().auth().signInWithEmailAndPassword(email,
                "phase2-emulator-only")).getUser().getUid();
    }

    private static int currentDestination(String room) {
        var result = new java.util.concurrent.atomic.AtomicInteger();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            var lifecycle = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance();
            for (var activity : lifecycle.getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)) {
                if (!(activity instanceof MainActivity main)) continue;
                if (room != null) {
                    var data = main.getIntent().getData();
                    if (data == null || !"chat-notification".equals(data.getScheme())
                            || !room.equals(data.getLastPathSegment())) continue;
                }
                var host = (androidx.navigation.fragment.NavHostFragment)
                        main.getSupportFragmentManager().findFragmentById(R.id.nav_host);
                if (host != null && host.getNavController().getCurrentDestination() != null) {
                    result.set(host.getNavController().getCurrentDestination().getId());
                }
            }
        });
        return result.get();
    }


    private static void await(BooleanSupplier condition) {
        long deadline = SystemClock.elapsedRealtime() + 20_000;
        while (!condition.getAsBoolean() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(100);
        assertTrue(condition.getAsBoolean());
    }
}
