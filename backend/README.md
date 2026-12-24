# Backend Convo

Backend dùng Vercel Node.js Functions, Firebase Admin và Cloudinary. `POST /api/messages` nhận tin chữ, ảnh, tệp, audio, video và vị trí trong DIRECT hoặc GROUP, cùng bình chọn dành cho GROUP. Xem payload, mã lỗi và quy tắc retry trong [CONTRACTS.md](../docs/CONTRACTS.md#2-api-vercel-post-apimessages).

## Chạy test

Dùng Node.js 24.x từ 24.12.0 để đáp ứng yêu cầu của các package trong lockfile. Cài thêm JDK 21 để chạy Firestore Emulator.

```sh
cd backend
npm ci
npm run test:api
npm test
```

`npm run test:api` chạy `test/messages-api.test.js` với Auth, Firestore và FCM mô phỏng. `npm test` tự khởi động Firestore Emulator rồi chạy toàn bộ Node.js tests, gồm Rules và tích hợp cuộc gọi. Nếu đang chạy `npm run emulators` để thử Android, dừng tiến trình đó trước khi chạy `npm test`.

## Deploy dự án `convo-api`

1. Trên Vercel, dùng Git Repository `lwd7071/AndroidFinalProject`, Production Branch `dev`, Root Directory `backend`, Framework Preset **Other** và Node.js **24.x**. Cấu hình repo đặt function `api/messages.js` tại `sin1` (Singapore). `/api/calls` dùng chung function này, `/api/media-upload` chuyển vào `api/chat-media.js` và `/api/username` chuyển vào `api/user-search.js`. [Cấu hình Vercel](vercel.json)
2. Dùng `FIREBASE_PROJECT_ID` và `FIREBASE_SERVICE_ACCOUNT_JSON` đã cấu hình ở Production. Nếu dùng Preview trước khi merge, Vercel cần hai biến đó ở phạm vi Preview phù hợp và URL phải cho phép Android gọi trực tiếp. Dùng project Firebase thử nghiệm riêng nếu muốn tách dữ liệu kiểm thử. Lưu cấu hình trong Vercel và chọn lại deployment sau khi cập nhật biến môi trường.
3. Mở PR vào `dev`. Sau khi review và merge, kiểm tra deployment từ commit merge ở trạng thái **Ready**. Lấy domain HTTPS ở trang deployment của `convo-api` và chạy smoke test bên dưới trước khi gửi URL cho nhóm.

| Tính năng | Biến môi trường Vercel |
|---|---|
| Firebase Admin | `FIREBASE_PROJECT_ID`, `FIREBASE_SERVICE_ACCOUNT_JSON` |
| Media chat, ảnh đại diện và ảnh nền | `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` |
| Lịch dọn ảnh nền | `CRON_SECRET` |
| Đăng nhập bằng username | `FIREBASE_WEB_API_KEY` của cùng dự án Firebase |
| Tóm tắt tin chưa đọc | `GROQ_API_KEY` trên Vercel. Có thể đặt `GROQ_SUMMARY_MODEL` để đổi model mặc định `openai/gpt-oss-20b`. |
| Gọi qua TURN | Xem [Calls API](#calls-api) |

`POST /api/chat-summary` chia sẻ function với `/api/message-search`. Sau khi đặt key Groq, triển khai lại backend. Endpoint chỉ gửi văn bản phù hợp tới Groq khi thành viên nhóm yêu cầu, tối đa 50 tin và 12.000 byte văn bản mỗi lần.

Deploy Firestore Rules và indexes tương ứng vào cùng dự án Firebase. Android dùng origin HTTPS của deployment trong `MESSAGE_API_BASE_URL`.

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

Lần đầu mong đợi `200` và `created: true`. Lần lặp mong đợi `200`, `created: false` và cùng `createdAtEpochMs`. Đổi `text` rồi giữ nguyên hai ID phải trả `409 CLIENT_ID_CONFLICT`. Trong Firestore, kiểm tra document message theo `clientId`, `memberNames` của DIRECT mới và `lastMessageAt` khớp `createdAt` của tin mới nhất. Khi vượt quota gửi 30 lượt/60 giây mỗi UID, API trả `429 RATE_LIMITED` với `Retry-After`. Lần lặp hợp lệ của tin chữ dùng biên nhận đã có.

## Kiểm tra Android trên hai máy

1. **TV1** đặt `MESSAGE_API_BASE_URL=https://<domain-da-xac-nhan>` trong `android/local.properties`, sau đó build lại Android với Firebase thật. `HttpMessageApi` tự nối `/api/messages`.
2. **TV2–TV3** đăng nhập tài khoản A và B trên hai máy. Cho phép thông báo và kiểm tra mỗi tài khoản đã đăng ký `fcmToken` trong `users/{uid}/devices/{deviceId}`.
3. Đưa app máy B xuống nền, gửi tin DIRECT từ A. B phải thấy thông báo và chạm vào sẽ mở đúng cuộc trò chuyện. A không nhận thông báo cho tin của mình. Đổi vai A/B rồi thử thêm trong GROUP.
4. Gửi lại request HTTPS với cùng `clientId` và payload khi B vẫn ở nền. Kiểm tra Firestore chỉ có một message và B không có thông báo mới cho lần lặp.


## Tin nhắn và quản lý hội thoại

Android dùng chung `MESSAGE_API_BASE_URL` cho các endpoint. Firestore Rules của repo quản lý quyền đọc hội thoại, receipt, typing và tín hiệu cuộc gọi. Xem payload và mã lỗi chi tiết trong [CONTRACTS.md](../docs/CONTRACTS.md).

| API | Hành vi |
|---|---|
| `POST /api/messages` | Gửi tin chữ, media, vị trí hoặc bình chọn nhóm. Hỗ trợ `replyToId` và chống trùng bằng `clientId`. |
| `GET /api/chat-media?id=…&clientId=…` | Sau khi xác thực thành viên và kiểm tra tin còn hiệu lực, trả byte ảnh/tệp hoặc JSON chứa URL tải audio/video đã ký. |
| `POST /api/media-upload` | Cấp tham số upload đã ký cho audio/video, avatar hoặc ảnh nhóm. |
| `POST /api/profile-avatar` | Upload JPEG và cập nhật avatar hồ sơ. |
| `POST /api/groups` | Tạo, đổi tên và rời nhóm, quản lý thành viên, quyền admin và mã mời. |
| `POST /api/message-actions` | Sửa, thu hồi, reaction, ghim và bỏ phiếu. Dùng `operationId` để thử lại an toàn và `expectedVersion` để chống ghi đè khi sửa/thu hồi. |
| `POST /api/conversation-preferences` | Ghim phòng, mute, archive, xóa phía mình và dọn lịch sử. |
| `POST /api/message-search` | Tìm từng trang qua con trỏ `after` trong một phòng. |
| `PATCH` hoặc `POST /api/appearance` | Áp dụng chủ đề và hình nền theo phiên bản. |
| `POST /api/wallpaper` | Upload JPEG đã nén. Server trả ID asset dùng khi áp dụng giao diện. |
| `GET /api/wallpaper?id=…&assetId=…` | Tải ảnh nền đang áp dụng qua xác thực Firebase của thành viên. |
| `GET /api/wallpaper-cleanup` | Tác vụ định kỳ dọn asset ảnh nền hết hạn. Xác thực bằng `CRON_SECRET`. |
| `POST /api/user-search` | Tìm người dùng theo tiền tố tên (có rate limit, lọc quyền riêng tư & danh sách chặn, không trả SĐT). |
| `POST /api/safety` | Chặn (`block`), bỏ chặn (`unblock`) hai chiều và báo cáo người dùng (`report`, có rate limit). |
| `POST /api/username` | Đăng ký/đổi username duy nhất và hỗ trợ đăng nhập bằng username + mật khẩu (có rate limit). |
| `POST /api/calls` | Tạo và chuyển trạng thái cuộc gọi 1–1, gia hạn trạng thái bận và cấp cấu hình ICE. |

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
| `invite` | `id` | Admin lấy mã mời hiện có hoặc tạo mã mới. | `{ "id": "group_...", "inviteCode": "..." }` |
| `revokeInvite` | `id` | Admin thay mã mời, vô hiệu hóa mã cũ. | `{ "id": "group_...", "inviteCode": "..." }` |
| `join` | `code` | Người dùng có hồ sơ hợp lệ nhập mã mời còn hiệu lực gồm 8 ký tự. Nhóm có tối đa 50 thành viên. | `{ "id": "group_..." }` |

Lỗi trả về định dạng chuẩn `{ "code": "...", "message": "..." }`:
- `400 INVALID_PAYLOAD`: Sai schema, `title` hoặc `members` không hợp lệ.
- `401 UNAUTHENTICATED`: Thiếu hoặc sai Firebase ID token.
- `403 GROUP_FORBIDDEN` áp dụng khi thiếu quyền, liên hệ, hồ sơ hoặc mã mời còn hiệu lực.
- `403 USER_BLOCKED` hoặc `403 PRIVACY_RESTRICTED` áp dụng khi tạo nhóm hoặc thêm người vi phạm cài đặt chặn và quyền được mời.
- `405 METHOD_NOT_ALLOWED` (kèm header `Allow: POST`): Không dùng `POST`.
- `409 GROUP_ID_CONFLICT`: `id` đã thuộc phòng hoặc người tạo khác khi `create`.
- `409 GROUP_CAPACITY` áp dụng khi `add` hoặc `join` vượt giới hạn 50 thành viên.
- `409 GROUP_NEEDS_ADMIN`: Rời hoặc xóa admin cuối cùng khi nhóm vẫn còn thành viên.
- `429 RATE_LIMITED` áp dụng khi vượt 10 lượt thử mã mời mỗi 10 phút. Phản hồi có `Retry-After`.
- `503 TEMPORARY_UNAVAILABLE`: Lỗi kết nối Auth/Firestore tạm thời.

### API Tùy chọn hội thoại (`POST /api/conversation-preferences`)

Yêu cầu `Content-Type: application/json`, `Authorization: Bearer <Firebase ID token>`, caller phải là thành viên của phòng `id`. Mọi request gửi `{ "id": "<conversationId>", "action": "...", "value": ..., "operationId": "<documentId>" }`. Lặp lại cùng `operationId` và cùng `(action, value)` trả `200 { "id": "..." }` không ghi thêm.

| `action` | Kiểu & miền giá trị của `value` | Hành vi |
|---|---|---|
| `pin` | `boolean` | Ghim hoặc bỏ ghim hội thoại cho riêng caller. |
| `archive` | `boolean` | Lưu trữ hoặc bỏ lưu trữ hội thoại cho riêng caller. |
| `hideHistory` | `boolean` | Đặt mốc ẩn lịch sử tại thời điểm server xử lý cho riêng caller. Android gửi `true`. |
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

Vercel dùng `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY` và `CLOUDINARY_API_SECRET` để upload kiểu `authenticated`. Android dùng `MESSAGE_API_BASE_URL` và Firebase ID token.

WorkManager gửi `IMAGE` (JPG, PNG, WebP) và `FILE` tới `/api/messages` với header `X-Convo-Media: 1`, `fileName` và `content` Base64. Giới hạn là 3 MiB mỗi tệp. Server giữ định danh asset trong `messageRequests`. Khi app tải qua `/api/chat-media`, Vercel kiểm tra quyền trước và sau khi lấy byte, rồi trả `Cache-Control: private, no-store`. Máy nhận xem ảnh trong app hoặc chọn nơi lưu tệp.

Audio/video dùng [luồng upload đã ký](#upload-ký-cho-âm-thanh-và-video). API vẫn đọc được audio/video cũ lưu theo luồng Base64. Tin `LOCATION` chỉ gửi tọa độ.

Nghiệm thu trên môi trường test với hai thành viên và một tài khoản ngoài phòng. Xác nhận ảnh và tệp tải được với thành viên, nhận `403` với tài khoản ngoài phòng hoặc vừa bị xóa, và URL Cloudinary thông thường không truy cập được. Gửi lại cùng `clientId` phải giữ một tin. Việc thu hồi chặn truy cập trên API. Bản sao mà thành viên đã chủ động lưu trước đó vẫn nằm ngoài quyền gỡ của Convo. Chỉ vô hiệu hóa preset `unsigned` cũ sau khi xác nhận các bản cài đặt và tính năng đang dùng nó đã chuyển sang luồng mới.

### Ảnh đại diện cá nhân (`POST /api/profile-avatar`)

Android dùng Photo Picker, xem trước rồi xác nhận. App gửi JSON `{ "jpeg": "<base64>" }` (JPEG tối đa 512 KiB) và Firebase ID token qua HTTPS. Server lấy UID từ token, yêu cầu hồ sơ đã tồn tại, ký upload Cloudinary và cập nhật `users/{uid}.avatarUrl` sau khi upload thành công. Trả `200 { "avatarUrl": "https://res.cloudinary.com/..." }`, `400` nếu ảnh không hợp lệ, `401` nếu chưa đăng nhập, `403` nếu chưa có hồ sơ, `503` nếu không lưu được. Firestore Rules không cho client ghi URL avatar trực tiếp.

Avatar hồ sơ là ảnh công khai theo URL. Server lưu URL có phiên bản để app tải ảnh mới sau khi thay. Ảnh cũ hoặc asset đã upload nhưng chưa ghi được Firestore có thể còn trên Cloudinary.

TV4: xác nhận `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` trên Vercel test, deploy endpoint và Firestore Rules, rồi bàn giao URL HTTPS. Android chỉ cần `MESSAGE_API_BASE_URL` và Firebase client config. Test trên hai máy: A đổi ảnh; B mở hồ sơ A và thấy ảnh mới; A đăng xuất/đăng nhập lại vẫn thấy ảnh. Thử hủy chọn và lỗi mạng để xác nhận ảnh cũ không đổi. Không chụp/dùng ảnh cá nhân thật khi demo.

### Upload ký cho âm thanh và video

`POST /api/media-upload` nhận Firebase Bearer token cùng `type` (`AUDIO` hoặc `VIDEO`), `clientId` UUIDv4, `conversationId`, `fileSize` (1 đến 20.000.000 byte) và `peerUserId` nếu tạo chat DIRECT. Gửi multipart trực tiếp đến Cloudinary tại `uploadUrl` với nguyên `fields` phản hồi và tệp M4A hoặc MP4. Sau đó gọi `POST /api/messages` bằng cùng `clientId`, `type`, `conversationId`, `fileName`, `fileSize` và `peerUserId` nếu phòng chưa tồn tại. Server kiểm tra kích thước và thời lượng từ Cloudinary trước khi ghi tin nhắn. `GET /api/chat-media` kiểm tra thành viên và tin còn hiệu lực rồi trả `{ "url": "..." }` với URL Cloudinary có hạn 5 phút.

API còn hỗ trợ ký upload cho `AVATAR` và `GROUP_IMAGE`, rồi xác nhận bằng `action: "confirm"`. Ảnh nhóm cần quyền admin. Màn đổi avatar cá nhân trên Android hiện dùng `/api/profile-avatar`.

### Ảnh nền Cloudinary

Thêm `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY` và `CLOUDINARY_API_SECRET` vào biến môi trường server Vercel. Tạo `CRON_SECRET` cho lịch dọn khi triển khai. Chạy thử với ảnh mẫu để xác nhận asset là `authenticated`, thành viên tải được qua API, người ngoài hoặc thành viên vừa bị xóa nhận 403, và áp dụng lại cùng operation ID không tạo thêm ảnh hoặc tin hệ thống. Sau khi xác minh, đặt `PHOTO_WALLPAPERS=true` trong `android/local.properties` cho bản cần bật Photo Picker. Các preset màu và họa tiết hoạt động trước bước này.

Cron `GET /api/wallpaper-cleanup` chạy theo lịch `17 3 * * *` trong cấu hình Vercel và thử dọn tối đa 50 asset hết hạn mỗi lượt. Endpoint xác thực `Authorization: Bearer <CRON_SECRET>` và trả `405 METHOD_NOT_ALLOWED` kèm `Allow: GET` nếu sai phương thức. Khi Cloudinary tạm lỗi, bản ghi vẫn được giữ cho lượt dọn tiếp theo.

## Đăng nhập bằng tên đăng nhập

`POST /api/username` nhận action `read` và `save` với Firebase ID token. Action `signIn` nhận username và mật khẩu, xác minh với Firebase rồi trả `customToken` của cùng UID. Dùng `FIREBASE_WEB_API_KEY` của cùng dự án với `FIREBASE_PROJECT_ID`. Hai collection `loginUsernames` và `loginUsernameOwners` chỉ được backend truy cập. Action `signIn` yêu cầu tài khoản có provider mật khẩu và chưa bật MFA.

## Calls API

`POST /api/calls` nhận Firebase ID token và các action `start`, `answer`, `decline`, `end`, `heartbeat` và `ice`. Android dùng Firestore để trao đổi tín hiệu WebRTC và gửi heartbeat mỗi 30 giây khi đang gọi. [Hợp đồng cuộc gọi](../docs/CONTRACTS.md#7-cuộc-gọi)

- **Metered** dùng `METERED_DOMAIN` (ví dụ `example.metered.live`) và `METERED_TURN_API_KEY` từ TURN credential đã tạo. Đặt `METERED_SECRET_KEY` để tự xoay credential. API đợi 2 phút cho credential mới khả dụng và có thể dùng key cố định trong thời gian chờ. Nếu chưa có key khả dụng, action `ice` trả `503 TURN_WARMING_UP` và `retryAfterSeconds`.
- **coturn** dùng `TURN_URL` và `TURN_SECRET`. Khi thiếu cấu hình TURN, action `ice` trả cấu hình STUN.

Giữ khóa nhà cung cấp trên Vercel. Android nhận địa chỉ ICE server và credential để kết nối. Thử gọi giữa hai thiết bị ở hai mạng khác nhau để xác nhận TURN hoạt động.

### Gọi video nhóm với LiveKit Cloud

1. Đặt `LIVEKIT_URL` (địa chỉ `wss://`), `LIVEKIT_API_KEY` và `LIVEKIT_API_SECRET` từ cùng dự án LiveKit Cloud vào môi trường backend thử nghiệm trên Vercel, rồi triển khai lại. Giữ khóa ở backend. Android nhận token 60 giây cho đúng phòng và UID.
2. Trỏ `MESSAGE_API_BASE_URL` đến backend thử nghiệm và build với `./gradlew :app:assembleDebug -PgroupVideoCalls=true`.
3. Dùng 8 tài khoản trong cùng nhóm để kiểm tra giới hạn phòng, rời và tham gia lại. Thử chuyển Wi-Fi sang 4G khi đang gọi nhóm và 1–1. Khi xóa một thành viên đang gọi, xác nhận thiết bị đó ngắt kết nối và những người còn lại vẫn gọi được.

Nếu LiveKit tạm lỗi, API trả `503 TEMPORARY_UNAVAILABLE` và giữ thành viên trong nhóm để thao tác xóa hoặc rời nhóm vẫn có thể thử lại. Xem [hợp đồng cuộc gọi](../docs/CONTRACTS.md#7-cuộc-gọi).
