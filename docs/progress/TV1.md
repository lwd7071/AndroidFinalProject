# Tiến độ TV1 — Core, Room, Sync

## 2026-12-02 — Phase 2 — Kiểm thử Android và API giả

- **Trạng thái** Chờ review.
- **Đã làm** Chat mở 50 tin gần nhất và giữ vị trí khi tải thêm hoặc khi Activity tạo lại. Truy vấn xác nhận gửi chỉ đọc các phòng thuộc tài khoản hiện hành, kể cả khi DIRECT chưa có trên Firestore. Bổ sung API giả chạy cục bộ cho bản debug dùng Firebase Emulator.
- **Bằng chứng** Nhánh `feat/tv1-phase-2-chat` gửi vào `dev`. [PR #8](https://github.com/lwd7071/AndroidFinalProject/pull/8) · [Cách chạy kiểm thử](../../README.md#kiểm-tra-chat-phase-2-tv1)
- **Kiểm thử** Cả 7 bài `AccountsSmokeTest` qua. Kiểm thử Chat qua ca mở 50 rồi tải 100 tin, tạo lại Activity và nhận tin trực tiếp với mốc đọc cập nhật. Hai emulator qua ca lưu tin DIRECT trong Room khi mất mạng, gửi lại cùng `clientId`, đối chiếu một bản ghi trên Firestore Emulator và badge 1 trên máy nhận. Máy nhận gửi tin vào nhóm mẫu và máy gửi đồng bộ được tin cùng badge 102. Qua 15/15 unit test. Android Lint có 0 lỗi, 39 cảnh báo.
- **Còn lại** Tích hợp URL HTTPS test của TV4, kiểm tra FCM mở đúng phòng và nghiệm thu với nhóm.
- **Bàn giao** TV2 xác nhận payload quản lý nhóm và mốc đọc. TV3 review trạng thái Chat/Inbox, phân trang và vị trí cuộn. TV4 đối chiếu hợp đồng gửi tin với API HTTPS.

## 2026-12-02 — Phase 2 — Room chat, outbox và đồng bộ

- **Trạng thái:** Chờ review.
- **Đã làm:** Thêm Room v2 và migration giữ tin chờ, tạo DIRECT trong Room và nối Chat chữ qua repository. Outbox dùng WorkManager theo UID, giữ `clientId` khi retry và khôi phục tin chờ. Inbox nối đồng bộ, mốc đọc và số chưa đọc. Firestore Rules cấp quyền theo thành viên và admin nhóm.
- **Bằng chứng:** Nhánh cục bộ `feat/tv1-phase-2-chat` từ `dev` tại `90036b9`. Xem [cách chạy fixture](../../README.md#kiểm-tra-chat-phase-2-tv1) và [hợp đồng Phase 2](../CONTRACTS.md).
- **Kiểm thử:** Build debug thành công. Qua 14/14 unit test, 6/6 bài Android có Firebase Emulator, 3/3 Espresso demo và 8/8 bài Firestore Rules. Smoke Auth hai tài khoản trên Firebase Emulator qua. Lint có 0 lỗi và 39 cảnh báo. Đã kiểm thử bù 101 tin cùng timestamp khi 50 tin cuối có sẵn trong Room, cùng khôi phục outbox với API giả.
- **Còn lại / vướng mắc:** Cần URL HTTPS test của TV4 để kiểm thử gửi thật qua Vercel và FCM. Cần xác nhận mốc nghiệm thu hai thiết bị và tích hợp quản lý nhóm với TV2–TV3.
- **Bàn giao / cần phối hợp:** TV2 đối chiếu `lastReadAt`/`lastReadIds` và payload nhóm. TV3 kiểm tra phân trang, trạng thái Inbox/Chat và mở phòng khi bấm FCM. TV4 dùng `clientId`, thời gian server và transaction ghi tin đầu theo CONTRACTS.

## 2026-11-27 — Phase 1 — Nền Android, Room và Firestore Rules

- **Trạng thái:** Chờ review.
- **Đã làm:** Dựng Gradle Wrapper 8.13 và app Java, `ChatApplication`, `AppContainer`, Room v1 và DAO nền. Chốt chữ ký Auth/User cho phiên đăng nhập và hoàn tất hồ sơ. Thêm cấu hình Firebase Emulator, Firestore Rules và quy tắc giữ email đăng nhập trong Firebase Auth.
- **Bằng chứng:** Nhánh cục bộ `feat/phase-1-foundation`. APK debug tại `android/app/build/outputs/apk/debug/app-debug.apk`. Xem [README](../../README.md) để dựng và chạy lại kiểm thử.
- **Kiểm thử:** `assembleDebug`, `testDebugUnitTest` (3/3) và `lintDebug` thành công. Cài và mở APK trên Android Emulator. `connectedDebugAndroidTest -PuseFirebaseEmulators=true` qua 3/3 bài, gồm hai bài Room và một bài kết nối Auth/Firestore. `npm test` qua 6/6 bài Firestore Rules. JVM test và Firebase CLI chạy qua đường dẫn ASCII theo README để tránh lỗi Java trên Windows.
- **Còn lại / vướng mắc:** Chưa cấu hình dự án Firebase thật. Luồng đăng ký, hoàn tất hồ sơ, danh bạ, EN/VI và demo hai tài khoản cần tích hợp với phần việc TV2–TV4.
- **Bàn giao / cần phối hợp:** TV2 nối Auth/User repository vào `AppContainer` và gọi xóa dữ liệu Room khi kết thúc phiên. TV3 dùng các interface đã chốt và fake repository khi dựng màn. Nhóm xác nhận `applicationId` hiện tại trước khi đăng ký Android app trên Firebase thật.
