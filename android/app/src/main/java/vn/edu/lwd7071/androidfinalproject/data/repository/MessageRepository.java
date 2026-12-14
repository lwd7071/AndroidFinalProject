package vn.edu.lwd7071.androidfinalproject.data.repository;

import androidx.lifecycle.LiveData;
import java.util.List;

public interface MessageRepository {
    record Message(String clientId, String text, String type, boolean outgoing,
                   String status, boolean serverConfirmed, Integer rejectionHttpStatus,
                   long version, Long editedAt, Long unsentAt, String replyToId, long createdAt,
                   String quoteText, boolean quoteUnsent, String senderName, Long serverMicros,
                   String recipientIds, String reactions, Long pinnedAt,
                   String mediaUrl, String localMediaPath, String fileName, Long fileSize,
                   String mimeType, Long durationMs, Double latitude, Double longitude,
                   String forwardedFrom, String pollData) {}
    LiveData<List<Message>> observeMessages(String conversationId, int limit);
    void sendText(String conversationId, String text, ResultCallback<String> callback);
    void retry(String clientId, ResultCallback<Void> callback);
    void loadOlder(String conversationId, int visibleLimit, ResultCallback<Boolean> callback);
    void syncMissedMessages(String conversationId, ResultCallback<Void> callback);
}
