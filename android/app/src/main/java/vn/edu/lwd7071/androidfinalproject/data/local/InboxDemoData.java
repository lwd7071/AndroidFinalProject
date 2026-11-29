package vn.edu.lwd7071.androidfinalproject.data.local;

import vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.UserEntity;

/** Local UI fixtures; only loaded into the opt-in debug in-memory database. */
public final class InboxDemoData {
    private InboxDemoData() {}

    public static void seed(ChatDatabase database) {
        long now = System.currentTimeMillis();
        database.runInTransaction(() -> {
            database.users().upsert(new UserEntity("demo-mai", null, "0900000001", "Mai", null, now));
            database.users().upsert(new UserEntity("demo-an", null, "0900000002", "An", null, now));
            database.conversations().upsert(new ConversationEntity("demo-group", "GROUP", "Đội Android",
                    null, null, "Lịch họp nhóm đã cập nhật", "TEXT", "demo-mai", now, null, 3, false));
            database.conversations().upsert(new ConversationEntity("demo-direct-mai", "DIRECT", null,
                    null, "demo-mai", "Mình đã xem bản thiết kế", "TEXT", "demo-mai", now - 60_000, null, 0, false));
            database.conversations().upsert(new ConversationEntity("demo-direct-an", "DIRECT", null,
                    null, "demo-an", "Bạn rảnh chiều mai không?", "TEXT", "demo-an", now - 120_000, null, 1, false));
        });
    }
}
