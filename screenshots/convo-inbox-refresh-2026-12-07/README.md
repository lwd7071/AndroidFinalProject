# Convo Inbox visual review — 2026-12-07

- `phone-vi-light.png`: Z2467, Android 15, demo Inbox, Vietnamese, light theme, font scale của máy (~1.3).
- `phone-vi-dark.png`: cùng máy, Vietnamese, dark theme.
- `tablet-en-light.png`: Pixel API 36 AVD, `wm size 1600x1000` và `wm density 240` (`sw600dp`), demo Inbox, English, light theme. Thanh điều hướng nằm ngoài vùng Chat hai pane.
- `phone-emulator-en-dark.png` và `phone-emulator-en-light.png`: cùng AVD, `wm size 720x1600` và `wm density 320` (360dp), giao diện cuối với ô tìm kiếm nền xám mềm. Nội dung hội thoại demo giữ tiếng Việt. Kiểm tra màu và bố cục ở hai theme.
- `phone-emulator-compact.png`: AVD cùng mật độ ở cửa sổ ngắn 720×800, cuộn Inbox xuống; thanh thu còn ba icon và nút tạo chat ẩn. Bản cuối cũng giữ nút ẩn khi cửa sổ cao dưới 500dp.

Ảnh điện thoại thật được chụp trước lượt đổi ô tìm kiếm sang nền xám mềm; ảnh AVD thể hiện bản cuối. `assembleDebug`, `testDebugUnitTest`, `lintDebug` qua; hai ca Inbox Espresso qua trên điện thoại thật và chạy lại trên AVD 360dp, hai ca Chat tablet qua trên AVD. Kết nối USB với điện thoại rớt sau lượt Espresso, nên bản UI cuối được chụp thêm trên AVD 360dp.
