# Tiến độ TV2 — Auth, Contacts, Profile

## 2026-12-04 — Phase 2 — Bàn giao nhóm và token FCM

- **Trạng thái:** Chưa có mục bàn giao Phase 2 trên `dev`.
- **Còn lại / vướng mắc:** Group repository cho tạo/sửa/rời nhóm, kiểm tra quyền admin và quản lý FCM token theo vòng đời đăng nhập và từng thiết bị.
- **Bàn giao / cần phối hợp:** Đối chiếu payload nhóm, `lastReadAt` và `lastReadIds` với TV1. Phối hợp TV3 thử token đổi, đăng xuất và thông báo mở đúng phòng khi TV4 bàn giao API test.

## Phase 1 — Auth, hồ sơ chữ và danh bạ

- **Trạng thái:** Đã merge vào `dev` qua [PR #5](https://github.com/lwd7071/AndroidFinalProject/pull/5).
- **Nhánh:** `feat/tv2-phase-1`, nền `dev` tại `66f475d`.
- **Đã làm:** Auth email/mật khẩu, khôi phục tài khoản thiếu hồ sơ (giữ nháp tên/SĐT trong phiên), transaction SĐT, sửa hồ sơ có avatar mặc định/email chỉ đọc, dialog đổi mật khẩu, dọn Room theo phiên, tìm và thêm liên hệ qua SĐT hoặc tiền tố tên, EN/VI và sáng/tối. Giữ bản demo Inbox độc lập với Firebase.
- **Đã kiểm tra:** build APK và APK test, 7 unit test, lint không lỗi, 6 test Firestore Rules và 1 smoke Auth + Firestore. Trên `Medium_Phone_API_37.0`: **10/10 Android test** (7 TV2, 2 Room, 1 Firebase foundation). Lần kiểm tra UI phát hiện rollback trùng SĐT đóng form trước khi hiện lỗi; đã sửa và chạy lại pass. [Kết quả từng testcase và 35 ảnh](../../screenshots/phase-1-tv2/README.md).
- **Còn lại:** review chéo và demo hai tài khoản cùng nhóm. Ca offline tự động chặn Firestore trước thao tác hồ sơ; không mô phỏng mất kết nối sau khi server nhận commit.
- **Bàn giao:** Xem lệnh build/run/test ở [README](../../README.md#chạy-thử-phase-1-auth-hồ-sơ-và-danh-bạ-tv2). TV3 tiếp tục dùng `UserRepository`; TV1 cần gắn phần hủy tác vụ nền theo phiên khi thêm WorkManager ở Phase 2.
