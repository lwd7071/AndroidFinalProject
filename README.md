# AndroidFinalProject

**Convo** là ứng dụng Android viết bằng Java, hỗ trợ nhắn tin riêng và nhóm, chia sẻ media/vị trí và gọi thoại/video 1–1, cùng gọi video nhóm tối đa 8 người. App dùng Room để hiển thị dữ liệu đã lưu và xếp tin vào outbox khi offline. Xem [hướng dẫn dự án](docs/README.md) và [cấu hình backend](backend/README.md).

## Dựng và kiểm tra Android

Cài JDK 21, Android SDK Platform 36 và Build Tools 36.0.0. Mở thư mục `android` bằng Android Studio hoặc đặt `JAVA_HOME` và `ANDROID_HOME` theo nơi cài đặt khi chạy PowerShell. Dự án dùng Gradle Wrapper 8.13, AGP 8.13.2 và Java source/target 17. App hỗ trợ Android từ API 26 và có `applicationId` là `vn.edu.lwd7071.androidfinalproject`.

```powershell
Set-Location android
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
.\gradlew.bat :app:connectedDebugAndroidTest
```

Lệnh cuối cần emulator Android hoặc thiết bị được ADB nhận diện. APK debug được tạo trong `android/app/build/outputs/apk/debug/`. Schema Room hiện ở phiên bản 5 và được export vào `android/app/schemas/`. Android Studio tạo `android/local.properties` theo máy. Xem [local.properties.example](android/local.properties.example).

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
- Trong môi trường test trên Vercel, đặt `FIREBASE_PROJECT_ID=android-final-project-211ad` và dùng `FIREBASE_SERVICE_ACCOUNT_JSON` của cùng dự án. Trong `android/local.properties`, đặt `MESSAGE_API_BASE_URL` thành origin HTTPS của Vercel rồi build lại app. Gửi tin, tìm liên hệ theo tên, username, media và gọi trong ứng dụng dùng chung origin này. [Triển khai và cấu hình backend](backend/README.md#deploy-dự-án-convo-api)
- `PHOTO_WALLPAPERS` mặc định là `false`. Đặt `PHOTO_WALLPAPERS=true` rồi build lại sau khi kiểm tra upload và tải ảnh nền trên môi trường test. [Cấu hình ảnh nền](backend/README.md#ảnh-nền-cloudinary)

### Firebase Emulator Suite

Để cài dependencies và chạy Firestore Rules tests, dùng JDK 21 và Node.js 24.x từ 24.12.0. Chạy từ thư mục `backend`.

```powershell
npm.cmd ci
npm.cmd test
```

Để tích hợp app với Auth và Firestore Emulator, chạy `npm.cmd run emulators` từ `backend`. Bản debug có `-PuseFirebaseEmulators=true` dùng dự án `demo-android-final-project`, với Auth tại `10.0.2.2:9099` và Firestore tại `10.0.2.2:8080` trên Android Emulator. Các ca Android cần API cục bộ phải bật thêm `-Pphase2LocalApi=true` và chạy fixture ở cổng 8089.

Để dùng **Tiếp tục với Google** trên Firebase thật, bật provider Google, đăng ký SHA-1 của khóa ký APK qua `android/gradlew :app:signingReport`, rồi tải lại `android/app/google-services.json` cho cùng project. File cần có Web OAuth client (loại 3) để Gradle tạo `default_web_client_id`. Tài khoản Google mới hoàn tất hồ sơ với tên và số điện thoại sau khi đăng nhập.

Luồng **Quên mật khẩu** và **Xác minh email** dùng mẫu thư trong **Firebase Authentication → Templates**. Trên Firebase Auth Emulator, mở link trong log của emulator để kiểm thử. Trên Firebase thật, kiểm tra việc nhận thư và mở link bằng tài khoản thử. [Tài liệu Firebase Auth](https://firebase.google.com/docs/auth/android/manage-users#send_a_user_a_verification_email)

## Bàn giao nền Phase 1

`AppContainer.accounts()` cấp triển khai tài khoản Firebase/Room; `userRepository()` cấp interface dùng chung cho Danh bạ. [CONTRACTS](docs/CONTRACTS.md) quy định điều hướng phiên và cách hoàn tất hồ sơ.

### Chạy thử Phase 1: Auth, Hồ sơ và Danh bạ (TV2)

Cần môi trường Android và backend ở trên, cùng một Android Emulator đang chạy (`adb devices` phải báo `device`). Mở ba terminal từ thư mục gốc để chạy Firebase Emulator, fixture tìm theo tên và Android:

```bash
# Terminal 1: giữ tiến trình Firebase Emulator chạy
cd backend
npm ci
npm run emulators
```

```bash
# Terminal 2: chạy API fixture sau khi Firebase Emulator khởi động
cd backend
node smoke/phase2-local-api.mjs
```

```bash
# Terminal 3: build, cài và mở app (Linux/macOS, với adb trong PATH)
cd android
bash ./gradlew :app:installDebug -PuseFirebaseEmulators=true -Pphase2LocalApi=true
adb shell am start -n vn.edu.lwd7071.androidfinalproject/.ui.MainActivity

# Unit test + lint
bash ./gradlew :app:testDebugUnitTest :app:lintDebug -PuseFirebaseEmulators=true

# Smoke Android: Auth/Firestore Emulator và API tìm theo tên cục bộ
bash ./gradlew :app:connectedDebugAndroidTest -PuseFirebaseEmulators=true -Pphase2LocalApi=true \
  -Pandroid.testInstrumentationRunnerArguments.class=vn.edu.lwd7071.androidfinalproject.ui.account.AccountsSmokeTest
```

Trên Windows PowerShell, dùng `.\gradlew.bat` và thay dấu nối dòng Bash bằng backtick. Khi thử Auth dùng bản debug thường hoặc bản debug bật cờ Firebase Emulator. Để chạy smoke Auth/Firestore riêng, giữ Firebase Emulator đang chạy và gọi `node --test smoke/accounts.mjs` trong `backend/`. Để chạy `npm test`, dừng Firebase Emulator trước để giải phóng cổng. Với Firebase thật, build lại bằng cấu hình dự án test dùng chung.

**Smoke thủ công:** Tạo A và B với hai số khác nhau (nếu emulator còn dữ liệu, dùng số mới); đăng xuất B, vào A tìm B bằng SĐT hoặc bật **Tìm theo tên**, chọn người rồi bấm Thêm. Tắt mạng để kiểm tra danh bạ vẫn hiển thị và tra số mới báo lỗi; bật mạng lại, sửa tên/SĐT, đổi mật khẩu, chuyển EN/VI và sáng/tối. Đăng xuất A và vào B để xác nhận danh bạ của A không lộ sang B. Xem [ảnh kiểm thử UI](screenshots/phase-1-tv2/) cho chế độ sáng EN và tối VI xoay ngang ở cỡ chữ 1.3.

## Kiểm tra Chat Phase 2 (TV1)

Các mốc tích hợp và kết quả kiểm thử được ghi trong [tài liệu Phase 2](docs/phases/phase-2-core-chat.md).

Để gửi tin thật, đặt `MESSAGE_API_BASE_URL` thành base URL HTTPS của API test do TV4 bàn giao và cấu hình Firebase cùng dự án. Build thường đọc tin từ Room, gửi qua WorkManager và giữ cùng `clientId` khi kết nối lại. Luồng demo Inbox/Chat vẫn chạy được bằng `-PdemoInbox=true`.

Kiểm thử bộ dữ liệu 101 tin cùng timestamp và mốc đọc trên Firebase Emulator. Sau khi chạy `npm.cmd ci` trong `backend`, giữ `npm.cmd run emulators` ở một terminal riêng rồi chạy:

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

Cờ `phase2LocalApi` chỉ có hiệu lực cùng `useFirebaseEmulators` trên bản debug. App gọi `http://10.0.2.2:8089`, máy chủ fixture lắng nghe tại `127.0.0.1:8089` và ghi vào Firestore Emulator. Fixture hỗ trợ tin chữ, thao tác nhóm, tìm theo tên và avatar mẫu. Kiểm thử media chat, FCM thật và cuộc gọi dùng Firebase cùng backend HTTPS của môi trường test.

Để thử trên hai AVD, nạp lại fixture rồi build bằng `.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest -PuseFirebaseEmulators=true -Pphase2LocalApi=true`. Cài `app/build/outputs/apk/debug/app-debug.apk` và `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` trên cả hai AVD. Nếu dùng cùng một AVD profile, khởi động cả hai bằng `-read-only` với cổng riêng. Chạy hai lệnh sau song song và thay serial theo kết quả `adb devices`.

```powershell
# Máy nhận
adb -s emulator-5556 shell am instrument -w -e phase2TwoDevices true -e class 'vn.edu.lwd7071.androidfinalproject.ui.chat.ChatUiEmulatorTest#secondEmulatorReceivesDirectAndRepliesInGroup' vn.edu.lwd7071.androidfinalproject.test/androidx.test.runner.AndroidJUnitRunner
# Máy gửi
adb -s emulator-5554 shell am instrument -w -e phase2TwoDevices true -e class 'vn.edu.lwd7071.androidfinalproject.ui.chat.ChatUiEmulatorTest#workerSendsFirstDirectMessageOnceAfterAirplaneMode' vn.edu.lwd7071.androidfinalproject.test/androidx.test.runner.AndroidJUnitRunner
```

## Kiểm tra media và cuộc gọi

- Gửi ảnh/tệp riêng tư qua Vercel (tối đa 3 MiB), audio/video qua upload Cloudinary đã ký (tối đa 20.000.000 byte). Từ máy nhận, mở ảnh, lưu tệp và phát audio/video. Màn vị trí dùng MapLibre với OpenFreeMap. [Quy trình media và giới hạn](docs/SPEC.md#64-tin-nhắn-multimedia--file)
- Dùng hai tài khoản trên hai thiết bị để thử gọi thoại/video từ phòng chat trực tiếp hoặc hồ sơ liên hệ. Kiểm tra nhận/từ chối từ thông báo và thử hai thiết bị ở hai mạng khác nhau để kiểm tra TURN. [Cấu hình gọi và TURN](backend/README.md#calls-api)
- Bật gọi video nhóm bằng `-PgroupVideoCalls=true` và cấu hình LiveKit Cloud trên backend thử nghiệm. Xem [quy trình kiểm thử gọi nhóm](docs/group-video-call-qa.md).

## Sử dụng công cụ AI

Codex hỗ trợ phần nền Phase 1 và triển khai Room, outbox, đồng bộ, Firestore Rules, kiểm thử và bàn giao Firebase test của TV1 trong Phase 2. Trong Phase 3, Codex hỗ trợ khai báo thư viện và kiểm thử outbox ảnh/tệp, migration Room và build. Các thay đổi đi qua review của nhóm theo [SPEC §11.3](docs/SPEC.md#113-quy-chuẩn-git--khai-báo-ai).
