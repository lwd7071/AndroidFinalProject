package vn.edu.lwd7071.androidfinalproject.data.local.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Transaction;
import androidx.room.Update;

import java.util.List;

import vn.edu.lwd7071.androidfinalproject.data.local.entity.MessageEntity;

@Dao
public interface MessageDao {
    String IS_VISIBLE = """
            NOT EXISTS (SELECT 1 FROM hidden_messages h WHERE h.conversationId = messages.conversationId
                        AND h.clientId = messages.clientId)
            AND COALESCE(messages.serverOrderMicros, 9223372036854775807) > COALESCE(
                (SELECT hideBeforeMicros FROM conversation_prefs WHERE id = messages.conversationId), 0)
            """;

    record ChatRow(@androidx.room.Embedded MessageEntity message, String quoteText, Long quoteUnsentAt) {}

    @Query("DELETE FROM hidden_messages WHERE conversationId = :id")
    void clearHidden(String id);

    @androidx.room.Upsert
    void insertHidden(List<vn.edu.lwd7071.androidfinalproject.data.local.entity.HiddenMessage> entries);

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insertIfAbsent(MessageEntity message);

    @Query("SELECT * FROM messages WHERE clientId = :clientId")
    MessageEntity find(String clientId);

    @Query("""
            SELECT visible.*, original.text AS quoteText, original.unsentAt AS quoteUnsentAt FROM (
                SELECT * FROM messages WHERE conversationId = :conversationId AND
            """ + " " + IS_VISIBLE + """
                ORDER BY COALESCE(serverOrderMicros, createdAt * 1000) DESC, clientId DESC
                LIMIT :limit
            ) AS visible
            LEFT JOIN messages AS original ON original.clientId = visible.replyToId
                AND original.conversationId = visible.conversationId
                AND NOT EXISTS (SELECT 1 FROM hidden_messages h WHERE h.conversationId = original.conversationId
                    AND h.clientId = original.clientId)
                AND original.serverOrderMicros > COALESCE((SELECT hideBeforeMicros FROM conversation_prefs
                    WHERE id = visible.conversationId), 0)
            ORDER BY COALESCE(visible.serverOrderMicros, visible.createdAt * 1000), visible.clientId
            """)
    LiveData<List<ChatRow>> observeMessages(String conversationId, int limit);

    @Query("""
            SELECT COUNT(*) FROM messages WHERE conversationId = :id
            AND """ + " " + IS_VISIBLE + """
            AND (COALESCE(serverOrderMicros, createdAt * 1000) > :micros
              OR (COALESCE(serverOrderMicros, createdAt * 1000) = :micros AND clientId > :clientId))
            """)
    int countNewer(String id, long micros, String clientId);

    @Query("SELECT EXISTS(SELECT 1 FROM messages WHERE conversationId = :id AND clientId = :clientId AND " + IS_VISIBLE + ")")
    boolean visible(String id, String clientId);

    @Query("""
            SELECT * FROM messages WHERE conversationId = :id AND type != 'SYSTEM' AND unsentAt IS NULL
              AND serverOrderMicros IS NOT NULL AND text IS NOT NULL
              AND """ + " " + IS_VISIBLE + """
            ORDER BY serverOrderMicros DESC, clientId DESC
            LIMIT 100 OFFSET :offset
            """)
    List<MessageEntity> searchCache(String id, int offset);

    @Query("""
            SELECT * FROM messages WHERE conversationId = :id AND pinnedAt IS NOT NULL AND unsentAt IS NULL
            AND """ + " " + IS_VISIBLE + """
            ORDER BY pinnedAt DESC, clientId DESC LIMIT 5
            """)
    LiveData<List<MessageEntity>> pinned(String id);

    @Query("SELECT COUNT(*) FROM messages WHERE conversationId = :id AND " + IS_VISIBLE)
    int countInConversation(String id);

    @Query("SELECT * FROM messages WHERE senderId = :uid AND status = 'SENDING' ORDER BY createdAt, rowid")
    List<MessageEntity> pending(String uid);

    @Query("""
            SELECT clientId FROM messages WHERE conversationId = :id AND serverOrderMicros IS NOT NULL
            ORDER BY serverOrderMicros, clientId LIMIT 1
            """)
    String oldestConfirmedId(String id);

    @Query("""
            SELECT COUNT(*) FROM messages WHERE conversationId = :id AND senderId != :uid
                AND serverOrderMicros IS NOT NULL AND unsentAt IS NULL AND type != 'SYSTEM'
            AND """ + " " + IS_VISIBLE + """
                AND (serverOrderMicros < :upperMicros
                    OR (serverOrderMicros = :upperMicros AND clientId <= :upperId))
                AND (:micros IS NULL OR serverOrderMicros > :micros
                    OR (serverOrderMicros = :micros AND :clientId IS NOT NULL AND clientId > :clientId))
            """)
    int unread(String id, String uid, Long micros, String clientId, Long upperMicros, String upperId);

    @Update
    void update(MessageEntity message);

    @Transaction
    default void upsertByClientId(MessageEntity incoming) {
        MessageEntity previous = find(incoming.clientId());
        if (previous == null) {
            insertIfAbsent(incoming);
        } else if (previous.conversationId().equals(incoming.conversationId())
                && previous.senderId().equals(incoming.senderId())
                && incoming.version() >= previous.version()
                && (previous.unsentAt() == null || incoming.unsentAt() != null)
                && (!"SENT".equals(previous.status()) || "SENT".equals(incoming.status()))
                && (previous.serverOrderMicros() == null || incoming.serverOrderMicros() != null)) {
            update(incoming);
        }
    }

    @Query("""
            UPDATE messages SET status = 'SENT', createdAt = :millis, serverCreatedAt = :millis,
                rejectionHttpStatus = NULL
            WHERE clientId = :id AND senderId = :uid AND serverOrderMicros IS NULL
            """)
    void acknowledge(String id, String uid, long millis);

    @Query("""
            UPDATE messages SET status = :status, rejectionHttpStatus = :rejection
            WHERE clientId = :id AND senderId = :uid AND status = 'SENDING'
            """)
    void recordFailure(String id, String uid, String status, Integer rejection);

    @Query("""
            UPDATE messages SET status = 'SENDING', retryCount = 0
            WHERE clientId = :id AND senderId = :uid AND status = 'FAILED' AND rejectionHttpStatus IS NULL
            """)
    int requeue(String id, String uid);

    @Query("UPDATE messages SET retryCount = :attempt WHERE clientId = :id AND senderId = :uid AND status = 'SENDING'")
    void recordAttempt(String id, String uid, int attempt);
}
