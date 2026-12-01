# AndroidFinalProject

Ứng dụng chat Android của nhóm, viết bằng Java và dùng Room để lưu dữ liệu trên thiết bị. Đọc [hướng dẫn dự án](docs/README.md) và [kế hoạch Phase 1](docs/phases/phase-1-foundation.md) trước khi tích hợp.

## Dựng và kiểm tra Android

Cài JDK 21, Android SDK Platform 36 và Build Tools 36.0.0. Mở thư mục `android` bằng Android Studio hoặc đặt `ANDROID_HOME` khi chạy PowerShell. Gradle Wrapper tải Gradle 8.13. App dùng Java source/target 17 và `applicationId` hiện tại là `vn.edu.lwd7071.androidfinalproject`.

```powershell
Set-Location android
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
.\gradlew.bat :app:connectedDebugAndroidTest
```

Lệnh cuối cần emulator Android hoặc thiết bị được ADB nhận diện. APK debug được tạo trong `android/app/build/outputs/apk/debug/`. Room xuất schema vào `android/app/schemas/`. Android Studio tạo `android/local.properties` theo máy. Xem các thuộc tính có thể cấu hình ở [local.properties.example](android/local.properties.example).

Nếu Windows báo `ClassNotFoundException` khi chạy JVM test hoặc Firestore Emulator đổi ký tự có dấu thành `?`, dùng đường dẫn chỉ có ký tự ASCII. Có thể tạo ổ tạm nếu `Q:` còn trống. Chạy từ thư mục gốc repo:

```powershell
subst Q: (Get-Location).Path
Set-Location Q:/android
```

Thư mục Firebase khi đó là `Q:/backend`. Sau khi dừng emulator và quay về đường dẫn gốc, gỡ ổ tạm bằng `subst Q: /d`.

## Demo và kiểm thử Inbox (TV3)

Bật Android Emulator rồi chạy từ `android/` (Linux):

```bash
bash ./gradlew :app:installDebug -PdemoInbox=true
adb shell am start -n vn.edu.lwd7071.androidfinalproject/.ui.MainActivity
```

Nếu `adb` chưa có trong `PATH`, dùng `<Android SDK>/platform-tools/adb`. Demo hiển thị ba hội thoại mẫu trong tab Messages, không cần Firebase và chỉ dùng Room in-memory. Cài lại **không có** `-PdemoInbox=true` để quay về dữ liệu bình thường.

Chạm Mai hoặc An để thử Chat chữ: hai phòng có lịch sử riêng, nút Gửi chuyển từ Đang gửi sang Đã gửi; phòng Mai có một tin thất bại để chạm Thử lại. Đây là tương tác cục bộ trong ViewModel, không lưu hoặc gửi mạng. Phòng nhóm và bản build thường hiện thông báo chưa khả dụng, khóa ô nhập. Xoay màn hình giữ draft; gửi rỗng hoặc dài quá 4000 ký tự bị khóa.

Chạy kiểm thử luồng Inbox → Chat demo trên AVD:

```bash
bash ./gradlew :app:connectedDebugAndroidTest -PdemoInbox=true \
  -Pandroid.testInstrumentationRunnerArguments.class=vn.edu.lwd7071.androidfinalproject.ui.chat.InboxToChatEspressoTest
```

Chạy E2E Inbox từ Room qua UI trên thiết bị test hoặc AVD (fixture test tự dọn; bật demo để bỏ qua cổng Auth khi kiểm tra Inbox):

```bash
bash ./gradlew :app:testDebugUnitTest :app:lintDebug -PdemoInbox=true
bash ./gradlew :app:connectedDebugAndroidTest -PdemoInbox=true \
  -Pandroid.testInstrumentationRunnerArguments.class=vn.edu.lwd7071.androidfinalproject.ui.inbox.InboxE2eTest
```

## Firebase

Để kiểm thử Firestore Rules, dùng JDK 21 và Node.js 20 trở lên, rồi chạy từ thư mục `backend`:

