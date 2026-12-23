# Kiểm thử gọi video nhóm

Đặt `LIVEKIT_URL` (URL `wss://` của dự án), `LIVEKIT_API_KEY` và `LIVEKIT_API_SECRET` trong môi trường backend thử nghiệm. Triển khai backend và quy tắc Firestore tương ứng. SDK phía máy chủ cấp token có thời hạn 60 giây cho đúng người và đúng phòng sau khi xác minh thành viên nhóm.

Đặt `GROUP_VIDEO_CALLS=true` trong `android/local.properties` hoặc build với `-PgroupVideoCalls=true` để hiện nút gọi video trong nhóm chat. Bản build mặc định chưa bật gọi nhóm. Chức năng điều chỉnh video 1:1 dùng luồng WebRTC hiện tại và không cần LiveKit.

## Nghiệm thu

- Dùng 8 tài khoản trong cùng nhóm chat. Bắt đầu cuộc gọi, thử nhận và từ chối lời mời, vào muộn, sau đó kiểm tra người thứ 9 và tài khoản ngoài nhóm bị chặn.
- Trong phòng đầy, tắt mic hoặc camera, nói lần lượt và kiểm tra ô người đang nói. Cho một người rời phòng và kiểm tra những người còn lại tiếp tục gọi. Một thành viên khác có thể vào chỗ trống.
- Thử trên cả gọi 1:1 và gọi nhóm với băng thông giảm, mất kết nối ngắn, chuyển Wi‑Fi sang dữ liệu di động và phục hồi. Kiểm tra độ phân giải video nhận được, trạng thái chỉ âm thanh và khả năng về lại cuộc gọi. Kiểm tra mic và camera đã tắt vẫn tắt sau khi phục hồi.
- Thử nhận lời mời khi ứng dụng chạy nền, gọi 1:1 sau khi rời phòng nhóm và gọi nhóm sau khi kết thúc 1:1. Kiểm tra trên API 26 và máy Android thật.

Gọi đủ 8 người trong 30 phút dùng 240 phút kết nối. Dung lượng tải xuống phụ thuộc số ô video đang xem và độ phân giải thực tế. Đo dung lượng trên môi trường thử nghiệm trước khi dự báo chi phí. [Giá và hạn mức LiveKit Cloud](https://livekit.com/pricing)

## Kết quả Preview ngày 2026-12-23

Các kết quả bên dưới thuộc bản QA trước PR #53 và #54. Hai PR sau kiểm thử thu hồi quyền bằng Firestore Emulator và LiveKit giả lập.

- Backend trên nhánh `codex/convo-livekit-qa` dùng dự án LiveKit Cloud `Convo QA` và Firebase QA `android-final-project-211ad`. [Bản triển khai Vercel Preview](https://vercel.com/dong9a13011-6594s-projects/convo-api/3wpdaqJMH25Y9THwHNvcvQKJn8fk)
- API cấp token cho 8 client kiểm thử. LiveKit ghi nhận cả 8 kết nối cùng phòng và đều phát video. Người ngoài nhóm nhận `NOT_PARTICIPANT`. Người thứ 9 nhận `GROUP_CALL_FULL`, rồi vào được cùng phòng sau khi một người rời.
- API gọi video 1:1 qua ca bắt đầu, trả lời, heartbeat và kết thúc. Ca này kiểm tra signaling.
- Đã xóa 10 tài khoản Firebase tạm cùng dữ liệu kiểm thử backend.

## Nghiệm thu chuyển Wi‑Fi sang 4G trên Android thật

Điện thoại QA chạy Android API 35, có SIM LTE và kết nối với máy kiểm thử qua USB. Bản QA dùng Vercel Preview. Mỗi ca bắt đầu khi điện thoại nhận được cả hình và tiếng qua Wi‑Fi. Sau lệnh tắt Wi‑Fi, Android báo đường dữ liệu mặc định là di động và modem báo LTE. Bộ đo đọc bộ đếm WebRTC mỗi 500 ms.

| Ca gọi | Thành phần | Từ lệnh tắt Wi‑Fi tới lúc quan sát lại hình và tiếng | Kết quả |
| --- | --- | ---: | --- |
| Nhóm | 1 điện thoại Android và 7 client QA. LiveKit xác nhận đủ 8 người | Khoảng 5,0 giây | Đạt. Điện thoại ở cùng phòng với 7 người còn lại, bộ đếm tăng thêm 13 khung hình nhận và 88 gói âm thanh trên LTE |
| Video 1:1 | Điện thoại Android gọi một Android Emulator | Khoảng 4,0 giây | Đạt. Mã cuộc gọi giữ nguyên, bộ đếm tăng thêm 8 khung hình nhận và 62 gói âm thanh trên LTE |

Thời gian trong bảng là khoảng đo đến mẫu đầu tiên xác nhận cả hai bộ đếm tăng trên LTE. Wi‑Fi đã được bật lại sau khi thử. Đã xóa 10 tài khoản Firebase tạm và dữ liệu của lượt kiểm thử.
