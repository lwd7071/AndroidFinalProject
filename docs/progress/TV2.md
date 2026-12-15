# Tiến độ TV2 — Auth, Contacts, Profile

## Phase 3 — Đổi ảnh đại diện cá nhân

- **Nhánh local:** `feat/tv2-phase-3-avatar`, nền `dev` tại `23a1d18`.
- **Đã làm:** Photo Picker, xem trước và xác nhận ảnh trong Chỉnh sửa hồ sơ; nén JPEG trước khi gửi. API Vercel xác thực UID, ký Cloudinary ở server và chỉ cập nhật hồ sơ sau upload. Cá nhân và hồ sơ người khác đọc avatar mới qua Firestore/Room. Không thay đổi môi trường dùng chung.
- **Đã kiểm tra:** 39 Android unit, 51 backend/API/Firestore Rules, build APK và APK test; lint 0 lỗi. `AvatarFlowTest` pass trên AVD API 37 với hai tài khoản thử luân phiên, API avatar cục bộ và Firebase Emulator; kiểm tra xem trước, hủy, lưu, xem từ tài khoản khác, đăng nhập lại và ảnh lỗi. [6 ảnh và cách chạy](../../screenshots/phase-3-tv2/README.md). Chưa upload Cloudinary thật hay xác nhận trên hai máy.
- **Bàn giao TV4:** [Hợp đồng API và các bước nghiệm thu](../../backend/README.md#ảnh-đại-diện-cá-nhân-post-apiprofile-avatar). Xác nhận cơ chế ảnh hồ sơ công khai theo URL trên môi trường test, deploy backend/Rules và bàn giao để kiểm tra EN/VI, sáng/tối, hủy/lỗi mạng và đăng nhập lại trên hai thiết bị.

## 2026-12-14 — Phase 1 — Xử lý NoCredentialException, đồng bộ SPEC và nghiệm thu Auth/Hồ sơ

- **Trạng thái:** Chờ review (working tree trên `dev`).
- **Đã làm:** Xử lý `NoCredentialException` tại [AccountFragment.java](../../android/app/src/main/java/vn/edu/lwd7071/androidfinalproject/ui/account/AccountFragment.java) (mã `GOOGLE_SIGN_IN_NO_CREDENTIAL` cùng chuỗi EN/VI trong `account_strings.xml`), đồng bộ [SPEC.md §6.1](../SPEC.md#61-tài-khoản--xác-thực) cho nhánh `ROLLBACK_INCOMPLETE` và bước preflight `Source.SERVER` trong `createProfile`.
- **Bằng chứng:** [Nghiệm thu Phase 1](../phases/phase-1-foundation.md#nghiệm-thu-lại-ngày-14122026).
- **Kiểm thử:** `backend/smoke/accounts.mjs` đạt **1/1**, Firestore Rules qua **13/13**, `AccountsSmokeTest` qua **8/8** (trong lượt 16/16 Phase 1 + Room trên `Pixel_API_36` với Firebase Emulators), Android Lint hết cảnh báo `CredentialManagerMisuse` (0 lỗi, 56 cảnh báo).
- **Còn lại / vướng mắc:** Lượt 14/12 chạy trên Firebase Emulators cục bộ, chưa chạy lại đăng nhập Google trên Firebase thật; tiếp tục Phase 3 (Photo Picker và sửa avatar hồ sơ qua `MediaRepository`).
- **Bàn giao / cần phối hợp:** Phối hợp TV4 cấu hình upload avatar và TV3 kiểm tra hiển thị avatar trên hai máy.

## 2026-12-10 — Phase 2 — Tương thích FCM API 26 và xác nhận FCM thật

- **Trạng thái:** Đã merge vào `dev` qua [PR #24](https://github.com/lwd7071/AndroidFinalProject/pull/24) (`ee210ec`) và [PR #28](https://github.com/lwd7071/AndroidFinalProject/pull/28) (`75b8fa2`).
- **Đã làm:** Sửa đăng ký push FCM tương thích Android API 26 (`PushRegistration.java`, `AppContainer.java`). Đồng bộ kết quả nghiệm thu FCM thật cho vòng đời token khi đăng xuất offline, đổi tài khoản và xóa thành viên khỏi nhóm.
- **Bằng chứng:** [PR #24](https://github.com/lwd7071/AndroidFinalProject/pull/24) (`2482894`), [PR #28](https://github.com/lwd7071/AndroidFinalProject/pull/28) (`511a3e9`), [kết quả chạy lại FCM thật ngày 10/12](../phases/phase-2-core-chat.md#kết-quả-chạy-lại-fcm-thật-ngày-10122026).
- **Kiểm thử:** Đạt 4/4 ca FCM thật trên Z2467 (API 35) và Pixel Emulator (API 36) cùng 25/25 unit test Android (gồm 5 ca vòng đời token).
- **Còn lại / vướng mắc:** Phase 3: Photo Picker và sửa avatar hồ sơ qua `MediaRepository`, hoàn thiện EN/VI, dark mode, báo cáo Word và khai báo AI theo [Phase 3](../phases/phase-3-media-and-release.md).
- **Bàn giao / cần phối hợp:** Phối hợp TV4 cấu hình upload avatar và TV3 kiểm tra hiển thị avatar trên hai máy.

## 2026-12-09 — Phase 2 — Smoke HTTPS với ba tài khoản thật

- **Trạng thái:** Đã merge vào `dev` qua [PR #22](https://github.com/lwd7071/AndroidFinalProject/pull/22) (`e71611d`).
- **Bằng chứng:** [PR #22](https://github.com/lwd7071/AndroidFinalProject/pull/22), commit `02cd846`.
- **Firebase/Vercel:** `android-final-project-211ad` / `convo-api-delta.vercel.app`. Run ID `a00edb64`, **9/9 bước pass**: tạo Auth và hồ sơ A/B/C, tạo nhóm, phân quyền đổi tên/xóa, gửi và retry không trùng, mốc đọc B/C độc lập, C bị xóa không thể xem/đọc/gửi, thêm lại và tự rời.
- **Dọn dữ liệu:** Đã xóa ba tài khoản Auth thử. Firestore có thể còn hồ sơ, index số và nhóm/tin thử; cần quản trị Firebase nếu muốn xóa. Không thay đổi Rules hoặc cấu hình triển khai.
- **Chưa xác nhận (tại thời điểm 09/12):** Lượt này chạy bằng Firebase SDK và HTTPS, chưa qua UI. Các ca FCM thật trên hai thiết bị sau đó đã được xác nhận đạt 4/4 ở mục `2026-12-10` bên trên.

## 2026-12-09 — Phase 2 — Kiểm thử vòng đời FCM, quyền nhóm và mốc đọc

- **Trạng thái:** Đã merge vào `dev` qua [PR #22](https://github.com/lwd7071/AndroidFinalProject/pull/22) (`e71611d`).
- **Bằng chứng:** Nhánh `fix/tv2-phase-2-acceptance` (nền `30b9ef9`), commits `e346348`, `975c9b5`, `02cd846`.
- **Đã làm:** Tuần tự hóa đăng ký FCM theo UID hiện tại, bỏ callback token thuộc phiên cũ, thu hồi token cài đặt sau đăng xuất (thử lại nếu offline) và trước khi đăng ký cho UID khác. Xóa thông báo cũ khi rời phiên. Giữ luồng xóa document thiết bị trực tiếp khi Firestore online; nếu không xóa được, token bị thu hồi khi kết nối lại và backend có thể dọn document khi FCM báo token không hợp lệ.
- **Kiểm thử:** 25 unit Android (5 ca mới về token), 37 backend (API fixture và Firestore Emulator), 3 Android chat sync/Room với fixture, 1 Espresso nhóm ở bản demo. Build debug và lint thành công. [Ảnh nhóm](../../screenshots/phase-2-tv2/): tạo nhóm, thêm thành viên, màn admin và màn thành viên không có quyền admin.
- **Chưa nghiệm thu môi trường thật:** Cần TV4 bàn giao `MESSAGE_API_BASE_URL` HTTPS và xác nhận Rules đã deploy; cùng TV3 dùng hai thiết bị và ba tài khoản kiểm tra FCM thật khi đổi token/đăng xuất offline, chạm thông báo cũ, quyền nhóm sau khi bị xóa và receipt B/C. Cloudinary và `google-services.json` không thay cho URL API. Không có ảnh FCM thật từ lượt này.

## 2026-12-04 — Phase 2 — Bàn giao nhóm và token FCM

- **Trạng thái:** Chưa có mục bàn giao Phase 2 trên `dev`.
- **Còn lại / vướng mắc:** Group repository cho tạo/sửa/rời nhóm, kiểm tra quyền admin và quản lý FCM token theo vòng đời đăng nhập và từng thiết bị.
- **Bàn giao / cần phối hợp:** Đối chiếu payload nhóm, `lastReadAt` và `lastReadIds` với TV1. Phối hợp TV3 thử token đổi, đăng xuất và thông báo mở đúng phòng khi TV4 bàn giao API test.

## 2026-12-01 — Phase 1 — Auth, hồ sơ chữ và danh bạ

- **Trạng thái:** Đã merge vào `dev` qua [PR #5](https://github.com/lwd7071/AndroidFinalProject/pull/5).
- **Nhánh:** `feat/tv2-phase-1`, nền `dev` tại `66f475d`.
- **Đã làm:** Auth email/mật khẩu, khôi phục tài khoản thiếu hồ sơ (giữ nháp tên/SĐT trong phiên), transaction SĐT, sửa hồ sơ có avatar mặc định/email chỉ đọc, dialog đổi mật khẩu, dọn Room theo phiên, tìm và thêm liên hệ qua SĐT hoặc tiền tố tên, EN/VI và sáng/tối. Giữ bản demo Inbox độc lập với Firebase.
- **Đã kiểm tra:** build APK và APK test, 7 unit test, lint không lỗi, 6 test Firestore Rules và 1 smoke Auth + Firestore. Trên `Medium_Phone_API_37.0`: **10/10 Android test** (7 TV2, 2 Room, 1 Firebase foundation). Lần kiểm tra UI phát hiện rollback trùng SĐT đóng form trước khi hiện lỗi; đã sửa và chạy lại pass. [Kết quả từng testcase và 35 ảnh](../../screenshots/phase-1-tv2/README.md).
- **Còn lại:** review chéo và demo hai tài khoản cùng nhóm. Ca offline tự động chặn Firestore trước thao tác hồ sơ; không mô phỏng mất kết nối sau khi server nhận commit.
- **Bàn giao:** Xem lệnh build/run/test ở [README](../../README.md#chạy-thử-phase-1-auth-hồ-sơ-và-danh-bạ-tv2). TV3 tiếp tục dùng `UserRepository`; TV1 cần gắn phần hủy tác vụ nền theo phiên khi thêm WorkManager ở Phase 2.
