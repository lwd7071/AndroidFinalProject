# Phase 3 — Multimedia, avatar, Maps và phát hành bài nộp

Đầu vào: Phase 2 đã gửi text và FCM ổn định; UI media/hồ sơ theo `docs/UI_SPEC.md` §4–6. Mục tiêu: hoàn thiện ảnh, camera, voice, video, file, vị trí, tính năng sáng tạo; kiểm thử và đóng gói bài nộp cho nhóm 4 người.

| Người | Gói việc chính | Kiểm thử |
|---|---|---|
| TV1 | Mở rộng Room/outbox cho `localMediaPath` và `mediaUrl`, bảo đảm retry API không upload lại; kiểm tra migration/schema, build release và đóng gói. | Media outbox offline, app restart giữa upload/API, DAO + lint. |
| TV2 | Photo Picker và sửa avatar bằng `AvatarMediaRepository`; hoàn thiện EN/VI, dark mode, báo cáo Word và khai báo AI cùng cả nhóm. | Avatar đổi trên hai máy; đăng xuất/đăng nhập vẫn hiển thị đúng. |
| TV3 | Bubble ảnh/voice/video/file/location, preview/viewer, chia sẻ/sao chép tin, layout xoay màn hình/tablet, kịch bản demo 2 máy. | Espresso luồng chat, nội dung hiển thị EN/VI, deep link. |
| TV4 | Vercel ký upload và kiểm tra tải ảnh/tệp riêng tư; camera `FileProvider`, `ChatVoiceRecording`, Media3, `LocationMapFragment`, gọi thoại/video trong Convo; bàn giao cấu hình test cho TV2/TV3. | Quyền tải ảnh/tệp, file quá dung lượng, URI bị thu hồi, audio <1s, quyền camera/location bị từ chối. |

## Quy tắc tích hợp

