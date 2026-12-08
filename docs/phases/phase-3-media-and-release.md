# Phase 3 — Multimedia, avatar, Maps và phát hành bài nộp

Đầu vào: Phase 2 đã gửi text và FCM ổn định; UI media/hồ sơ theo `docs/UI_SPEC.md` §4–6. Mục tiêu: hoàn thiện ảnh, camera, voice, video, file, vị trí, tính năng sáng tạo; kiểm thử và đóng gói bài nộp cho nhóm 4 người.

| Người | Gói việc chính | Kiểm thử |
|---|---|---|
| TV1 | Mở rộng Room/outbox cho `localMediaPath` và `mediaUrl`, bảo đảm retry API không upload lại; kiểm tra migration/schema, build release và đóng gói. | Media outbox offline, app restart giữa upload/API, DAO + lint. |
| TV2 | Photo Picker và sửa avatar hồ sơ bằng `MediaRepository`; hoàn thiện EN/VI, dark mode, báo cáo Word và khai báo AI cùng cả nhóm. | Avatar đổi trên hai máy; đăng xuất/đăng nhập vẫn hiển thị đúng. |
| TV3 | Bubble ảnh/voice/video/file/location, preview/viewer, chia sẻ/sao chép tin, layout xoay màn hình/tablet, kịch bản demo 2 máy. | Espresso luồng chat, nội dung hiển thị EN/VI, deep link. |
| TV4 | Vercel ký upload và kiểm tra tải ảnh/tệp riêng tư; camera `FileProvider`, `AudioRecorder`/`AudioPlayer`, Media3, `LocationMapFragment`, `ACTION_DIAL`; bàn giao cấu hình test cho TV2/TV3. | Quyền tải ảnh/tệp, file quá dung lượng, URI bị thu hồi, audio <1s, quyền camera/location bị từ chối. |

## Quy tắc tích hợp

- Ảnh/tệp được copy vào thư mục nội bộ trước khi enqueue. Worker giữ `clientId` khi retry; Vercel giữ cùng định danh Cloudinary để lần gửi lại không tạo thêm asset hoặc message. Khi gửi thành công, app dọn bản tạm.
- Ảnh/tệp riêng tư trong Chat đi qua Vercel với Cloudinary `authenticated`. Luồng này giới hạn 3 MiB trên cả Android và server theo giới hạn request của Vercel. Media khác tiếp tục theo phân công Phase 3. [Hợp đồng và ca kiểm tra ảnh/tệp riêng tư](../../backend/README.md#ảnh-và-tệp-riêng-tư-trong-chat)
- Avatar bắt đầu được nghiệm thu ở Phase 3; ảnh nhóm có thể dùng cùng helper. Không thêm private key Vercel/Firebase Admin vào APK hoặc ZIP.

## Nghiệm thu và nộp

1. Chạy toàn bộ Unit Test, DAO/Espresso, Rules Emulator, backend API tests và Android Lint; không có test fail hoặc warning nghiêm trọng. Rà UI contract cho mọi màn với light/dark, EN/VI, font scale 1.3 và vùng chạm 48dp.
2. Demo hai thiết bị: offline outbox, text/nhóm, đủ media, Maps, gọi điện, chia sẻ, EN/VI, dark mode, xoay màn hình, tablet; máy nhận đóng app vẫn nhận push và mở đúng phòng khi chạm.
3. Nộp `.apk`, `screenshots/`, báo cáo `.docx`, mã nguồn Android + backend Vercel/Firestore và `.git/`; loại `build/`, `.gradle/`, keystore, `local.properties`, service account JSON và `TaiLieu/`.
4. File ZIP cho nhóm 4 người: `GroupXX_MSSV1_MSSV2_MSSV3_MSSV4.zip`. README giải thích cấu hình Firebase Spark, Vercel environment variables, Cloudinary preset và phần dùng AI.
