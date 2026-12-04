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
        ConversationMemberEntity.class, MessageEntity.class, ChatSyncState.class}, version = 3, exportSchema = true)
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

    public abstract UserDao users();
    public abstract ContactDao contacts();
    public abstract ConversationDao conversations();
    public abstract MessageDao messages();
}
