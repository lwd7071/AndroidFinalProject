package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.content.Context;
import android.net.ConnectivityManager;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.espresso.action.GeneralSwipeAction;
import androidx.test.espresso.action.Press;
import androidx.test.espresso.action.Swipe;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.Source;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.ui.MainActivity;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

@RunWith(AndroidJUnit4.class)
public final class ChatUiEmulatorTest {
    private static final String OWNER_EMAIL = "phase2-sync@example.test";
    private static final String PEER_EMAIL = "phase2-peer@example.test";
    private static final String ROOM = "phase2-fixture-room";
    private static final String PASSWORD = "phase2-emulator-only";
    private static final String GROUP_REPLY = "Phase 2 group reply from the second emulator";

    @Test public void readingToTheEndMarksAMessageTallerThanTheChat() throws Exception {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATORS && BuildConfig.PHASE2_LOCAL_API);
        String roomId = "phase2-fixture-long";
        ChatApplication app = ApplicationProvider.getApplicationContext();
        signIn(app, OWNER_EMAIL);
        var db = app.container().database();
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            await("the room with a long message", () -> db.messages().find("long-000") != null);
            onView(withText(roomId)).perform(click());
            await("a message taller than the chat", () -> {
                var oversized = new java.util.concurrent.atomic.AtomicBoolean();
                scenario.onActivity(activity -> {
                    RecyclerView list = activity.findViewById(R.id.chat_messages);
                    if (list == null || list.getChildCount() == 0) return;
                    oversized.set(list.getChildAt(0).getHeight() > list.getHeight());
                    if (oversized.get()) list.scrollBy(0, list.getChildAt(0).getHeight());
                });
                return oversized.get();
            });
            await("long message reaches the read marker", () -> {
                var sync = db.conversations().syncState(roomId);
                return sync != null && "long-000".equals(sync.lastReadClientId());
            });
        } finally {
            signOut(app);
        }
    }

    @Test public void pagesSurviveRecreationAndLiveMessageMovesReadMarker() throws Exception {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATORS && BuildConfig.PHASE2_LOCAL_API);
        ChatApplication app = ApplicationProvider.getApplicationContext();
        FirebaseUser owner = signIn(app, OWNER_EMAIL);
        var db = app.container().database();
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            await("Room catch-up", () -> db.messages().countInConversation(ROOM) >= 101);
            onView(withText(ROOM)).perform(click());
            try {
                await("initial window of 50 messages", () -> snapshot(scenario).count == 50);
            } catch (AssertionError timeout) {
                throw new AssertionError("Expected 50 initial messages, observed " + snapshot(scenario), timeout);
            }
            onView(withText("Fixture message 100")).check(matches(isDisplayed()));

            scroll(scenario, 0);
            await("top of first page", () -> snapshot(scenario).first == 0);
            onView(withId(R.id.chat_messages)).perform(new GeneralSwipeAction(Swipe.SLOW,
                    view -> point(view, .40f), view -> point(view, .52f), Press.FINGER));
            await("expanded window of 100 messages", () -> snapshot(scenario).count == 100);
            Window paged = snapshot(scenario);
            assertTrue("Anchor jumped after loading an older page: " + paged, paged.first >= 40 && paged.first <= 52);
            scroll(scenario, 45);
            await("position in the older page", () -> snapshot(scenario).first == 45);
            String anchor = snapshot(scenario).firstText;
            scenario.recreate();
            try {
                await("window and scroll anchor restored", () -> {
                    var snapshot = snapshot(scenario);
                    return snapshot.count == 100 && anchor.equals(snapshot.firstText);
                });
            } catch (AssertionError timeout) {
                throw new AssertionError("Expected an expanded window anchored at " + anchor
                        + ", observed " + snapshot(scenario), timeout);
            }

            scroll(scenario, 99);
            await("bottom before incoming message", () -> snapshot(scenario).last == 99);
            sendFixtureMessage(owner);
            await("live message arrives in Room", () -> db.messages().find("fixture-live") != null);
            await("read marker advances to the visible live message", () -> {
                var state = db.conversations().syncState(ROOM);
                return state != null && "fixture-live".equals(state.lastReadClientId());
            });
            onView(withText("Fixture live message")).check(matches(isDisplayed()));
        } finally {
            signOut(app);
        }
    }

    @Test public void workerSendsFirstDirectMessageOnceAfterAirplaneMode() throws Exception {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATORS && BuildConfig.PHASE2_LOCAL_API);
        ChatApplication app = ApplicationProvider.getApplicationContext();
        FirebaseUser owner = signIn(app, OWNER_EMAIL);
        var db = app.container().database();
        String airplaneBefore = shell("settings get global airplane_mode_on");
        String wifiBefore = shell("settings get global wifi_on");
        boolean changedNetwork = false;
        String messageId = null;
        String roomId = null;
        try {
            await("fixture contact in Room", () -> !db.contacts().list().isEmpty());
            var peer = db.contacts().list().stream()
                    .map(contact -> contact.user())
                    .filter(user -> "Phase 2 peer".equals(user.displayName()))
                    .findFirst().orElseThrow();
            String[] uids = { owner.getUid(), peer.uid() };
            Arrays.sort(uids);
            String direct = "direct_" + uids[0] + "_" + uids[1];
            roomId = direct;
            var memberships = Tasks.await(app.container().firestore().collection("conversations")
                    .whereArrayContains("participantIds", owner.getUid()).get(Source.SERVER), 15, TimeUnit.SECONDS);
            assertTrue("Fixture must start without a server DIRECT room",
                    memberships.getDocuments().stream().noneMatch(document -> direct.equals(document.getId())));

            try (var scenario = ActivityScenario.launch(MainActivity.class)) {
                await("New message in Inbox", () -> visible(scenario, R.id.inbox_new_message));
                onView(withId(R.id.inbox_new_message)).perform(click());
                await("contacts list", () -> visible(scenario, R.id.recycler_contacts));
                onView(withText("Phase 2 peer")).perform(click());
                await("peer profile", () -> visible(scenario, R.id.button_message));
                onView(withId(R.id.button_message)).perform(click());
                await("compose in the new DIRECT room", () -> visible(scenario, R.id.chat_input)
                        && db.conversations().find(direct) != null);

                changedNetwork = true;
                shell("cmd connectivity airplane-mode enable");
                shell("svc wifi disable");
                await("emulator is offline", () -> !networkAvailable(app));
                String body = "Phase 2 offline message";
                onView(withId(R.id.chat_input)).perform(replaceText(body), closeSoftKeyboard());
                onView(withId(R.id.chat_send)).perform(click());
                await("outbox persists the offline row", () -> !db.messages().pending(owner.getUid()).isEmpty());
                var queued = db.messages().pending(owner.getUid()).get(0);
                assertEquals(direct, queued.conversationId());
                assertEquals(body, queued.text());
                assertEquals(0, queued.retryCount());
                String clientId = queued.clientId();
                messageId = clientId;
                onView(withText(body)).check(matches(isDisplayed()));
                scenario.recreate();
                await("pending message survives recreation", () -> visible(scenario, R.id.chat_messages));
                assertEquals("SENDING", db.messages().find(clientId).status());

                shell("cmd connectivity airplane-mode disable");
                shell("svc wifi enable");
                await("emulator reconnects", () -> networkAvailable(app));
                await("worker delivers with the original clientId", () -> {
                    var row = db.messages().find(clientId);
                    return row != null && "SENT".equals(row.status());
                });
                var parent = app.container().firestore().collection("conversations").document(direct);
                var remoteRoom = awaitServerRead(() -> parent.get(Source.SERVER));
                assertTrue(remoteRoom.exists());
                var names = (java.util.Map<?, ?>) remoteRoom.get("memberNames");
                assertNotNull(names);
                assertEquals("Sync test", names.get(owner.getUid()));
                assertEquals("Phase 2 peer", names.get(peer.uid()));
                var serverRows = awaitServerRead(() -> parent.collection("messages").get(Source.SERVER));
                assertEquals(1, serverRows.size());
                assertEquals(clientId, serverRows.getDocuments().get(0).getId());
            }
            if (twoDevices()) {
                await("group reply from second emulator", 75_000, () -> {
                    var group = db.conversations().find(ROOM);
                    return group != null && GROUP_REPLY.equals(group.lastMessageText()) && group.unreadCount() == 102;
                });
                return;
            }
            signOut(app);
            FirebaseUser recipient = signIn(app, PEER_EMAIL);
            assertEquals(peer.uid(), recipient.getUid());
            String receivedId = messageId;
            String receivedRoom = roomId;
            await("recipient syncs the same message and badge", () -> {
                var row = db.messages().find(receivedId);
                var conversation = db.conversations().find(receivedRoom);
                return row != null && conversation != null && conversation.unreadCount() == 1;
            });
        } finally {
            if (changedNetwork) {
                shell("cmd connectivity airplane-mode " + ("1".equals(airplaneBefore) ? "enable" : "disable"));
                shell("svc wifi " + ("1".equals(wifiBefore) ? "enable" : "disable"));
            }
            signOut(app);
        }
    }

    @Test public void secondEmulatorReceivesDirectAndRepliesInGroup() throws Exception {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATORS && BuildConfig.PHASE2_LOCAL_API && twoDevices());
        ChatApplication app = ApplicationProvider.getApplicationContext();
        FirebaseUser recipient = signIn(app, PEER_EMAIL);
        var db = app.container().database();
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            await("sender contact", () -> !db.contacts().list().isEmpty());
            String[] users = { recipient.getUid(), db.contacts().list().get(0).user().uid() };
            Arrays.sort(users);
            String direct = "direct_" + users[0] + "_" + users[1];
            await("direct message and badge on the second emulator", 75_000, () -> {
                var room = db.conversations().find(direct);
                return room != null && room.unreadCount() == 1 && "Phase 2 offline message".equals(room.lastMessageText());
            });

            onView(withText(ROOM)).perform(click());
            await("group composer", () -> visible(scenario, R.id.chat_input));
            onView(withId(R.id.chat_input)).perform(replaceText(GROUP_REPLY), closeSoftKeyboard());
            onView(withId(R.id.chat_send)).perform(click());
            await("group reply accepted", () -> {
                var room = db.conversations().find(ROOM);
                return room != null && GROUP_REPLY.equals(room.lastMessageText());
            });
            onView(withText(GROUP_REPLY)).check(matches(isDisplayed()));
        } finally {
            signOut(app);
        }
    }

    private static boolean twoDevices() {
        return "true".equals(InstrumentationRegistry.getArguments().getString("phase2TwoDevices"));
    }

    private static void sendFixtureMessage(FirebaseUser user) throws Exception {
        String token = Tasks.await(user.getIdToken(false), 15, TimeUnit.SECONDS).getToken();
        HttpURLConnection request = (HttpURLConnection) new URL("http://10.0.2.2:8089/fixture/incoming").openConnection();
        try {
            request.setRequestMethod("POST");
            request.setRequestProperty("Authorization", "Bearer " + token);
            request.setConnectTimeout(5000);
            request.setReadTimeout(15_000);
            assertEquals(200, request.getResponseCode());
        } finally {
            request.disconnect();
        }
    }

    private static FirebaseUser signIn(ChatApplication app, String email) throws Exception {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            InstrumentationRegistry.getInstrumentation().getUiAutomation().grantRuntimePermission(
                    app.getPackageName(), android.Manifest.permission.POST_NOTIFICATIONS);
        }
        FirebaseUser user = Tasks.await(app.container().auth().signInWithEmailAndPassword(email, PASSWORD),
                20, TimeUnit.SECONDS).getUser();
        assertNotNull(user);
        await("signed-in chat session", () -> app.container().chat().hasSession());
        return user;
    }

    private static void signOut(ChatApplication app) throws Exception {
        CompletableFuture<ApiResult<Void>> result = new CompletableFuture<>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> app.container().accounts().signOut(result::complete));
        assertTrue(result.get(20, TimeUnit.SECONDS) instanceof ApiResult.Success<?>);
    }

    private static boolean networkAvailable(Context context) {
        var connectivity = context.getSystemService(ConnectivityManager.class);
        return connectivity.getActiveNetwork() != null;
    }

    private static <T> T awaitServerRead(Supplier<Task<T>> read) throws Exception {
        long deadline = SystemClock.uptimeMillis() + 35_000;
        Exception lastFailure;
        do {
            try {
                long remaining = deadline - SystemClock.uptimeMillis();
                return Tasks.await(read.get(), Math.max(1, Math.min(remaining, 5_000)), TimeUnit.MILLISECONDS);
            } catch (TimeoutException error) {
                lastFailure = error;
            } catch (ExecutionException error) {
                if (!(error.getCause() instanceof FirebaseFirestoreException firestoreError)
                        || firestoreError.getCode() != FirebaseFirestoreException.Code.UNAVAILABLE) throw error;
                lastFailure = error;
            }
            SystemClock.sleep(250);
        } while (SystemClock.uptimeMillis() < deadline);
        throw new AssertionError("Firestore server read did not recover after reconnect", lastFailure);
    }

    private static String shell(String command) throws IOException {
        try (var input = new ParcelFileDescriptor.AutoCloseInputStream(
                InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand(command));
             var output = new java.io.ByteArrayOutputStream()) {
            byte[] buffer = new byte[1024];
            for (int count; (count = input.read(buffer)) != -1;) output.write(buffer, 0, count);
            return new String(output.toByteArray(), StandardCharsets.UTF_8).trim();
        }
    }

    private record Window(int count, int first, int last, String firstText) {}

    private static boolean visible(ActivityScenario<MainActivity> scenario, int id) {
        var shown = new java.util.concurrent.atomic.AtomicBoolean();
        scenario.onActivity(activity -> {
            var view = activity.findViewById(id);
            shown.set(view != null && view.isShown());
        });
        return shown.get();
    }

    private static Window snapshot(ActivityScenario<MainActivity> scenario) {
        var result = new AtomicReference<>(new Window(0, -1, -1, ""));
        scenario.onActivity(activity -> {
            RecyclerView list = activity.findViewById(R.id.chat_messages);
            if (list == null || !(list.getLayoutManager() instanceof LinearLayoutManager layout)) return;
            int first = layout.findFirstVisibleItemPosition();
            var item = layout.findViewByPosition(first);
            TextView bubble = item == null ? null : item.findViewById(R.id.chat_bubble);
            result.set(new Window(list.getAdapter().getItemCount(), first,
                    layout.findLastCompletelyVisibleItemPosition(), bubble == null ? "" : bubble.getText().toString()));
        });
        return result.get();
    }

    private static void scroll(ActivityScenario<MainActivity> scenario, int index) {
        scenario.onActivity(activity -> {
            RecyclerView list = activity.findViewById(R.id.chat_messages);
            assertNotNull(list);
            if (index == list.getAdapter().getItemCount() - 1) list.scrollToPosition(index);
            else ((LinearLayoutManager) list.getLayoutManager()).scrollToPositionWithOffset(index, 0);
        });
    }

    private static float[] point(View view, float fraction) {
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        return new float[] { location[0] + view.getWidth() / 2f, location[1] + view.getHeight() * fraction };
    }

    private static void await(String label, BooleanSupplier predicate) {
        await(label, 35_000, predicate);
    }

    private static void await(String label, int timeout, BooleanSupplier predicate) {
        long end = SystemClock.uptimeMillis() + timeout;
        do {
            if (predicate.getAsBoolean()) return;
            SystemClock.sleep(50);
        } while (SystemClock.uptimeMillis() < end);
        fail("Timed out waiting for " + label);
    }
}
