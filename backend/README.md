# Bàn giao API gửi tin Phase 2

`POST /api/messages` nhận tin `TEXT` cho DIRECT và GROUP. Xem payload, mã lỗi và quy tắc retry trong [CONTRACTS.md](../docs/CONTRACTS.md#2-api-vercel-post-apimessages).

## Chạy test

```sh
cd backend
npm run test:api
```

Có thể chạy `node --test test/messages-api.test.js` với Node.js mà không cần cài Firebase. Bộ test mô phỏng Auth, Firestore transaction và FCM để chạy độc lập. Dùng `npm ci` và `npm test` để chạy cùng các bài test Firestore Rules trên emulator.

## Deploy dự án `convo-api`

1. Trên Vercel, kiểm tra Git Repository là `lwd7071/AndroidFinalProject`, Production Branch là `dev`, Root Directory là `backend`, Framework Preset là **Other** và Node.js là **24.x**. Vercel nhận `api/messages.js` làm Node.js Function. Lockfile đã được đồng bộ để chạy `npm ci` trong `backend/`.
2. Dùng `FIREBASE_PROJECT_ID` và `FIREBASE_SERVICE_ACCOUNT_JSON` đã cấu hình ở Production. Nếu dùng Preview trước khi merge, Vercel cần hai biến đó ở phạm vi Preview phù hợp và URL phải cho phép Android gọi trực tiếp. Dùng project Firebase thử nghiệm riêng nếu muốn tách dữ liệu kiểm thử. Lưu cấu hình trong Vercel và chọn lại deployment sau khi cập nhật biến môi trường.
3. Mở PR vào `dev`. Sau khi review và merge, kiểm tra deployment từ commit merge ở trạng thái **Ready**. Lấy domain HTTPS ở trang deployment của `convo-api` và chạy smoke test bên dưới trước khi gửi URL cho nhóm.

Tham khảo [Vercel cho GitHub](https://vercel.com/docs/git/vercel-for-github), [Node.js runtime](https://vercel.com/docs/functions/runtimes/node-js), [biến môi trường](https://vercel.com/docs/environment-variables) và [Deployment Protection](https://vercel.com/docs/deployment-protection).

## Kiểm tra HTTPS

Đặt `API_BASE_URL` bằng origin HTTPS đã xác nhận trên Vercel. `POST` thiếu token phải trả JSON `401 UNAUTHENTICATED`.

```sh
curl -i -X POST "$API_BASE_URL/api/messages" -H 'Content-Type: application/json' -d '{}'
```

Với hai tài khoản thử đã có hồ sơ trong cùng Firebase project, dùng ID token của tài khoản gửi và UID tài khoản nhận. Nếu phòng DIRECT chưa có, lấy `conversationId` theo [CONTRACTS.md](../docs/CONTRACTS.md#2-api-vercel-post-apimessages). Tạo `clientId` UUIDv4 rồi dùng nguyên payload để gửi lại.

```sh
curl -i -X POST "$API_BASE_URL/api/messages" \
  -H "Authorization: Bearer $FIREBASE_ID_TOKEN" \
  -H 'Content-Type: application/json' \
  --data-binary @message.json
```

Lần đầu mong đợi `200` và `created: true`. Lần lặp mong đợi `200`, `created: false` và cùng `createdAtEpochMs`. Đổi `text` rồi giữ nguyên hai ID phải trả `409 CLIENT_ID_CONFLICT`. Trong Firestore, kiểm tra document message theo `clientId`, `memberNames` của DIRECT mới và `lastMessageAt` khớp `createdAt` của tin mới nhất.

## Kiểm tra Android trên hai máy

1. **TV1** đặt `MESSAGE_API_BASE_URL=https://<domain-da-xac-nhan>` trong `android/local.properties`, sau đó build lại Android với Firebase thật. `HttpMessageApi` tự nối `/api/messages`.
2. **TV2–TV3** đăng nhập tài khoản A và B trên hai máy. Cho phép thông báo và kiểm tra mỗi tài khoản đã đăng ký `fcmToken` trong `users/{uid}/devices/{deviceId}`.
3. Đưa app máy B xuống nền, gửi tin DIRECT từ A. B phải thấy thông báo và chạm vào sẽ mở đúng cuộc trò chuyện. A không nhận thông báo cho tin của mình. Đổi vai A/B rồi thử thêm trong GROUP.
4. Gửi lại request HTTPS với cùng `clientId` và payload khi B vẫn ở nền. Kiểm tra Firestore chỉ có một message và B không có thông báo mới cho lần lặp.


## Tin nhắn và quản lý hội thoại

Triển khai Vercel từ `backend/` với Firebase Admin của đúng môi trường. Các endpoint nâng cấp dùng chung `MESSAGE_API_BASE_URL` trong Android. Sau khi deploy Vercel lên dự án test, deploy Firestore Rules tương ứng để cho phép receipt và typing, đồng thời chuyển thao tác thành viên nhóm sang API. Trên thiết bị đang dùng bản cũ, gửi tin chữ hiện có vẫn dùng `POST /api/messages`.

| API | Hành vi |
|---|---|
| `POST /api/messages` | Gửi tin chữ, ảnh hoặc tệp, tùy chọn `replyToId`. Khóa chống trùng là `clientId`. |
| `GET /api/chat-media?id=…&clientId=…` | Trả ảnh hoặc tệp của một tin còn hiệu lực sau khi xác thực Firebase và kiểm tra quyền vào phòng. |
| `POST /api/groups` | Thành viên, quyền quản trị, tạo/đổi tên nhóm và rời nhóm. |
| `POST /api/message-actions` | Sửa, thu hồi, reaction và ghim tin. Dùng `operationId` để thử lại an toàn và `expectedVersion` cho sửa/thu hồi. |
| `POST /api/conversation-preferences` | Ghim phòng, mute, archive, xóa phía mình và dọn lịch sử. |
| `POST /api/message-search` | Tìm từng trang qua con trỏ `after` trong một phòng. |
| `PATCH /api/appearance` | Áp dụng chủ đề và hình nền theo phiên bản. Android cũng có thể dùng POST. |
| `POST /api/wallpaper` | Upload JPEG đã nén. Server trả ID asset dùng khi áp dụng giao diện. |
| `GET /api/wallpaper?id=…&assetId=…` | Tải ảnh nền đang áp dụng qua xác thực Firebase của thành viên. |
| `POST /api/user-search` | Tìm người dùng theo tiền tố tên (có rate limit, lọc quyền riêng tư & danh sách chặn, không trả SĐT). |
| `POST /api/safety` | Chặn (`block`), bỏ chặn (`unblock`) hai chiều và báo cáo người dùng (`report`, có rate limit). |
| `POST /api/username` | Đăng ký/đổi username duy nhất và hỗ trợ đăng nhập bằng username + mật khẩu (có rate limit). |

### API Nhóm (`POST /api/groups`)

Yêu cầu `Content-Type: application/json` và `Authorization: Bearer <Firebase ID token>`. Nhóm tối đa 50 thành viên; nhóm cũ thiếu `adminIds` được chuẩn hóa coi như `[]` (`admin: false`).

| `action` | Trường bắt buộc | Quyền & ràng buộc | Response `200` |
|---|---|---|---|
| `create` | `id`, `title`, `members` | `id` dạng `group_*`; `title` 1–100 ký tự; `members` 2–49 UID thuộc danh bạ và có hồ sơ hợp lệ (không gồm caller). Trùng `id` cùng `createdBy` và còn là thành viên là idempotent. | `{ "id": "group_..." }` |
| `get` | `id` | Thành viên hiện tại của nhóm. | `{ "id": "group_...", "name": "...", "members": [{ "id": "...", "name": "...", "admin": true, "self": true }], "admin": true }` |
| `rename` | `id`, `title` | Admin nhóm; `title` 1–100 ký tự. | `{ "id": "group_..." }` |
| `add` | `id`, `members` | Admin nhóm; `members` 1–49 UID duy nhất thuộc danh bạ và có hồ sơ; tổng thành viên `<= 50`. | `{ "id": "group_..." }` |
| `promote` | `id`, `member` | Admin nhóm; `member` phải đang ở trong nhóm. | `{ "id": "group_..." }` |
| `remove` | `id`, `member` | Admin nhóm; `member` khác caller; nhóm vẫn còn ít nhất 1 admin nếu còn thành viên. | `{ "id": "group_..." }` |
| `leave` | `id` | Thành viên hiện tại; không được rời nếu là admin cuối cùng khi nhóm còn người khác. | `{ "id": "group_..." }` |

Lỗi trả về định dạng chuẩn `{ "code": "...", "message": "..." }`:
- `400 INVALID_PAYLOAD`: Sai schema, `title` hoặc `members` không hợp lệ.
- `401 UNAUTHENTICATED`: Thiếu hoặc sai Firebase ID token.
- `403 GROUP_FORBIDDEN`: Không phải thành viên/admin, thiếu liên hệ trong danh bạ hoặc thiếu hồ sơ hợp lệ.
- `405 METHOD_NOT_ALLOWED` (kèm header `Allow: POST`): Không dùng `POST`.
- `409 GROUP_ID_CONFLICT`: `id` đã thuộc phòng hoặc người tạo khác khi `create`.
- `409 GROUP_CAPACITY`: Vượt giới hạn 50 thành viên khi `add`.
- `409 GROUP_NEEDS_ADMIN`: Rời hoặc xóa admin cuối cùng khi nhóm vẫn còn thành viên.
- `503 TEMPORARY_UNAVAILABLE`: Lỗi kết nối Auth/Firestore tạm thời.

### API Tùy chọn hội thoại (`POST /api/conversation-preferences`)

Yêu cầu `Content-Type: application/json`, `Authorization: Bearer <Firebase ID token>`, caller phải là thành viên của phòng `id`. Mọi request gửi `{ "id": "<conversationId>", "action": "...", "value": ..., "operationId": "<documentId>" }`. Lặp lại cùng `operationId` và cùng `(action, value)` trả `200 { "id": "..." }` không ghi thêm.

| `action` | Kiểu & miền giá trị của `value` | Hành vi |
|---|---|---|
| `pin` | `boolean` | Ghim hoặc bỏ ghim hội thoại cho riêng caller. |
| `archive` | `boolean` | Lưu trữ hoặc bỏ lưu trữ hội thoại cho riêng caller. |
| `hideHistory` | `boolean` | Đặt mốc ẩn lịch sử trước thời điểm hiện tại cho riêng caller. |
| `mute` | `0`, `1`, `8`, `24`, hoặc `-1` | Tắt thông báo theo số giờ (`-1` là vô thời hạn, `0` là bật lại). |
| `hide` | Mảng `string[]` 1–50 `clientId` duy nhất | Ẩn phía caller các tin nhắn đã tồn tại trong phòng. |

Lỗi trả về định dạng chuẩn `{ "code": "...", "message": "..." }`:
- `400 INVALID_PAYLOAD`: Sai `id`, `operationId`, `action` hoặc `value`.
- `401 UNAUTHENTICATED`: Thiếu hoặc sai Firebase ID token.
- `403 NOT_PARTICIPANT`: Người gọi không phải thành viên phòng.
- `405 METHOD_NOT_ALLOWED` (kèm header `Allow: POST`): Không dùng `POST`.
- `409 PREFERENCE_CONFLICT`: Trùng `operationId` nhưng khác `action` hoặc `value`.
- `409 MESSAGE_UNAVAILABLE`: Một hoặc nhiều tin nhắn trong `hide` không tồn tại.
- `503 TEMPORARY_UNAVAILABLE`: Lỗi kết nối Auth/Firestore tạm thời.

### Ảnh và tệp riêng tư trong Chat

Android đặt `MESSAGE_API_BASE_URL` theo URL Vercel của môi trường test. Vercel dùng `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY` và `CLOUDINARY_API_SECRET` để upload kiểu `authenticated`. Hai thuộc tính Cloudinary cũ trong `android/local.properties` có thể bỏ. Luồng Chat dùng chữ ký do server tạo.

WorkManager gửi `IMAGE` (JPG, PNG, WebP), `FILE`, `AUDIO` (M4A) và `VIDEO` (MP4) với header `X-Convo-Media: 1`, `fileName` và `content` Base64. Giới hạn 3 MiB mỗi tệp trên Android và backend để JSON nằm dưới giới hạn Vercel mặc định. Server giữ định danh asset nội bộ trong `messageRequests`. Firestore message và FCM không chứa URL Cloudinary. Android tải byte để xem ảnh, phát Media3 hoặc lưu tệp qua Firebase ID token. Server kiểm tra quyền trước và sau khi lấy dữ liệu, chặn tin đã thu hồi và trả `Cache-Control: private, no-store`. Tin `LOCATION` chỉ gửi tọa độ, không upload Cloudinary.

Nghiệm thu trên môi trường test với hai thành viên và một tài khoản ngoài phòng. Xác nhận ảnh và tệp tải được với thành viên, nhận `403` với tài khoản ngoài phòng hoặc vừa bị xóa, và URL Cloudinary thông thường không truy cập được. Gửi lại cùng `clientId` phải giữ một tin. Việc thu hồi chặn truy cập trên API. Bản sao mà thành viên đã chủ động lưu trước đó vẫn nằm ngoài quyền gỡ của Convo. Chỉ vô hiệu hóa preset `unsigned` cũ sau khi xác nhận các bản cài đặt và tính năng đang dùng nó đã chuyển sang luồng mới.

### Ảnh đại diện cá nhân (`POST /api/profile-avatar`)

Android dùng Photo Picker, xem trước rồi xác nhận. App gửi JSON `{ "jpeg": "<base64>" }` (JPEG tối đa 512 KiB) và Firebase ID token qua HTTPS. Server lấy UID từ token, yêu cầu hồ sơ đã tồn tại, ký upload Cloudinary và cập nhật `users/{uid}.avatarUrl` sau khi upload thành công. Trả `200 { "avatarUrl": "https://res.cloudinary.com/..." }`, `400` nếu ảnh không hợp lệ, `401` nếu chưa đăng nhập, `403` nếu chưa có hồ sơ, `503` nếu không lưu được. Firestore Rules không cho client ghi URL avatar trực tiếp.

Avatar hồ sơ là **ảnh công khai theo URL** (không phải ảnh chat riêng tư). Mỗi lần thay ảnh có URL mới để cache của hai máy không dùng ảnh cũ. Ảnh cũ hoặc asset đã upload nhưng chưa ghi được Firestore có thể còn trên Cloudinary; không xóa tự động trong lượt này.

TV4: xác nhận `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` trên Vercel test, deploy endpoint và Firestore Rules, rồi bàn giao URL HTTPS. Android chỉ cần `MESSAGE_API_BASE_URL` và Firebase client config. Test trên hai máy: A đổi ảnh; B mở hồ sơ A và thấy ảnh mới; A đăng xuất/đăng nhập lại vẫn thấy ảnh. Thử hủy chọn và lỗi mạng để xác nhận ảnh cũ không đổi. Không chụp/dùng ảnh cá nhân thật khi demo.

### Upload ký cho âm thanh và video

`POST /api/media-upload` nhận Firebase Bearer token cùng `type` (`AUDIO` hoặc `VIDEO`), `clientId` UUIDv4, `conversationId`, `fileSize` (1 đến 20.000.000 byte) và `peerUserId` nếu tạo chat DIRECT. Gửi multipart đến `uploadUrl` với nguyên `fields` phản hồi và tệp M4A hoặc MP4. Sau đó gọi `POST /api/messages` bằng cùng `clientId`, `type`, `conversationId`, `fileName` và `fileSize`. Server kiểm tra kích thước và thời lượng từ Cloudinary trước khi ghi tin nhắn. API đọc media kiểm tra tư cách thành viên rồi trả URL tải có hạn.

Endpoint này cũng hỗ trợ `AVATAR` và `GROUP_IMAGE` với `action: "confirm"` sau upload; ảnh nhóm yêu cầu quyền quản trị. Biến Cloudinary chỉ cấu hình trên Vercel, không đưa khóa vào Android.

### Ảnh nền Cloudinary

Thêm `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY` và `CLOUDINARY_API_SECRET` vào biến môi trường server Vercel. Tạo `CRON_SECRET` cho lịch dọn khi triển khai. Chạy thử với ảnh mẫu để xác nhận asset là `authenticated`, thành viên tải được qua API, người ngoài hoặc thành viên vừa bị xóa nhận 403, và áp dụng lại cùng operation ID không tạo thêm ảnh hoặc tin hệ thống. Sau khi xác minh, đặt `PHOTO_WALLPAPERS=true` trong `android/local.properties` cho bản cần bật Photo Picker. Các preset màu và họa tiết hoạt động trước bước này.

Cron `GET /api/wallpaper-cleanup` (xác thực `Authorization: Bearer <CRON_SECRET>`, trả `405 METHOD_NOT_ALLOWED` kèm `Allow: GET` nếu sai method) thử dọn tối đa 50 tài sản hết hạn mỗi ngày. Khi Cloudinary tạm lỗi, bản ghi vẫn tồn tại để tiếp tục dọn. Khi cần rollback, dừng mở rộng rollout ứng dụng và giữ endpoint đọc cùng schema dữ liệu tương thích.

## Đăng nhập bằng tên đăng nhập

`POST /api/username` hỗ trợ đọc và lưu tên đăng nhập qua Firebase ID token, và đăng nhập bằng tên đăng nhập và mật khẩu Convo. Thêm `FIREBASE_WEB_API_KEY` của cùng dự án với `FIREBASE_PROJECT_ID` vào môi trường Vercel trước khi dùng. Backend xác minh mật khẩu với Firebase và trả custom token cho cùng UID. Hai collection `loginUsernames` và `loginUsernameOwners` chỉ được backend truy cập. Tài khoản có MFA tiếp tục dùng luồng đăng nhập Firebase trực tiếp. Vercel chuyển tiếp route này qua cùng function với `/api/user-search`.
# Calls API

`POST /api/calls` creates, answers, declines and ends one-to-one calls, and provides TURN ICE servers. Vercel rewrites this path to the existing `/api/messages` function to stay within the Hobby function limit. For Metered, configure `METERED_DOMAIN` (for example `example.metered.live`) and `METERED_TURN_API_KEY` on Vercel. The API key belongs to a TURN credential created in the Metered dashboard and must remain in server environment variables. To rotate credentials automatically, also set `METERED_SECRET_KEY`; the API creates the next credential ahead of expiry and waits two minutes for propagation. The client receives only TURN ICE URLs, username and password. For a self-hosted coturn server, configure `TURN_URL` and `TURN_SECRET` instead.

### Gọi video nhóm với LiveKit Cloud

1. Đặt `LIVEKIT_URL` (địa chỉ `wss://`), `LIVEKIT_API_KEY` và `LIVEKIT_API_SECRET` từ cùng dự án LiveKit Cloud vào môi trường backend thử nghiệm trên Vercel, rồi triển khai lại. Giữ khóa ở backend. Android nhận token 60 giây cho đúng phòng và UID.
2. Trỏ `MESSAGE_API_BASE_URL` đến backend thử nghiệm và build với `./gradlew :app:assembleDebug -PgroupVideoCalls=true`.
3. Dùng 8 tài khoản trong cùng nhóm để kiểm tra giới hạn phòng, rời và tham gia lại. Thử chuyển Wi-Fi sang 4G khi đang gọi nhóm và 1–1. Khi xóa một thành viên đang gọi, xác nhận thiết bị đó ngắt kết nối và những người còn lại vẫn gọi được.

Nếu LiveKit tạm lỗi, API trả `503 TEMPORARY_UNAVAILABLE` và giữ thành viên trong nhóm để thao tác xóa hoặc rời nhóm vẫn có thể thử lại. Xem [hợp đồng cuộc gọi](../docs/CONTRACTS.md#7-cuộc-gọi).
