package vn.edu.lwd7071.androidfinalproject.data.local;

import androidx.room.Database;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import vn.edu.lwd7071.androidfinalproject.data.local.dao.ContactDao;
import vn.edu.lwd7071.androidfinalproject.data.local.dao.ConversationDao;
import vn.edu.lwd7071.androidfinalproject.data.local.dao.MessageDao;
import vn.edu.lwd7071.androidfinalproject.data.local.dao.UserDao;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ContactEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationMemberEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.MessageEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.UserEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ChatSyncState;

@Database(entities = {UserEntity.class, ContactEntity.class, ConversationEntity.class,
        ConversationMemberEntity.class, MessageEntity.class, ChatSyncState.class,
        vn.edu.lwd7071.androidfinalproject.data.local.entity.ChatDraft.class,
        vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationPreference.class,
        vn.edu.lwd7071.androidfinalproject.data.local.entity.HiddenMessage.class}, version = 5, exportSchema = true)
public abstract class ChatDatabase extends RoomDatabase {
    public static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override public void migrate(SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE messages ADD COLUMN serverOrderMicros INTEGER");
            db.execSQL("CREATE TABLE IF NOT EXISTS chat_sync_state (conversationId TEXT NOT NULL, "
                    + "catchUpClientId TEXT, lastReadMicros INTEGER, lastReadClientId TEXT, "
                    + "PRIMARY KEY(conversationId), FOREIGN KEY(conversationId) REFERENCES "
                    + "conversations(id) ON UPDATE NO ACTION ON DELETE CASCADE)");
        }
    };

    public static final Migration MIGRATION_2_3 = new Migration(2, 3) {
        @Override public void migrate(SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE messages ADD COLUMN rejectionHttpStatus INTEGER");
            db.execSQL("UPDATE conversations SET lastMessageAt = 0 WHERE type = 'GROUP' "
                    + "AND lastMessageText IS NULL AND lastMessageType IS NULL AND lastMessageSenderId IS NULL");
        }
    };

    public static final Migration MIGRATION_3_4 = new Migration(3, 4) {
        @Override public void migrate(SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE messages ADD COLUMN version INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE messages ADD COLUMN editedAt INTEGER");
            db.execSQL("ALTER TABLE messages ADD COLUMN unsentAt INTEGER");
            db.execSQL("ALTER TABLE messages ADD COLUMN replyToId TEXT");
            db.execSQL("ALTER TABLE messages ADD COLUMN recipientIds TEXT");
            db.execSQL("ALTER TABLE messages ADD COLUMN reactions TEXT");
            db.execSQL("ALTER TABLE messages ADD COLUMN pinnedAt INTEGER");
            db.execSQL("ALTER TABLE conversation_members ADD COLUMN readMicros INTEGER");
            db.execSQL("ALTER TABLE conversation_members ADD COLUMN readId TEXT");
            db.execSQL("ALTER TABLE conversation_members ADD COLUMN deliveredMicros INTEGER");
            db.execSQL("ALTER TABLE conversation_members ADD COLUMN deliveredId TEXT");
            db.execSQL("ALTER TABLE chat_sync_state ADD COLUMN updateMicros INTEGER");
            db.execSQL("ALTER TABLE chat_sync_state ADD COLUMN updateClientId TEXT");
            db.execSQL("ALTER TABLE conversations ADD COLUMN lastMessageId TEXT");
            db.execSQL("ALTER TABLE conversations ADD COLUMN appearance_preset TEXT NOT NULL DEFAULT 'DEFAULT'");
            db.execSQL("ALTER TABLE conversations ADD COLUMN appearance_wallpaper TEXT NOT NULL DEFAULT 'DEFAULT'");
            db.execSQL("ALTER TABLE conversations ADD COLUMN appearance_policy TEXT NOT NULL DEFAULT 'MEMBERS'");
            db.execSQL("ALTER TABLE conversations ADD COLUMN appearance_version INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE conversations ADD COLUMN appearance_assetId TEXT");
            db.execSQL("CREATE TABLE conversation_prefs (id TEXT NOT NULL PRIMARY KEY, archived INTEGER NOT NULL, "
                    + "pinnedAtMs INTEGER NOT NULL, muteUntilMs INTEGER NOT NULL, hideBeforeMicros INTEGER NOT NULL)");
            db.execSQL("CREATE TABLE hidden_messages (conversationId TEXT NOT NULL, clientId TEXT NOT NULL, "
                    + "PRIMARY KEY(conversationId, clientId), FOREIGN KEY(conversationId) REFERENCES conversations(id) "
                    + "ON UPDATE NO ACTION ON DELETE CASCADE)");
            db.execSQL("CREATE TABLE chat_drafts (conversationId TEXT NOT NULL, uid TEXT NOT NULL, "
                    + "body TEXT NOT NULL, replyToId TEXT, PRIMARY KEY(conversationId, uid), "
                    + "FOREIGN KEY(conversationId) REFERENCES conversations(id) ON UPDATE NO ACTION ON DELETE CASCADE)");
        }
    };

    public static final Migration MIGRATION_4_5 = new Migration(4, 5) {
        @Override public void migrate(SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE messages ADD COLUMN forwardedFrom TEXT");
            db.execSQL("ALTER TABLE messages ADD COLUMN pollData TEXT");
            db.execSQL("ALTER TABLE conversations ADD COLUMN inviteCode TEXT");
        }
    };

    public abstract UserDao users();
    public abstract ContactDao contacts();
    public abstract ConversationDao conversations();
    public abstract MessageDao messages();
}
