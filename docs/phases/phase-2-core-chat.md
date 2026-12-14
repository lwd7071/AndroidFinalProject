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

## Nghiệm thu lại trên dev ngày 10/12/2026

- **Hồi quy cục bộ đạt** trên mã ứng dụng `8afbee9`. Qua 25/25 unit test Android và 38/38 bài backend, gồm 13 Firestore Rules và 25 API. Pixel API 36 qua 18/18 ca Phase 2, gồm 10 ca Room migration, đồng bộ và thông báo theo payload mẫu, 3 ca Chat với API fixture, 3 ca Inbox/nhóm demo trên điện thoại và 2 ca tablet hai pane. Các ca Chat bao phủ gửi tin đầu khi nối mạng lại, giữ vị trí phân trang sau khi tạo lại Activity và mốc đọc của tin dài.
- **TV1 đã có bằng chứng trên hai AVD với Firebase test và Vercel.** DIRECT và GROUP qua, retry giữ một bản ghi, đồng bộ 51 tin ở phòng khác và giữ badge sau khi mở lại. Lượt đó còn ghi nhận FCM ở thiết bị nhận khi tiến trình app đã dừng. [Nhật ký TV1](../progress/TV1.md)
- **TV2** đã kiểm tra quyền nhóm, xóa thành viên và mốc đọc độc lập với ba tài khoản qua HTTPS. Năm unit test vòng đời token tiếp tục qua trong lượt hiện tại. [Nhật ký TV2](../progress/TV2.md)
- **TV4** đã bàn giao Vercel HTTPS và triển khai Rules của PR #17 lên Firebase test. Ngày 10/12, kiểm tra lại đường dẫn thật và nhận HTTP 401 đúng dự kiến khi thiếu token. [Nhật ký TV4](../progress/TV4.md)
- **Còn chờ nghiệm thu UI.** Chạy lại nhóm thật, nút Hội thoại lưu trữ và đối chiếu ảnh EN/VI, sáng/tối, ngang và tablet.

### Kết quả chạy lại FCM thật ngày 10/12/2026

**Đạt 4/4 ca FCM thật sau khi chạy lại ca đổi tài khoản.** APK debug từ `dev` tại `eaf0156` chạy trên điện thoại Z2467 (API 35) và Pixel Emulator (API 36), dùng Firebase test `android-final-project-211ad` và Vercel thật. Các ca dùng ba tài khoản QA và một nhóm thử riêng.

- [x] **DIRECT và GROUP khi tiến trình app nhận đã dừng.** Tin DIRECT hiện thông báo trên Z2467 và tin GROUP hiện thông báo trên Pixel Emulator. Chạm cả hai thông báo đều mở đúng hội thoại và thấy đúng tin. Lượt bổ sung gửi DIRECT từ màn Chat trên Z2467 cũng đánh thức app trên Pixel Emulator và mở đúng tin khi chạm thông báo.
- [x] **Đăng xuất offline và đổi tài khoản.** Phiên cũ trên Pixel Emulator quay về Đăng nhập và xóa thông báo cũ. Sau khi nối mạng, Firebase không còn bản ghi thiết bị của tài khoản cũ, tài khoản mới có token khác và máy ảo không hiện thông báo cho tin gửi tới tài khoản cũ. Phiên mới nhận thông báo và mở đúng tin ở lượt gửi lại sau khi DNS phục hồi.
- [x] **Từ chối quyền thông báo.** Z2467 không hiện thông báo cho tin thử trong thời gian theo dõi, và tin vẫn xuất hiện trong Chat khi mở app.
- [x] **Xóa thành viên khỏi nhóm.** Tài khoản bị xóa nhận HTTP 403 khi đọc nhóm. Tin gửi sau khi xóa không hiện thông báo trong thời gian theo dõi. Chạm thông báo FCM nhận trước khi bị xóa đưa máy ảo về Inbox.

**Giới hạn quan sát được khi nối mạng lại.** Lượt gửi đầu cho phiên mới không hiện thông báo. Log Android ghi nhận lỗi phân giải DNS của Firestore và Convo không xác minh được tin đến. Tin đó vẫn xuất hiện trong Chat khi mở ứng dụng. Sau khi DNS ổn định, lượt gửi mới từ Z2467 hiện thông báo và mở đúng tin trên máy ảo.

Đã xóa ba tài khoản QA khỏi Firebase Auth. Hồ sơ và tin mẫu có thể còn trong Firestore test vì lượt này dùng quyền client.

## Nghiệm thu sửa lỗi và đồng bộ hợp đồng ngày 14/12/2026

- **Các lỗi đã khắc phục:**
  - `POST /api/groups`: xử lý an toàn nhóm cũ thiếu `adminIds` (chuẩn hóa thành `[]`, không còn trả `503`) và trả `name` mặc định chuỗi rỗng nếu thiếu `title`.
  - `POST /api/messages`: tách `notifyRecipients` sang `@vercel/functions` `waitUntil` để trả HTTP `200` ngay sau khi Firestore commit; tách mã lỗi `403 PROFILE_REQUIRED` khi thành viên gửi tin chưa có hồ sơ; đồng bộ `backend/smoke/phase2-local-api.mjs` trả `createdAtEpochMs` kiểu số nguyên.
  - Chuẩn hóa error body `{code, message}` (loại bỏ `status` dư thừa) ở `/api/groups` và `/api/conversation-preferences`; cập nhật `HttpMessageApi` kiểm tra chặt `createdAtEpochMs` số nguyên không âm, `created` kiểu boolean và đọc `errorCode`.
  - Đồng bộ tài liệu `docs/CONTRACTS.md`, `docs/SPEC.md` và `backend/README.md` (gồm `405 METHOD_NOT_ALLOWED`, `replyToId`, `429 ATTACHMENT_RATE_LIMITED`, giới hạn 3 lượt outbox và schema `/api/groups`, `/api/conversation-preferences`).
  - Xử lý overdraw trên Inbox và cấp quyền `POST_NOTIFICATIONS` trước khi chạy `ChatUiEmulatorTest` trên API 33+.
- **Kết quả kiểm thử thực tế (14/12/2026):**
  - Backend API (`messages-api.test.js`): **27/27** qua (gồm 4 ca hồi quy mới); `wallpaper-api.test.js`: **2/2** qua; Firestore Rules (`npm test`): **13/13** qua (tổng **42/42**); kiểm tra hợp đồng `405 METHOD_NOT_ALLOWED` đạt.
  - Android build, unit test (`27/27`) và Lint (**0 lỗi, 56 cảnh báo**) đều qua.
  - `Pixel_API_36`: `ChatSyncEmulatorTest` + `MessageNotifierEmulatorTest` (**7/7** qua), `ChatUiEmulatorTest` đơn thiết bị với API fixture cục bộ (**3/3** qua), demo điện thoại `DemoGroupTest` + `InboxToChatEspressoTest` + `InboxE2eTest` (**6/6** qua), demo tablet `TabletChatTest` ở `1600×1000` / `240 dpi` (**2/2** qua).
- **Còn lại ngoài máy cục bộ:** Ca FCM thật trên 2 thiết bị đã đạt **4/4** ở mốc `eaf0156` ngày 10/12/2026; cần deploy bản `backend/` mới lên Vercel (để kích hoạt `waitUntil` và bản sửa `groups.js`) rồi chạy lại smoke HTTPS/FCM thật trên môi trường test dùng chung. Ca hai AVD song song (`secondEmulatorReceivesDirectAndRepliesInGroup`) chưa chạy trong lượt 14/12.
