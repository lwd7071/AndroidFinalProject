package vn.edu.lwd7071.androidfinalproject.data.local;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.MessageEntity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

@RunWith(AndroidJUnit4.class)
public final class ChatMigrationTest {
    @Test public void migratingKeepsThePendingClientIdAndItsRoom() throws Exception {
        checkPendingMessageSurvivesMigration(1);
    }

    @Test public void migratingFromV2KeepsPendingMessagesAndStoresRejections() throws Exception {
        checkPendingMessageSurvivesMigration(2);
    }

    private static void checkPendingMessageSurvivesMigration(int oldVersion) throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String name = "chat-migration-" + UUID.randomUUID();
        try {
            var path = context.getDatabasePath(name);
            if (!path.getParentFile().isDirectory()) path.getParentFile().mkdirs();
            try (var before = SQLiteDatabase.openOrCreateDatabase(path, null)) {
                createSchema(before, oldVersion);
                before.execSQL("INSERT INTO conversations (id, type, lastMessageAt, unreadCount, isRemoteCreated)"
                        + " VALUES ('direct_a_b', 'DIRECT', 0, 0, 0)");
                before.execSQL("INSERT INTO conversations (id, type, lastMessageAt, unreadCount, isRemoteCreated)"
                        + " VALUES ('empty_group', 'GROUP', 20, 0, 1)");
                before.execSQL("INSERT INTO conversations (id, type, lastMessageAt, lastMessageType, unreadCount,"
                        + " isRemoteCreated) VALUES ('active_group', 'GROUP', 30, 'IMAGE', 1, 1)");
                before.execSQL("INSERT INTO messages (clientId, conversationId, senderId, senderName,"
                        + " type, text, createdAt, status) VALUES ('same-id', 'direct_a_b', 'a', 'An',"
                        + " 'TEXT', 'offline', 42, 'SENDING')");
            }
            ChatDatabase after = Room.databaseBuilder(context, ChatDatabase.class, name)
                    .addMigrations(ChatDatabase.MIGRATION_1_2, ChatDatabase.MIGRATION_2_3).build();
            try {
                assertEquals(0L, after.conversations().find("empty_group").lastMessageAt());
                assertEquals(30L, after.conversations().find("active_group").lastMessageAt());
                var pending = after.messages().find("same-id");
                assertNotNull(pending);
                assertEquals("direct_a_b", pending.conversationId());
                assertEquals("SENDING", pending.status());
                assertNull(pending.serverOrderMicros());
                assertNull(pending.rejectionHttpStatus());
                after.messages().recordFailure("same-id", "a", "FAILED", 403);
                assertEquals(Integer.valueOf(403), after.messages().find("same-id").rejectionHttpStatus());
                assertEquals(0, after.messages().requeue("same-id", "a"));
                var confirmed = new MessageEntity("same-id", "direct_a_b", "a", "An", "TEXT", "offline",
                        null, null, null, null, null, null, null, null, 50, 50L, "SENT", 0, 50_001L);
                after.messages().upsertByClientId(confirmed);
                after.messages().upsertByClientId(confirmed);
                after.messages().upsertByClientId(pending);
                assertEquals(confirmed, after.messages().find("same-id"));
            } finally {
                after.close();
            }
        } finally {
            context.deleteDatabase(name);
        }
    }

    private static void createSchema(SQLiteDatabase database, int version) throws Exception {
        String path = ChatDatabase.class.getCanonicalName() + "/" + version + ".json";
        var assets = InstrumentationRegistry.getInstrumentation().getContext().getAssets();
        StringBuilder json = new StringBuilder();
        try (var reader = new BufferedReader(new InputStreamReader(assets.open(path), StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null;) json.append(line);
        }
        JSONObject schema = new JSONObject(json.toString()).getJSONObject("database");
        var tables = schema.getJSONArray("entities");
        for (int i = 0; i < tables.length(); i++) {
            JSONObject table = tables.getJSONObject(i);
            String name = table.getString("tableName");
            database.execSQL(table.getString("createSql").replace("${TABLE_NAME}", name));
            var indexes = table.optJSONArray("indices");
            for (int j = 0; indexes != null && j < indexes.length(); j++) {
                database.execSQL(indexes.getJSONObject(j).getString("createSql").replace("${TABLE_NAME}", name));
            }
        }
        var setup = schema.getJSONArray("setupQueries");
        for (int i = 0; i < setup.length(); i++) database.execSQL(setup.getString(i));
        database.setVersion(version);
    }
}