```powershell
npm.cmd ci
npm.cmd test
```

Để tích hợp app với Auth và Firestore Emulator, chạy `npm.cmd run emulators` từ `backend`. Từ `android`, chạy `.\gradlew.bat :app:connectedDebugAndroidTest -PuseFirebaseEmulators=true` để kiểm tra kết nối. Bản debug này dùng dự án `demo-android-final-project` tại `10.0.2.2` trên Android Emulator. Với Firebase thật, đăng ký Android app theo `applicationId` của nhóm, bật Email/Password và đặt client config tại `android/app/google-services.json`. Kiểm tra Rules trên emulator trước khi nhóm deploy.

## Bàn giao nền Phase 1

`AppContainer.accounts()` cấp triển khai tài khoản Firebase/Room; `userRepository()` cấp interface dùng chung cho Danh bạ. [CONTRACTS](docs/CONTRACTS.md) quy định điều hướng phiên và cách hoàn tất hồ sơ.

### Chạy thử Phase 1: Auth, Hồ sơ và Danh bạ (TV2)

Cần JDK 21, Android SDK 36 / Build Tools 36.0.0, Node.js và một Android Emulator đang chạy (`adb devices` phải báo `device`). Từ thư mục gốc, mở hai terminal:

```bash
# Terminal 1: giữ tiến trình Firebase Emulator chạy
cd backend
npm ci
npm run emulators
```

```bash
# Terminal 2: build, cài và mở app (Linux/macOS, với adb trong PATH)
cd android
bash ./gradlew :app:assembleDebug :app:installDebug -PuseFirebaseEmulators=true
adb shell am start -n vn.edu.lwd7071.androidfinalproject/.ui.MainActivity

# Unit test + lint
bash ./gradlew :app:testDebugUnitTest :app:lintDebug -PuseFirebaseEmulators=true

# Smoke Android: Firebase thật trên emulator + kiểm tra màn đăng nhập/đăng ký
bash ./gradlew :app:connectedDebugAndroidTest -PuseFirebaseEmulators=true \
  -Pandroid.testInstrumentationRunnerArguments.class=vn.edu.lwd7071.androidfinalproject.ui.account.AccountsSmokeTest
```

Trên Windows PowerShell, thay `bash ./gradlew` bằng `.\gradlew.bat`. Không dùng `-PdemoInbox=true` khi thử Auth. Khi Auth + Firestore Emulator đang chạy, có thể chạy `node --test smoke/accounts.mjs` trong `backend/` để kiểm tra luồng Firebase mà không cần Android Emulator. Test Firestore Rules riêng bằng `npm test` trong `backend/` sau khi dừng Firebase Emulator đang chạy để tránh trùng cổng. Nếu dùng Firebase thật, cài bản không có `-PuseFirebaseEmulators=true` và cấu hình Firebase ở trên.

**Smoke thủ công:** Tạo A và B với hai số khác nhau (nếu emulator còn dữ liệu, dùng số mới); đăng xuất B, vào A tìm B bằng SĐT hoặc bật **Tìm theo tên**, chọn người rồi bấm Thêm. Tắt mạng để kiểm tra danh bạ vẫn hiển thị và tra số mới báo lỗi; bật mạng lại, sửa tên/SĐT, đổi mật khẩu, chuyển EN/VI và sáng/tối. Đăng xuất A và vào B để xác nhận danh bạ của A không lộ sang B. Xem [ảnh kiểm thử UI](screenshots/phase-1-tv2/) cho chế độ sáng EN và tối VI xoay ngang ở cỡ chữ 1.3.

## Sử dụng công cụ AI

Codex hỗ trợ thiết lập Gradle và ứng dụng nền, Room, hợp đồng repository, Firestore Rules, các bộ kiểm thử và tài liệu bàn giao Phase 1. Các thay đổi đi qua review của nhóm theo [SPEC §11.3](docs/SPEC.md#113-quy-chuẩn-git--khai-báo-ai).
