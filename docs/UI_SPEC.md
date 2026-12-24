# UI_SPEC.md — Đặc tả thiết kế từng màn hình Android

Tài liệu này quy định **màn hình và hành vi nhìn thấy được** của ứng dụng. Thứ tự ưu tiên khi có khác biệt: `SPEC.md` (nghiệp vụ) → `CONTRACTS.md` §5 (token, component, accessibility) → file này (bố cục từng màn).

## 1. Khung chung và điều hướng

- Giao diện Android XML Views + View Binding, Material 3 DayNight. Dùng palette, typography, spacing và component styles của `CONTRACTS.md` §5; dark mode dùng color roles tương ứng.
- `MainActivity` chứa NavHost. Bottom navigation **Tin nhắn / Danh bạ / Cá nhân / Cài đặt** chỉ xuất hiện ở bốn màn gốc; màn form, chat, nhóm, media và map có toolbar với nút Quay lại. Khi đăng xuất, xóa back stack và về Đăng nhập.
- Điện thoại có toolbar ở trên, vùng nội dung co giãn và thanh tab nổi ở các màn gốc. Thanh cao 58dp, rộng 86% vùng an toàn và cách mép dưới 10dp. Khi bàn phím mở, thanh ẩn. Cuộn Inbox xuống thu thanh còn bốn biểu tượng có nhãn trợ năng và ẩn FAB, cuộn lên hiện lại. Với cửa sổ thấp dưới 500dp, Inbox ẩn FAB và dành khoảng cuộn dưới danh sách để hàng cuối vượt lên trên thanh. Tab Danh bạ vẫn mở luồng tạo chat. Trên tablet sw600dp, thanh rộng 440dp và nằm trong luồng bố cục để không che composer trong pane Chat. Khi chưa chọn phòng, pane phải hiện lời mời chọn cuộc trò chuyện.
- Không vẽ giả status bar hoặc gesture bar trong layout Android; dùng edge-to-edge/insets thật. Không hiện trạng thái online/“Đang hoạt động” khi chưa có dữ liệu presence.
- Điều hướng truyền `conversationId`, `userId`, `latitude`, `longitude` qua Safe Args. Màn Quên mật khẩu nhận `email` để điền sẵn. Nếu ID không còn tồn tại hoặc user không còn quyền xem, hiển thị lỗi có nút Quay lại; không để màn trắng.
- Nội dung hiển thị tiếng Việt có dấu hoặc English theo cài đặt; các ví dụ bên dưới dùng tiếng Việt. Mọi chữ, plural, thông báo lỗi và `contentDescription` phải lấy từ resources. Không cắt dấu tiếng Việt; thử font scale 1.3 và tên dài.

### Quy tắc trạng thái chung

| Trạng thái | Cách hiển thị | Thao tác |
|---|---|---|
| Loading, chưa có cache | Progress nhỏ ở vùng nội dung; giữ toolbar ổn định | Không cho bấm lặp hành động đang chạy |
| Content | Dữ liệu Room là nội dung chính | Cho phép tìm/lọc/cuộn bình thường |
| Refreshing | Giữ danh sách và vị trí cuộn, hiện chỉ báo làm mới nhỏ | Không che toàn màn |
| Stale/offline | Giữ cache; banner/Snackbar “Không có kết nối mạng. Đang hiển thị dữ liệu đã lưu.” | Gửi tin vẫn vào outbox; thao tác cần server báo đang chờ hoặc lỗi rõ ràng |
| Empty | Hình/icon đơn giản, một câu mô tả và một hành động phù hợp | Không dùng lỗi mạng thay cho empty |
| Error, không cache | Icon, câu lỗi dễ hiểu và nút “Thử lại” | Có đường Quay lại khi ở màn chi tiết |

Form: label luôn hiện, lỗi nằm dưới đúng field; nút chính disabled khi dữ liệu bắt buộc thiếu hoặc đang xử lý. Tác vụ phá hủy như rời nhóm, xóa thành viên và đăng xuất có xác nhận ngắn. Snackbar báo kết quả tác vụ; không dùng Toast giả lập như mẫu HTML. Vùng chạm tối thiểu 48dp, tương phản và icon tuân `CONTRACTS.md` §5.

