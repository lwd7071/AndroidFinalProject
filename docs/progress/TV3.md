# Tiến độ TV3 — UI, Inbox, Chat, Group

## 2026-12-15 — Nâng cấp Media3 / Google Maps / Glide, Espresso Telegram và tối ưu UI Lint

- **Trạng thái:** Hoàn thành trên working tree nhánh `dev` (sẵn sàng commit/push).
- **Đã làm:**
  - **`LocationMapFragment` (`SupportMapFragment` + fallback an toàn):** nhúng Google Maps `SupportMapFragment` vào `location_map_container` (gắn marker + zoom 15f, không xin quyền vị trí) khi có `MAPS_API_KEY` hợp lệ và Play Services sẵn sàng; giữ nguyên fallback card + nút **Mở bằng Bản đồ** (`geo:` bọc `ActivityNotFoundException`) khi thiếu key. Bổ sung `MaterialDivider` và icon vị trí cho nút hành động.
  - **`VideoPlayerFragment` (Media3 `ExoPlayer` + `PlayerView`):** thay `VideoView` + `SeekBar` thủ công bằng `androidx.media3.exoplayer.ExoPlayer` và `PlayerView` (`app:resize_mode="fit"`, `app:use_controller="true"`), giữ `playWhenReady = false` khi mở, lưu/khôi phục `positionMs` dạng `long` qua `VideoPlayerViewModel` (`SavedStateHandle`) và giải phóng player trong `onStop()`/`onDestroyView()`.
  - **`ImageViewerFragment` (Glide `5.0.5`):** chuyển nạp ảnh (`DRAWABLE`, `URI`, `LOCAL_FILE`, `byte[]` từ `ChatRepository.downloadAttachment`) sang `Glide.with(this).fitCenter()` kèm `RequestListener` điều khiển Loading/Error/Retry, loại bỏ giải mã `BitmapFactory` thủ công.
  - **Kiểm thử TDD & Espresso:** bổ sung unit test cho `LocationMapFragmentTest` (`hasValidApiKey`, `isValidCoordinates`), `VideoPlayerViewModelTest` (`isSupportedStreamScheme`, `clampResumePosition`), `ImageViewerFragmentTest` (`resolveSource`) và bộ UI test `TelegramFeaturesEspressoTest` (4 chip thư mục Inbox, Reply composer + Hủy, Forward target sheet, Mention `@` trong nhóm).
  - **Tối ưu UI Lint & i18n:** xử lý `Overdraw` ở `activity_main.xml`, `SetTextI18n` ở `ChatFragment` và `MessageAdapter` (thêm `chat_mention_item`, `chat_delivery_timestamp` đủ EN/VI), `UseGetLayoutInflater` ở `ChangePasswordDialog` / `DemoAttachmentDialog`, `ButtonOrder` ở `fragment_chat.xml`.
- **Kiểm thử:**
  - Android JVM Unit Tests: `./gradlew.bat :app:testDebugUnitTest` — **47/47 PASS**.
  - Android Lint & APK builds: `./gradlew.bat :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest` — **BUILD SUCCESSFUL (0 lỗi)**.
  - i18n EN/VI: khớp 100% (`values/strings.xml` 225 key / `values-vi/strings.xml` 224 key, trừ `app_name`).
- **Ghi chú:** Bộ `TelegramFeaturesEspressoTest` đã biên dịch và đóng gói `assembleDebugAndroidTest` thành công; cần cắm lại thiết bị thật qua USB ADB để chạy trực tiếp `connectedDebugAndroidTest -PdemoInbox=true`.

## 2026-12-14 — Bổ sung 8 tính năng kiểu Telegram (Nhóm 1 & Nhóm 2) theo TDD + UI/UX Pro Max

- **Trạng thái:** Hoàn thành toàn bộ 8 tính năng trên `dev`, đã kiểm thử hồi quy và đồng bộ `SPEC.md`, `CONTRACTS.md`, `UI_SPEC.md`.
- **Đã làm:**
  - **Room v4 → v5 Migration:** thêm `forwardedFrom`, `pollData` (`MessageEntity`) và `inviteCode` (`ConversationEntity`), đăng ký `MIGRATION_4_5` (`ChatDatabase`, `AppContainer`, `ChatMigrationTest`) và xuất schema `5.json`.
  - **1. Swipe-to-Reply:** `SwipeToReplyCallback` + `ItemTouchHelper` trên `ChatFragment` (gỡ trong `onDestroyView`), rung nhẹ khi chạm ngưỡng, bỏ qua tin hệ thống/thu hồi/chưa gửi.
  - **2. Forward (`forwardedFrom`):** mở rộng `POST /api/messages` (validate & giữ nguyên khi retry), `ForwardTargetSheet` (Bottom Sheet `ListAdapter`), nhãn `"Chuyển tiếp từ …"` trên `item_chat_message.xml`.
  - **3. Saved Messages:** hỗ trợ `direct_{uid}_{uid}` không đẩy FCM ở backend và lối tắt **Tin nhắn đã lưu** trong `ProfileFragment`.
  - **4. Mention `@tên`:** `MentionFormatter` (tách query, lọc thành viên, highlight `ForegroundColorSpan` + `StyleSpan`), popup gợi ý `chat_mention_list` trong `ChatFragment` cho nhóm.
  - **5. Chat Folders (4 chip Inbox):** mở rộng `InboxItem.type` và `InboxViewModel.Folder` (`ALL`, `DIRECT`, `GROUP`, `UNREAD`) cùng 4 chip trên `inbox_content.xml`.
  - **6. Group Polls (`type: "POLL"`):** backend `POST /api/messages` + `POST /api/message-actions` (`action: "vote"`), `PollParser`, `CreatePollDialog`, thẻ bình chọn tương tác trong `MessageAdapter`.
  - **7. Group Invite Link:** backend `POST /api/groups` (`invite`, `revokeInvite`, `join` qua `groupInvites/{code}` 8 ký tự), nút quản lý mã mời trong `GroupInfoFragment` và mục **Tham gia nhóm bằng mã** trong `ContactsFragment`.
  - **8. Online / Last seen:** Firestore Rules `presence/{uid}`, `PresenceRepository`, `PresenceFormatter`, cập nhật `setOnline(true/false)` theo `MainActivity` và hiển thị phụ đề `MaterialToolbar` trong chat 1-1.
