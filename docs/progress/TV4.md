# Tiến độ TV4 — Media, Maps, Vercel API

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
