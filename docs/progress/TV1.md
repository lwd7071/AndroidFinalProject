# Tiến độ TV1 — Core, Room, Sync

## 2026-12-22 — Phase 3 — Retry audio/video và nghiệm thu media offline

- **Bản kiểm thử** Bản sửa media trên nền `dev` tại `bd9e842`. Cùng APK debug trên `Medium_Phone_API_37.0` (A) và `Convo_Test_B` (B), cả hai dùng Google Play API 37. Môi trường thật dùng Vercel `convo-api-delta.vercel.app`, Firebase test `android-final-project-211ad` và Cloudinary.
- **Retry AUDIO/VIDEO** Android gọi API xác nhận bằng cùng `clientId`, tên và kích thước đã lưu trong Room. Nếu Cloudinary đã có asset, Vercel ghi tin từ asset đó ngay cả khi app đã khởi động lại hoặc tệp tạm không còn. Backend yêu cầu `media_metadata=true` khi đọc tài nguyên video, gồm cả tệp ghi âm, để lấy thời lượng phục vụ xác nhận. [Tài liệu Cloudinary](https://cloudinary.com/documentation/ts_how_can_i_get_the_size_or_dimensions_of_an_image_by_its_public_id)
- **Đã đạt trên Vercel hiện tại** Cả bảy ca GROUP ở trạng thái `SENDING` trong Room khi hai máy mất mạng. Sau khi bật mạng và mở lại app, `IMAGE` và `FILE` từ A sang B, cùng `LOCATION` từ B sang A, được ghi đúng một bản mỗi tin trên Firestore và hiện `SENT` trong Room của cả hai máy. Tài khoản nhận tải ảnh và tệp qua API và đối chiếu đúng byte. Tọa độ của tin vị trí khớp dữ liệu thử. Đã xác nhận tệp tạm ảnh và tệp đính kèm được dọn trên máy gửi. Ca ảnh dùng PNG tổng hợp đưa vào outbox.
- **Audio/video còn chờ nghiệm thu trên bản triển khai mới** Bốn ca gửi mới hoặc mở lại app dừng ở `400 INVALID_PAYLOAD` trên Vercel hiện tại. Hai ca mở lại app đã upload thật lên Cloudinary trước, dùng `clientId` của hàng đợi và chuyển tệp tạm ra khỏi đường dẫn gốc để kiểm tra khả năng dùng lại asset. Gọi API xác nhận trực tiếp sau upload vẫn trả `400`. Hai ca này là VIDEO `3ae40b60-28cc-4213-ba9f-690b60847903` và AUDIO `f60a62c2-3fe0-4a86-9bc5-c458340e2364`. Preview đã kiểm tra yêu cầu xác thực Vercel trước khi đến API. Cần triển khai bản sửa backend lên endpoint test mà APK truy cập được để chạy lại bốn ca.
- **Kiểm thử cục bộ** Qua 63/63 unit test Android, 6/6 ca hồi quy audio/video và migration Room trên mỗi AVD, và 42/42 ca API Node. Hai bài hồi quy bắt được lỗi cũ trước khi sửa. Bản Android có thể xác nhận tin từ asset đã có mà không cần tệp tạm, và bản backend đọc được thời lượng khi yêu cầu metadata.
- **Dọn môi trường thử** Đã đăng xuất và tắt hai AVD, xóa ba tài khoản Auth tổng hợp cùng đăng ký FCM và danh bạ. Hồ sơ, hội thoại thử và các asset tổng hợp còn trên môi trường test.

## 2026-12-14 — Phase 3 — Thư viện Android và kiểm thử outbox ảnh/tệp

- **Trạng thái** Đã merge vào `dev` tại `23a1d18`. Nhánh `feat/tv1-phase3-media-outbox` bắt đầu từ `dev` tại `d595c55`. [PR #31](https://github.com/lwd7071/AndroidFinalProject/pull/31)
- **Bằng chứng** Commit `d60491a` chứa cấu hình Gradle, các bài kiểm thử và kết quả xác minh build.
- **Đã làm** Khai báo Glide, Media3 ExoPlayer và UI, Google Play services Location và Maps. Kiểm tra `MESSAGE_API_BASE_URL` và giá trị Maps API key sinh ra là chuỗi rỗng khi thiếu `local.properties`.
- **Outbox** Kiểm thử `IMAGE` và `FILE` với Firebase Emulator và API mô phỏng. Bài test giữ công việc trong hàng đợi khi offline, mô phỏng mã `503`, đóng và mở lại Room cùng repository, rồi đối chiếu `clientId`, nội dung tệp và việc dọn bản tạm sau `SENT`. [ChatSyncEmulatorTest](../../android/app/src/androidTest/java/vn/edu/lwd7071/androidfinalproject/data/repository/ChatSyncEmulatorTest.java)
- **Migration** Rà migration v1/v2/v3 lên v4 và xác nhận ảnh đang chờ vẫn giữ hội thoại, trạng thái, đường dẫn nội bộ, tên và kích thước tệp. [ChatMigrationTest](../../android/app/src/androidTest/java/vn/edu/lwd7071/androidfinalproject/data/local/ChatMigrationTest.java)
- **Kiểm thử** Qua 31/31 unit test Android, 11/11 bài Room/outbox trên AVD API 37 với `phase2Fixture=true` và 29/29 bài backend API. Ca outbox mới qua thêm hai lượt chạy riêng. `lintDebug` có 0 lỗi và 64 cảnh báo. `assembleRelease` với R8 tạo APK chưa ký khi thiếu `local.properties`.
- **Còn lại / bàn giao** Chạy nghiệm thu gửi media qua Vercel và Cloudinary test. Phối hợp TV4 nối nguồn ảnh camera, chốt payload `LOCATION` và hợp đồng upload cho `AUDIO`/`VIDEO`. APK ký và ZIP nộp bài chốt sau khi tích hợp các luồng này.

## 2026-12-14 — Phase 2 — Siết kiểm tra biên nhận HttpMessageApi và nghiệm thu hồi quy Phase 1–2

- **Trạng thái:** Chờ review (working tree trên `dev`).
- **Đã làm:** Mở rộng `MessageApi.Reply` giữ `errorCode` (vẫn giữ constructor 2 tham số), siết `HttpMessageApi.validateReceipt` kiểm tra `created` kiểu `Boolean` và `createdAtEpochMs` số nguyên không âm, bổ sung 2 unit test ở [HttpMessageApiTest.java](../../android/app/src/test/java/vn/edu/lwd7071/androidfinalproject/data/remote/HttpMessageApiTest.java), làm tròn timestamp ở [phase2-local-api.mjs](../../backend/smoke/phase2-local-api.mjs) và cấp quyền `POST_NOTIFICATIONS` trong `ChatUiEmulatorTest.signIn()`.
- **Bằng chứng:** [Nghiệm thu Phase 1](../phases/phase-1-foundation.md#nghiệm-thu-lại-ngày-14122026) · [Nghiệm thu Phase 2](../phases/phase-2-core-chat.md#nghiệm-thu-sửa-lỗi-và-đồng-bộ-hợp-đồng-ngày-14122026).
- **Kiểm thử:** Qua **27/27** unit test Android, **16/16** bài Phase 1 + Room/Migration/Foundation (`-PuseFirebaseEmulators=true`), **7/7** bài Sync + Notifier (`phase2Fixture=true`) và **3/3** ca đơn thiết bị `ChatUiEmulatorTest` (`-Pphase2LocalApi=true`) trên `Pixel_API_36`.
- **Còn lại / vướng mắc:** Chưa chạy lại ca hai AVD song song (`secondEmulatorReceivesDirectAndRepliesInGroup`); tiếp tục các hạng mục Phase 3 (mở rộng Room/outbox media offline, kiểm tra migration/schema, build release).
- **Bàn giao / cần phối hợp:** Phối hợp TV4 đối chiếu `HttpMessageApi` với endpoint Vercel sau khi deploy bản backend mới và TV3 nối UI media với outbox Phase 3.

## 2026-12-09 — Phase 3 — Tích hợp tệp đính kèm cục bộ cho Chat qua Vercel

- **Trạng thái:** Đã merge vào `dev` qua [PR #20](https://github.com/lwd7071/AndroidFinalProject/pull/20) (`30b9ef9`, tích hợp từ nhánh `codex/private-chat-media`).
- **Đã làm:** Bổ sung `ChatAttachmentFile.java`, cập nhật `ChatRepository.java`, `ConversationApi.java` và `HttpMessageApi.java` để sao chép tệp vào bộ nhớ nội bộ và gửi ảnh/tệp riêng tư qua Vercel theo cùng `clientId`.
- **Bằng chứng:** [PR #20](https://github.com/lwd7071/AndroidFinalProject/pull/20), commit `116b32c`.
- **Kiểm thử:** Hồi quy cục bộ ngày 10/12 trên `dev` đạt 25/25 unit test Android và 18/18 ca Phase 2 trên Pixel API 36. Chưa chạy kịch bản media outbox offline và app restart giữa lúc upload.
- **Còn lại / vướng mắc:** Mở rộng Room/outbox đầy đủ cho `localMediaPath` và `mediaUrl` để retry API không upload lại, kiểm tra migration/schema, build release và đóng gói bài nộp theo [Phase 3](../phases/phase-3-media-and-release.md).
- **Bàn giao / cần phối hợp:** Phối hợp TV4 kiểm thử quyền tải/giới hạn dung lượng và TV3 nối UI media bubble với outbox.

## 2026-12-09 — Phase 2 — Kiểm thử DAO và nghiệm thu hai thiết bị Android

- **Trạng thái:** Đã merge vào `dev` qua [PR #21](https://github.com/lwd7071/AndroidFinalProject/pull/21) (`794131a`).
- **Bằng chứng:** [PR #21](https://github.com/lwd7071/AndroidFinalProject/pull/21), commit `69a84ec`, nhánh `feat/tv1-dao-acceptance`.
- **Đã làm:** Bổ sung kiểm thử Room in-memory cho thứ tự tin có cùng timestamp, cặp ID và thời gian của tin đã xác nhận dùng làm mốc phân trang, upsert không trùng và bộ lọc chưa đọc kết hợp tìm theo tên hội thoại. [ChatDatabaseTest](../../android/app/src/androidTest/java/vn/edu/lwd7071/androidfinalproject/data/local/ChatDatabaseTest.java)
- **Kiểm thử cục bộ** Build APK debug và APK kiểm thử thành công. Qua 20/20 unit test, 7/7 bài Room và migration trên AVD API 37. `lintDebug` có 0 lỗi và 62 cảnh báo.
- **DIRECT qua Vercel và Firebase test** Hai AVD API 37 dùng dự án `android-final-project-211ad`. Máy A gửi tin đầu của phòng mới trong chế độ máy bay. Room giữ cùng `clientId` từ `SENDING` đến `SENT` khi nối lại. API trả `created: false` khi gửi lại và Firestore vẫn có một bản ghi. Máy B đồng bộ badge `1`, đọc và trả lời. Máy A nhận FCM, chạm thông báo và mở đúng tin trả lời.
- **GROUP qua Vercel và Firebase test** Máy B gửi từ Android. Máy A đồng bộ tin và API trả `created: false` khi gửi lại cùng ID. Khi B offline và phòng GROUP đóng, tài khoản thử thứ ba gửi 51 tin qua Vercel. Sau khi B kết nối lại, Room có đủ 51 tin, Inbox hiện badge `51` và vẫn giữ số này sau khi khởi động lại app. Cuộn lên trong Chat tải và hiển thị được tin đầu của nhóm.
- **FCM GROUP** Lượt đầu trên máy A gặp lỗi DNS khi Android đọc Firestore để xác minh tin. Lượt cuối chạy chiều A → B sau khi máy B đăng ký FCM. Tiến trình app trên B đã dừng trước lúc gửi. Thông báo khớp `clientId`, chạm mở đúng phòng và Firestore ghi mốc đã nhận và đã đọc cùng ID.
- **Còn lại / bàn giao** Hai máy là AVD. Ca cùng timestamp được kiểm tra trong Room. Đã xóa ba tài khoản Firebase Auth thử cùng các đăng ký FCM và danh bạ. Hồ sơ, chỉ mục số và hội thoại thử còn trong Firestore vì phiên Firebase CLI chưa xác thực được quyền quản trị.

## 2026-12-07 — Phase 2 — Bàn giao Firebase dùng chung của Convo

- **Trạng thái:** Đã merge vào `dev` qua [PR #10](https://github.com/lwd7071/AndroidFinalProject/pull/10) (`10a0689`).
- **Đã làm** Chuyển alias CLI `test`, README và hướng dẫn cấu hình Vercel sang Project ID `android-final-project-211ad`. File Android `google-services.json` của Convo đặt ở local theo `.gitignore`.
- **Bằng chứng** [PR #10](https://github.com/lwd7071/AndroidFinalProject/pull/10) · [Firebase Console](https://console.firebase.google.com/project/android-final-project-211ad/overview) · [Hướng dẫn build và thử](../../README.md#dự-án-test-dùng-chung)
- **Build với file Convo** APK debug chứa Project ID `android-final-project-211ad`. Qua 20/20 unit test. Android Lint có 0 lỗi và 44 cảnh báo.
- **Kiểm tra kết nối của TV1 trên Convo** Auth trả `INVALID_LOGIN_CREDENTIALS` với thông tin đăng nhập dùng để kiểm tra. Firestore trả HTTP 403 khi đọc với phiên chưa xác thực. Lượt này chỉ kiểm tra phản hồi dịch vụ.
- **Kiểm thử UI trên Convo** TV3 đã chạy đạt 1/1 luồng hai tài khoản trên Pixel API 36, gồm đăng ký, hồ sơ, danh bạ, cache offline và đổi phiên. [Nhật ký TV3 ngày 07/12](TV3.md#2026-12-07--kết-quả-chạy-lại-phase-1-và-phase-2)
- **Còn lại** Kiểm tra gửi tin và FCM qua endpoint HTTPS sau khi TV4 bàn giao.
- **Bàn giao** TV2 và TV3 lấy cấu hình SDK Android của dự án chung để chạy bản debug. TV4 đặt `FIREBASE_PROJECT_ID=android-final-project-211ad` cho môi trường test trên Vercel.

## 2026-12-05 — Phase 2 — Kiểm thử trên Firebase riêng của TV1

- **Firebase `androidfinalproject-test`** APK debug đã trỏ tới dự án riêng của TV1. Đăng ký, đăng nhập và kiểm tra quyền đọc Firestore bằng tài khoản dùng một lần đều qua. Tài khoản thử đã được xóa.
- **Kiểm thử cục bộ cùng đợt** Qua 18/18 unit test, 9/9 bài Auth và Rules trên Firebase Emulator, và 1/1 bài Android kết nối Firebase Emulator khi có file SDK thật. Lint có 0 lỗi và 39 cảnh báo.

## 2026-12-02 — Phase 2 — Kiểm thử Android và API giả

- **Trạng thái:** Đã merge vào `dev` qua [PR #8](https://github.com/lwd7071/AndroidFinalProject/pull/8) ngày 2026-12-04. Commit `0f4045c` sửa đường đọc phòng thiếu `adminIds` trên Android API 26–29.
- **Đã làm** Chat mở 50 tin gần nhất và giữ vị trí khi tải thêm hoặc khi Activity tạo lại. Truy vấn xác nhận gửi chỉ đọc các phòng thuộc tài khoản hiện hành, kể cả khi DIRECT chưa có trên Firestore. Bổ sung API giả chạy cục bộ cho bản debug dùng Firebase Emulator.
- **Bằng chứng** [PR #8](https://github.com/lwd7071/AndroidFinalProject/pull/8), merge commit `e76a4e4`. [Cách chạy kiểm thử](../../README.md#kiểm-tra-chat-phase-2-tv1)
- **Kiểm thử** Cả 7 bài `AccountsSmokeTest` qua. Kiểm thử Chat qua ca mở 50 rồi tải 100 tin, tạo lại Activity và nhận tin trực tiếp với mốc đọc cập nhật. Hai emulator qua ca lưu tin DIRECT trong Room khi mất mạng, gửi lại cùng `clientId`, đối chiếu một bản ghi trên Firestore Emulator và badge 1 trên máy nhận. Máy nhận gửi tin vào nhóm mẫu và máy gửi đồng bộ được tin cùng badge 102. Qua 15/15 unit test. Android Lint có 0 lỗi, 39 cảnh báo.
- **Còn lại** Chốt cách xác minh sau lỗi gateway, xử lý lỗi gửi theo mã HTTP và chạy lại ca reconnect. Tích hợp URL HTTPS test của TV4 rồi kiểm tra FCM mở đúng phòng. Xem [kết quả kiểm tra sau merge](../phases/phase-2-core-chat.md#kiểm-tra-sau-merge--2026-12-04).
- **Bàn giao** TV2 xác nhận payload quản lý nhóm và mốc đọc. TV3 review trạng thái Chat/Inbox, phân trang và vị trí cuộn. TV4 đối chiếu hợp đồng gửi tin với API HTTPS.

## 2026-12-02 — Phase 2 — Room chat, outbox và đồng bộ

- **Trạng thái:** Đã merge vào `dev` qua PR #8.
- **Đã làm:** Thêm Room v2 và migration giữ tin chờ, tạo DIRECT trong Room và nối Chat chữ qua repository. Outbox dùng WorkManager theo UID, giữ `clientId` khi retry và khôi phục tin chờ. Inbox nối đồng bộ, mốc đọc và số chưa đọc. Firestore Rules cấp quyền theo thành viên và admin nhóm.
- **Bằng chứng:** Nhánh cục bộ `feat/tv1-phase-2-chat` từ `dev` tại `90036b9`. Xem [cách chạy fixture](../../README.md#kiểm-tra-chat-phase-2-tv1) và [hợp đồng Phase 2](../CONTRACTS.md).
- **Kiểm thử:** Build debug thành công. Qua 14/14 unit test, 6/6 bài Android có Firebase Emulator, 3/3 Espresso demo và 8/8 bài Firestore Rules. Smoke Auth hai tài khoản trên Firebase Emulator qua. Lint có 0 lỗi và 39 cảnh báo. Đã kiểm thử bù 101 tin cùng timestamp khi 50 tin cuối có sẵn trong Room, cùng khôi phục outbox với API giả.
- **Còn lại / vướng mắc:** Cần URL HTTPS test của TV4 để kiểm thử gửi thật qua Vercel và FCM. Cần xác nhận mốc nghiệm thu hai thiết bị và tích hợp quản lý nhóm với TV2–TV3.
- **Bàn giao / cần phối hợp:** TV2 đối chiếu `lastReadAt`/`lastReadIds` và payload nhóm. TV3 kiểm tra phân trang, trạng thái Inbox/Chat và mở phòng khi bấm FCM. TV4 dùng `clientId`, thời gian server và transaction ghi tin đầu theo CONTRACTS.

## 2026-11-27 — Phase 1 — Nền Android, Room và Firestore Rules

- **Trạng thái:** Commit nền `9edc04b` đã có trên `dev`. [PR #1](https://github.com/lwd7071/AndroidFinalProject/pull/1) vẫn là draft vào `main`.
- **Đã làm:** Dựng Gradle Wrapper 8.13 và app Java, `ChatApplication`, `AppContainer`, Room v1 và DAO nền. Chốt chữ ký Auth/User cho phiên đăng nhập và hoàn tất hồ sơ. Thêm cấu hình Firebase Emulator, Firestore Rules và quy tắc giữ email đăng nhập trong Firebase Auth.
- **Bằng chứng:** Nhánh cục bộ `feat/phase-1-foundation`. APK debug tại `android/app/build/outputs/apk/debug/app-debug.apk`. Xem [README](../../README.md) để dựng và chạy lại kiểm thử.
- **Kiểm thử:** `assembleDebug`, `testDebugUnitTest` (3/3) và `lintDebug` thành công. Cài và mở APK trên Android Emulator. `connectedDebugAndroidTest -PuseFirebaseEmulators=true` qua 3/3 bài, gồm hai bài Room và một bài kết nối Auth/Firestore. `npm test` qua 6/6 bài Firestore Rules. JVM test và Firebase CLI chạy qua đường dẫn ASCII theo README để tránh lỗi Java trên Windows.
- **Còn lại / vướng mắc:** Cần cấu hình dự án Firebase thật và ghi nhận demo hai tài khoản của nhóm. Luồng Auth, hoàn tất hồ sơ, danh bạ và EN/VI đã tích hợp vào `dev` qua PR #5.
- **Bàn giao / cần phối hợp:** TV2 nối Auth/User repository vào `AppContainer` và gọi xóa dữ liệu Room khi kết thúc phiên. TV3 dùng các interface đã chốt và fake repository khi dựng màn. Nhóm xác nhận `applicationId` hiện tại trước khi đăng ký Android app trên Firebase thật.