## 2. Màn tài khoản — Phase 1

### 2.1 Đăng nhập — `loginFragment` (`AccountFragment`)

- **Bố cục.** Thanh công cụ có tiêu đề “Đăng nhập”. Nền dùng `@color/convo_canvas` liền mạch với thanh công cụ; form cuộn rộng tối đa 480dp, gồm wordmark `Convo` 28sp + phụ đề ngắn, Email, Mật khẩu với nút hiện/ẩn, nút Đăng nhập bo 14dp màu nhấn `@color/convo_accent`, dải phân cách “hoặc” và nút Tiếp tục với Google theo theme (nếu khả dụng), cùng liên kết chuyển sang Đăng ký ở cuối. Ô nhập dùng nhãn nổi, bo 14dp, nền `@color/convo_muted`, viền 1dp khi thường và 2dp khi có tiêu điểm; lỗi có thông báo dưới trường nhập.
- **Hành vi:** kiểm tra email hoặc tên đăng nhập khi API username khả dụng và yêu cầu mật khẩu; hỗ trợ autofill/password manager; Enter ở mật khẩu có thể submit. Đăng nhập thành công mở Tin nhắn, xóa back stack auth. Nếu hồ sơ Firestore chưa hoàn tất, mở màn 2.3.
- **Trạng thái:** sai thông tin báo lỗi tại form; mất mạng giữ input và hiện Thử lại; nút có loading khi đang xác thực. Không hiển thị mật khẩu mẫu trong bản chạy thật.
- **Quên mật khẩu.** Nút dưới trường mật khẩu mở form email, điền sẵn email từ màn Đăng nhập nếu có. Form hiển thị hướng dẫn kiểm tra hộp thư đến và thư rác sau khi gửi yêu cầu, cùng đường quay lại Đăng nhập.

### 2.2 Đăng ký — `registerFragment` (`AccountFragment`)

- **Bố cục:** toolbar Quay lại trên nền `@color/convo_canvas` liền mạch; wordmark `Convo` + phụ đề tạo tài khoản mới; các field Tên hiển thị, Email, Số điện thoại Việt Nam, Mật khẩu dùng chung hệ thống ô nhập bo 14dp và luồng Next/Done; helper cho định dạng SĐT; nút “Tạo tài khoản” bo 14dp và liên kết quay về Đăng nhập.
- **Hành vi:** trim tên/email, chuẩn hóa SĐT theo `Validators`, mật khẩu tối thiểu 6 ký tự. Khi tạo hồ sơ thành công, Firebase Auth gửi email xác minh. Màn Tin nhắn báo kết quả gửi và mục Hồ sơ hiển thị trạng thái xác minh, kèm nút gửi lại khi cần. Email/SĐT đã tồn tại báo ngay cạnh field tương ứng.
- **Trạng thái:** đang tạo tài khoản khóa submit; transaction lỗi/mất mạng giữ nguyên dữ liệu để thử lại. Nếu rollback Auth không hoàn tất, chỉ dẫn đăng nhập để hoàn tất hồ sơ; không nói “đăng ký thành công” khi chưa có user profile.

### 2.3 Hoàn tất hồ sơ — `completeProfileFragment` (`AccountFragment`)

- **Bố cục:** tiêu đề “Hoàn tất hồ sơ”, giải thích ngắn; Tên hiển thị, SĐT, nút “Tiếp tục”. Email đã đăng nhập hiển thị chỉ đọc.
- **Hành vi:** dành cho tài khoản Firebase Auth có thật nhưng `users/{uid}` chưa tồn tại. Chạy lại transaction hồ sơ; không mở các màn chính trước khi hoàn tất.
- **Trạng thái:** SĐT trùng và mất mạng báo rõ; không cho bỏ qua rồi vào chat.

