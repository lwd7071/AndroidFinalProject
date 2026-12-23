# Nghiệm thu bản Convo Android ngày 17/12/2026

Bản gốc là `origin/dev` tại `fc267d082cfd9c92d6a55d1de9ba1feda689b0a9`. Android Emulator chạy API 36 với bố cục điện thoại 360dp và tablet. Các ca có dữ liệu dùng Auth/Firestore Emulator với dự án `demo-android-final-project` và API fixture cục bộ. Worktree dùng để sửa mã và APK giao cho QA là bản debug cấu hình thông thường.

**Kết luận** — Build được và có APK để tiếp tục QA. Chưa đủ điều kiện chốt bản ổn định vì vẫn còn ca thất bại hoặc thiếu môi trường xác minh.

| Luồng | Kết quả | Bằng chứng |
| --- | --- | --- |
| Build Android và lint | Qua | `:app:assembleDebug :app:testDebugUnitTest :app:lintDebug` hoàn tất. 60/60 unit test qua. Lint có 0 lỗi và 68 cảnh báo. |
| Backend và Firestore Rules | Qua | `node --test` trên Firestore Emulator qua 64/64, bao gồm API tin nhắn, quyền truy cập, chính sách riêng tư, username và fixture Cloudinary. Smoke riêng về khôi phục tài khoản, quyền sở hữu số điện thoại và danh bạ riêng qua 1/1. |
| Demo Inbox trên điện thoại hẹp | Qua sau khi chạy lại | 23 ca qua trong lượt đầy đủ, 24 ca bỏ qua theo cấu hình và 1 ca Rời nhóm qua ở lần chạy riêng sau khi bổ sung thao tác cuộn. Có kiểm tra tìm/lọc, mở đúng chat, gửi và thử lại, giữ bản nháp, chia sẻ/sao chép, mở viewer, Reply/Forward và gợi ý @mention. |
| Giao diện tablet | Qua | 2/2 ca TabletChatTest. Chọn chat, giữ bản nháp sau xoay màn hình, tạo nhóm từ Danh bạ, giữ bộ lọc Chưa đọc và đóng khung chat khi rời nhóm. |
| Cài đặt | Qua trên Demo Inbox | UI Automator thấy đủ 4 tab ở 360dp, phiên bản 0.1.0, tiếng Việt và giao diện Tối còn sau khi buộc dừng app. Mở được trang thông báo Android rồi Back về Cài đặt. |
| Đăng ký, đăng nhập, hồ sơ và danh bạ | Một phần | Bộ AccountsSmokeTest trên điện thoại có 5/9 ca qua. Đã kiểm tra link xác minh và đặt lại mật khẩu bằng Auth Emulator, giữ form khi khởi tạo lại, mất Firestore khi đăng ký, và cách ly phiên qua repository. Bốn ca UI còn lỗi gồm điều hướng đến cài đặt ngôn ngữ, phản hồi nhập sai thông tin, vào mục tìm liên hệ và hộp thoại đổi mật khẩu sau đăng ký. |
| Username và Google | Một phần | Backend unit test qua các ca lưu, đổi, so khớp username và xác minh tài khoản trước khi cấp phiên. Chưa xác minh luồng đặt username/mật khẩu trên tài khoản Google thật và đăng nhập lại bằng username qua Android. Chưa chạy giao OTP thật qua SMS. |
| Tin riêng, nhóm và retry qua API fixture | Một phần | ChatSyncEmulatorTest qua 4/4, gồm 101 tin cùng timestamp, mốc đã đọc, giữ ID ở outbox, gửi lại tệp đính kèm cục bộ. Ca WorkManager gửi đúng một lần sau chế độ máy bay qua trên một AVD. Ca đánh dấu đã đọc tin dài hơn vùng chat qua khi chạy lại trên điện thoại hẹp. Trong ca hai AVD, máy nhận có tin riêng và badge rồi cả hai ca hết thời gian chờ ở bước gửi tin nhóm từ máy nhận. |
| Thông báo và deep link | Một phần | Ca trùng thông báo, chạm mở chat, đổi tài khoản và đăng xuất qua với notifier cục bộ. Ca chạm thông báo cũ sau khi mất quyền vào nhóm vẫn hết thời gian chờ ở bước quay về Inbox sau khi chạy lại riêng. Chưa có ca nhận FCM thật qua thiết bị ở foreground, background và sau khi app bị đóng. |
| Media và avatar | Một phần | Demo mở viewer, thử lại khi thiếu ảnh, giữ bản nháp khi mở bảng đính kèm, hiển thị nội dung demo của ảnh, file, âm thanh, video và vị trí. Upload avatar và xem với tài khoản chủ qua các bước đầu, lượt thử ở tài khoản bạn bè chờ ảnh quá thời gian. Ca avatar chạy riêng trên điện thoại hẹp dừng sớm hơn vì không thấy nút Chỉnh sửa hồ sơ sau khi chạm tab Cá nhân. Chưa xác minh đầu-cuối bằng picker hệ thống, bản đồ của bản QA, Cloudinary thật và toàn bộ quyền Android. |
| Tin nhắn đã lưu | Qua bước mở | Đăng nhập tài khoản fixture, mở Cá nhân, chạm Tin nhắn đã lưu và thấy ô soạn tin. Chưa xác minh ghi và đồng bộ tin đã lưu giữa hai máy. |
| Tính năng chat ngoài bộ fixture | Còn thiếu bằng chứng | Chưa có kết quả UI đầu-cuối cho sửa/thu hồi, ẩn, reaction, ghim, khảo sát, kho lưu trữ, mute từng chat, báo cáo và chặn tài khoản. |
| Vercel và Firebase Production | Một phần | Deployment Vercel `dpl_GptV1rseegXjXehVoQPXkbBdP3kw` báo Ready. Bốn API `messages`, `username`, `user-search` và `safety` trả 401 khi thiếu xác thực. Truy vấn log lỗi mức error từ 13:48 đến 14:03 UTC trả 0 bản ghi. Đọc metadata bản rules cloud trả HTTP 403 với phiên ADC hiện tại. |

