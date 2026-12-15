# Tiến độ TV4 — Media, Maps, Vercel API

## 2026-12-15 — Phase 3 — Media, vị trí và bàn giao

- Dựa trên `origin/dev` sau PR #33. Chat có camera FileProvider và ảnh JPEG đã xoay theo EXIF, ghi/phát M4A, chọn MP4 và gửi vị trí hiện tại một lần. Dùng trình xem Media3 và SupportMapFragment đã có trên dev.
- Backend nhận `AUDIO`, `VIDEO`, `LOCATION`; ký trực tiếp Cloudinary cho voice, video, avatar và ảnh nhóm. Backend kiểm tra kích thước thực trước khi lưu, kiểm tra quyền của người phát và chỉ trả link đọc ngắn hạn cho thành viên.
- **Nghiệm thu Vercel + Cloudinary thật:** Trên `https://convo-api-delta.vercel.app` với Firebase test `android-final-project-211ad`, dùng tài khoản và cuộc trò chuyện DIRECT riêng cho nghiệm thu. Cả IMAGE (PNG) và FILE (TXT) đều gửi thành công. Gửi lại cùng clientId giữ biên nhận gốc và trả created: false. Người nhận tải đúng từng byte với Cache-Control private, no-store. Tài khoản ngoài phòng nhận 403 khi gửi hoặc tải.
- **Còn mở:** Vercel báo Preview của commit 3d8a6e3 đã deploy thành công. Preview yêu cầu tài khoản Vercel có quyền dự án nên chưa nghiệm thu những endpoint mới ở đó. Máy ảo API 37 chưa cấp quyền ADB.
- TV2/TV3 dùng [hướng dẫn upload, smoke test và cấu hình Maps](../../backend/README.md#upload-ký-cho-âm-thanh-video-và-ảnh-đại-diện). Cần cấp Maps API key test qua kênh riêng.

## 2026-12-14 — Phase 2 — Sửa nhóm thiếu adminIds, tách FCM waitUntil và chuẩn hóa hợp đồng API

- **Trạng thái:** Chờ review (working tree trên `dev`).
- **Đã làm:** Sửa [groups.js](../../backend/lib/groups.js) tương thích nhóm cũ thiếu `adminIds`/`title`; tách `notifyRecipients` khỏi đường chờ HTTP 200 bằng `@vercel/functions` `waitUntil` tại [messages.js](../../backend/lib/messages.js) và [api/messages.js](../../backend/api/messages.js); tách mã `403 PROFILE_REQUIRED` khi thành viên gửi thiếu hồ sơ; chuẩn hóa error body `{code, message}` ở `groups.js` và [conversation-preferences.js](../../backend/lib/conversation-preferences.js); bổ sung 4 ca hồi quy trong [messages-api.test.js](../../backend/test/messages-api.test.js); đồng bộ [CONTRACTS.md](../CONTRACTS.md) và [backend/README.md](../../backend/README.md).
- **Bằng chứng:** [Nghiệm thu Phase 2](../phases/phase-2-core-chat.md#nghiệm-thu-sửa-lỗi-và-đồng-bộ-hợp-đồng-ngày-14122026).
- **Kiểm thử:** `messages-api.test.js` đạt **27/27**, `wallpaper-api.test.js` đạt **2/2**, Firestore Rules qua **13/13** (tổng `npm test` **42/42**), kiểm tra hợp đồng `405 METHOD_NOT_ALLOWED` với [CONTRACTS.md](../CONTRACTS.md) đạt.
- **Còn lại / vướng mắc:** Cần deploy bản `backend/` mới lên Vercel (đã thêm `@vercel/functions` vào `package.json`/`package-lock.json`) rồi chạy smoke HTTPS/FCM thật trên môi trường test dùng chung; tiếp tục các hạng mục media/Maps Phase 3.
- **Bàn giao / cần phối hợp:** Thông báo TV1/TV2/TV3 khi bản Vercel mới lên Ready để chạy lại smoke HTTPS/FCM thật.

## 2026-12-09 — Phase 3 — API ảnh và tệp riêng tư qua Vercel và Cloudinary

- **Trạng thái:** Đã merge vào `dev` qua [PR #20](https://github.com/lwd7071/AndroidFinalProject/pull/20) (`30b9ef9`) và [PR #23](https://github.com/lwd7071/AndroidFinalProject/pull/23) (`849a421`).
- **Đã làm:** Bổ sung `backend/api/chat-media.js` và `backend/lib/chat-media.js` xử lý upload và kiểm tra quyền tải ảnh/tệp riêng tư trong Chat qua Vercel với Cloudinary `authenticated` (giới hạn 3 MiB), cập nhật `backend/lib/messages.js` và `backend/lib/message-actions.js`. Sửa bảo toàn phần mở rộng tên tệp trên Cloudinary ở [PR #23](https://github.com/lwd7071/AndroidFinalProject/pull/23).
- **Bằng chứng:** [PR #20](https://github.com/lwd7071/AndroidFinalProject/pull/20) (`116b32c`), [PR #23](https://github.com/lwd7071/AndroidFinalProject/pull/23) (`bcc8e0a`), [hợp đồng ảnh/tệp riêng tư](../../backend/README.md#ảnh-và-tệp-riêng-tư-trong-chat).
- **Kiểm thử:** Mở rộng `backend/test/messages-api.test.js` cho luồng ảnh/tệp riêng tư và đuôi tệp Cloudinary; đợt hồi quy ngày 10/12 đạt 38/38 bài backend (13 Firestore Rules và 25 API).
- **Còn lại / vướng mắc:** Camera `FileProvider`, `AudioRecorder`/`AudioPlayer`, Media3, `LocationMapFragment`, `ACTION_DIAL` và kiểm thử biên (file quá dung lượng, URI bị thu hồi, audio <1s, quyền camera/location bị từ chối) theo [Phase 3](../phases/phase-3-media-and-release.md).
- **Bàn giao / cần phối hợp:** TV1/TV3 tích hợp endpoint `chat-media` cho outbox và UI bubble; TV2 phối hợp cấu hình upload avatar.

## 2026-12-09 — Phase 2 — Nghiệm thu backend sau PR #17

- **Trạng thái:** Đã merge vào `dev` qua [PR #19](https://github.com/lwd7071/AndroidFinalProject/pull/19) (`b52f031`).
- **Bằng chứng:** [PR #19](https://github.com/lwd7071/AndroidFinalProject/pull/19), commits `cfb48a5`..`a0efb60`.
- **Mã đối chiếu** [PR #17 đã merge](https://github.com/lwd7071/AndroidFinalProject/pull/17) tại `4ae65ad`. `dev` tại `44cebff` có cùng Firestore Rules. [Rules theo commit](https://github.com/lwd7071/AndroidFinalProject/blob/4ae65ad7be18c194fa2683303ccdc2a2c722c0c2/backend/firestore.rules) có SHA-256 `0a6fd708e29c4d828df33df92e0f9e6061f7a8599e06aa3880c615fcfa5ae988`.
- **Đã kiểm tra** Chạy `node --test backend/test/messages-api.test.js backend/test/wallpaper-api.test.js` trên commit merge. 19/19 test mô phỏng đạt, gồm gửi lại cùng `clientId`, chặn người ngoài nhóm, cấm thành viên đã rời gửi lại và chỉ chọn token người nhận.
- **URL bàn giao cho TV1** [`https://convo-api-delta.vercel.app`](https://convo-api-delta.vercel.app). `POST /api/messages` đã chạy lại sau khi xử lý lỗi runtime `ERR_REQUIRE_ESM`. Request thiếu hoặc dùng ID token không hợp lệ trả `401`.
- **HTTPS với Firebase test `android-final-project-211ad`** Dùng tài khoản Firebase Auth và nhóm thử riêng. Thành viên gửi tin thành công. Gửi lại cùng `clientId` trả `created: false` và Firestore chỉ có một bản ghi cho tin đó (`94d1c28c-7601-454d-8838-9741224b0919`). Người nhận đọc được tin. Tài khoản ngoài nhóm bị API và Firestore từ chối với `403`.
- **Firestore Rules** Đã publish [Rules của PR #17](https://github.com/lwd7071/AndroidFinalProject/blob/4ae65ad7be18c194fa2683303ccdc2a2c722c0c2/backend/firestore.rules) lên Firebase test `android-final-project-211ad`, database `(default)`, ngày 09/12/2026. Tài khoản nhận đọc tin được (`200`). Đọc tùy chọn cuộc trò chuyện chưa được tạo trả `404 NOT_FOUND` sau khi publish.
- **Android** Gradle Sync trong Android Studio hoàn tất và `assembleDebug` báo `BUILD SUCCESSFUL`. Đã cài APK bằng ADB và mở Convo trên máy ảo Google Play API 37. ADB xác nhận Android đã khởi động xong và `MainActivity` đang chạy.
- **FCM trên máy ảo API 37** Đạt ca DIRECT với bản APK debug gốc. Đưa Convo xuống nền, gửi tin mới qua API Vercel bằng tài khoản thử. Android đăng thông báo Convo có tag trùng `clientId` `3158a1c3-598b-4dfa-9dc8-d34e77e97e5c`. Chạm thông báo mở đúng cuộc trò chuyện và thấy tin vừa gửi. Lần này sử dụng một máy ảo làm thiết bị nhận và API làm thiết bị gửi.
- **Chạy lại smoke test** Dùng GROUP thử có A và B là thành viên, C ở ngoài. Để B chạy nền và cho phép thông báo. Đặt `TV4_API_BASE_URL` thành origin đã xác nhận, `TV4_GROUP_ID` thành ID của nhóm, đặt các Firebase ID token ngắn hạn của A/B/C lần lượt vào `TV4_SENDER_ID_TOKEN`, `TV4_RECIPIENT_ID_TOKEN`, `TV4_OUTSIDER_ID_TOKEN` trên phiên chạy cục bộ. Chạy `node backend/smoke/phase2-https.mjs` từ gốc repo. Script kiểm tra 401 thiếu token, 403 với C, một tin sau hai lần gửi, B đọc được tin và C bị Rules từ chối. Ghi bằng chứng thiết bị B nhận đúng một thông báo và A/C không nhận. Không đưa token vào PR hoặc log.

## 2026-12-07 — Phase 2 — API gửi TEXT

- **Trạng thái:** Đã merge vào `dev` qua [PR #15](https://github.com/lwd7071/AndroidFinalProject/pull/15) (`7283275`).

- **Đã làm:** Thêm `POST /api/messages` bằng Firebase Admin SDK. Xác thực ID token và quyền thành viên, tạo DIRECT cùng tin đầu trong transaction, cập nhật `lastMessage*` theo thời gian Firestore và giữ nguyên biên nhận khi retry cùng `clientId`.
- **FCM:** Sau commit, gửi `{conversationId, clientId}` đến token thiết bị của các thành viên còn lại. Lỗi đọc thiết bị hoặc gửi FCM được ghi log, tin đã lưu vẫn thành công.
- **Kiểm thử:** `node --test backend/test/messages-api.test.js` chạy qua 11/11 test với Firebase mô phỏng, gồm `400/401/403/409/503`, tạo DIRECT, retry đồng thời, quyền GROUP, danh sách thiết bị, lỗi FCM và xóa token hết hạn mà vẫn giữ token mới đăng ký.
- **Bàn giao:** [Hướng dẫn deploy, kiểm tra HTTPS và test hai máy](../../backend/README.md). Lockfile npm đã đồng bộ trong PR #15. Kết quả kiểm tra tiếp theo được ghi ở mục ngày 09/12.

## 2026-12-04 — Phase 2 — Bàn giao Vercel và FCM

- **Trạng thái:** Chưa có mục bàn giao API HTTPS test trên `dev`. API giả hiện dùng cho Firebase Emulator.
- **Còn lại / vướng mắc:** `POST /api/messages`, URL HTTPS test, tài liệu deploy, kiểm thử quyền gửi và idempotency, gửi FCM sau commit.
- **Bàn giao / cần phối hợp:** Đối chiếu với TV1 cách xử lý lỗi gateway, `clientId` và `memberNames` khi tạo DIRECT. Phối hợp TV2–TV3 kiểm tra thông báo trên hai máy. Media, Cloudinary và Maps thuộc [Phase 3](../phases/phase-3-media-and-release.md).

## 2026-11-30 — Phase 1 — Theme tokens, Component styles và PermissionRequester

- **Trạng thái:** Đã merge vào `dev` qua [PR #6](https://github.com/lwd7071/AndroidFinalProject/pull/6).
- **Đã làm:**
  - Thiết lập Primitive color tokens chuẩn Material 3 cho Light mode (`values/colors.xml`) và Dark mode (`values-night/colors.xml`) theo hợp đồng CONTRACTS.md §5.
  - Cấu hình Semantic color roles và hệ thống Bar styles trong `values/themes.xml` và `values-night/themes.xml`.
  - Khai báo hệ thống Spacing bội số 4dp, Typography và kích thước touch target 48dp trong `values/dimens.xml`.
  - Định nghĩa các component styles dùng chung `Widget.Chat.*`: PrimaryButton, Input (OutlinedBox), Toolbar, BottomNavigationView, MessageOutgoing, MessageIncoming và background drawable bong bóng chat bo góc 16dp.
  - Hiện thực helper `PermissionRequester.java` (`vn.edu.lwd7071.androidfinalproject.core`) hỗ trợ xin quyền runtime với Activity Result API, tích hợp rationale dialog, settings redirect và hỗ trợ cả Activity lẫn Fragment.
  - Bổ sung chuỗi i18n cho quyền vào `values/strings.xml` và `values-vi/strings.xml`.
- **Bằng chứng:** Nhánh `feat/tv4-foundation`. Các file: `core/PermissionRequester.java`, `res/values/colors.xml`, `res/values-night/colors.xml`, `res/values/themes.xml`, `res/values-night/themes.xml`, `res/values/dimens.xml`, `res/values/styles.xml`, `res/drawable/bg_message_*.xml`.
- **Kiểm thử:** Kiểm tra XML resources cú pháp hợp lệ, ánh xạ attribute `?attr/...` đầy đủ, contrast tỷ lệ chữ và nền trên 4.5:1, hỗ trợ font scale tự động và chuyển đổi mượt mà giữa Light/Dark mode.
- **Còn lại / vướng mắc:** Không có trong gói theme và quyền runtime.
- **Bàn giao / cần phối hợp:**
  - TV2 và TV3 sử dụng các style `Widget.Chat.*`, `@dimen/spacing_*` và `?attr/color*` thay vì hardcode kích thước hay màu sắc.
  - TV3 và TV2 gọi `new PermissionRequester(fragment/activity)` khi cần xin quyền runtime (thông báo, camera, ghi âm, vị trí).
