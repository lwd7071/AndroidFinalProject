# Phase 2 — Chat realtime, offline outbox, Vercel API và FCM

Đầu vào: Phase 1 đã nghiệm thu, interfaces trong `docs/CONTRACTS.md` ổn định; màn và trạng thái theo `docs/UI_SPEC.md` §3–5. Mục tiêu: chat 1-1/nhóm, inbox và unread, gửi offline rồi đồng bộ đủ khi có mạng; máy nhận đã đóng app vẫn nhận FCM trong điều kiện thiết bị cho phép.

| Người | Gói việc chính | Kiểm thử |
|---|---|---|
| TV1 | `MessageDao`, `ConversationDao`, outbox `SendMessageWorker`, `MessageRepository`, `NetworkMonitor`, sync **mọi phòng** theo snapshot cursor, `unreadCount`; Rules cho conversation/message, indexes. | DAO, OutboxDelivery, Rules Emulator, kịch bản >50 tin offline. |
| TV2 | Đăng ký/cập nhật/xóa FCM token theo thiết bị gắn với vòng đời Auth; read marker riêng UID; Group repository cho tạo/sửa/rời nhóm và kiểm tra quyền admin ở UI. | Token đổi, đăng xuất, quyền nhóm, markAsRead. |
| TV3 | Inbox All/Unread + Search, ChatFragment text/trạng thái tin, paging 50 bằng `DocumentSnapshot`, CreateGroup/GroupInfo, `ChatMessagingService` + `MessageNotifier`, deep link và layout tablet. | ViewModel tests, Espresso inbox→chat, FCM mở đúng phòng. |
| TV4 | Vercel `POST /api/messages` bằng Firebase Admin: verify ID token, validate payload, membership, tạo DIRECT + message đầu, idempotency theo `clientId`, ghi `lastMessage*`, gửi FCM cho thiết bị người nhận; tài liệu deploy và biến môi trường. | API tests `400/401/403/409/503`, retry không trùng, FCM không gửi cho sender. |

## Điểm ghép bắt buộc

1. TV4 cung cấp API local/test URL và payload đúng `CONTRACTS.md`; TV1 tích hợp Worker. Worker chỉ đặt `SENT` khi API xác nhận message đã có trên Firestore. Retry dùng cùng `clientId`.
2. TV1 + TV3 chốt thứ tự query `createdAt`, giữ ID tin biên trong Room và lấy lại `DocumentSnapshot` sau process death. Không dùng `whereLessThan`/`whereGreaterThan` chỉ với timestamp để chia trang. Inbox/chat dùng đúng bubble, text roles, spacing và empty/loading/error states ở `CONTRACTS.md` §5.
3. TV2 + TV3 thử token mới, token cũ, từ chối `POST_NOTIFICATIONS`, người gửi đang xem phòng khác, và máy nhận đã đóng app.
4. TV1 + TV4 chạy Rules Emulator: Android không tạo/sửa message, không sửa `lastMessage*`; member không tự cấp admin hoặc xóa người khác; API Admin tự kiểm tra quyền vì Admin SDK vượt qua Rules.

## Nghiệm thu

- Hai máy chat 1-1 và nhóm realtime. Phòng DIRECT chưa có trên Firestore vẫn gửi tin đầu thành công, không lỗi FK ở Room.
- Bật máy bay gửi nhiều tin, trong đó phòng khác nhận hơn 50 tin; nối mạng lại không mất/nhân đôi tin, badge chưa đọc đúng. Nhiều tin cùng timestamp và khởi động lại app giữa các trang vẫn tải đủ.
- Gọi lại API cùng `clientId` trả cùng message; không tăng số message, không đổi header tin cuối. Với lần gửi chưa rõ có commit, chỉ gán `FAILED` sau khi kiểm tra server chưa có message. Khi máy chủ từ chối rõ ràng và chưa có lần gửi nào chưa xác minh, UI hiển thị lý do từ chối.
- Máy nhận đã đóng app nhận FCM và chạm thông báo mở đúng conversation. Push là *best effort*; tin nhắn vẫn đồng bộ từ Firestore khi mở app dù push trễ hoặc không đến.
- Ảnh inbox/chat đạt UI contract ở light/dark, EN/VI, 360dp, landscape và `sw600dp`; trạng thái gửi/đã gửi/thất bại đọc được mà không dựa vào màu.

## Kiểm tra sau merge — 2026-12-04

