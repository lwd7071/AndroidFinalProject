# Tiến độ TV4 — Media, Maps, Vercel API

## 2026-12-09 - Phase 2 - Nghiệm thu backend sau PR #17

- **Mã đối chiếu** [PR #17 đã merge](https://github.com/lwd7071/AndroidFinalProject/pull/17) tại `4ae65ad`. `dev` tại `44cebff` có cùng Firestore Rules. [Rules theo commit](https://github.com/lwd7071/AndroidFinalProject/blob/4ae65ad7be18c194fa2683303ccdc2a2c722c0c2/backend/firestore.rules) có SHA-256 `0a6fd708e29c4d828df33df92e0f9e6061f7a8599e06aa3880c615fcfa5ae988`.
- **Đã kiểm tra** Chạy `node --test backend/test/messages-api.test.js backend/test/wallpaper-api.test.js` trên commit merge. 19/19 test mô phỏng đạt, gồm gửi lại cùng `clientId`, chặn người ngoài nhóm, cấm thành viên đã rời gửi lại và chỉ chọn token người nhận.
- **HTTPS** Domain Vercel được ghi ở mục About của repo là `https://convo-api-delta.vercel.app`. `GET /api/messages` và `GET /api/groups` đều trả `500 FUNCTION_INVOCATION_FAILED`. Preview của PR #17 yêu cầu xác thực Vercel. Cần xác nhận lại domain này sau khi xem Runtime Logs và xử lý lỗi.
- **Firebase test** Project `android-final-project-211ad`. Console yêu cầu bật xác minh hai bước với phiên hiện tại. Chưa xác nhận bản Rules đang chạy trên Firebase. Khi vào được Console, đối chiếu rules đã publish với file trên. Nếu khác, chạy `npm ci` và `npm test` trong `backend/`, sau đó từ cùng thư mục chạy `npx --no-install firebase deploy --only firestore:rules --project test` và kiểm tra lại bản publish.
- **Nghiệm thu tài khoản thật** Dùng GROUP thử có A và B là thành viên, C ở ngoài. Để B chạy nền và cho phép thông báo. Đặt `TV4_API_BASE_URL` thành origin đã xác nhận, `TV4_GROUP_ID` thành ID của nhóm, đặt các Firebase ID token ngắn hạn của A/B/C lần lượt vào `TV4_SENDER_ID_TOKEN`, `TV4_RECIPIENT_ID_TOKEN`, `TV4_OUTSIDER_ID_TOKEN` trên phiên chạy cục bộ. Chạy `node backend/smoke/phase2-https.mjs` từ gốc repo. Script kiểm tra 401 thiếu token, 403 với C, một tin sau hai lần gửi, B đọc được tin và C bị Rules từ chối. Ghi bằng chứng thiết bị B nhận đúng một thông báo và A/C không nhận. Không đưa token vào PR hoặc log.

## 2026-12-07 - Phase 2 - API gửi TEXT

- **Đã làm:** Thêm `POST /api/messages` bằng Firebase Admin SDK. Xác thực ID token và quyền thành viên, tạo DIRECT cùng tin đầu trong transaction, cập nhật `lastMessage*` theo thời gian Firestore và giữ nguyên biên nhận khi retry cùng `clientId`.
- **FCM:** Sau commit, gửi `{conversationId, clientId}` đến token thiết bị của các thành viên còn lại. Lỗi đọc thiết bị hoặc gửi FCM được ghi log, tin đã lưu vẫn thành công.
- **Kiểm thử:** `node --test backend/test/messages-api.test.js` chạy qua 11/11 test với Firebase mô phỏng, gồm `400/401/403/409/503`, tạo DIRECT, retry đồng thời, quyền GROUP, danh sách thiết bị, lỗi FCM và xóa token hết hạn mà vẫn giữ token mới đăng ký.
- **Bàn giao:** [Hướng dẫn deploy, kiểm tra HTTPS và test hai máy](../../backend/README.md). Lockfile npm đã đồng bộ trong PR #15. Còn chờ nghiệm thu URL HTTPS với tài khoản thử và FCM trên hai máy Android.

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