- **Bằng chứng:** Chuỗi commit chia nhỏ theo từng tính năng trên `dev` (`9554bd5` → `a29dd57`).
- **Kiểm thử:**
  - Backend: `node --test backend/test/messages-api.test.js backend/test/wallpaper-api.test.js` — **33/33 PASS**.
  - Android JVM Unit Tests: `./gradlew.bat testDebugUnitTest` — **39/39 PASS** (bao gồm `SwipeToReplyPolicyTest`, `MentionFormatterTest`, `InboxViewModelTest`, `PollParserTest`, `PresenceFormatterTest`).
  - Android Lint & AndroidTest build: `./gradlew.bat lintDebug assembleDebugAndroidTest` — **BUILD SUCCESSFUL (0 error)**.
  - i18n EN/VI: khớp 100% chuỗi dịch (`values/strings.xml` 223 key / `values-vi/strings.xml` 222 key, trừ `app_name`).

## 2026-12-14 — Phase 3 — Kiểm thử hồi quy tổng thể, fallback local.properties và kịch bản demo 2 máy

- **Trạng thái:** Hoàn thành các phần việc độc lập của TV3 ở Phase 3 (Chặng 0–3); sẵn sàng ghép khi TV1/TV2/TV4 hoàn thiện media capture/avatar/Maps SDK.
- **Đã làm:**
  - Rà soát khớp 100% key i18n EN/VI (`strings.xml` 193/193 key dịch, `account_strings.xml` 66/66).
  - Chạy hồi quy toàn bộ bộ Espresso của TV3 trên `Pixel_API_36` (`-PdemoInbox=true`).
  - Xác minh yêu cầu nộp bài theo `SPEC §12`: tạm ẩn `android/local.properties` và chạy `testDebugUnitTest` + `lintDebug` thành công, không gãy Gradle Sync.
  - Soạn **Kịch bản Demo 2 máy (6 phút + 4 phút vấn đáp)** và chốt trạng thái nghiệm thu TV3 trong [phase-3-media-and-release.md](../phases/phase-3-media-and-release.md#kịch-bản-demo-2-máy-6-phút--4-phút-vấn-đáp).
- **Bằng chứng:** Các commit Chặng 3 trên `dev` và [phase-3-media-and-release.md](../phases/phase-3-media-and-release.md#nghiệm-thu-tv3-chặng-13--14122026).
- **Kiểm thử:**
  - `connectedDebugAndroidTest -PdemoInbox=true` trên `Pixel_API_36`: **11/11 ca PASS** (`InboxToChatEspressoTest` 5/5 gồm Sheet 6 mục, giữ draft, long-press chia sẻ media, điều hướng `LocationMapFragment` & `VideoPlayerFragment`; `DemoGroupTest` 1/1; `InboxE2eTest` 2/2; `ImageViewerEspressoTest` 2/2 gồm ẩn/hiện toolbar qua `recreate()` & màn lỗi/Thử lại; `UserProfileEspressoTest` 1/1 kiểm tra nút Gọi điện).
  - `testDebugUnitTest` (kèm `LocationMapFragmentTest` dưới locale `vi-VN`), `lintDebug` (kể cả khi không có `android/local.properties`) và `assembleRelease` (R8 minify + shrinkResources): **PASS (`BUILD SUCCESSFUL`)**.
- **Còn lại / vướng mắc:** Chờ ghép Camera/Audio/Media3/Maps SDK từ TV4, avatar hồ sơ từ TV2 và media outbox offline từ TV1 để chụp nốt ảnh media thật và chạy thử kịch bản demo 2 máy trên thiết bị thật trước khi đóng gói `.zip`.
- **Bàn giao / cần phối hợp:** Cả nhóm dùng kịch bản demo 6 phút ở [phase-3-media-and-release.md](../phases/phase-3-media-and-release.md#kịch-bản-demo-2-máy-6-phút--4-phút-vấn-đáp) để tập chạy trước buổi chấm.

## 2026-12-14 — Phase 3 — Màn xem ảnh, phát video, bản đồ vị trí và nút Gọi điện

- **Trạng thái:** Đang tích hợp trên `dev` (Chặng 2 của Phase 3; chờ TV4 nối Media3, Maps SDK và upload avatar/ảnh nhóm).
- **Đã làm:**
  - Tạo `ImageViewerFragment` (`ui/media/`, `fragment_image_viewer.xml`): nền tối `#000000`, `fitCenter` giữ tỷ lệ khi xoay, tap ẩn/hiện toolbar overlay (Quay lại, tiêu đề/thời gian, nút Chia sẻ), nạp ảnh từ `localMediaPath` hoặc `ChatRepository.downloadAttachment`, có trạng thái Loading và Lỗi + Thử lại.
  - Tạo `VideoPlayerFragment` + `VideoPlayerViewModel` (`ui/media/`, `fragment_video_player.xml`): không tự phát khi mở, giữ vị trí phát `positionMs` qua xoay màn hình bằng `SavedStateHandle`, dừng/giải phóng theo `onPause()`/`onStop()`, có nút Play/Pause, `SeekBar`, trạng thái Loading và Lỗi + Thử lại.
  - Tạo `LocationMapFragment` (`ui/map/`, `fragment_location_map.xml`): nhận `latitude`, `longitude`, `label` qua Safe Args, không xin quyền vị trí, có fallback hiển thị tọa độ rõ ràng khi chưa cấu hình Maps SDK và nút "Mở bằng Bản đồ" (`geo:` bọc `ActivityNotFoundException`).
  - Bổ sung nút phụ **Gọi điện (`ACTION_DIAL`)** trong `UserProfileFragment` (`fragment_user_profile.xml`), không xin quyền `CALL_PHONE`, bọc `ActivityNotFoundException` và ẩn khi SĐT trống.
  - Đăng ký 3 màn hình mới cùng Safe Args trong `main_nav.xml`, nối điều hướng từ `ChatFragment` khi chạm bubble `IMAGE`/`VIDEO`/`LOCATION` và bổ sung đủ chuỗi EN/VI (`values/strings.xml`, `values-vi/strings.xml`).
- **Bằng chứng:** 5 commit Chặng 2 trên `dev` (`ImageViewerFragment`/`VideoPlayerFragment`, `LocationMapFragment`/`ACTION_DIAL`, điều hướng `ChatFragment`, tests, docs).
- **Kiểm thử:** `testDebugUnitTest` (gồm `VideoPlayerViewModelTest` mới), `assembleDebugAndroidTest` và `lintDebug` đạt (`BUILD SUCCESSFUL`). Đã bổ sung Espresso test điều hướng `LOCATION` → `LocationMapFragment` và `VIDEO` → `VideoPlayerFragment` trong `InboxToChatEspressoTest` (chờ chạy trên emulator ở Chặng 3 cùng bộ hồi quy tổng thể).
- **Còn lại / vướng mắc:** Chặng 3: chạy hồi quy tổng thể Espresso trên emulator/tablet, rà EN/VI & Dark/Light + font scale 1.3, chụp ảnh màn hình đầy đủ và chốt kịch bản demo 2 máy; ghép avatar thật & ảnh nhóm sau khi TV2/TV4 hoàn tất upload.
- **Bàn giao / cần phối hợp:** TV4 có thể thay `VideoView` bằng Media3 `PlayerView` trong `VideoPlayerFragment` và nhúng `SupportMapFragment` vào `location_map_container` của `LocationMapFragment` mà không phải đổi Safe Args hay điều hướng.

## 2026-12-14 — Phase 3 — Sheet đính kèm 1 tầng và Bubble 6 loại media

- **Trạng thái:** Đang tích hợp trên `dev` (Chặng 1 của Phase 3, chờ nối Camera/Audio/Video/Location từ TV4 ở Chặng 2).
- **Đã làm:**
  - Thay dialog 2 lựa chọn cũ bằng Material Bottom Sheet 1 tầng (`ChatAttachmentSheet`, `sheet_chat_attachments.xml`) gồm 6 mục **Ảnh, Camera, Ghi âm, Video, Tệp, Vị trí** với bộ 6 icon vector chuẩn Convo (`ic_attach_*.xml`), vùng chạm tối thiểu 48dp/tile 84dp, khoảng cách 8dp và giữ nguyên bản nháp chữ khi báo lỗi hoặc mục chưa tích hợp.
  - Mở rộng `MessageRepository.Message`, `ChatRepository.observeMessages`, `ChatViewModel.Message` với các trường media (`mediaUrl`, `localMediaPath`, `fileName`, `fileSize`, `mimeType`, `durationMs`, `latitude`, `longitude`) và cập nhật [CONTRACTS.md](../CONTRACTS.md).
  - Thêm `chat_media_card` trong `item_chat_message.xml` và `MessageAdapter` hiển thị đủ `IMAGE` (thumbnail local khi `SENDING`), `FILE` (tên 2 dòng + dung lượng + Mở/Lưu), `AUDIO` (thời lượng `mm:ss`), `VIDEO` (thời lượng + dung lượng) và `LOCATION` (mô tả + tọa độ, chạm mở `geo:` bọc `ActivityNotFoundException`).
  - Mở rộng menu nhấn giữ **Chia sẻ (`ACTION_SEND`) / Sao chép** cho cả tin media (`shareContent()` ưu tiên link Maps cho `LOCATION`, `mediaUrl` cho media công khai, hoặc `fileName`/`text`).
  - Đổi nút đính kèm trên composer (`fragment_chat.xml`) sang icon vector `ic_convo_add` và bổ sung đủ chuỗi EN/VI (`values/strings.xml`, `values-vi/strings.xml`).
- **Bằng chứng:** Các commit Chặng 1 trên `dev` (sheet đính kèm, bubble media, tests, docs).
- **Kiểm thử:** `testDebugUnitTest` (gồm ca mới `mediaShareContentHandlesLocationUrlAndFileName`), `lintDebug` và **5/5 ca `InboxToChatEspressoTest`** trên `Pixel_API_36` (`-PdemoInbox=true`, gồm `attachmentSheetShowsSixOptionsAndKeepsDraft` và `demoGroupMediaBubblesOfferShareAndCopy`) đều đạt (`BUILD SUCCESSFUL`).
- **Còn lại / vướng mắc:** Chặng 2: `ImageViewerFragment`, `VideoPlayerFragment` (Media3), điều hướng Safe Args sang `LocationMapFragment` và nối Camera/Audio/Video/Location thật với TV4; chụp ảnh Light/Dark & EN/VI cho sheet/bubble khi hoàn thiện Chặng 2.
- **Bàn giao / cần phối hợp:** TV4 cắm các callback `CAMERA`, `AUDIO`, `VIDEO`, `LOCATION` vào `ChatFragment.handleAttachmentAction` và `openChatAttachment`; TV1 đối chiếu các trường media trong `MessageRepository.Message`.

## 2026-12-14 — Phase 1–2 — Giảm overdraw Danh bạ/Inbox/Hồ sơ và nghiệm thu UI trên Pixel API 36

- **Trạng thái:** Chờ review (working tree trên `dev`).
- **Đã làm:** Đổi `?attr/selectableItemBackground` sang `android:foreground` ở `item_contact.xml`, `item_inbox.xml` và bỏ nền `@color/convo_canvas` trùng lặp ở `inbox_content.xml`, `fragment_profile.xml`, `fragment_contacts.xml`.
- **Bằng chứng:** [Nghiệm thu Phase 1](../phases/phase-1-foundation.md#nghiệm-thu-lại-ngày-14122026) · [Nghiệm thu Phase 2](../phases/phase-2-core-chat.md#nghiệm-thu-sửa-lỗi-và-đồng-bộ-hợp-đồng-ngày-14122026).
- **Kiểm thử:** Android Lint đạt **0 lỗi / 56 cảnh báo** (hết toàn bộ cảnh báo `Overdraw` trên Danh bạ, Inbox, Hồ sơ). Trên `Pixel_API_36` với `-PdemoInbox=true`, qua **6/6** ca điện thoại (`DemoGroupTest` 1, `InboxToChatEspressoTest` 3, `InboxE2eTest` 2) và **2/2** ca tablet (`TabletChatTest` ở `1600×1000`, `240 dpi`).
- **Còn lại / vướng mắc:** Chạy lại nghiệm thu UI nhóm thật và nút Hội thoại lưu trữ trên môi trường thật; hoàn thiện UI media thật cho Phase 3.
- **Bàn giao / cần phối hợp:** Phối hợp TV4/TV1 hoàn thiện bubble media và kịch bản demo hai máy Phase 3.

## 2026-12-10 — Phase 3 — Làm mới Danh bạ, Đăng nhập/Đăng ký và đồng bộ nghiệm thu Phase 1–2

- **Trạng thái:** Đã commit trên `dev` (`9d3541a`, `4742634`, `0ca21fa`, `e7654c7`); các gói sửa bố cục và nghiệm thu trước đó đã merge qua [PR #25](https://github.com/lwd7071/AndroidFinalProject/pull/25) (`bfa603b`), [PR #27](https://github.com/lwd7071/AndroidFinalProject/pull/27) (`eaf0156`), [PR #28](https://github.com/lwd7071/AndroidFinalProject/pull/28) (`75b8fa2`).
- **Đã làm:**
  - Thiết kế lại màn Danh bạ (`ContactsFragment.java`, `fragment_contacts.xml`, `item_contact.xml`) với menu thao tác trên toolbar (thêm liên hệ, tạo nhóm).
  - Thiết kế lại màn Đăng nhập và Đăng ký (`AccountFragment.java`, `AccountViewModel.java`, `fragment_account.xml`, bộ màu `convo_login_*`) đồng bộ phong cách Convo và cập nhật [UI_SPEC.md](../UI_SPEC.md).
  - Giữ các điểm vào hội thoại dễ tiếp cận ở màn hồ sơ người dùng, thông tin nhóm và bố cục tablet ([PR #25](https://github.com/lwd7071/AndroidFinalProject/pull/25)).
  - Đồng bộ bài test UI cho menu toolbar Danh bạ, luồng Auth và nghiệm thu Phase 1–2 (`AccountsSmokeTest`, `DemoGroupTest`, `TabletChatTest`, `InboxE2eTest`).
- **Bằng chứng:** Commits `9d3541a`, `4742634`, `0ca21fa`, `e7654c7`; [PR #25](https://github.com/lwd7071/AndroidFinalProject/pull/25), [PR #27](https://github.com/lwd7071/AndroidFinalProject/pull/27), [PR #28](https://github.com/lwd7071/AndroidFinalProject/pull/28). [Bộ ảnh Đăng nhập và Danh bạ (9 ảnh)](../../screenshots/convo-login-contacts/README.md).
- **Kiểm thử:** Đợt nghiệm thu ngày 10/12 qua 12/12 bài Phase 1, 18/18 bài Phase 2 trên Pixel API 36, 25/25 unit test Android, 38/38 bài backend và 4/4 ca FCM thật trên Z2467 (API 35) + Pixel Emulator (API 36). Ngày 14/12 chạy lại `testDebugUnitTest` và `lintDebug` đạt (`BUILD SUCCESSFUL`). Xem [Phase 1](../phases/phase-1-foundation.md#nghiệm-thu-lại-trên-dev-ngày-10122026) và [Phase 2](../phases/phase-2-core-chat.md#nghiệm-thu-lại-trên-dev-ngày-10122026).
- **Còn lại / vướng mắc:** Chạy lại nghiệm thu UI nhóm thật và nút Hội thoại lưu trữ trên thiết bị/emulator có Firebase + Vercel thật; hoàn thiện bubble media thật (voice, video, location) và kịch bản demo hai máy cho Phase 3.
- **Bàn giao / cần phối hợp:** Cả nhóm đối chiếu [UI_SPEC.md](../UI_SPEC.md) mới cho màn Đăng nhập/Đăng ký/Danh bạ; TV4 bàn giao các luồng camera/audio/video/location ở Phase 3.

## 2026-12-10 — Phase 3 — Xem trước ảnh và tệp mẫu trong Chat

- **Trạng thái:** Đã merge vào `dev` qua [PR #26](https://github.com/lwd7071/AndroidFinalProject/pull/26) (`8afbee9`).
- **Bằng chứng:** [PR #26](https://github.com/lwd7071/AndroidFinalProject/pull/26), commit `ffcea45`.
- **Đã làm:** Bản chạy với `-PdemoInbox=true` có ba tin mẫu trong nhóm “Đội Android” để xem ảnh, đọc tệp văn bản và kiểm tra trạng thái ảnh không khả dụng. Hộp thoại xem ảnh được khôi phục khi Activity tạo lại.
- **Kiểm thử:** Trên Pixel API 36, Espresso qua 3/3 ca ở 360 dp và 1/1 ca xem trước ở 768 dp hai pane. Ca điện thoại kiểm tra thêm gửi, thử lại, menu chia sẻ và sao chép tin chữ. Build debug bật và tắt demo đều qua. Build APK kiểm thử, 25 unit test và Android lint của bản demo đều qua. [Ảnh điện thoại và tablet](../../screenshots/tv3-phase3-preview/README.md)
- **Phạm vi:** Đợt này xác nhận dữ liệu mẫu cục bộ. Luồng ảnh/tệp riêng tư qua Vercel vẫn dùng các thay đổi đã tích hợp trên `dev`. [PR ảnh/tệp riêng tư](https://github.com/lwd7071/AndroidFinalProject/pull/20)

## 2026-12-08 — Phase 2 — UI và tích hợp sau PR #17

- **Đã merge.** `dev` tại `4ae65ad` có màn tạo và quản lý nhóm dùng API ở bản thường. Inbox có ghim, tắt thông báo, lưu trữ và bản sửa đưa nút Hội thoại lưu trữ lên trên danh sách. Chat có tìm lịch sử, trả lời, sửa, thu hồi, reaction, ghim tin và trạng thái giao/đọc. Luồng đăng ký, cập nhật và gỡ token FCM theo phiên cũng đã có trong bản merge. [PR #17](https://github.com/lwd7071/AndroidFinalProject/pull/17)
- **Đã kiểm tra trên bản merge.** Build APK debug và APK kiểm thử Android thành công. Qua 20 unit test Android và 19 test backend. Kết quả kiểm thử UI với Firebase Emulator và payload thông báo giả được ghi ở các mục ngày 07/12 bên dưới.
- **Cập nhật nghiệm thu (10/12):** Các ca FCM thật trên hai thiết bị (DIRECT/GROUP khi app đóng, đăng xuất offline/đổi tài khoản, từ chối quyền thông báo, xóa thành viên) đã đạt 4/4 qua [PR #28](https://github.com/lwd7071/AndroidFinalProject/pull/28). Còn chờ kiểm tra UI nhóm thật và nút Hội thoại lưu trữ theo [checklist Phase 2](../phases/phase-2-core-chat.md#nghiệm-thu-lại-trên-dev-ngày-10122026).

## 2026-12-07 — Làm mới Chat, Danh bạ, Hồ sơ và chỉnh thanh tab

- **Triển khai:** Đồng bộ Chat và Danh bạ với Inbox: ô nhập/tìm kiếm nền dịu bo tròn, dòng liên hệ 80dp, nút chính/phụ tách nhau ít nhất 8dp. Composer Chat giữ khoảng cách 12dp giữa ô nhập và Gửi; vùng chạm Thử lại của tin lỗi giữ 48dp. Danh bạ ngang dùng cùng style. Hồ sơ tài khoản Firebase có màn riêng, chia Tài khoản và Giao diện/ngôn ngữ; bản demo tiếp tục hiện thông báo chưa có tài khoản.
- **Thanh tab:** Điện thoại và tablet cao 64dp, lề dưới 12dp; điện thoại cách mép ngang 20dp, tablet rộng 440dp và căn giữa. Đã sửa `minHeight` 80dp mặc định của Material để vùng tab không bị cắt trong khung 64dp. Tab vẫn có vùng chạm tối thiểu 48dp và không đè lên nút Tin nhắn mới hoặc composer.
- **Kiểm thử:** Trên một AVD Pixel API 36, Firebase Auth/Firestore Emulator qua 1/1 ca Hồ sơ EN/sáng, VI/tối và chỉnh sửa ở màn ngang với font scale 1.3. Demo qua 3/3 ca Inbox → Chat/Danh bạ trên điện thoại 360dp và 2/2 ca Chat hai pane, giữ draft trên tablet 1600×1000px ở 240dpi. Ảnh cho thấy composer không bị bàn phím che. `assembleDebug`, `testDebugUnitTest`, `lintDebug` qua trên build thường.
- **Ảnh:** [Bộ ảnh Chat, Danh bạ, Hồ sơ](../../screenshots/convo-pages-refresh-2026-12-07/README.md) gồm Chat và Danh bạ ở giao diện sáng/tối. Đây là lượt AVD; không có điện thoại thật được kết nối.

## 2026-12-07 — Làm mới Inbox và thanh điều hướng

- **Triển khai:** Inbox dùng ô tìm kiếm nền dịu, dòng hội thoại cao tối thiểu 80dp, avatar 48dp, preview một dòng và nút Tin nhắn mới nổi. Điện thoại dùng thanh tab nền trong mờ với viền mềm; thanh và nút tạo chat thu/ẩn khi cuộn xuống, hiện lại khi cuộn lên, và thanh ẩn lúc mở bàn phím. Tablet giữ thanh ở đáy luồng bố cục để bảo vệ Chat hai pane.
- **Kiểm thử:** `assembleDebug`, `testDebugUnitTest`, `lintDebug` qua ở bản cuối; Espresso Inbox trên điện thoại Z2467/Android 15 qua 2/2 ca, và chạy lại bản cuối trên AVD 360dp qua 2/2 ca với `-PdemoInbox=true`. Tablet `sw600dp` trên cùng một AVD API 36 qua 2/2 ca chọn phòng và giữ draft khi xoay. Kiểm tra thị giác ở EN/VI và sáng/tối bằng ảnh điện thoại thật và AVD; [bộ ảnh Inbox](../../screenshots/convo-inbox-refresh-2026-12-07/README.md).
- **Phạm vi:** Đây là lượt UI cho Inbox và điều hướng; giao diện Chat, Danh bạ, Hồ sơ chưa được làm mới đồng bộ.

## 2026-12-07 — Kết quả chạy lại Phase 1 và Phase 2

**Trạng thái Phase 2 của TV3.** Hoàn thành triển khai và kiểm thử phần UI Android. Chờ nghiệm thu tích hợp hai máy cùng TV2 và TV4.

- **Phase 1 trên Firebase thật.** Pixel API 36 với `android-final-project-211ad` qua 1/1 luồng UI hai tài khoản. Đã đăng ký và hoàn tất hồ sơ, tìm theo số điện thoại, thêm liên hệ, mở hồ sơ, xác nhận danh bạ đã lưu khi offline và kiểm tra danh bạ tách đúng theo phiên. Đã kiểm tra EN/sáng và VI/tối khi xoay ngang ở font scale 1.3. Đã dọn hai tài khoản thử và năm document. [Hồ sơ EN sáng](../../screenshots/tv3-acceptance-2026-12-07/cloud-peer-en-light.png) · [Danh bạ offline](../../screenshots/tv3-acceptance-2026-12-07/cloud-contacts-offline.png) · [Danh bạ VI tối màn ngang](../../screenshots/tv3-acceptance-2026-12-07/cloud-contacts-vi-dark-landscape.png)
- **Thông báo Android trên Firebase Emulator.** Ba ca thông báo cũ qua trong cùng lượt chạy. Sau đăng xuất về Đăng nhập, sau đổi tài khoản hoặc mất quyền đọc phòng về Inbox. Ca mở đúng phòng và chống trùng qua khi chạy lại riêng, sau timeout ở bước Auth của lượt đầu.
- **Demo và API giả.** Pixel API 36 qua 4/4 ca điện thoại, 2/2 ca tablet và 3/3 ca phân trang, mốc đọc tin dài và gửi lại sau mất mạng trên một AVD. Tablet giữ phòng và draft khi xoay, đồng thời xác nhận ô nhập và nút gửi hiện trọn khi bàn phím mở. [Tạo nhóm trên điện thoại](../../screenshots/tv3-acceptance-2026-12-07/phone-create-group.png) · [Inbox và Chat trên tablet](../../screenshots/tv3-acceptance-2026-12-07/tablet-inbox-chat.png)
- **Hai AVD với API giả.** Pixel API 36 phía gửi đã qua một lượt, xác nhận phòng DIRECT có đúng một tin với `clientId` ban đầu và nhận phản hồi nhóm cùng badge 102. Runner phía nhận API 26 thoát với `Process crashed` trước khi trả kết quả, kể cả khi tăng RAM. Chưa đánh dấu đạt đủ cả hai runner.
- **Build.** `assembleDebug`, `assembleDebugAndroidTest` và `lintDebug` thành công. Bản demo đã sửa qua 20/20 unit test, lint có 0 lỗi và 29 cảnh báo.
- **Tích hợp tại thời điểm kiểm thử.** Nhóm thật và vòng đời token FCM được tích hợp sau lượt này. Xem mục Phase 2 ngày 08/12 ở trên để biết các ca còn chờ nghiệm thu qua HTTPS và FCM thật.

## 2026-12-07 — Tình trạng nghiệm thu TV3 trên mốc dev 48adf8f

- **Đã triển khai.** Thêm ba ca Android cho thông báo cũ. Sau đăng xuất, chạm thông báo phải về Đăng nhập. Sau đổi tài khoản hoặc mất quyền đọc phòng, chạm thông báo phải về Inbox. Ca mất quyền dùng phòng fixture riêng trên Firebase Emulator.
- **Đã xác nhận.** APK debug và APK test build thành công. Qua 20/20 unit test. Android Lint báo 0 lỗi và 42 cảnh báo.
- **Phase 1 trên Firebase thật.** Pixel API 36 đã cài bản debug. Lượt đầu bị Android dừng khi tiến trình instrumentation khởi động quá lâu (ANR). Lượt chạy lại đã bắt đầu suite nhưng log chưa có kết quả cuối. Còn chờ xác nhận đầy đủ luồng hai tài khoản, cache offline, đổi phiên và ảnh EN/sáng, VI/tối ở font 1.3 khi xoay ngang.
- **Phase 2 trên Emulator.** Còn chờ kết quả chạy ba ca thông báo mới cùng ca mở đúng phòng và chống trùng. Cần chạy lại bộ ca điện thoại, tablet và đồng bộ hai AVD với API giả trên mốc nghiệm thu. Ảnh trong các mục bên dưới là bằng chứng của lượt trước.
- **Tích hợp tại mốc `48adf8f`.** Nhóm thật và vòng đời token FCM được tích hợp sau mốc này. Xem mục Phase 2 ngày 08/12 ở trên.


## 2026-12-04 — Phase 2 — Tablet, nhóm demo và thông báo

- **Trạng thái:** Tablet, nhóm demo và deep link Android đã merge vào `dev` qua [PR #9](https://github.com/lwd7071/AndroidFinalProject/pull/9) tại `0598b5c`.
- **Tablet:** Inbox và Chat hiển thị hai pane từ `sw600dp`. Espresso trên AVD 1280×920 chọn hai hội thoại, giữ draft khi xoay và tạo lại Activity, xác nhận ô nhập và nút gửi hiện trọn khi bàn phím mở. Các ca Inbox và Chat trên điện thoại đã qua. [Ảnh tablet](../../screenshots/tv3-phase2-tablet/tablet-inbox-chat.png) · [Khi mở bàn phím](../../screenshots/tv3-phase2-tablet/tablet-with-keyboard.png)
- **Nhóm demo:** Với `-PdemoInbox=true`, vào nhóm mẫu để kiểm tra vai trò thành viên. Tạo nhóm từ Danh bạ để kiểm tra vai trò admin, thêm người và rời nhóm. Espresso qua các luồng trên với Room in-memory. [Tạo nhóm](../../screenshots/tv3-phase2-group/phone-create-group.png) · [Thông tin nhóm](../../screenshots/tv3-phase2-group/phone-group-info.png) · [Thêm thành viên](../../screenshots/tv3-phase2-group/phone-add-group-member.png)
- **Thông báo:** Kiểm tra payload giả với Firebase Emulator. Hai sự kiện cùng `clientId` chỉ tạo một thông báo, chạm thông báo mở đúng phòng và phòng đang mở không hiện thêm thông báo. Unit test kiểm tra điều kiện bỏ qua khi chưa có quyền hoặc khi tin do mình gửi.
- **Bàn giao / cần phối hợp:** Nối `GroupActions` với Group repository của TV2, nối vòng đời token và kiểm thử Vercel/FCM trên hai thiết bị. Kết quả Firebase Emulator xác nhận xử lý phía Android.

## 2026-12-04 — Phase 1 — Nghiệm thu Danh bạ và hồ sơ

- **Trạng thái:** Đã kiểm thử trên Pixel API 36 với Auth và Firestore Emulator.
- **Kiểm thử:** Qua luồng tìm theo SĐT, thêm và mở hồ sơ liên hệ. Sau khi tắt kết nối Firestore, Danh bạ vẫn hiện liên hệ đã lưu và tra số mới báo cần mạng. Đăng xuất rồi vào tài khoản thứ hai, Danh bạ trống đúng phiên. Đã chạy ca EN giao diện sáng, VI giao diện tối khi xoay ngang với font scale 1.3.
- **Bằng chứng:** [Tra số](../../screenshots/tv3-phase1-verification/phone-lookup.png) · [Hồ sơ liên hệ](../../screenshots/tv3-phase1-verification/tv3-peer-profile.png) · [Danh bạ offline](../../screenshots/tv3-phase1-verification/offline-contacts.png) · [Đổi tài khoản](../../screenshots/tv3-phase1-verification/other-account-contacts.png) · [EN sáng](../../screenshots/tv3-phase1-verification/edit-profile-light-en.png) · [VI tối, xoay ngang và font 1.3](../../screenshots/tv3-phase1-verification/edit-profile-dark-vi-landscape-font-1.3.png)
- **Lượt chạy lại:** Ca giao diện gặp `UNAVAILABLE` trong lượt khởi động emulator đầu tiên, sau đó qua trên bản tích hợp.

## 2026-12-01 — Phase 2 — Chat chữ demo

- **Trạng thái:** Đã merge vào `dev` qua [PR #7](https://github.com/lwd7071/AndroidFinalProject/pull/7).
- **Đã làm:** Inbox mở Chat theo `conversationId`; hai phòng DIRECT mẫu có lịch sử tách biệt, gửi chữ thử, trạng thái gửi và retry cùng ID, giữ draft qua xoay. Trong demo, phòng nhóm khóa composer. Build thường đã nối Room, outbox và mốc đọc qua [PR #8](https://github.com/lwd7071/AndroidFinalProject/pull/8).
- **Kiểm thử:** `assembleDebug`, `testDebugUnitTest`, `lintDebug`; Espresso Inbox → Chat và 2 test Inbox E2E trên Pixel API 36 với `-PdemoInbox=true`. Ảnh phone light/dark EN/VI, landscape và tablet trong `screenshots/phase-2-tv3-chat/`. Chạy Inbox E2E ở build thường cần phiên Auth test; nếu chưa có, app dừng tại Đăng nhập.
- **Còn lại / vướng mắc:** Màn tạo/quản lý nhóm, xử lý thông báo và deep link, bố cục tablet hai pane. Media thuộc Phase 3.
- **Bàn giao / cần phối hợp:** Cùng TV1 kiểm tra thứ tự Inbox cho nhóm chưa có tin, cách hiển thị lỗi gửi và các ca biên phân trang/mốc đọc. Xem [kết quả kiểm tra sau merge](../phases/phase-2-core-chat.md#kiểm-tra-sau-merge--2026-12-04).

## 2026-11-29 — Phase 2 — Inbox đọc Room

- **Trạng thái:** Đã merge vào `dev` qua PR #4.
- **Đã làm:** Hợp đồng Inbox §3.1, danh sách đọc Room, lọc All/Unread kết hợp tìm tiêu đề/preview, badge, banner offline, Chat tạm nhận `conversationId`, nút Tin nhắn mới mở Danh bạ. Demo debug chọn bật, chỉ dùng Room in-memory.
- **Bằng chứng:** `feat/tv3-inbox-contract` → `feat/tv3-inbox-ui` → `test/tv3-inbox-e2e` → `feat/tv3-inbox-demo`.
- **Kiểm thử:** Unit test lọc và Unicode; Espresso chạy từ Room qua UI, kiểm tra thứ tự/preview/badge, tìm kiếm/lọc, khôi phục sau recreate, ID vào Chat, quay lại và mở Danh bạ.
- **Bàn giao / cần phối hợp:** TV1 review contract và nối đồng bộ/refresh/retry; TV2 chốt xóa cache khi đổi phiên. Chat thật, phân trang, tablet hai pane, nhóm và FCM chưa thuộc gói này.

## 2026-11-28 — Phase 1 — Danh bạ và hồ sơ người khác

- **Trạng thái:** Đã merge
- **Đã làm:** Danh bạ đọc Room, tìm theo tên/SĐT, trạng thái rỗng/offline, bố cục ngang; hồ sơ người khác qua `userId`; điểm điều hướng Thêm liên hệ và Chat tạm.
- **Bằng chứng:** PR #3 (`feat/tv3-contacts`).
- **Kiểm thử:** `assembleDebug`, `testDebugUnitTest`, `lintDebug` qua; kiểm tra ba tab và Danh bạ trên Pixel API 36 ở light/dark, EN/VI, font scale 1.3 và màn ngang. Ảnh trong `screenshots/phase-1-tv3/`.
- **Còn lại / vướng mắc:** TV2 cần nối repository Firebase và luồng thêm liên hệ; TV4 bàn giao theme/component styles.
- **Bàn giao / cần phối hợp:** Thay `CachedUserRepository` tại `AppContainer.userRepository()` khi TV2 có triển khai thật.

## 2026-11-28 — Phase 1 — Khung điều hướng

- **Trạng thái:** Đã merge
- **Đã làm:** NavHost, toolbar, ba tab gốc, điểm điều hướng cho hồ sơ và màn Thêm liên hệ; các màn chưa có chủ sở hữu code dùng nội dung tạm.
- **Bằng chứng:** PR #2 (`feat/tv3-navigation`).
- **Kiểm thử:** `assembleDebug` và `lintDebug` qua.
- **Còn lại / vướng mắc:** Chờ TV2 bàn giao Auth/Profile để thay các màn tạm.
- **Bàn giao / cần phối hợp:** TV2 gắn các Fragment tài khoản vào `main_nav.xml`; Danh bạ và hồ sơ người khác đã bàn giao trong PR #3.