## 3. Ba màn gốc — Phase 1–2

### 3.1 Tin nhắn — `ConversationListFragment`

- **Bố cục:** toolbar “Convo”, ô tìm kiếm có nền hiển thị 44dp trong vùng chạm 48dp và bộ lọc “Tất cả”/“Cá nhân”/“Nhóm”/“Chưa đọc” cao 32dp trong vùng chạm 48dp. Danh sách phẳng chiếm phần còn lại và cuộn qua thanh tab. Dòng tối thiểu 60dp, gồm avatar 42dp, tên và preview một dòng co giãn, thời gian và badge căn về mép cuối. FAB soạn tin 48dp nằm trên thanh tab. Padding cuối danh sách giữ hàng cuối có thể đọc và chạm.
- **Hành vi:** tìm tên phòng/người chat hoặc preview từ Room; tab Chưa đọc chỉ lọc `unreadCount > 0`; kéo làm mới đồng bộ; chạm dòng mở chat. “Tin nhắn mới” mở Danh bạ để chọn người. Badge cập nhật sau sync mọi phòng.
- **Quản lý hội thoại.** Nhấn giữ một hàng để ghim hoặc bỏ ghim, lưu trữ hoặc bỏ lưu trữ, và tắt hoặc bật lại thông báo. Phòng ghim gần nhất đứng trước. Có thể tắt thông báo 1 giờ, 8 giờ, 24 giờ hoặc vô thời hạn. Hàng hội thoại có nhãn trạng thái tương ứng.
- **Hội thoại lưu trữ.** Nút “Hội thoại lưu trữ” nằm trên danh sách để hàng hội thoại không che vùng chạm. Trong danh sách lưu trữ, nút đổi thành “Về hộp thư”. Phòng vẫn giữ lịch sử và số chưa đọc. Tin mới từ người khác đưa phòng về hộp thư nếu phòng đang bật thông báo tại thời điểm server lưu tin.
- **Trạng thái:** offline giữ list và banner nhỏ; không có hội thoại hiện lời mời mở Danh bạ; không khớp tìm kiếm hiện “Không tìm thấy cuộc trò chuyện”; lỗi không cache có Thử lại. Không dùng nút giả lập online/offline trong sản phẩm.
- **Tablet:** list chiếm khoảng 320–360dp bên trái, chat ở pane phải; chọn phòng đổi pane phải và giữ list/filter.

### 3.2 Danh bạ — `ContactsFragment`

- **Bố cục.** Ô tìm full-width cùng kiểu Tin nhắn, có kính lúp và nút xóa nội dung. Nút `+` trên thanh công cụ góc phải mở menu *Thêm liên hệ* và *Tạo nhóm*. Danh sách dùng avatar 42dp, tên tối đa hai dòng và hàng cao tối thiểu 60dp đồng bộ với Tin nhắn. Nội dung rộng tối đa 720dp và có khoảng chừa cho thanh tab nổi.
- **Hành vi:** tìm trong danh bạ local theo tên/SĐT; chọn *Thêm liên hệ* mở màn 3.3; chạm người mở Hồ sơ người khác; chọn *Tạo nhóm* mở 5.1.
- **Trạng thái:** danh bạ rỗng có CTA “Thêm liên hệ”; tìm không thấy có mô tả riêng; offline giữ cache, việc tra cứu SĐT mới báo cần mạng.

### 3.3 Thêm liên hệ — `addContactFragment` (`AccountFragment`)

- **Bố cục:** mặc định có một field “Số điện thoại Việt Nam”, ví dụ định dạng và nút “Tìm”; toolbar Quay lại để hủy. Công tắc “Tìm theo tên” đổi sang field tên hiển thị. Nếu tìm theo tên, chọn người từ danh sách kết quả để xem trước avatar và tên, kèm SĐT nếu kết quả có số và nút “Thêm liên hệ”.
- **Hành vi:** chuẩn hóa SĐT và tra `phone_index`, hoặc gọi `POST /api/user-search` để tra tiền tố tên hiển thị theo quyền riêng tư. Không tự thêm khi chỉ tìm/chọn kết quả, không cho thêm chính mình hoặc liên hệ đã có. Thêm thành công trở về Danh bạ và hiển thị dòng mới.
- **Trạng thái:** số sai, không tìm thấy, trùng liên hệ, mất mạng là bốn thông báo khác nhau; giữ số đã nhập sau lỗi.

