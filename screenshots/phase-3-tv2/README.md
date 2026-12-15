# TV2 Phase 3 — Avatar E2E

`AvatarFlowTest` — PASS trên Android Emulator API 37. Một AVD đổi phiên giữa hai tài khoản thử. Test truyền URI ảnh tổng hợp thay cho thao tác chọn ảnh của hệ điều hành. Phần xem trước, xác nhận, upload HTTP, xử lý trong API avatar, ghi Firestore, đồng bộ và hiển thị do app chạy thật. Firebase chạy emulator, Cloudinary được thay bằng kho ảnh cục bộ; không thay đổi deployment dùng chung.

| Bước | Kết quả | Ảnh |
|---|---|---|
| Xem trước, thông báo ai có URL xem được ảnh | PASS | [Xem trước](01-avatar-preview.png) |
| Hủy, URL hồ sơ không đổi | PASS | [Hủy](02-avatar-cancel.png) |
| Lưu, URL mới và ảnh mới hiển thị | PASS | [Đã lưu](03-avatar-saved.png) |
| Tài khoản B mở hồ sơ A và thấy ảnh mới | PASS | [Hồ sơ từ B](04-avatar-visible-to-peer.png) |
| A đăng nhập lại, vẫn thấy ảnh đã lưu | PASS | [Đăng nhập lại](05-avatar-after-login.png) |
| Ảnh không đọc được báo lỗi và giữ ảnh cũ | PASS | [Thông báo lỗi](06-avatar-invalid-image-keeps-old.png) |

## Chạy lại

Trong `backend/`, chạy `npm run emulators` và giữ tiến trình mở. Tại terminal khác chạy `node smoke/seed-phase2.mjs` rồi `node smoke/phase2-local-api.mjs`. Mở AVD và chạy từ `android/`:

```bash
bash ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest -PuseFirebaseEmulators=true -Pphase2LocalApi=true
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e captureAvatar true \
  -e class vn.edu.lwd7071.androidfinalproject.ui.account.AvatarFlowTest \
  vn.edu.lwd7071.androidfinalproject.test/androidx.test.runner.AndroidJUnitRunner
adb pull /sdcard/Android/data/vn.edu.lwd7071.androidfinalproject/files/tv2-avatar/ ../screenshots/phase-3-tv2/
```

Chưa nghiệm thu Photo Picker hệ thống, Vercel/Cloudinary thật hoặc hai thiết bị đồng thời.
