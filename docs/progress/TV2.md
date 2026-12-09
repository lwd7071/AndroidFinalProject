# Tiến độ TV2 — Auth, Contacts, Profile

## Phase 2 — Smoke HTTPS với ba tài khoản thật

- **Firebase/Vercel:** `android-final-project-211ad` / `convo-api-delta.vercel.app`. Run ID `a00edb64`, **9/9 bước pass**: tạo Auth và hồ sơ A/B/C, tạo nhóm, phân quyền đổi tên/xóa, gửi và retry không trùng, mốc đọc B/C độc lập, C bị xóa không thể xem/đọc/gửi, thêm lại và tự rời.
- **Dọn dữ liệu:** Đã xóa ba tài khoản Auth thử. Firestore có thể còn hồ sơ, index số và nhóm/tin thử; cần quản trị Firebase nếu muốn xóa. Không thay đổi Rules hoặc cấu hình triển khai.
- **Chưa xác nhận:** Chạy bằng Firebase SDK và HTTPS, không phải UI. Chưa có xác nhận FCM thật trên hai thiết bị, ảnh notification hoặc điều hướng từ notification. Ảnh UI nhóm hiện có thuộc bản demo.

## Phase 2 — Kiểm thử vòng đời FCM, quyền nhóm và mốc đọc

- **Nhánh local:** `fix/tv2-phase-2-acceptance`, nền `30b9ef9`. Không mở PR.
- **Đã làm:** Tuần tự hóa đăng ký FCM theo UID hiện tại, bỏ callback token thuộc phiên cũ, thu hồi token cài đặt sau đăng xuất (thử lại nếu offline) và trước khi đăng ký cho UID khác. Xóa thông báo cũ khi rời phiên. Giữ luồng xóa document thiết bị trực tiếp khi Firestore online; nếu không xóa được, token bị thu hồi khi kết nối lại và backend có thể dọn document khi FCM báo token không hợp lệ.
- **Kiểm thử:** 25 unit Android (5 ca mới về token), 37 backend (API fixture và Firestore Emulator), 3 Android chat sync/Room với fixture, 1 Espresso nhóm ở bản demo. Build debug và lint thành công. [Ảnh nhóm](../../screenshots/phase-2-tv2/): tạo nhóm, thêm thành viên, màn admin và màn thành viên không có quyền admin.
- **Chưa nghiệm thu môi trường thật:** Cần TV4 bàn giao `MESSAGE_API_BASE_URL` HTTPS và xác nhận Rules đã deploy; cùng TV3 dùng hai thiết bị và ba tài khoản kiểm tra FCM thật khi đổi token/đăng xuất offline, chạm thông báo cũ, quyền nhóm sau khi bị xóa và receipt B/C. Cloudinary và `google-services.json` không thay cho URL API. Không có ảnh FCM thật từ lượt này.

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