### 3.4 Cá nhân và Cài đặt — `ProfileFragment` và `SettingsFragment`

- **Cá nhân:** hiển thị avatar, tên, email, SĐT, hành động chỉnh sửa hồ sơ và lối tắt Tin nhắn đã lưu.
- **Cài đặt:** chọn chủ đề và ngôn ngữ, mở cài đặt thông báo Android hoặc Quyền riêng tư và bảo mật. Khi tài khoản và cấu hình hỗ trợ, màn hiển thị các mục username, đổi mật khẩu và gửi email đặt lại mật khẩu. Đăng xuất có bước xác nhận.
- **Trạng thái:** cập nhật setting có thông báo nhỏ; nếu hồ sơ cache cũ, vẫn hiển thị và báo offline.
- **Bản demo:** `-PdemoInbox=true` tiếp tục hiện thông báo màn Cá nhân chưa có tài khoản; không tạo hồ sơ giả hoặc thao tác đăng xuất giả.

## 4. Hồ sơ người khác và chat — Phase 1–3

### 4.1 Hồ sơ người khác — `UserProfileFragment`

- **Bố cục:** avatar lớn, tên, SĐT; nút chính “Nhắn tin” và nút phụ “Gọi điện”. Toolbar Quay lại; không có bottom navigation.
- **Hành vi:** Nhắn tin tạo dòng DIRECT trong Room trước khi mở Chat; Gọi điện mở lựa chọn gọi thoại hoặc video trong Convo. Khi API khả dụng, hồ sơ cũng có thao tác chặn/bỏ chặn và báo cáo.
- **Trạng thái:** user không tồn tại/quyền đọc lỗi có màn lỗi và Quay lại; không hiện số điện thoại rỗng thành “null”.

### 4.2 Trò chuyện 1-1 — `ChatFragment` với `DIRECT`

**Phạm vi bản demo TV3 (`-PdemoInbox=true`).** Từ Inbox mở Chat bằng `conversationId`, tiêu đề lấy theo snapshot Inbox. Hai phòng mẫu Mai/An có lịch sử chữ riêng, gửi thử với `SENDING → SENT` và một tin `FAILED` để thử lại cùng ID. Draft giữ qua xoay màn hình, tin gửi thử chỉ tồn tại trong ViewModel.

**Chat chữ Phase 2.** Khi Firebase và API gửi tin đã được cấu hình, composer dùng outbox cho DIRECT và GROUP. Phòng chưa có trong Room hoặc bản build thiếu cấu hình gửi sẽ khóa composer.

