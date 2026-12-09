package vn.edu.lwd7071.androidfinalproject.data.local;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import vn.edu.lwd7071.androidfinalproject.data.local.dao.MessageDao.ChatRow;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ContactEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.MessageEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.UserEntity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class ChatDatabaseTest {
    private ChatDatabase db;

    @Before
    public void setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),
                ChatDatabase.class).build();
    }

    @After
    public void close() {
        db.close();
    }

    @Test
    public void joinsCachedContactsAndClearsDataAtSessionBoundary() {
        db.users().upsert(new UserEntity("peer", "private@example.com", "0901234567",
                "Bao", null, 8));
        db.contacts().upsert(new ContactEntity("peer", 10));
        db.users().upsert(new UserEntity("peer", "private@example.com", "0912345678",
                "Bảo", null, 11));

        var row = db.contacts().list().get(0);
        assertEquals("Bảo", row.user().displayName());
        assertEquals("0912345678", row.user().phone());
        assertEquals(10, row.addedAt());
        assertNull(row.user().email());

        db.clearAllTables();
        assertNull(db.users().find("peer"));
        assertTrue(db.contacts().list().isEmpty());
    }

    @Test
    public void duplicateClientIdDoesNotReplaceStoredMessageAndRoomDeleteCascades() {
        db.conversations().insertIfAbsent(new ConversationEntity("direct_a_b", "DIRECT", null,
                null, "b", null, null, null, 0, null, 0, false));
        MessageEntity message = new MessageEntity("client", "direct_a_b", "a", "An", "TEXT",
                "Xin chào", null, null, null, null, null, null, null, null, 1, null, "SENDING", 0);
        db.messages().insertIfAbsent(message);
        assertEquals(-1, db.messages().insertIfAbsent(message));
        assertNotNull(db.messages().find("client"));

        db.conversations().delete("direct_a_b");
        assertNull(db.messages().find("client"));
    }

    @Test
    public void messageDaoOrdersMessagesAndPreservesConfirmedCursorKeys() throws InterruptedException {
        db.conversations().insertIfAbsent(new ConversationEntity("room", "GROUP", "Room",
                null, null, null, null, null, 0, null, 0, true));

        db.messages().upsertByClientId(message("latest", 2, 2_100L));
        db.messages().upsertByClientId(message("middle", 1, 1_500L));
        db.messages().upsertByClientId(message("first", 1, 1_500L));
        db.messages().upsertByClientId(message("first", 1, 1_500L));
        db.messages().upsertByClientId(message("pending", 0, null));

        List<ChatRow> rows = firstValue(db.messages().observeMessages("room", 3));
        assertEquals(Arrays.asList("first", "middle", "latest"), rows.stream()
                .map(row -> row.message().clientId()).collect(Collectors.toList()));
        assertEquals(4, db.messages().countInConversation("room"));

        String oldestId = db.messages().oldestConfirmedId("room");
        assertEquals("first", oldestId);
        assertEquals(Long.valueOf(1), db.messages().find(oldestId).serverCreatedAt());
        MessageEntity newest = rows.get(2).message();
        assertEquals("latest", newest.clientId());
        assertEquals(Long.valueOf(2), newest.serverCreatedAt());
    }

    @Test
    public void conversationDaoCombinesNameSearchAndUnreadFilter() throws InterruptedException {
        db.users().upsert(new UserEntity("peer", null, "0901234567", "Lan Office", null, 1));
        db.conversations().upsert(new ConversationEntity("group", "GROUP", "Office Team", null,
                null, "Morning", "TEXT", "peer", 30, null, 0, true));
        db.conversations().upsert(new ConversationEntity("direct", "DIRECT", null, null,
                "peer", "Hello", "TEXT", "peer", 20, null, 2, true));
        db.conversations().upsert(new ConversationEntity("other", "GROUP", "Family", null,
                null, "Evening", "TEXT", "peer", 10, null, 3, true));

        assertEquals(Arrays.asList("group", "direct"), inboxIds("OFFICE", false));
        assertEquals(Arrays.asList("direct", "other"), inboxIds("", true));
        assertEquals(Collections.singletonList("direct"), inboxIds("OFFICE", true));
        assertTrue(inboxIds("missing", true).isEmpty());
    }

    private static MessageEntity message(String clientId, long createdAt, Long serverOrderMicros) {
        Long serverCreatedAt = serverOrderMicros == null ? null : createdAt;
        return new MessageEntity(clientId, "room", "peer", "Lan", "TEXT", clientId, null,
                null, null, null, null, null, null, null, createdAt, serverCreatedAt,
                serverOrderMicros == null ? "SENDING" : "SENT", 0, serverOrderMicros);
    }

    private List<String> inboxIds(String query, boolean unreadOnly) throws InterruptedException {
        return firstValue(db.conversations().observeInbox(query, unreadOnly)).stream()
                .map(ConversationEntity::id).collect(Collectors.toList());
    }

    private static <T> T firstValue(LiveData<T> liveData) throws InterruptedException {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var ready = new CountDownLatch(1);
        var value = new AtomicReference<T>();
        Observer<T> observer = result -> {
            value.set(result);
            ready.countDown();
        };
        instrumentation.runOnMainSync(() -> liveData.observeForever(observer));
        try {
            assertTrue("Room query did not emit", ready.await(10, TimeUnit.SECONDS));
            return value.get();
        } finally {
            instrumentation.runOnMainSync(() -> liveData.removeObserver(observer));
        }
    }
}
