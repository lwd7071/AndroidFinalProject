package vn.edu.lwd7071.androidfinalproject.data.repository;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.FieldValue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import java.util.HashMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.Test;
import org.junit.runner.RunWith;

import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.core.AppExecutors;
import vn.edu.lwd7071.androidfinalproject.data.local.ChatDatabase;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ChatSyncState;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.MessageEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.UserEntity;
import vn.edu.lwd7071.androidfinalproject.data.remote.ChatRemote;
import vn.edu.lwd7071.androidfinalproject.data.remote.HttpMessageApi;
import vn.edu.lwd7071.androidfinalproject.data.remote.MessageApi;
import vn.edu.lwd7071.androidfinalproject.data.worker.OutboxQueue;
import vn.edu.lwd7071.androidfinalproject.model.User;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

@RunWith(AndroidJUnit4.class)
public final class ChatSyncEmulatorTest {
    private static final String ROOM = "phase2-fixture-room";
    private static final String OTHER = "phase2-fixture-other";
    private static final String PEER = "phase2-fixture-peer";

    @Test public void anEmptyRemoteGroupHasNoLastMessageTime() throws Exception {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATORS && "true".equals(
                InstrumentationRegistry.getArguments().getString("phase2Fixture")));
        ChatApplication app = ApplicationProvider.getApplicationContext();
        var auth = app.container().auth();
        var firestore = app.container().firestore();
        var owner = ChatRemote.waitFor(auth.signInWithEmailAndPassword("phase2-sync@example.test",
                "phase2-emulator-only")).getUser();
        try {
            String uid = owner.getUid();
            String id = UUID.randomUUID().toString();
            var group = new HashMap<String, Object>();
            group.put("id", id);
            group.put("type", "GROUP");
            group.put("title", "New group");
            group.put("participantIds", Arrays.asList(uid, PEER, "phase2-third-member"));
            group.put("adminIds", Arrays.asList(uid));
            group.put("createdAt", FieldValue.serverTimestamp());
            ChatRemote.waitFor(firestore.collection("conversations").document(id).set(group));

            var header = new ChatRemote(firestore).rooms(uid).stream()
                    .filter(row -> id.equals(row.room().id())).findFirst().get();
            assertEquals(0L, header.room().lastMessageAt());
        } finally {
            auth.signOut();
        }
    }

    @Test public void restoresPendingIdAndStopsItFromCrossingSessions() throws Exception {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATORS && "true".equals(
                InstrumentationRegistry.getArguments().getString("phase2Fixture")));
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        ChatApplication app = ApplicationProvider.getApplicationContext();
        var auth = app.container().auth();
        var account = Tasks.await(auth.signInWithEmailAndPassword("phase2-sync@example.test",
                "phase2-emulator-only"), 15, TimeUnit.SECONDS).getUser();
        assertNotNull(account);
        ChatDatabase db = Room.inMemoryDatabaseBuilder(app, ChatDatabase.class).build();
        var pending = new LinkedBlockingQueue<String>();
        var cancelled = new LinkedBlockingQueue<String>();
        var attempted = new ArrayList<String>();
        var api = new MessageApi() {
            @Override public boolean configured() { return true; }
            @Override public Reply send(String token, MessageEntity row, String peer) {
                assertEquals(PEER, peer);
                assertEquals("Hello", row.text());
                attempted.add(row.clientId());
                return attempted.size() == 1 ? new Reply(503, null) : new Reply(200, 2_000_100L);
            }
        };
        var queue = new OutboxQueue() {
            @Override public void enqueue(String uid, String clientId) {
                assertEquals(account.getUid(), uid);
                assertEquals("SENDING", db.messages().find(clientId).status());
                pending.add(clientId);
            }
            @Override public void cancel(String uid) { cancelled.add(uid); }
        };
        var remote = new ChatRemote(app.container().firestore());
        var executors = new AppExecutors();
        var first = new ChatRepository(auth, remote, db, executors, api, queue);
        var restarted = new ChatRepository(auth, remote, db, executors, api, queue);
        try {
            db.users().upsert(new UserEntity(account.getUid(), null, "0900123456", "Sync test", null, 0));
            String direct = ChatRepository.directId(account.getUid(), PEER);
            db.conversations().insertIfAbsent(new ConversationEntity(direct, "DIRECT", null,
                    null, PEER, null, null, null, 0, null, 0, false));
            CompletableFuture<ApiResult<String>> sent = new CompletableFuture<>();
            instrumentation.runOnMainSync(() -> {
                first.setSession(account);
                first.sendText(direct, " Hello ", sent::complete);
            });
            var saved = sent.get(15, TimeUnit.SECONDS);
            assertTrue(saved instanceof ApiResult.Success<?>);
            String id = ((ApiResult.Success<String>) saved).value();
            assertEquals(id, pending.poll(15, TimeUnit.SECONDS));
            instrumentation.runOnMainSync(() -> first.setSession(null));
            assertEquals(account.getUid(), cancelled.poll(5, TimeUnit.SECONDS));
            first.deliver(account.getUid(), id);
            assertTrue(attempted.isEmpty());

            instrumentation.runOnMainSync(() -> restarted.setSession(account));
            assertEquals(id, pending.poll(15, TimeUnit.SECONDS));
            assertFalse(restarted.deliver("other-uid", id));
            assertTrue(attempted.isEmpty());
            assertTrue(restarted.deliver(account.getUid(), id));
            assertFalse(restarted.deliver(account.getUid(), id));
            assertEquals(Arrays.asList(id, id), attempted);
            assertEquals("SENT", db.messages().find(id).status());
        } finally {
            instrumentation.runOnMainSync(() -> {
                first.setSession(null);
                restarted.setSession(null);
            });
            db.close();
            auth.signOut();
        }
    }

    @Test public void newerListenerRowsDoNotHideGapsAndReadMarkerTracksVisibleMessage() throws Exception {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATORS && "true".equals(
                InstrumentationRegistry.getArguments().getString("phase2Fixture")));
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        ChatApplication app = ApplicationProvider.getApplicationContext();
        var auth = app.container().auth();
        var account = Tasks.await(auth.signInWithEmailAndPassword("phase2-sync@example.test",
                "phase2-emulator-only"), 15, TimeUnit.SECONDS).getUser();
        assertNotNull(account);
        ChatDatabase db = Room.inMemoryDatabaseBuilder(app, ChatDatabase.class).build();
        try {
            db.conversations().insertIfAbsent(new ConversationEntity(ROOM, "GROUP", ROOM,
                    null, null, null, null, null, 0, null, 0, true));
            db.messages().insertIfAbsent(confirmed("m000"));
            db.conversations().upsertSyncState(new ChatSyncState(ROOM, "m000", null, null));
            for (int i = 51; i <= 100; i++) {
                db.messages().insertIfAbsent(confirmed(String.format(Locale.ROOT, "m%03d", i)));
            }

            var repository = new ChatRepository(app, auth, new ChatRemote(app.container().firestore()),
                    db, new AppExecutors(), new HttpMessageApi(""));
            try {
                CompletableFuture<ApiResult<Void>> sync = new CompletableFuture<>();
                instrumentation.runOnMainSync(() -> {
                    repository.setSession(account);
                    repository.syncAll(sync::complete);
                });
                assertTrue(sync.get(40, TimeUnit.SECONDS) instanceof ApiResult.Success<?>);
                for (int i = 0; i <= 100; i++) {
                    assertNotNull(db.messages().find(String.format(Locale.ROOT, "m%03d", i)));
                }
                assertEquals("m100", db.conversations().syncState(ROOM).catchUpClientId());
                assertEquals(101, db.conversations().find(ROOM).unreadCount());
                assertEquals(1, db.conversations().find(OTHER).unreadCount());

                CompletableFuture<ApiResult<Void>> read = new CompletableFuture<>();
                instrumentation.runOnMainSync(() -> repository.markAsRead(ROOM, "m070", read::complete));
                assertTrue(read.get(20, TimeUnit.SECONDS) instanceof ApiResult.Success<?>);
                assertEquals(30, db.conversations().find(ROOM).unreadCount());

                User peer = new User(PEER, null, "0900000001", "Peer", null, 0);
                CompletableFuture<ApiResult<String>> first = new CompletableFuture<>();
                CompletableFuture<ApiResult<String>> second = new CompletableFuture<>();
                instrumentation.runOnMainSync(() -> {
                    repository.getOrCreateDirectConversation(peer, first::complete);
                    repository.getOrCreateDirectConversation(peer, second::complete);
                });
                var saved = first.get(15, TimeUnit.SECONDS);
                assertEquals(saved, second.get(15, TimeUnit.SECONDS));
                assertTrue(saved instanceof ApiResult.Success<?>);
                String direct = ((ApiResult.Success<String>) saved).value();
                assertEquals(PEER, db.conversations().find(direct).peerUserId());
            } finally {
                instrumentation.runOnMainSync(() -> repository.setSession(null));
            }
        } finally {
            db.close();
            auth.signOut();
        }
    }

    private static MessageEntity confirmed(String id) {
        return new MessageEntity(id, ROOM, PEER, "Peer", "TEXT", "Fixture message",
                null, null, null, null, null, null, null, null,
                2_000_000L, 2_000_000L, "SENT", 0, 2_000_000_000L);
    }
}