- **Bố cục.** Toolbar có nút Quay lại và tên hội thoại. Timeline có phân cách ngày và mốc chưa đọc, có thể hiện tin ghim và chỉ báo đang nhập. Khi đọc lịch sử, nút về tin mới hiện số tin đến. Ô nhập và nút Gửi ở cuối màn. Tin mình bên phải, tin nhận bên trái, rộng tối đa 80% hàng. Hành động Thử lại có vùng chạm 48dp.
- **Lịch sử và tìm kiếm.** Mở tối đa 50 tin gần nhất, tải thêm theo trang và giữ vị trí đang đọc. Khi Activity tạo lại, khôi phục vị trí và bản nháp. Chat cập nhật mốc đọc theo tin đã xác nhận khi người dùng đọc tới tin đó. Tìm trong hội thoại hỗ trợ tiếng Việt có hoặc không dấu, tải kết quả theo trang và mở đúng tin được chọn. Chạm trích dẫn hoặc tin ghim để mở tin gốc còn khả dụng.
- **Thao tác với tin.** Nhấn giữ để mở menu phù hợp với quyền và trạng thái tin. Có sao chép, chia sẻ, trả lời, reaction, chọn nhiều và xóa phía mình. Tác giả có thể sửa tin chữ trong 48 giờ hoặc thu hồi tin của mình. Tin thu hồi hiển thị thông báo thay nội dung. Ghim tin dùng chung, chat 1-1 cho cả hai thành viên và nhóm dành cho admin.
- **Trạng thái gửi.** `PENDING` là “Đang chờ gửi”, `SENDING` là “Đang gửi”, `SENT` là “Đã gửi” sau khi API xác nhận, `DELIVERED` là “Đã chuyển đến” và `READ` là “Đã đọc”. Tin đã gửi hiển thị thời gian và dấu xác nhận, kèm nhãn đọc được bằng TalkBack. `FAILED` có lý do từ chối hoặc hành động Thử lại tùy lỗi. Gửi chữ khi offline vẫn vào outbox, thử lại giữ bubble và `clientId`. Nút Gửi khóa khi nội dung sau khi bỏ khoảng trắng là rỗng.
- **Giao diện hội thoại.** Thành viên có quyền có thể xem trước và áp dụng chủ đề, màu hoặc họa tiết nền dùng chung. Tùy chọn ảnh nền chỉ bật sau khi nghiệm thu luồng Cloudinary riêng tư. Gửi và xem media đính kèm thuộc Phase 3, theo mục 4.4 và 6.

### 4.3 Trò chuyện nhóm — `ChatFragment` với `GROUP`

- **Bố cục:** cùng component chat 1-1; toolbar tên nhóm, avatar nhóm, số thành viên và nút Thông tin nhóm. Tin nhận có tên/avatar ở đầu cụm tin cùng người, không lặp trên từng bubble.
- **Hành vi:** Thông tin nhóm mở 5.2; nhắn tin, media, phân trang, long-press giống 1-1. Người rời/ bị xóa khỏi nhóm không còn composer và được đưa về Inbox sau thông báo quyền.
- **Trạng thái.** Dùng các trạng thái gửi, offline và empty như chat 1-1. Chạm trạng thái của tin gửi có dữ liệu receipt để xem số người và danh sách đã đọc. Mốc giao/đọc chung dựa trên những người nhận lúc gửi vẫn còn quyền trong nhóm.

### 4.4 Sheet đính kèm — Phase 3, trong `ChatFragment`

- **Ảnh/tệp riêng tư.** Nút Đính kèm mở lựa chọn ảnh JPG/PNG/WebP hoặc tệp. Ảnh và tệp tối đa 3 MiB, đi qua outbox và có trạng thái gửi. Nhấn tin đã gửi để xem ảnh trong Chat hoặc chọn nơi lưu tệp. Vercel kiểm tra quyền khi mở nội dung.
- **Bố cục:** Material bottom sheet một tầng, các lựa chọn Ảnh, Camera, Ghi âm, Video, Tệp, Vị trí với icon và label; đóng bằng vuốt xuống hoặc Quay lại. Không che toàn bộ nội dung chat nếu không cần.
- **Hành vi:** mỗi lựa chọn mở Android picker/permission/recording tương ứng. Chỉ xin quyền đúng lúc bấm; từ chối quyền có giải thích và đường vào Cài đặt khi bị từ chối vĩnh viễn.
- **Vị trí:** hộp thoại cho phép tiếp tục với quyền vị trí gần đúng hoặc chọn vị trí chính xác nếu quyền đó chưa được cấp. App hiển thị trạng thái đang tìm và yêu cầu xác nhận tọa độ trước khi gửi.
- **Trạng thái.** Ảnh/tệp quá 3 MiB, audio/video quá 20.000.000 byte, tin thoại dưới 1 giây, dữ liệu vị trí rỗng hoặc upload lỗi đều hiển thị lý do và giữ bản nháp chữ.

## 5. Tạo và quản lý nhóm — Phase 2–3

