# AndroidFinalProject

**Convo** là ứng dụng chat Android của nhóm, viết bằng Java và dùng Room để lưu dữ liệu trên thiết bị. Đọc [hướng dẫn dự án](docs/README.md) và [kế hoạch Phase 1](docs/phases/phase-1-foundation.md) trước khi tích hợp.

## Dựng và kiểm tra Android

Cài JDK 21, Android SDK Platform 36 và Build Tools 36.0.0. Mở thư mục `android` bằng Android Studio hoặc đặt `ANDROID_HOME` khi chạy PowerShell. Gradle Wrapper tải Gradle 8.13. App dùng Java source/target 17 và `applicationId` hiện tại là `vn.edu.lwd7071.androidfinalproject`.

```powershell
Set-Location android
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
.\gradlew.bat :app:connectedDebugAndroidTest
```

Lệnh cuối cần emulator Android hoặc thiết bị được ADB nhận diện. APK debug được tạo trong `android/app/build/outputs/apk/debug/`. Room xuất schema vào `android/app/schemas/`. Android Studio tạo `android/local.properties` theo máy. Xem các thuộc tính có thể cấu hình ở [local.properties.example](android/local.properties.example).

Chạy các ca demo và các ca Firebase Emulator theo từng cấu hình ở các mục bên dưới. Lượt `connectedDebugAndroidTest` mặc định sẽ bỏ qua các ca có điều kiện cấu hình riêng.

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

