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
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insertIfAbsent(MessageEntity message);

    @Query("SELECT * FROM messages WHERE clientId = :clientId")
    MessageEntity find(String clientId);

    @Query("""
            SELECT * FROM (
                SELECT * FROM messages WHERE conversationId = :conversationId
                ORDER BY COALESCE(serverOrderMicros, createdAt * 1000) DESC, clientId DESC
                LIMIT :limit
            )
            ORDER BY COALESCE(serverOrderMicros, createdAt * 1000), clientId
            """)
    LiveData<List<MessageEntity>> observeMessages(String conversationId, int limit);

    @Query("SELECT COUNT(*) FROM messages WHERE conversationId = :id")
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
                AND serverOrderMicros IS NOT NULL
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