Bản thường đã nối tạo và quản lý nhóm với API từ PR #17. Bản `-PdemoInbox=true` dùng Room in-memory để thử vai trò thành viên trong nhóm mẫu “Đội Android” và vai trò admin trong nhóm mới. Các ca kiểm tra quyền nhóm và thông báo trên môi trường test được theo dõi trong [checklist Phase 2](phases/phase-2-core-chat.md#trạng-thái-sau-pr-17--2026-12-08).

### 5.1 Tạo nhóm — `CreateGroupFragment`

- **Bố cục:** toolbar Quay lại; trường Tên nhóm, tìm/chọn người từ danh bạ, chip người đã chọn; nút “Tạo nhóm” cố định trên vùng an toàn cuối màn.
- **Hành vi:** cần tên không rỗng và ít nhất **2 người khác**; nút disabled trước khi đủ. Tạo thành công mở chat nhóm. Người tạo là admin.
- **Trạng thái:** danh bạ rỗng có đường Thêm liên hệ; lỗi mạng/tạo thất bại giữ tên và người đã chọn; không tạo trùng khi bấm nhiều lần.

### 5.2 Thông tin nhóm — `GroupInfoFragment`

- **Bố cục:** avatar/tên nhóm, số thành viên; danh sách người với nhãn Admin; hành động “Thêm thành viên”, “Đổi tên nhóm”, quản lý mã mời và “Rời nhóm”. Nút xóa thành viên chỉ hiện cho admin và không áp dụng cho chính mình.
- **Hành vi:** admin đổi tên, quản lý mã mời và thành viên; thành viên thường chỉ xem và tự rời nhóm. Rời/xóa thành viên cần dialog xác nhận nêu rõ người/nhóm.
- **Trạng thái:** quyền thay đổi giữa lúc mở màn thì cập nhật nút theo dữ liệu mới; server từ chối quyền thì báo lỗi và tải lại. Không hiện thao tác admin cho người thường.

### 5.3 Thêm thành viên — `AddMemberFragment`

- **Bố cục:** toolbar, tìm danh bạ, checkbox/avatar/tên; người đã ở trong nhóm hiện disabled hoặc ẩn; nút “Thêm” kèm số người chọn.
- **Hành vi:** chỉ admin vào được; thêm thành công quay về Thông tin nhóm và cập nhật danh sách. Không đưa cùng UID hai lần.
- **Trạng thái:** không có liên hệ phù hợp, offline, mất quyền admin đều có thông báo riêng và đường Quay lại.

## 6. Media, bản đồ và chỉnh hồ sơ — Phase 1/3

### 6.1 Chỉnh sửa hồ sơ — `editProfileFragment` (`AccountFragment`)

- **Bố cục:** avatar, field Tên hiển thị và SĐT có thể sửa, Email chỉ đọc; nút “Lưu”. Không hiển thị UID như một trường có thể sửa. Phase 3 thêm hành động “Đổi ảnh đại diện”.
- **Hành vi:** Phase 1 chuẩn hóa SĐT rồi gọi `UserRepository.updateProfile(displayName, normalizedPhone)`; nếu đổi số, transaction trong SPEC §6.1 kiểm tra trùng và đổi index cùng hồ sơ. Chỉ cập nhật tên/số hiển thị sau khi server xác nhận. Phase 3 chọn ảnh, preview trước khi upload và chỉ cập nhật avatar URL khi upload thành công.
- **Trạng thái:** tên rỗng/SĐT sai định dạng hoặc đã tồn tại báo dưới đúng field; mất mạng hoặc transaction lỗi giữ SĐT cũ và nội dung đang nhập để thử lại. Lỗi upload giữ tên/ảnh hiện có; lưu đang chạy khóa nút.

### 6.2 Đổi mật khẩu — `ChangePasswordDialog`