Chạm Mai hoặc An để thử Chat chữ: hai phòng có lịch sử riêng, nút Gửi chuyển từ Đang gửi sang Đã gửi; phòng Mai có một tin thất bại để chạm Thử lại. Đây là tương tác cục bộ trong ViewModel, không lưu hoặc gửi mạng. Phòng nhóm trong demo khóa ô nhập. Xoay màn hình giữ draft; gửi rỗng hoặc dài quá 4000 ký tự bị khóa. Build thường dùng [luồng Chat Phase 2](#kiểm-tra-chat-phase-2-tv1).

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

### Dự án test dùng chung

- Project ID của Convo là `android-final-project-211ad`. Dùng tài khoản và dữ liệu mẫu cho đợt test. [Firebase Console](https://console.firebase.google.com/project/android-final-project-211ad/overview)
- Trong Firebase Console, vào **Project settings → General → Your apps**, chọn app Android `vn.edu.lwd7071.androidfinalproject` rồi tải `google-services.json`. Nếu chưa có quyền tải, lấy file từ người quản lý dự án Firebase của nhóm. Đặt file tại `android/app/google-services.json` trên máy. Git bỏ qua file này theo `.gitignore`. Từ `android/`, chạy `.\gradlew.bat :app:assembleDebug` hoặc chạy bản debug từ Android Studio. [Hướng dẫn Firebase cho Android](https://firebase.google.com/docs/android/setup)
- Firebase CLI đọc alias `test` từ [backend/.firebaserc](backend/.firebaserc). Rules và index của repo nằm tại [backend/firestore.rules](backend/firestore.rules) và [backend/firestore.indexes.json](backend/firestore.indexes.json). Khi nhóm cập nhật Rules, chạy kiểm thử Emulator trước rồi chỉ định rõ `--project test` khi deploy.
- Trong môi trường test trên Vercel, đặt `FIREBASE_PROJECT_ID=android-final-project-211ad` và dùng `FIREBASE_SERVICE_ACCOUNT_JSON` của cùng dự án. Đặt URL HTTPS của Vercel vào `MESSAGE_API_BASE_URL` trong `android/local.properties` để kiểm thử gửi tin và FCM. [Hợp đồng tích hợp](docs/CONTRACTS.md#2-api-vercel-post-apimessages)

### Firebase Emulator Suite

Để kiểm thử Firestore Rules, dùng JDK 21 và Node.js 20 trở lên, rồi chạy từ thư mục `backend`.

```powershell
npm.cmd ci
npm.cmd test
```

Để tích hợp app với Auth và Firestore Emulator, chạy `npm.cmd run emulators` từ `backend`. Từ `android/`, chạy `.\gradlew.bat :app:connectedDebugAndroidTest -PuseFirebaseEmulators=true` để kiểm tra kết nối. Cờ này cấu hình Auth và Firestore của app dùng dự án `demo-android-final-project` tại `10.0.2.2` trên Android Emulator.

Để dùng **Tiếp tục với Google** trên Firebase thật, bật provider Google, đăng ký SHA-1 của khóa ký APK qua `android/gradlew :app:signingReport`, rồi tải lại `android/app/google-services.json` cho cùng project. File cần có Web OAuth client (loại 3) để Gradle tạo `default_web_client_id`. Tài khoản Google mới hoàn tất hồ sơ với tên và số điện thoại sau khi đăng nhập.

Luồng **Quên mật khẩu** và **Xác minh email** dùng mẫu thư trong **Firebase Authentication → Templates**. Trên Firebase Auth Emulator, mở link trong log của emulator để kiểm thử. Trên Firebase thật, kiểm tra việc nhận thư và mở link bằng tài khoản thử. [Tài liệu Firebase Auth](https://firebase.google.com/docs/auth/android/manage-users#send_a_user_a_verification_email)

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

## Kiểm tra Chat Phase 2 (TV1)

Tiến độ tích hợp, kết quả kiểm tra và lỗi đang mở được ghi trong [tài liệu Phase 2](docs/phases/phase-2-core-chat.md#kiểm-tra-sau-merge--2026-12-04).

Để gửi tin thật, đặt `MESSAGE_API_BASE_URL` thành base URL HTTPS của API test do TV4 bàn giao và cấu hình Firebase cùng dự án. Build thường đọc tin từ Room, gửi qua WorkManager và giữ cùng `clientId` khi kết nối lại. Luồng demo Inbox/Chat vẫn chạy được bằng `-PdemoInbox=true`.

Kiểm thử bộ dữ liệu 101 tin cùng timestamp, mốc đọc và outbox với API giả trên Firebase Emulator. Chạy `npm.cmd run emulators` từ `backend` trong terminal riêng, sau đó chạy:

```powershell
# Từ thư mục gốc repo, với Android Emulator đã bật
Set-Location backend
node smoke/seed-phase2.mjs
Set-Location ../android
.\gradlew.bat :app:connectedDebugAndroidTest -PuseFirebaseEmulators=true `
  '-Pandroid.testInstrumentationRunnerArguments.phase2Fixture=true' `
  '-Pandroid.testInstrumentationRunnerArguments.class=vn.edu.lwd7071.androidfinalproject.data.repository.ChatSyncEmulatorTest'
```

Fixture ghi dữ liệu thử vào `demo-android-final-project` trên Auth và Firestore Emulator cục bộ. Android test dùng riêng Room in-memory. Để chạy kiểm thử phân quyền, dừng Firebase Emulator đang chạy rồi dùng `npm.cmd test` ở `backend`.

Để kiểm tra UI phân trang và luồng gửi lại khi AVD mất mạng, chạy thêm `node smoke/phase2-local-api.mjs` từ `backend` ở terminal riêng. Sau khi nạp lại fixture như trên, chạy bài sau từ `android/` với **một AVD kiểm thử**. Bài kiểm thử bật/tắt chế độ máy bay trên AVD và khôi phục cấu hình mạng khi kết thúc.

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest -PuseFirebaseEmulators=true -Pphase2LocalApi=true `
  '-Pandroid.testInstrumentationRunnerArguments.class=vn.edu.lwd7071.androidfinalproject.ui.chat.ChatUiEmulatorTest'
```

Cờ `phase2LocalApi` chỉ bật cùng Firebase Emulator trên bản debug, với API giả tại `10.0.2.2:8089`. Máy chủ fixture chỉ lắng nghe loopback, ghi vào Firestore Emulator và dùng hai tài khoản mẫu. API test của TV4 dùng cấu hình HTTPS như trên.

Để thử trên hai AVD, nạp lại fixture rồi build bằng `.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest -PuseFirebaseEmulators=true -Pphase2LocalApi=true`. Cài `app/build/outputs/apk/debug/app-debug.apk` và `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` trên cả hai AVD. Nếu dùng cùng một AVD profile, khởi động cả hai bằng `-read-only` với cổng riêng. Chạy hai lệnh sau song song và thay serial theo kết quả `adb devices`.

```powershell
# Máy nhận
adb -s emulator-5556 shell am instrument -w -e phase2TwoDevices true -e class 'vn.edu.lwd7071.androidfinalproject.ui.chat.ChatUiEmulatorTest#secondEmulatorReceivesDirectAndRepliesInGroup' vn.edu.lwd7071.androidfinalproject.test/androidx.test.runner.AndroidJUnitRunner
# Máy gửi
adb -s emulator-5554 shell am instrument -w -e phase2TwoDevices true -e class 'vn.edu.lwd7071.androidfinalproject.ui.chat.ChatUiEmulatorTest#workerSendsFirstDirectMessageOnceAfterAirplaneMode' vn.edu.lwd7071.androidfinalproject.test/androidx.test.runner.AndroidJUnitRunner
```

## Sử dụng công cụ AI

Codex hỗ trợ phần nền Phase 1 và triển khai Room, outbox, đồng bộ, Firestore Rules, kiểm thử và bàn giao Firebase test của TV1 trong Phase 2. Trong Phase 3, Codex hỗ trợ khai báo thư viện và kiểm thử outbox ảnh/tệp, migration Room và build. Các thay đổi đi qua review của nhóm theo [SPEC §11.3](docs/SPEC.md#113-quy-chuẩn-git--khai-báo-ai).