- Ảnh/tệp được copy vào thư mục nội bộ trước khi enqueue. Worker giữ `clientId` khi retry; Vercel giữ cùng định danh Cloudinary để lần gửi lại không tạo thêm asset hoặc message. Khi gửi thành công, app dọn bản tạm.
- Ảnh từ Camera được chuẩn hóa thành JPEG. Ghi âm AAC/M4A dài 1 giây đến 2 phút. Video chọn từ thiết bị ở định dạng MP4. Ảnh và tệp dùng Vercel với Cloudinary `authenticated`, tối đa 3 MiB. Audio/video dùng chữ ký từ Vercel để upload trực tiếp lên Cloudinary, tối đa 20.000.000 byte. Chia sẻ vị trí yêu cầu xác nhận trước khi gửi và chỉ lưu tọa độ trong tin nhắn. [Hợp đồng gửi và tải media](../CONTRACTS.md#2-api-vercel-post-apimessages)
- Avatar cá nhân gọi `/api/profile-avatar`. `/api/media-upload` hỗ trợ ký và xác nhận ảnh nhóm cho admin. Không thêm private key Vercel/Firebase Admin vào APK hoặc ZIP.

## Nghiệm thu và nộp

1. Chạy toàn bộ Unit Test, DAO/Espresso, Rules Emulator, backend API tests và Android Lint; không có test fail hoặc warning nghiêm trọng. Rà UI contract cho mọi màn với light/dark, EN/VI, font scale 1.3 và vùng chạm 48dp.
2. Demo hai thiết bị: offline outbox, text/nhóm, đủ media, Maps, gọi điện, chia sẻ, EN/VI, dark mode, xoay màn hình, tablet; máy nhận đóng app vẫn nhận push và mở đúng phòng khi chạm.
3. Nộp `.apk`, `screenshots/`, báo cáo `.docx`, mã nguồn Android + backend Vercel/Firestore và `.git/`; loại `build/`, `.gradle/`, keystore, `local.properties`, service account JSON và `TaiLieu/`.
4. File ZIP cho nhóm 4 người: `GroupXX_MSSV1_MSSV2_MSSV3_MSSV4.zip`. README giải thích cấu hình Firebase Spark, Vercel environment variables, Cloudinary preset và phần dùng AI.

## Kịch bản Demo 2 máy (6 phút + 4 phút vấn đáp)

Chuẩn bị sẵn 2 thiết bị (Máy A — tài khoản 1, Máy B — tài khoản 2; có sẵn tài khoản 3 cho nhóm), bật kết nối mạng và cài bản APK debug/release cùng dự án Firebase & Vercel thật.

| Mốc thời gian | Luồng trình diễn | Điểm cần chỉ rõ theo Rubric |
|---|---|---|
| **0:00 – 1:00** | **Tài khoản & Danh bạ:** Máy A đăng nhập (hoặc minh họa đăng ký trùng SĐT rollback chuẩn), tìm Máy B bằng SĐT, thêm liên hệ, mở Hồ sơ người khác mở lựa chọn **Gọi thoại / Gọi video**, rồi bấm **Nhắn tin**. | Auth/Firestore transaction `phone_index`, cuộc gọi dùng WebRTC, app tạo phòng DIRECT trong Room trước khi vào Chat. |
| **1:00 – 2:15** | **Chat 1-1 Realtime & Offline Outbox:** Máy A bật chế độ máy bay, gửi 2 tin nhắn chữ (hiện `Đang chờ gửi`); tắt máy bay → tự gửi không trùng, Máy B nhận realtime kèm trạng thái `Đã chuyển đến / Đã đọc`. | Offline-first Room SSOT, WorkManager giữ `clientId` chống trùng. |
| **2:15 – 3:15** | **Chat Nhóm & FCM khi đóng app:** Mở/tạo nhóm từ menu `+` trên Danh bạ, xem quyền Admin/Thành viên ở Thông tin nhóm; đóng hẳn app Máy B, Máy A gửi tin → Máy B hiện thông báo FCM, chạm mở đúng phòng. | Phân quyền nhóm qua Vercel API, `ChatMessagingService` + deep link. |
| **3:15 – 4:45** | **Multimedia, Maps & Sáng tạo:** Mở Sheet đính kèm 1 tầng (6 mục), gửi ảnh/tệp riêng tư qua Vercel, xem toàn màn hình (`ImageViewerFragment`), phát video (`VideoPlayerFragment`), mở vị trí (`LocationMapFragment` → Mở bằng Bản đồ), nhấn giữ bong bóng để **Chia sẻ (`ACTION_SEND`) / Sao chép**. | Cloudinary `authenticated`, ảnh/tệp ≤ 3 MiB, audio/video ≤ 20.000.000 byte, giữ tỷ lệ ảnh & vị trí phát video khi xoay, không xin quyền vị trí chỉ để xem. |
| **4:45 – 6:00** | **EN/VI, Dark mode, Xoay màn hình & Tablet:** Vào Cá nhân đổi Tiếng Việt ↔ English và Sáng ↔ Tối; xoay ngang giữ nguyên bản nháp chữ; minh họa giao diện hai pane `sw600dp` trên tablet. | `AppCompatDelegate.setApplicationLocales`, `SavedStateHandle`, Material 3 DayNight. |

## Nghiệm thu TV3 (Chặng 1–3) — 14/12/2026

- **Đạt phần việc độc lập của TV3 trên `dev`:**
  - Hoàn thiện Sheet đính kèm 1 tầng 6 mục (`ChatAttachmentSheet`), Bubble 6 loại media (`MessageAdapter`), long-press Chia sẻ/Sao chép cho media, `ImageViewerFragment`, `VideoPlayerFragment` + `VideoPlayerViewModel`, `LocationMapFragment`, nút Gọi điện `ACTION_DIAL` ở `UserProfileFragment` và điều hướng Safe Args.
  - **i18n EN/VI:** Khớp 100% key dịch (`strings.xml` 193/193, `account_strings.xml` 66/66).
  - **Espresso trên `Pixel_API_36` (`-PdemoInbox=true`):** Qua **8/8 ca** (`InboxToChatEspressoTest` 5/5 gồm Sheet 6 mục, giữ draft, chia sẻ link Maps, điều hướng `LocationMapFragment` & `VideoPlayerFragment`; `DemoGroupTest` 1/1; `InboxE2eTest` 2/2).
  - **Fallback `local.properties`:** Tạm ẩn `android/local.properties` và chạy `./gradlew testDebugUnitTest lintDebug` đạt **100% (`BUILD SUCCESSFUL`)**, đã khôi phục `local.properties`.
- **Còn chờ ghép tại mốc 14/12/2026:** TV4 hoàn thiện Camera `FileProvider`, `AudioRecorder`/`AudioPlayer`, Media3 `PlayerView`, `SupportMapFragment` và upload avatar; TV2 nối Photo Picker sửa avatar & tổng hợp báo cáo `.docx`; TV1 hoàn thiện media outbox offline, build release và đóng gói. [Nhật ký TV3](../progress/TV3.md)
