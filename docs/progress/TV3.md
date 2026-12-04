# Tiến độ TV3 — UI, Inbox, Chat, Group

## 2026-12-01 — Phase 2 — Chat chữ demo

- **Trạng thái:** Đã merge vào `dev` qua [PR #7](https://github.com/lwd7071/AndroidFinalProject/pull/7).
- **Đã làm:** Inbox mở Chat theo `conversationId`; hai phòng DIRECT mẫu có lịch sử tách biệt, gửi chữ thử, trạng thái gửi và retry cùng ID, giữ draft qua xoay. Trong demo, phòng nhóm khóa composer. Build thường đã nối Room, outbox và mốc đọc qua [PR #8](https://github.com/lwd7071/AndroidFinalProject/pull/8).
- **Kiểm thử:** `assembleDebug`, `testDebugUnitTest`, `lintDebug`; Espresso Inbox → Chat và 2 test Inbox E2E trên Pixel API 36 với `-PdemoInbox=true`. Ảnh phone light/dark EN/VI, landscape và tablet trong `screenshots/phase-2-tv3-chat/`. Chạy Inbox E2E ở build thường cần phiên Auth test; nếu chưa có, app dừng tại Đăng nhập.
- **Còn lại / vướng mắc:** Màn tạo/quản lý nhóm, xử lý thông báo và deep link, bố cục tablet hai pane. Media thuộc Phase 3.
- **Bàn giao / cần phối hợp:** Cùng TV1 kiểm tra thứ tự Inbox cho nhóm chưa có tin, cách hiển thị lỗi gửi và các ca biên phân trang/mốc đọc. Xem [kết quả kiểm tra sau merge](../phases/phase-2-core-chat.md#kiểm-tra-sau-merge--2026-12-04).

## 2026-11-29 — Phase 2 — Inbox đọc Room

- **Trạng thái:** Đã merge vào `dev` qua PR #4.
- **Đã làm:** Hợp đồng Inbox §3.1, danh sách đọc Room, lọc All/Unread kết hợp tìm tiêu đề/preview, badge, banner offline, Chat tạm nhận `conversationId`, nút Tin nhắn mới mở Danh bạ. Demo debug chọn bật, chỉ dùng Room in-memory.
- **Bằng chứng:** `feat/tv3-inbox-contract` → `feat/tv3-inbox-ui` → `test/tv3-inbox-e2e` → `feat/tv3-inbox-demo`.
- **Kiểm thử:** Unit test lọc và Unicode; Espresso chạy từ Room qua UI, kiểm tra thứ tự/preview/badge, tìm kiếm/lọc, khôi phục sau recreate, ID vào Chat, quay lại và mở Danh bạ.
- **Bàn giao / cần phối hợp:** TV1 review contract và nối đồng bộ/refresh/retry; TV2 chốt xóa cache khi đổi phiên. Chat thật, phân trang, tablet hai pane, nhóm và FCM chưa thuộc gói này.

## 2026-11-28 — Phase 1 — Danh bạ và hồ sơ người khác

- **Trạng thái:** Đã merge
- **Đã làm:** Danh bạ đọc Room, tìm theo tên/SĐT, trạng thái rỗng/offline, bố cục ngang; hồ sơ người khác qua `userId`; điểm điều hướng Thêm liên hệ và Chat tạm.
- **Bằng chứng:** PR #3 (`feat/tv3-contacts`).
- **Kiểm thử:** `assembleDebug`, `testDebugUnitTest`, `lintDebug` qua; kiểm tra ba tab và Danh bạ trên Pixel API 36 ở light/dark, EN/VI, font scale 1.3 và màn ngang. Ảnh trong `screenshots/phase-1-tv3/`.
- **Còn lại / vướng mắc:** TV2 cần nối repository Firebase và luồng thêm liên hệ; TV4 bàn giao theme/component styles.
- **Bàn giao / cần phối hợp:** Thay `CachedUserRepository` tại `AppContainer.userRepository()` khi TV2 có triển khai thật.

## 2026-11-28 — Phase 1 — Khung điều hướng

- **Trạng thái:** Đã merge
- **Đã làm:** NavHost, toolbar, ba tab gốc, điểm điều hướng cho hồ sơ và màn Thêm liên hệ; các màn chưa có chủ sở hữu code dùng nội dung tạm.
- **Bằng chứng:** PR #2 (`feat/tv3-navigation`).
- **Kiểm thử:** `assembleDebug` và `lintDebug` qua.
- **Còn lại / vướng mắc:** Chờ TV2 bàn giao Auth/Profile để thay các màn tạm.
- **Bàn giao / cần phối hợp:** TV2 gắn các Fragment tài khoản vào `main_nav.xml`; Danh bạ và hồ sơ người khác đã bàn giao trong PR #3.