Phase 2 đang tích hợp, còn chờ nghiệm thu. [PR #8](https://github.com/lwd7071/AndroidFinalProject/pull/8) đã vào `dev` qua `e76a4e4`. Bản kiểm tra `0f4045c` có thêm bản sửa tương thích Android API 26–29 cho phòng thiếu `adminIds`. GitHub chưa ghi nhận review chéo của thành viên cho PR #8 tại thời điểm kiểm tra.

- Build APK debug và APK test thành công. Qua 15/15 unit test, 8/8 test Firestore Rules và 5/5 test Room, migration và chat sync trên một Android Emulator. `lintDebug` có 0 lỗi và 36 cảnh báo.
- Espresso qua ca mở 50 tin, tải thêm đến 100 tin, tạo lại Activity giữ vị trí và cập nhật mốc đọc khi nhận tin mới.
- Ca gửi DIRECT sau chế độ máy bay chưa ổn định. Khi chạy riêng, Room báo `SENT` và kiểm tra từ máy chủ emulator thấy đúng một bản ghi. Lệnh đọc `Source.SERVER` từ Android ngay sau reconnect vẫn báo SDK offline. Cần đợi Firestore đọc được từ server rồi mới kiểm tra số bản ghi và `clientId`.

### Lỗi tái hiện được

| Lỗi | Bằng chứng và tiêu chí kiểm tra lại |
|---|---|
| Nhóm chưa có tin có thể nằm trên phòng đã có tin | Tái hiện 2/2 lần. Phòng có 0 tin và Firestore không có `lastMessageAt`, nhưng `ChatRemote` lấy `createdAt`. Inbox phải nhận `lastMessageAt = 0` cho phòng chưa có tin. |
| Outbox đánh dấu sai khi gateway lỗi sau commit | Probe trả `502` cho tin đã lưu cho kết quả `FAILED` và 0 lượt đọc xác nhận. `429` cũng dừng ngay, trong khi `503` được retry. Chốt cách xử lý các mã phát sinh ngoài phản hồi API đã đặc tả với TV4. Với lỗi chưa rõ kết quả commit, xác minh theo `clientId` trước khi kết luận thất bại. |
| Giao diện mất lý do lỗi gửi vĩnh viễn | Probe với `403` và `409` cho cùng trạng thái `FAILED`, và giao diện hiện cùng nút “Thử lại”. Kiểm tra lại luồng hiển thị lý do cụ thể và hành động phù hợp với từng mã lỗi. |

Review mã còn ghi nhận ba trường hợp cần kiểm thử riêng: phân trang khi phòng đã chạm đầu lịch sử rồi nhận thêm tin, mốc đọc với bong bóng dài hơn vùng chat, và tiêu đề Inbox của người nhận chưa lưu liên hệ khi fixture DIRECT thiếu `memberNames`.

### Thay đổi sau chẩn đoán

- Room v3 lưu mã lỗi từ chối và đưa nhóm trống đã cache về mốc `0`. Worker tiếp tục retry khi gặp lỗi tạm thời và xác minh theo `clientId` trước khi báo thất bại nếu kết quả lần gửi trước chưa rõ.
- Chat có thể tải lại trang khi tin mới đẩy dòng cũ khỏi cửa sổ hiện tại. Với bong bóng cao hơn màn hình, mốc đọc cập nhật khi cuộn đến cuối bong bóng.
- Fixture DIRECT ghi tên cả hai thành viên. Bài gửi sau chế độ máy bay đợi Firestore đọc được từ server rồi kiểm tra số bản ghi, `clientId` và tên thành viên.
- Kiểm tra bản sửa qua 18/18 unit test và 10 bài trên một Android Emulator, gồm migration v1/v2, chat sync, nhóm trống, phân trang, tin dài và gửi sau chế độ máy bay với API fixture.

Lượt chạy lại TV3 trên mốc `48adf8f` đã xác minh điều hướng thông báo, điện thoại, tablet, phân trang, mốc đọc và outbox trên một AVD. Trong kịch bản hai AVD với API giả, ca phía gửi đã qua một lượt. Runner API 26 phía nhận thoát trước khi trả kết quả, nên vẫn chờ xác nhận đủ cả hai phía. Xem [kết quả và ảnh nghiệm thu TV3](../progress/TV3.md#2026-12-07--kết-quả-chạy-lại-phase-1-và-phase-2).

## Trạng thái sau PR #17 — 2026-12-08

**Đã merge vào `dev` tại `4ae65ad`.** API gửi tin và FCM đã vào qua PR #15. PR #17 bổ sung Room v4, receipt, API quản lý nhóm và các tùy chọn hội thoại. Android đã nối tạo và quản lý nhóm thật, đăng ký/cập nhật/gỡ token FCM theo phiên, ghim phòng, tắt thông báo và lưu trữ. Màn tablet hai pane và điều hướng từ thông báo đã có từ PR #9. [PR #9](https://github.com/lwd7071/AndroidFinalProject/pull/9) · [PR #15](https://github.com/lwd7071/AndroidFinalProject/pull/15) · [PR #17](https://github.com/lwd7071/AndroidFinalProject/pull/17)

**Đã kiểm tra trên bản merge.** Build APK debug và APK kiểm thử Android thành công. Qua 20 unit test Android và 19 test backend. Ca điều hướng thông báo bằng payload giả và ca phân trang trên emulator có bằng chứng ở lượt trước. [Nhật ký TV3](../progress/TV3.md)

### Còn chờ nghiệm thu trên môi trường test

- [ ] **TV4** bàn giao URL Vercel HTTPS và Firestore Rules tương ứng với PR #17. Xác nhận trên dự án test rằng gửi lại cùng `clientId` chỉ tạo một tin, người ngoài nhóm bị từ chối và FCM gửi tới thiết bị nhận. [Hướng dẫn bàn giao](../../backend/README.md#tin-nhắn-và-quản-lý-hội-thoại)
- [ ] **TV1** chạy DIRECT và GROUP trên hai máy. Kiểm tra gửi sau mất mạng, đồng bộ hơn 50 tin ở phòng khác, số chưa đọc, receipt và phân trang sau khi khởi động lại.
- [ ] **TV2** kiểm tra token sau đăng nhập, đổi token, đăng xuất và đổi tài khoản, kể cả khi đăng xuất lúc offline. Dùng tài khoản thứ ba xác nhận quyền admin và quyền truy cập sau khi bị xóa khỏi nhóm.
- [ ] **TV3** kiểm tra trên điện thoại thật và máy ảo rằng FCM đến khi app nhận đã đóng, chạm thông báo mở đúng phòng và ứng dụng xử lý đúng khi người dùng từ chối quyền thông báo, đổi phiên hoặc mất quyền vào phòng. Chạy hồi quy Inbox/Chat, nút Hội thoại lưu trữ và nhóm thật trên điện thoại và tablet.
