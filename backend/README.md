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
| `POST /api/messages` | Gửi tin chữ, tùy chọn `replyToId`. Khóa chống trùng là `clientId`. |
| `POST /api/groups` | Thành viên, quyền quản trị, tạo/đổi tên nhóm và rời nhóm. |
| `POST /api/message-actions` | Sửa, thu hồi, reaction và ghim tin. Dùng `operationId` để thử lại an toàn và `expectedVersion` cho sửa/thu hồi. |
| `POST /api/conversation-preferences` | Ghim phòng, mute, archive, xóa phía mình và dọn lịch sử. |
| `POST /api/message-search` | Tìm từng trang qua con trỏ `after` trong một phòng. |
| `PATCH /api/appearance` | Áp dụng chủ đề và hình nền theo phiên bản. Android cũng có thể dùng POST. |
| `POST /api/wallpaper` | Upload JPEG đã nén. Server trả ID asset dùng khi áp dụng giao diện. |
| `GET /api/wallpaper?id=…&assetId=…` | Tải ảnh nền đang áp dụng qua xác thực Firebase của thành viên. |

### Ảnh nền Cloudinary

Thêm `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY` và `CLOUDINARY_API_SECRET` vào biến môi trường server Vercel. Tạo `CRON_SECRET` cho lịch dọn khi triển khai. Chạy thử với ảnh mẫu để xác nhận asset là `authenticated`, thành viên tải được qua API, người ngoài hoặc thành viên vừa bị xóa nhận 403, và áp dụng lại cùng operation ID không tạo thêm ảnh hoặc tin hệ thống. Sau khi xác minh, đặt `PHOTO_WALLPAPERS=true` trong `android/local.properties` cho bản cần bật Photo Picker. Các preset màu và họa tiết hoạt động trước bước này.

Cron thử dọn tối đa 50 tài sản hết hạn mỗi ngày. Khi Cloudinary tạm lỗi, bản ghi vẫn tồn tại để tiếp tục dọn. Khi cần rollback, dừng mở rộng rollout ứng dụng và giữ endpoint đọc cùng schema dữ liệu tương thích.