## Cập nhật sau nghiệm thu

- Thêm nút Gọi điện trong thanh công cụ chat 1–1 trên điện thoại và header tablet. Nút xuất hiện khi hồ sơ người nhận có số điện thoại và mở trình quay số Android.
- Build Android và unit test qua sau cập nhật. Luồng gọi thoại/video nội bộ chưa có trong bản này.

## Các thay đổi

- Dùng vị trí kết thúc phần văn bản vừa nhập để tính truy vấn @mention trong `TextWatcher` khi IME còn đang cập nhật con trỏ.
- Thêm Reply vào menu của tin đã xác nhận khi phòng cho phép soạn tin, nhất quán với thao tác vuốt. Dùng tin đến đã xác nhận trong dữ liệu demo để kiểm tra mở và hủy Reply.
- Cuộn đến bộ lọc và nút Rời nhóm trong các ca màn hình hẹp. Chạy ca mở chat toàn màn hình trên bố cục điện thoại và dùng bộ test riêng cho bố cục hai cột.
- Chờ tác vụ Room đang xếp hàng kết thúc trước khi đóng database của test đồng bộ. Chạy lại fixture sau khi nạp lại dữ liệu vì bài test ghi mốc đọc lên phòng mẫu.

## APK và bằng chứng

- `Convo-QA-debug.apk`, phiên bản 0.1.0, SHA-256 `F395ECF33493F81E67B824D59E98CCBB613CCC367C101A397E1E47B80FE653BE`.
- Nhật ký ở `build/release-qa/` của máy QA. Tên các log chính gồm `android-final.log`, `backend-all.log`, `android-phone-tests.log`, `android-phone-group-retry.log`, `android-tablet-tests.log`, `android-phone-accounts.log`, `android-fixture-fixed-tests.log`, `android-two-sender.log` `android-two-receiver.log`, `android-settings-ui.log`, `android-saved-messages-ui.log` và các log `android-retry-*.log`.

## Phạm vi theo dõi sau đợt QA 17/12

1. Ưu tiên chốt các ca QA đang lỗi và luồng gửi nhận đầu-cuối với hai máy. Hoàn tất bộ smoke trên môi trường riêng có tài khoản thử, FCM và media.
2. Trước bản phát hành, chốt quy trình khôi phục tài khoản, đăng xuất thiết bị, quyền riêng tư, quan sát lỗi và kiểm thử nâng cấp dữ liệu ở bản đã cài.
3. Gọi thoại/video 1–1 được tích hợp sau bản QA này. Luồng hiện tại ở [SPEC §11.4](SPEC.md#114-gọi-trong-convo-11) và [UI_SPEC §6.8](UI_SPEC.md#68-màn-gọi-11). Kết quả ở trên áp dụng cho bản QA ngày 17/12/2026.
