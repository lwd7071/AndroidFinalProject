package vn.edu.lwd7071.androidfinalproject.data.remote;

import java.io.IOException;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.MessageEntity;

public interface MessageApi {
    record Reply(int status, Long createdAtMillis, String errorCode) {
        public Reply(int status, Long createdAtMillis) {
            this(status, createdAtMillis, null);
        }
    }

    boolean configured();
    Reply send(String token, MessageEntity message, String peerUserId) throws IOException;
}