- **Bố cục:** dialog có Mật khẩu hiện tại, Mật khẩu mới, nút Hủy/Đổi mật khẩu; mỗi field có hiện/ẩn mật khẩu.
- **Hành vi:** reauthenticate rồi updatePassword; đóng dialog và báo thành công. Không lưu mật khẩu trong draft hay log.
- **Trạng thái:** sai mật khẩu hiện tại, mật khẩu mới <6 ký tự, mất mạng có lỗi riêng; giữ mật khẩu mới khi retry nếu dialog còn mở.

### 6.3 Xem ảnh — `ImageViewerFragment`

- **Bố cục:** nền tối, ảnh fit-center giữ tỷ lệ, toolbar Quay lại và tên người gửi/thời gian gọn; có nút Chia sẻ khi ảnh có nội dung chia sẻ được.
- **Hành vi:** tap để ẩn/hiện toolbar; ảnh luôn giữ tỷ lệ khi xoay màn hình. Không kéo ảnh méo hoặc crop mất nội dung chính.
- **Trạng thái:** loading ảnh, URL lỗi/mất mạng có thông báo và Thử lại; ảnh trong outbox có thể xem từ file local.

### 6.4 Xem video — `VideoPlayerFragment`

- **Bố cục:** PlayerView trên nền tối, nút Play/Pause, thanh tiến trình, Quay lại. Không phát tự động khi vừa mở.
- **Hành vi:** giữ vị trí phát qua xoay màn hình; dừng và giải phóng player theo vòng đời màn. Tin thoại cũng mở ở màn này với tiêu đề Ghi âm và điều khiển phát âm thanh.
- **Trạng thái:** loading, không phát được/URL lỗi với Thử lại; không để màn đen không giải thích.

### 6.5 Xem vị trí — `LocationMapFragment`

- **Bố cục:** toolbar Quay lại, bản đồ chiếm vùng chính với một marker; dải dưới có tọa độ hoặc mô tả và nút “Mở bằng Bản đồ”.
- **Hành vi:** nhận `latitude/longitude` qua Safe Args, đặt camera ở marker; nút mở ứng dụng bản đồ ngoài. Nếu không có app bản đồ, báo Snackbar.
- **Trạng thái:** Khi style hoặc tiles OpenFreeMap chưa tải được, màn vẫn giữ tọa độ và nút mở ngoài; không xin quyền vị trí chỉ để xem vị trí người khác.

### 6.6 Tệp đính kèm — trong bubble chat

- **Bố cục:** icon loại tệp, tên tối đa 2 dòng, dung lượng, hành động Mở; bubble theo chiều người gửi.
- **Hành vi:** chạm tệp để mở trình chọn nơi lưu của Android. App tải tệp qua API và ghi vào URI đã chọn.
- **Trạng thái:** tệp còn trong outbox hiện “Đang gửi”; mở/tải thất bại có Thử lại. Không tự tải tệp khi chỉ cuộn qua bubble.

### 6.7 Các tương tác mở rộng kiểu Telegram (Chat, Inbox, Nhóm, Hồ sơ)

