# Tiến độ TV3 — UI, Inbox, Chat, Group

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
