package vn.edu.lwd7071.androidfinalproject.data.repository;

import android.net.Uri;
import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.gms.tasks.Tasks;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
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
import vn.edu.lwd7071.androidfinalproject.data.local.ChatAttachmentFile;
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

import static org.junit.Assert.assertArrayEquals;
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

    @Test public void privateReadMarkerSurvivesAccountCacheClear() throws Exception {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATORS && "true".equals(
                InstrumentationRegistry.getArguments().getString("phase2Fixture")));
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        ChatApplication app = ApplicationProvider.getApplicationContext();
        var auth = app.container().auth();
        var account = Tasks.await(auth.signInWithEmailAndPassword("phase2-sync@example.test",
                "phase2-emulator-only"), 15, TimeUnit.SECONDS).getUser();
        assertNotNull(account);
        ChatDatabase db = Room.inMemoryDatabaseBuilder(app, ChatDatabase.class).build();
        String preferencesName = "private-read-test-" + UUID.randomUUID();
        var markers = app.getSharedPreferences(preferencesName, Context.MODE_PRIVATE);
        var remote = new ChatRemote(app.container().firestore());
        var executors = new AppExecutors();
        var queue = new OutboxQueue() {
            @Override public void enqueue(String uid, String id) {}
            @Override public void cancel(String uid) {}
        };
        var first = new ChatRepository(auth, remote, db, executors, new HttpMessageApi(""), queue, markers);
        var second = new ChatRepository(auth, remote, db, executors, new HttpMessageApi(""), queue, markers);
        try {
            CompletableFuture<ApiResult<Void>> initial = new CompletableFuture<>();
            instrumentation.runOnMainSync(() -> {
                first.setSession(account);
                first.syncAll(initial::complete);
            });
            assertTrue(initial.get(40, TimeUnit.SECONDS) instanceof ApiResult.Success<?>);
            first.setSendReadReceipts(false);
            CompletableFuture<ApiResult<Void>> read = new CompletableFuture<>();
            instrumentation.runOnMainSync(() -> first.markAsRead(ROOM, "m100", read::complete));
            assertTrue(read.get(20, TimeUnit.SECONDS) instanceof ApiResult.Success<?>);
            assertEquals("m100", db.conversations().syncState(ROOM).lastReadClientId());
            assertEquals(0, db.conversations().find(ROOM).unreadCount());

            instrumentation.runOnMainSync(() -> first.setSession(null));
            CompletableFuture.runAsync(() -> {}, executors.diskIO()).get(15, TimeUnit.SECONDS);
            db.clearAllTables();
            CompletableFuture<ApiResult<Void>> restored = new CompletableFuture<>();
            instrumentation.runOnMainSync(() -> {
                second.setSession(account);
                second.syncAll(restored::complete);
            });
            assertTrue(restored.get(40, TimeUnit.SECONDS) instanceof ApiResult.Success<?>);
            assertEquals("m100", db.conversations().syncState(ROOM).lastReadClientId());
            assertEquals(0, db.conversations().find(ROOM).unreadCount());
            assertEquals(Long.valueOf(db.conversations().syncState(ROOM).lastReadMicros() / 1000),
                    db.conversations().find(ROOM).myLastReadAt());
        } finally {
            instrumentation.runOnMainSync(() -> {
                first.setSession(null);
                second.setSession(null);
            });
            db.close();
            app.deleteSharedPreferences(preferencesName);
            auth.signOut();
        }
    }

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
            String id = "phase2-fixture-empty";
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
            CompletableFuture.runAsync(() -> {}, executors.diskIO()).get(15, TimeUnit.SECONDS);
            db.close();
            auth.signOut();
        }
    }

    @Test public void offlineAttachmentsResumeAfterRoomReopensAndCleanUpAfterAcknowledgement() throws Exception {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATORS
                && "true".equals(InstrumentationRegistry.getArguments().getString("phase2Fixture")));
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        ChatApplication app = ApplicationProvider.getApplicationContext();
        var auth = app.container().auth();
        var account = Tasks.await(auth.signInWithEmailAndPassword("phase2-sync@example.test",
                "phase2-emulator-only"), 15, TimeUnit.SECONDS).getUser();
        assertNotNull(account);
        String uid = account.getUid();
        String direct = ChatRepository.directId(uid, PEER);
        String databaseName = "media-outbox-" + UUID.randomUUID();
        var queued = new LinkedBlockingQueue<String>();
        var contents = new LinkedHashMap<String, byte[]>();
        contents.put("IMAGE", Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jCgkAAAAASUVORK5CYII="));
        contents.put("FILE", "Offline attachment".getBytes(StandardCharsets.UTF_8));
        var savedByType = new LinkedHashMap<String, MessageEntity>();
        var attempts = new HashMap<String, Integer>();
        var remote = new ChatRemote(app.container().firestore());
        var executors = new AppExecutors();
        var queue = new OutboxQueue() {
            @Override public void enqueue(String owner, String clientId) {
                assertEquals(uid, owner);
                queued.add(clientId);
            }
            @Override public void cancel(String owner) {}
        };
        var api = new MessageApi() {
            @Override public boolean configured() { return true; }
            @Override public Reply send(String token, MessageEntity row, String peer) throws IOException {
                MessageEntity staged = savedByType.get(row.type());
                assertEquals(PEER, peer);
                assertEquals(staged.clientId(), row.clientId());
                assertEquals(staged.localMediaPath(), row.localMediaPath());
                assertArrayEquals(contents.get(row.type()), Files.readAllBytes(new File(row.localMediaPath()).toPath()));
                int count = attempts.merge(row.clientId(), 1, Integer::sum);
                return count == 1 ? new Reply(503, null) : new Reply(200, 2_000_100L);
            }
        };

        try {
            var before = Room.databaseBuilder(app, ChatDatabase.class, databaseName).build();
            var first = new ChatRepository(auth, remote, before, executors, api, queue);
            try {
                before.users().upsert(new UserEntity(uid, null, "0900123456", "Sync test", null, 0));
                before.conversations().insertIfAbsent(new ConversationEntity(direct, "DIRECT", null,
                        null, PEER, null, null, null, 0, null, 0, false));
                instrumentation.runOnMainSync(() -> first.setSession(account));
                // Hold the work in the queue as WorkManager does while the device is offline.
                for (var attachment : contents.entrySet()) {
                    File source = File.createTempFile("outbox-", ".fixture", app.getCacheDir());
                    try {
                        Files.write(source.toPath(), attachment.getValue());
                        CompletableFuture<ApiResult<String>> result = new CompletableFuture<>();
                        instrumentation.runOnMainSync(() -> first.sendAttachment(app, direct, Uri.fromFile(source),
                                attachment.getKey(), null, result::complete));
                        var saved = result.get(15, TimeUnit.SECONDS);
                        assertTrue(saved instanceof ApiResult.Success<?>);
                        String id = ((ApiResult.Success<String>) saved).value();
                        assertEquals(id, queued.poll(15, TimeUnit.SECONDS));
                        MessageEntity pending = before.messages().find(id);
                        assertEquals("SENDING", pending.status());
                        assertEquals(attachment.getKey(), pending.type());
                        assertEquals(Long.valueOf(attachment.getValue().length), pending.fileSize());
                        savedByType.put(pending.type(), pending);
                    } finally {
                        Files.deleteIfExists(source.toPath());
                    }
                }
                assertTrue(attempts.isEmpty());
                for (MessageEntity row : savedByType.values()) {
                    assertTrue(first.deliver(uid, row.clientId()));
                    assertEquals("SENDING", before.messages().find(row.clientId()).status());
                    assertTrue(new File(row.localMediaPath()).isFile());
                }
            } finally {
                instrumentation.runOnMainSync(() -> first.setSession(null));
                // Let any in-flight Room write finish before recreating the database connection.
                CompletableFuture.runAsync(() -> {}, executors.diskIO()).get(15, TimeUnit.SECONDS);
                before.close();
            }

            var after = Room.databaseBuilder(app, ChatDatabase.class, databaseName).build();
            var restarted = new ChatRepository(auth, remote, after, executors, api, queue);
            try {
                for (MessageEntity saved : savedByType.values()) {
                    var persisted = after.messages().find(saved.clientId());
                    assertNotNull(persisted);
                    assertEquals(saved.localMediaPath(), persisted.localMediaPath());
                }
                instrumentation.runOnMainSync(() -> restarted.setSession(account));
                for (int i = 0; i < contents.size(); i++) {
                    String id = queued.poll(15, TimeUnit.SECONDS);
                    assertNotNull(id);
                    MessageEntity row = after.messages().find(id);
                    assertEquals("SENDING", row.status());
                    assertEquals(1, row.retryCount());
                    assertFalse(restarted.deliver(uid, id));
                    assertEquals("SENT", after.messages().find(id).status());
                    assertFalse(new File(row.localMediaPath()).exists());
                    assertFalse(restarted.deliver(uid, id));
                    assertEquals(Integer.valueOf(2), attempts.get(id));
                }
                assertEquals(contents.size(), after.messages().countInConversation(direct));
            } finally {
                instrumentation.runOnMainSync(() -> restarted.setSession(null));
                CompletableFuture.runAsync(() -> {}, executors.diskIO()).get(15, TimeUnit.SECONDS);
                after.close();
            }
        } finally {
            for (MessageEntity row : savedByType.values()) ChatAttachmentFile.discard(row.localMediaPath());
            app.deleteDatabase(databaseName);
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
        String preferencesName = "read-gap-test-" + UUID.randomUUID();
        try {
            db.conversations().insertIfAbsent(new ConversationEntity(ROOM, "GROUP", ROOM,
                    null, null, null, null, null, 0, null, 0, true));
            db.messages().insertIfAbsent(confirmed("m000"));
            db.conversations().upsertSyncState(new ChatSyncState(ROOM, "m000", null, null));
            for (int i = 51; i <= 100; i++) {
                db.messages().insertIfAbsent(confirmed(String.format(Locale.ROOT, "m%03d", i)));
            }

            var queue = new OutboxQueue() {
                @Override public void enqueue(String uid, String id) {}
                @Override public void cancel(String uid) {}
            };
            var executors = new AppExecutors();
            var repository = new ChatRepository(auth, new ChatRemote(app.container().firestore()),
                    db, executors, new HttpMessageApi(""), queue,
                    app.getSharedPreferences(preferencesName, Context.MODE_PRIVATE));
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

                repository.setSendReadReceipts(false);
                CompletableFuture<ApiResult<Void>> read = new CompletableFuture<>();
                instrumentation.runOnMainSync(() -> repository.markAsRead(ROOM, "m070", read::complete));
                assertTrue(read.get(20, TimeUnit.SECONDS) instanceof ApiResult.Success<?>);
                assertEquals(30, db.conversations().find(ROOM).unreadCount());
                ChatSyncState localRead = db.conversations().syncState(ROOM);
                assertEquals("m070", localRead.lastReadClientId());
                assertEquals(Long.valueOf(localRead.lastReadMicros() / 1000),
                        db.conversations().find(ROOM).myLastReadAt());

                CompletableFuture<ApiResult<Void>> resync = new CompletableFuture<>();
                instrumentation.runOnMainSync(() -> repository.syncAll(resync::complete));
                assertTrue(resync.get(40, TimeUnit.SECONDS) instanceof ApiResult.Success<?>);
                assertEquals("m070", db.conversations().syncState(ROOM).lastReadClientId());
                assertEquals(30, db.conversations().find(ROOM).unreadCount());
                assertEquals(Long.valueOf(localRead.lastReadMicros() / 1000),
                        db.conversations().find(ROOM).myLastReadAt());

                repository.setSendReadReceipts(true);
                CompletableFuture<ApiResult<Void>> remoteRead = new CompletableFuture<>();
                instrumentation.runOnMainSync(() -> repository.markAsRead(ROOM, "m080", remoteRead::complete));
                assertTrue(remoteRead.get(20, TimeUnit.SECONDS) instanceof ApiResult.Success<?>);
                db.conversations().upsertSyncState(localRead);
                CompletableFuture<ApiResult<Void>> remoteAheadSync = new CompletableFuture<>();
                instrumentation.runOnMainSync(() -> repository.syncAll(remoteAheadSync::complete));
                assertTrue(remoteAheadSync.get(40, TimeUnit.SECONDS) instanceof ApiResult.Success<?>);
                assertEquals("m080", db.conversations().syncState(ROOM).lastReadClientId());
                assertEquals(20, db.conversations().find(ROOM).unreadCount());
                assertEquals(Long.valueOf(db.conversations().syncState(ROOM).lastReadMicros() / 1000),
                        db.conversations().find(ROOM).myLastReadAt());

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
                CompletableFuture.runAsync(() -> {}, executors.diskIO()).get(15, TimeUnit.SECONDS);
            }
        } finally {
            db.close();
            app.deleteSharedPreferences(preferencesName);
            auth.signOut();
        }
    }

    private static MessageEntity confirmed(String id) {
        return new MessageEntity(id, ROOM, PEER, "Peer", "TEXT", "Fixture message",
                null, null, null, null, null, null, null, null,
                2_000_000L, 2_000_000L, "SENT", 0, 2_000_000_000L);
    }
}
