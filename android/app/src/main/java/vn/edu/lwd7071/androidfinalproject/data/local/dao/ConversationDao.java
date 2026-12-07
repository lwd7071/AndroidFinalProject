package vn.edu.lwd7071.androidfinalproject.data.local.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Embedded;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Upsert;

import java.util.List;

import vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationMemberEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ChatSyncState;

@Dao
public interface ConversationDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insertIfAbsent(ConversationEntity conversation);

    @Upsert
    void upsert(ConversationEntity conversation);

    @Upsert
    void upsertMember(ConversationMemberEntity member);

    @Query("SELECT * FROM conversation_members WHERE conversationId = :id ORDER BY displayName, userId")
    List<ConversationMemberEntity> members(String id);

    @Query("DELETE FROM conversation_members WHERE conversationId = :id AND userId = :uid")
    void removeMember(String id, String uid);

    @Query("UPDATE conversations SET title = :name WHERE id = :id")
    void renameGroup(String id, String name);

    @Query("""
            SELECT c.* FROM conversations c LEFT JOIN users u ON u.uid = c.peerUserId
            WHERE (:unreadOnly = 0 OR c.unreadCount > 0)
            AND (:query = '' OR instr(lower(COALESCE(c.title, u.displayName, '')), lower(:query)) > 0
                OR instr(lower(COALESCE(c.lastMessageText, '')), lower(:query)) > 0)
            ORDER BY c.lastMessageAt DESC, c.id
            """)
    LiveData<List<ConversationEntity>> observeInbox(String query, boolean unreadOnly);

    record InboxRow(@Embedded ConversationEntity conversation, String peerName, String senderName) {}

    @Query("""
            SELECT c.*, COALESCE(p.displayName, NULLIF(mp.displayName, '')) AS peerName,
                    COALESCE(s.displayName, NULLIF(ms.displayName, '')) AS senderName
            FROM conversations c
            LEFT JOIN users p ON p.uid = c.peerUserId
            LEFT JOIN users s ON s.uid = c.lastMessageSenderId
            LEFT JOIN conversation_members mp ON mp.conversationId = c.id AND mp.userId = c.peerUserId
            LEFT JOIN conversation_members ms ON ms.conversationId = c.id AND ms.userId = c.lastMessageSenderId
            ORDER BY c.lastMessageAt DESC, c.id ASC
            """)
    LiveData<List<InboxRow>> observeInboxRows();

    @Query("DELETE FROM conversations WHERE id = :id")
    void delete(String id);

    @Query("SELECT * FROM conversations WHERE id = :id")
    ConversationEntity find(String id);

    @Query("SELECT isRemoteCreated FROM conversations WHERE id = :id")
    LiveData<Boolean> observeRemoteCreated(String id);

    @Query("SELECT id FROM conversations WHERE isRemoteCreated = 1")
    List<String> remoteIds();

    @Query("DELETE FROM conversation_members WHERE conversationId = :id")
    void clearMembers(String id);

    @Query("SELECT * FROM chat_sync_state WHERE conversationId = :id")
    ChatSyncState syncState(String id);

    @Upsert
    void upsertSyncState(ChatSyncState state);

    @Query("UPDATE conversations SET unreadCount = :count, myLastReadAt = :lastReadAt WHERE id = :id")
    void updateUnread(String id, int count, Long lastReadAt);

    @Query("""
            UPDATE conversations SET lastMessageAt = :millis, lastMessageText = :preview,
                lastMessageType = 'TEXT', lastMessageSenderId = :uid
            WHERE id = :id AND lastMessageAt <= :millis
            """)
    void updatePreview(String id, String uid, String preview, long millis);
}