- **Vuốt trả lời (Swipe-to-Reply):** vuốt ngang bubble hợp lệ (không bị thu hồi, không phải tin hệ thống, trạng thái đã gửi) trong `ChatFragment` hiện icon mũi tên trả lời, rung nhẹ và mở thanh reply composer.
- **Chuyển tiếp (Forward):** mục "Chuyển tiếp" trong menu nhấn giữ tin nhắn mở `ForwardTargetSheet` (Bottom Sheet chọn phòng đích); tin được chuyển tiếp hiển thị nhãn `"Chuyển tiếp từ <tên>"` trên bubble.
- **Tin nhắn đã lưu (Saved Messages):** mục lối tắt trong `ProfileFragment` mở trực tiếp phòng tự nhắn `direct_{uid}_{uid}` để lưu ghi chú cá nhân.
- **Nhắc tên `@tên` (Mention):** trong phòng nhóm, gõ `@` mở danh sách gợi ý thành viên (`chat_mention_list`, vùng chạm ≥ 48dp); chuỗi `@tên` trong bubble được tô đậm màu `colorPrimary`.
- **Thư mục hội thoại (Chat Folders):** dải chip trên `ConversationListFragment` gồm 4 mục **Tất cả / Cá nhân / Nhóm / Chưa đọc**, lọc kết hợp AND với ô tìm kiếm.
- **Bình chọn nhóm (Group Polls):** mục "Tạo bình chọn" trong menu thông tin phòng nhóm mở `CreatePollDialog` (câu hỏi + 2–4 lựa chọn); bubble `POLL` hiển thị thẻ bình chọn có % lượt chọn, nút bấm bỏ phiếu/hủy chọn và tổng số phiếu.
- **Mã mời nhóm (Group Invite Code):** admin trong `GroupInfoFragment` xem/sao chép/đổi mã mời 8 ký tự; người dùng chọn "Tham gia nhóm bằng mã" trong menu toolbar `ContactsFragment` để vào nhóm ngay.
- **Trạng thái hoạt động (Online / Last seen):** ở chat 1-1 (không phải Saved Messages), `MaterialToolbar` hiển thị phụ đề `"Đang hoạt động"` hoặc `"Truy cập ... trước"` từ `presence/{uid}` và tự giải phóng listener khi rời màn.

### 6.8 Màn gọi 1–1

Từ thanh công cụ chat trực tiếp hoặc hồ sơ liên hệ, chạm Gọi để chọn thoại/video. Màn gọi hiển thị tên, ảnh đại diện, trạng thái kết nối và thời lượng sau khi nối; có nút tắt mic và kết thúc. Cuộc gọi thoại có nút loa ngoài. Cuộc gọi video có điều khiển tắt và đổi camera khi thiết bị hỗ trợ. Cuộc gọi đến có Nhận/Từ chối trên thông báo và màn gọi; khi khóa màn hình, Android có thể hiện toàn màn hình nếu được cấp quyền. Nếu không có quyền đó, người dùng vẫn thao tác từ thông báo.

### 6.9 Màn gọi video nhóm

Từ chat nhóm hoặc lời mời, mở màn gọi nền tối với tên nhóm, trạng thái, số người và thời lượng. Lưới tối đa 8 ô hiển thị video hoặc tên khi camera tắt và đánh dấu người đang nói. Các nút mic, camera, đổi camera và kết thúc có nhãn EN/VI.

Ở màn dọc, hàng nút nằm dưới lưới. Ở màn ngang đủ rộng, các nút chuyển sang bên phải. Ở cửa sổ thấp hoặc cỡ chữ lớn, ưu tiên giữ nút và nhãn truy cập được. Thanh trạng thái báo khi đang kết nối lại hoặc đang ưu tiên âm thanh. Trong thông tin nhóm, nếu máy chủ chưa thể thu hồi quyền gọi khi xóa thành viên hoặc rời nhóm, ứng dụng báo lỗi và giữ thao tác để người dùng thử lại.

## 7. Kiểm tra trước khi coi là thiết kế hoàn tất

1. Có màn/biến thể cho toàn bộ mục 2–6; token chính thức nằm ở `CONTRACTS.md` §5.
2. Mỗi màn có ảnh light/dark, EN/VI, chiều rộng 360dp, landscape; Inbox + Chat có thêm tablet `sw600dp`. Kiểm tra font scale 1.3, bàn phím, status/navigation insets và tên dài.
3. Chứng minh các trạng thái Empty/Loading/Refreshing/Stale/Error trên màn có tải dữ liệu; chat có `SENDING/SENT/FAILED`, media có lỗi upload/phát/tải.
4. Đi hết luồng Đăng nhập → Inbox → Danh bạ → Hồ sơ người khác → Chat 1-1; Tạo nhóm → Chat nhóm → Thông tin nhóm; Profile → Chỉnh sửa/Đổi mật khẩu/Đổi EN/VI. Back và bottom navigation không dẫn tới màn trắng.
5. Không dùng chức năng giả lập hoặc status bar vẽ trong layout; đổi theme phải áp dụng cho toàn bộ màn hình theo SPEC.
