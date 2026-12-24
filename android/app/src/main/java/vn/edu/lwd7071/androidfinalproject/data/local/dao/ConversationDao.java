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

    @Query("SELECT * FROM conversation_members WHERE conversationId = :id ORDER BY displayName, userId")
    LiveData<List<ConversationMemberEntity>> observeMembers(String id);

    @Query("SELECT * FROM conversation_members WHERE conversationId = :id AND userId = :uid")
    ConversationMemberEntity member(String id, String uid);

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

    record InboxRow(@Embedded ConversationEntity conversation, String peerName, String senderName,
                    String peerAvatarUrl, boolean archived, long pinnedAtMs, long muteUntilMs,
                    boolean hiddenPreview) {}

    @Query("""
            SELECT c.*, COALESCE(p.displayName, NULLIF(mp.displayName, '')) AS peerName,
                    COALESCE(s.displayName, NULLIF(ms.displayName, '')) AS senderName,
                    COALESCE(NULLIF(p.avatarUrl, ''), NULLIF(c.avatarUrl, '')) AS peerAvatarUrl,
                    COALESCE(cp.archived, 0) AS archived, COALESCE(cp.pinnedAtMs, 0) AS pinnedAtMs,
                    COALESCE(cp.muteUntilMs, 0) AS muteUntilMs,
                    (COALESCE(cp.hideBeforeMicros, 0) > 0 AND c.lastMessageAt * 1000 <= cp.hideBeforeMicros
                      OR EXISTS (SELECT 1 FROM hidden_messages WHERE conversationId = c.id
                                 AND clientId = c.lastMessageId)) AS hiddenPreview
            FROM conversations c
            LEFT JOIN users p ON p.uid = c.peerUserId
            LEFT JOIN users s ON s.uid = c.lastMessageSenderId
            LEFT JOIN conversation_members mp ON mp.conversationId = c.id AND mp.userId = c.peerUserId
            LEFT JOIN conversation_members ms ON ms.conversationId = c.id AND ms.userId = c.lastMessageSenderId
            LEFT JOIN conversation_prefs cp ON cp.id = c.id
            ORDER BY COALESCE(cp.pinnedAtMs, 0) DESC, c.lastMessageAt DESC, c.id ASC
            """)
    LiveData<List<InboxRow>> observeInboxRows();

    @Query("SELECT * FROM conversation_prefs WHERE id = :id")
    LiveData<vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationPreference> observePreference(String id);

    @Query("DELETE FROM conversation_prefs")
    void clearPreferences();

    @Upsert
    void upsertPreferences(List<vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationPreference> rows);

    @Query("SELECT * FROM chat_drafts WHERE conversationId = :id AND uid = :uid")
    vn.edu.lwd7071.androidfinalproject.data.local.entity.ChatDraft draft(String id, String uid);

    @Upsert
    void saveDraft(vn.edu.lwd7071.androidfinalproject.data.local.entity.ChatDraft draft);

    @Query("DELETE FROM chat_drafts WHERE conversationId = :id AND uid = :uid")
    void removeDraft(String id, String uid);

    @Query("DELETE FROM conversations WHERE id = :id")
    void delete(String id);

    @Query("SELECT * FROM conversations WHERE id = :id")
    ConversationEntity find(String id);

    @Query("SELECT * FROM conversations WHERE id = :id")
    LiveData<ConversationEntity> observe(String id);

    @Query("SELECT role FROM conversation_members WHERE conversationId = :id AND userId = :uid")
    LiveData<String> observeRole(String id, String uid);

    @Query("SELECT isRemoteCreated FROM conversations WHERE id = :id")
    LiveData<Boolean> observeRemoteCreated(String id);

    @Query("SELECT id FROM conversations WHERE isRemoteCreated = 1")
    List<String> remoteIds();

    @Query("DELETE FROM conversation_members WHERE conversationId = :id")
    void clearMembers(String id);

    @Query("SELECT * FROM chat_sync_state WHERE conversationId = :id")
    ChatSyncState syncState(String id);

    @Query("SELECT * FROM chat_sync_state WHERE conversationId = :id")
    LiveData<ChatSyncState> observeSyncState(String id);

    record GroupSummaryRange(String afterId, String throughId) {}

    @Query("""
            SELECT s.lastReadClientId AS afterId, c.lastMessageId AS throughId
            FROM conversations c JOIN chat_sync_state s ON s.conversationId = c.id
            WHERE c.id = :id AND c.type = 'GROUP' AND c.isRemoteCreated = 1
            """)
    LiveData<GroupSummaryRange> observeGroupSummaryRange(String id);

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
