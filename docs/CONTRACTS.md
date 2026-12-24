# CONTRACTS.md — Hợp đồng chung cho nhóm 4 người

`docs/SPEC.md` là nguồn chuẩn. File này chốt ranh giới giao tiếp để TV1–TV4 làm song song; đổi chữ ký hoặc JSON phải cập nhật file này cùng PR.

## 1. Quy tắc dữ liệu và luồng gửi

- Fragment chỉ gọi ViewModel; ViewModel gọi Repository interface; UI quan sát Room bằng `LiveData`. FirebaseAuth được quan sát riêng để điều hướng phiên đăng nhập.
- `clientId` là UUIDv4 do Android sinh **một lần** khi đưa tin vào Room. Retry, kể cả sau khi khởi động lại app, giữ nguyên ID đó.
- Android gửi tin qua `SendMessageWorker` và Vercel API. Client đối chiếu ID và thời gian trong phản hồi thành công trước khi cập nhật Room. FCM thất bại không làm tin `FAILED`.
- `senderId`, `senderName`, `createdAt`, `lastMessageAt` và trạng thái FCM do server quyết định. Android không gửi hoặc ghi trực tiếp các field này.
- Với chat 1-1 mới, `getOrCreateDirectConversation` tạo dòng Room trước khi điều hướng. API Vercel tạo document Firestore cha và message đầu trong một transaction.

## 2. API Vercel `POST /api/messages`

API nhận `TEXT`, `IMAGE`, `FILE`, `AUDIO`, `VIDEO`, `LOCATION` và `POLL` (chỉ trong nhóm). Các trường tùy chọn dành cho media có thể bỏ qua hoặc gửi `null` khi gửi `TEXT`.

`Content-Type: application/json`, `Authorization: Bearer <Firebase ID token>`. Base URL lấy từ `MESSAGE_API_BASE_URL`; không chứa private key trong Android. `conversationId` của DIRECT phải bằng `direct_{min(uid,peerUserId)}_{max(uid,peerUserId)}`; `peerUserId` chỉ bắt buộc cho DIRECT chưa có trên server. GROUP phải tồn tại và người gửi phải còn là thành viên.

```json
{
  "clientId": "UUIDv4",
  "conversationId": "direct_uidA_uidB",
  "peerUserId": "uidB",
  "type": "TEXT",
  "text": "Xin chào",
  "replyToId": null,
  "mediaUrl": null,
  "fileName": null,
  "fileSize": null,
  "mimeType": null,
  "durationMs": null,
  "latitude": null,
  "longitude": null
}
```

- **Nội dung theo loại tin.**
  - `TEXT` cần `text` từ 1–4000 ký tự sau trim. `forwardedFrom` tùy chọn dài từ 1–80 ký tự sau trim.
  - `POLL` gửi `poll: { question, options }` với câu hỏi 1–200 ký tự và 2–5 lựa chọn khác nhau, mỗi lựa chọn 1–80 ký tự sau trim. Android hiện cho nhập 2–4 lựa chọn.
  - `LOCATION` gửi `latitude` từ −90 đến 90 và `longitude` từ −180 đến 180.
  - `IMAGE` và `FILE` dùng `X-Convo-Media: 1`, `fileName` tối đa 255 ký tự và `content` Base64 của tệp tối đa 3 MiB. Ảnh nhận JPG, PNG hoặc WebP. Server upload Cloudinary kiểu `authenticated`.
  - Android gửi `AUDIO` (M4A) và `VIDEO` (MP4) qua upload đã ký rồi gọi `/api/messages` với cùng `clientId`, `fileName` và `fileSize`. API còn nhận payload Base64 tương thích cũ trong giới hạn 3 MiB.
  - `replyToId` tùy chọn là document ID khác `clientId`, trỏ tới tin trong cùng phòng vẫn còn hiệu lực và có loại khác `SYSTEM`. Vi phạm trả `400 INVALID_PAYLOAD`. `peerUserId` phải tồn tại. Dùng UID của chính mình cho phòng Tin nhắn đã lưu.
- `GET /api/chat-media?id=…&clientId=…` yêu cầu Firebase ID token và quyền thành viên ở thời điểm tải. Tin thu hồi, người ngoài và người vừa bị xóa nhận `403`. Ảnh/tệp tải qua Vercel trả dữ liệu với `Cache-Control: private, no-store`. Audio/video upload trực tiếp trả JSON chứa URL Cloudinary dùng trong 5 phút.
- `POST /api/media-upload` yêu cầu Firebase ID token để cấp chữ ký upload Cloudinary cho `AUDIO`, `VIDEO`, `AVATAR` và `GROUP_IMAGE`. Server kiểm tra quyền và kích thước khai báo từ 1 đến 20.000.000 byte. Client gửi multipart tới `uploadUrl` với nguyên `fields` trong response. Sau upload, audio/video được xác nhận qua `POST /api/messages`, còn avatar/ảnh nhóm dùng `action: "confirm"`. Android đổi avatar cá nhân qua `/api/profile-avatar`. Luồng `GROUP_IMAGE` có ở API và yêu cầu admin nhóm. Vercel chuyển route ký upload vào function `api/chat-media.js`.
- Thành công trả HTTP `200` với `{ "clientId": "...", "conversationId": "...", "createdAtEpochMs": 0, "created": true }` (`createdAtEpochMs` là số nguyên epoch millis không âm, `created` là boolean). Lặp lại cùng `(conversationId, clientId)` và cùng nội dung trả `200`, `created: false`, cùng timestamp; không ghi thêm message, không cập nhật header hay gửi lại FCM.
- Lỗi trả `{ "code": "...", "message": "..." }`: `400 INVALID_PAYLOAD`, `401 UNAUTHENTICATED`, `403 NOT_PARTICIPANT` (không phải thành viên, nhóm không tồn tại hoặc hồ sơ peer DIRECT không tồn tại), `403 USER_BLOCKED` (chat trực tiếp bị chặn một trong hai chiều), `403 PROFILE_REQUIRED` (thành viên gửi tin chưa có hồ sơ `users/{uid}` hợp lệ), `405 METHOD_NOT_ALLOWED` (kèm header `Allow: POST`), `409 CLIENT_ID_CONFLICT` (ID đã có nhưng nội dung hoặc người gửi khác), `429 ATTACHMENT_RATE_LIMITED` (giãn cách 3 giây khi giữ chỗ upload qua Vercel), `429 RATE_LIMITED` (quota 30 lượt/60 giây mỗi UID, có `Retry-After`), `503 TEMPORARY_UNAVAILABLE`. Worker thử tối đa **3 lượt gửi** (`OutboxDelivery.MAX_ATTEMPTS = 3`), retry khi lỗi mạng, timeout, `408`, `425`, `429` hoặc `5xx`. Gặp `401` thì lấy Firebase ID token mới và gửi lại **một lần**. Với lỗi `4xx` khác dừng gửi, UI hiển thị lý do và bỏ nút Thử lại. Nếu trước đó đã có lần gửi chưa rõ kết quả, Worker xác minh theo `clientId` trước khi kết luận thất bại.
- Server xác thực token bằng Firebase Admin, đọc `users/{uid}` và membership bằng Admin SDK. Trong transaction, tạo message theo `clientId`, cập nhật `lastMessage*` và `lastMessageAt` bằng thời gian server. DIRECT mới được tạo trong cùng lần ghi. Với tin chữ, server đọc và cập nhật bộ đếm quota trong transaction này, lần lặp hợp lệ dùng lại biên nhận cũ. Sau commit, đọc `createdAt` từ message đã lưu và lập lịch gửi FCM data `{conversationId, clientId}` tới thiết bị của thành viên khác bất đồng bộ (qua Vercel `waitUntil`), trả HTTP `200` ngay mà không chờ FCM hoàn tất. Lỗi FCM được ghi log nhưng không làm thất bại phản hồi; push là *best effort*.
- Vercel giữ `FIREBASE_SERVICE_ACCOUNT_JSON`, `FIREBASE_PROJECT_ID`, `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` và `CRON_SECRET` trong environment variables. Không commit giá trị thật. Deploy từ `backend/`. `backend/vercel.json` đặt function `api/messages.js` tại `sin1` (Singapore), dùng chung cho `/api/messages` và `/api/calls`. Function được gọi bằng HTTP.

### 2.1 Các endpoint Vercel bổ trợ (cùng `MESSAGE_API_BASE_URL` và Bearer token)

| Endpoint | Payload / Query chính | Hành vi & mã lỗi chính |
|---|---|---|
| `POST /api/groups` | `{ id, action, title?, members?, member?, code? }` với `action ∈ {create, get, rename, add, remove, promote, leave, invite, revokeInvite, join}` | Quản lý nhóm (tối đa 50 thành viên, `create` cần `id` bắt đầu bằng `group_` và `≥ 2` liên hệ, còn ít nhất 1 admin trước khi rời; nhóm cũ thiếu `adminIds` được chuẩn hóa thành `[]`). `invite`/`revokeInvite` (chỉ admin) tạo/đổi mã mời 8 ký tự `[A-Z2-9]`; `join` nhận `code` để tham gia nhóm. Lỗi chuẩn `{ code, message }`: `400`, `401`, `403 GROUP_FORBIDDEN / USER_BLOCKED / PRIVACY_RESTRICTED`, `405 METHOD_NOT_ALLOWED` (`Allow: POST`), `409 GROUP_ID_CONFLICT / GROUP_CAPACITY / GROUP_NEEDS_ADMIN`, `429 RATE_LIMITED` khi thử mã mời quá nhiều, `503`. [Chi tiết API nhóm](../backend/README.md#api-nhóm-post-apigroups) |
| `POST /api/message-actions` | `{ id, clientId, operationId, action, expectedVersion, text? }` với `action ∈ {edit, unsend, reaction, pin, unpin, vote}` | Idempotent theo `operationId`, khóa lạc quan `expectedVersion` cho `edit`/`unsend`. `edit` chỉ cho tin `TEXT` của tác giả trong 48h (`403 EDIT_EXPIRED`). `reaction` nhận `👍 ❤️ 😂 😮 😢 🙏` hoặc chuỗi rỗng để gỡ. `vote` gửi chỉ số lựa chọn từ 0 dưới dạng chuỗi trong `text` (hoặc `""` để bỏ chọn). `pin` tối đa 5 tin/phòng (`409 PIN_LIMIT`; nhóm cần admin). Trả `200 { version }`. |
| `POST /api/conversation-preferences` | `{ id, operationId, action, value }` với `action ∈ {pin, archive, mute, hide, hideHistory}` | Idempotent theo `operationId`. `mute` nhận `0 \| 1 \| 8 \| 24 \| -1`; `hide` nhận mảng tối đa 50 `clientId`; `pin`/`archive`/`hideHistory` nhận boolean. Trả `200 { id }`; lỗi chuẩn `{ code, message }`: `400`, `401`, `403 NOT_PARTICIPANT`, `405 METHOD_NOT_ALLOWED` (`Allow: POST`), `409 PREFERENCE_CONFLICT / MESSAGE_UNAVAILABLE`, `503`. [Chi tiết API tùy chọn](../backend/README.md#api-tùy-chọn-hội-thoại-post-apiconversation-preferences) |
| `POST /api/message-search` | `{ id, query, after? }` (`query ≤ 80` ký tự) | Tìm trong phòng theo từng trang 100 tin (chuẩn hóa tiếng Việt không dấu, bỏ tin đã ẩn/thu hồi/`SYSTEM`). Trả `200 { matches, scanned, after }`; lỗi `409 SEARCH_CURSOR_EXPIRED`, `429 SEARCH_QUOTA_EXCEEDED`. |
| `POST /api/chat-summary` | `{ id, after?, through, language }` với `after` là ID tin đã đọc, `through` là ID tin cuối lúc mở nhóm và `language` là `en`, `vi`, `ja`, `th` hoặc `id`. | Chỉ thành viên nhóm được yêu cầu. Trả `200 { messageCount, truncated, highlights?, decisions?, actionItems? }`. Các mục có `{ text, messageId }`. Mã lỗi gồm `403 NOT_GROUP_PARTICIPANT`, `409 SUMMARY_RANGE_EXPIRED`, `429 SUMMARY_RATE_LIMITED`, `503 SUMMARY_UNAVAILABLE`. |
| `PATCH` hoặc `POST /api/appearance` | `{ id, operationId, themePresetId, wallpaper, assetId?, expectedVersion, policy? }` | `themePresetId ∈ {DEFAULT, OCEAN, PLUM}`, `wallpaper ∈ {DEFAULT, SOLID, PATTERN, PHOTO}`, `policy ∈ {MEMBERS, ADMINS}`. Cập nhật `conversations/{id}.appearance`, ghi tin hệ thống `APPEARANCE_CHANGED`, trả `200 { version }`; lỗi `403 APPEARANCE_FORBIDDEN`, `409 APPEARANCE_CHANGED`. |
| `POST` / `GET /api/wallpaper` & cron `/api/wallpaper-cleanup` | `POST { id, operationId, image }` (`image` là Base64, JPEG sau giải mã ≤ 1.000.000 byte và ≤ 1600×1600); `GET ?id=…&assetId=…` | Upload ảnh nền kiểu Cloudinary `authenticated` (rate-limit 15s, trả `{ assetId }`); tải ảnh kiểm tra thành viên và `appearance.assetId` với `Cache-Control: private, no-store`. Cron chạy `17 3 * * *` (xác thực `CRON_SECRET`) dọn tối đa 50 asset hết hạn/ngày. |

- **`POST /api/profile-avatar`** (Phase 3): yêu cầu `Authorization: Bearer <Firebase ID token>`, body JSON `{ "jpeg": "<base64>" }` (JPEG tối đa 512 KiB). Trả `200 { "avatarUrl": "https://res.cloudinary.com/..." }` sau khi upload Cloudinary thành công và cập nhật `users/{uid}.avatarUrl`. Lỗi chuẩn `{ "code", "message" }`: `400 INVALID_AVATAR`, `401 UNAUTHENTICATED`, `403 PROFILE_REQUIRED`, `405 METHOD_NOT_ALLOWED` (kèm `Allow: POST`), `503 UNAVAILABLE`. Firestore Rules không cho client tự ghi `avatarUrl`.
- **`POST /api/user-search`**: yêu cầu `Authorization: Bearer <Firebase ID token>`, body JSON `{ "query": "<1-60 chars>" }`. Tìm người dùng khớp tiền tố `displayNameLower` (tối đa 20), tự loại trừ bản thân, user đã chặn 2 chiều và user tắt `discoverableByName`; không trả `phone`. Có rate limit (`429 RATE_LIMITED` + `Retry-After`).
- **`POST /api/safety`**: yêu cầu `Authorization: Bearer <Firebase ID token>`, body JSON `{ "action": "block" | "unblock" | "report", "targetUid": "<uid>", "reason"?: "SPAM"|"HARASSMENT"|"SCAM"|"INAPPROPRIATE"|"OTHER", "details"?: "<=500 chars>", "conversationId"?: "<id>" }`. Thực thi chặn 2 chiều (`users/{uid}/blocked` và `users/{targetUid}/blockedBy`), lưu báo cáo vào `reports/`, áp rate limit cho `report`. `POST /api/messages` và `POST /api/groups` từ chối thao tác giữa cặp tài khoản đã chặn (`403 USER_BLOCKED`) trong chat trực tiếp hoặc khi thêm người vào nhóm. API nhóm áp dụng `groupInvitePolicy` (`403 PRIVACY_RESTRICTED`).
- **`POST /api/username`**: quản lý và xác thực đăng nhập theo username (`[a-zA-Z][a-zA-Z0-9_]{2,23}`), có áp rate limit. Trả `405 METHOD_NOT_ALLOWED` (kèm `Allow: POST`) cho method khác.

## 3. Repository interfaces và kiểu kết quả

Mọi callback hoàn tất trên main thread; IO/Firestore chạy ở executor tương ứng. `ApiResult<T>` là `Success(value)` hoặc `Failure(code, message)`; không throw lỗi mạng lên Fragment. `UiState<T>` gồm `Loading`, `Content(data)`, `Refreshing(data)`, `Stale(data, message)`, `Error(message)`; khi có cache, lỗi mạng chuyển `Stale`, không xóa danh sách.

`AppContainer.userRepository()` trả `FirebaseAccounts` (Firebase Auth/Firestore + Room); `CachedUserRepository` vẫn cung cấp các luồng chỉ đọc Room và được dùng độc lập trong bản `-PdemoInbox=true`. Danh bạ và hồ sơ người khác không phụ thuộc Firebase trực tiếp.

```java
interface ResultCallback<T> { void onResult(ApiResult<T> result); }

interface AuthRepository {
    enum SessionState { CHECKING_PROFILE, SIGNED_OUT, NEEDS_PROFILE, READY }
    LiveData<SessionState> observeSession();
    void register(String email, String password, String displayName, String phone, ResultCallback<User> callback);
    void signIn(String email, String password, ResultCallback<User> callback);
    void completeProfile(String displayName, String phone, ResultCallback<User> callback);
    void changePassword(String currentPassword, String newPassword, ResultCallback<Void> callback);
    void signOut(ResultCallback<Void> callback);
}

interface UserRepository {
    LiveData<User> observeUser(String uid);
    LiveData<List<Contact>> observeContacts();
    void findByPhone(String normalizedPhone, ResultCallback<User> callback);
    void searchByNamePrefix(String query, ResultCallback<List<User>> callback);
    void addContact(String contactUid, ResultCallback<Void> callback);
    void updateProfile(String displayName, String normalizedPhone, ResultCallback<Void> callback); // tên + phone_index cùng transaction khi đổi số
    void updateAvatar(String mediaUrl, ResultCallback<Void> callback); // giữ chữ ký tương thích
}

interface ConversationRepository {
    void getOrCreateDirectConversation(User peer, ResultCallback<String> callback);
    void markAsRead(String conversationId, String visibleClientId, ResultCallback<Void> callback);
    void syncAll(ResultCallback<Void> callback);
}

interface MessageRepository {
    record Message(String clientId, String text, String type, boolean outgoing,
                   String status, boolean serverConfirmed, Integer rejectionHttpStatus,
                   long version, Long editedAt, Long unsentAt, String replyToId, long createdAt,
                   String quoteText, boolean quoteUnsent, String senderName, Long serverMicros,
                   String recipientIds, String reactions, Long pinnedAt,
                   String mediaUrl, String localMediaPath, String fileName, Long fileSize,
                   String mimeType, Long durationMs, Double latitude, Double longitude,
                   String forwardedFrom, String pollData) {}
    LiveData<List<Message>> observeMessages(String conversationId, int limit);
    void sendText(String conversationId, String text, ResultCallback<String> callback);
    void retry(String clientId, ResultCallback<Void> callback);     // giữ nguyên clientId
    void loadOlder(String conversationId, int visibleLimit, ResultCallback<Boolean> callback); // true nếu còn tin để hiện
    void syncMissedMessages(String conversationId, ResultCallback<Void> callback);
}

// ChatRepository mở rộng thêm cho Chat/Inbox: gửi ảnh/tệp riêng tư, sửa/thu hồi/reaction/ghim tin,
// tùy chọn hội thoại (pin/mute/archive/hide/hideHistory), tìm kiếm lịch sử, chỉ báo đang nhập,
// giao diện/hình nền phòng chat và trạng thái nhận/đọc (DELIVERED/READ).

interface InboxRepository {
    LiveData<UiState<List<InboxItem>>> observeInbox();
    default boolean canRefresh() { return false; }
    default void refresh() {}
}
```

`NEEDS_PROFILE` chỉ được phát khi Firebase Auth đã có phiên và server xác nhận chưa có hồ sơ. Khi khôi phục phiên chưa biết trạng thái hồ sơ, dùng `CHECKING_PROFILE` đến khi có kết quả hoặc hồ sơ cache của cùng UID. `signIn` trả `Failure("PROFILE_REQUIRED", ...)` khi cần điều hướng sang Hoàn tất hồ sơ. `completeProfile` sử dụng UID của phiên hiện tại và chỉ phát `READY` sau khi transaction thành công và Room đã nhận hồ sơ. `User.email` chỉ lấy từ Firebase Auth cho chính tài khoản đang đăng nhập. Hồ sơ người khác và kết quả danh bạ có `email = null`.

`sendText()` tự sinh ID và enqueue Worker sau khi Room ghi thành công. `retry()` giữ ID và đối chiếu Firestore trước khi gửi lại. Khi app mở lại, Room là nguồn khôi phục các dòng `SENDING` của UID hiện tại. Gửi media hiện nằm trong `ChatRepository` và outbox. Upload avatar cá nhân dùng `AvatarMediaRepository.upload(Uri, ResultCallback<Void>)`, server chịu trách nhiệm ghi URL. Android gọi API nhóm qua `RemoteGroups`.

### 3.1 Bàn giao Inbox TV3 → TV1

- Inbox dùng `InboxRepository.observeInbox()` qua `CachedInboxRepository` để đọc Room theo vòng đời màn. Mỗi `InboxItem` có ID phòng, tên hiển thị (tên nhóm hoặc tên peer), preview và tên người gửi nếu có, thời điểm epoch millis (`0` nếu chưa có tin), `unreadCount`. Không lấy UID làm tên hiển thị. Room phải được cô lập theo phiên trước khi nối Auth/sync; không giữ cache tài khoản trước khi đổi UID.
- Snapshot sắp `pinnedAtMs DESC, lastMessageAt DESC, id ASC`. ViewModel chọn hộp thư hoặc mục lưu trữ, áp bộ lọc Tất cả/Cá nhân/Nhóm/Chưa đọc và tìm chuỗi con theo tiêu đề hoặc preview, trim, chuẩn hóa Unicode NFC và không phân biệt hoa thường; vẫn phân biệt dấu. Kết hợp tìm kiếm và bộ lọc bằng AND. Danh sách rỗng khác với không khớp bộ lọc.
- `UiState`: Loading trước snapshot đầu tiên; Content kể cả rỗng; Refreshing giữ Room; Stale giữ danh sách khi lỗi đồng bộ; Error khi lỗi và chưa có hội thoại cache. Pull-to-refresh và Thử lại gọi `syncAll`. Banner offline theo kết nối hệ thống.
- Inbox và hồ sơ người khác mở Chat bằng `conversationId`; hồ sơ người khác gọi `getOrCreateDirectConversation()` trước khi mở. Build thường quan sát Room và dùng composer gửi chữ khi có `MESSAGE_API_BASE_URL`. Build `-PdemoInbox=true` giữ luồng demo riêng với dữ liệu trong bộ nhớ. Màn tạo và quản lý nhóm được tích hợp từ phần việc TV2–TV3.

## 4. Đồng bộ, cursor và chưa đọc

- Chat quan sát tối đa 50 tin mới nhất lúc mở màn và tăng giới hạn theo từng lượt vuốt. `loadOlder()` tận dụng Room trước. Nếu Room chưa có thêm tin, truy vấn theo `createdAt DESC, documentId DESC`, trang 50, `startAfter(DocumentSnapshot cuối trang)`. Giới hạn và dòng đang xem được giữ khi Activity tạo lại. Tin server cũ nhất trong Room cung cấp `clientId` để khôi phục snapshot.
- `syncMissedMessages()` dùng thứ tự tăng của cặp đó và lưu riêng `catchUpClientId` theo phòng trong Room, cùng giao dịch với mỗi trang đã lưu liên tục. Listener 50 tin mới nhất chỉ cập nhật message. Khi chưa có checkpoint hoặc document biên đã mất, bắt đầu từ trang ASC đầu và upsert an toàn. `syncAll()` làm việc này cho mọi phòng còn tham gia sau đăng nhập, mở app hoặc kết nối lại.
- `markAsRead()` nhận ID của tin đã hiển thị và chỉ tiến qua đoạn lịch sử đã bắt kịp. Firestore ghi đúng cặp `lastReadAt[uid]` và `lastReadIds[uid]` theo timestamp tài liệu và ID tin. DAO tính `unreadCount` của tin server do người khác gửi trong đoạn đã đồng bộ liên tục, dùng thứ tự chính xác theo microsecond rồi `clientId`.
- Truy vấn danh sách phòng chỉ dùng `array-contains` theo UID và sắp xếp Inbox trong Room. Truy vấn tin dùng `createdAt` và ID theo cùng chiều. Các truy vấn hiện tại dùng index mặc định. Bổ sung composite index cùng PR khi có truy vấn yêu cầu thêm index.

## 5. UI contract: màu, chữ và layout

Hướng thiết kế: Material 3 gọn, ưu tiên nội dung trò chuyện. Dùng **palette cố định** để hai máy demo có cùng nhận diện; chưa bật Dynamic Color theo hình nền. `Theme.Material3.DayNight.NoActionBar` tự chọn bộ light/dark. Màu hex chỉ xuất hiện trong `res/values/colors.xml` và `res/values-night/colors.xml`; `themes.xml` ánh xạ chúng sang Material color roles, còn layout/component chỉ dùng `?attr/...` hoặc style chung. Không đặt màu trực tiếp trong Fragment, adapter hay layout. **Bố cục và hành vi từng màn xem `docs/UI_SPEC.md`**.

| Material color role | Light | Dark | Dùng cho |
|---|---|---|---|
| `colorPrimary` / `colorOnPrimary` | `#2458A5` / `#FFFFFF` | `#A9C7FF` / `#00315F` | CTA, FAB, trạng thái được chọn |
| `colorPrimaryContainer` / `colorOnPrimaryContainer` | `#D9E7FF` / `#0D2F60` | `#17477F` / `#D9E7FF` | Bong bóng tin mình gửi, chip chọn |
| `colorSurface` / `colorOnSurface` | `#FAFBFF` / `#191C20` | `#111318` / `#E2E2E9` | Nền màn, toolbar, chữ chính |
| `colorSurfaceVariant` / `colorOnSurfaceVariant` | `#E0E4EC` / `#424750` | `#424750` / `#C2C6D0` | Bong bóng tin nhận, chữ phụ |
| `colorOutline` | `#727781` | `#8C9099` | Viền input, divider |
| `colorError` / `colorOnError` | `#BA1A1A` / `#FFFFFF` | `#FFB4AB` / `#690005` | Lỗi form, gửi thất bại |
| `floating_nav_surface` / `floating_nav_outline` | `#F7FFFFFF` / `#E4E4E4` | `#F7181818` / `#252525` | Nền và viền nhẹ cho thanh tab nổi |

- **Ba lớp token:** primitive = các hex trên; semantic = Material color roles trong theme; component = style `Widget.Chat.MessageOutgoing`, `Widget.Chat.MessageIncoming`, `Widget.Chat.PrimaryButton`, `Widget.Chat.Input` tham chiếu role. Đổi màu ở theme, không sửa từng màn.
- **Spacing:** lề ngang 16dp và nhịp 4dp. Vùng chạm icon/nút tối thiểu 48×48dp. Inbox có hàng tối thiểu 60dp, Danh bạ 60dp. Thanh tab cao 58dp, cách đáy 10dp và chiếm 86% bề rộng an toàn trên điện thoại. Tablet đặt thanh rộng 440dp trong luồng bố cục. Xem [bộ quy tắc compact của Convo](../design-system/convo/MASTER.md) cho token Inbox, Hồ sơ và thanh tab.
- **Typography:** Roboto hệ thống, `sp` và Material text appearances: tiêu đề màn `titleLarge` (22sp), tên hội thoại `titleMedium` (16sp, medium), nội dung tin `bodyLarge` (16sp), preview/thời gian `bodyMedium` (14sp), trạng thái tin `labelSmall` (12sp). Không đặt chiều cao cố định cho text; cho phép font scale, tên dài tối đa 2 dòng rồi ellipsize.
- **Chat:** tin mình gửi căn phải dùng `colorPrimaryContainer/onPrimaryContainer`; tin nhận căn trái dùng `colorSurfaceVariant/onSurfaceVariant` (từng phòng chat có thể áp dụng preset màu/hình nền dùng chung `DEFAULT`/`OCEAN`/`PLUM` và `DEFAULT`/`SOLID`/`PATTERN`/`PHOTO` mà vẫn giữ contrast chữ). Bong bóng rộng tối đa 80% vùng chat, radius 16dp; khoảng tin cùng người 4dp, khác người 12dp. Nhóm hiện tên người gửi trên cụm tin; timestamp và `PENDING/SENDING/SENT/DELIVERED/READ/FAILED` dùng chữ/biểu tượng, không chỉ màu. Trạng thái thường cao tối thiểu 24dp, riêng Thử lại giữ vùng chạm 48dp. Composer có ô nhập nền `colorSurfaceVariant` bo 24dp, cách nút Gửi 12dp và bám đáy phía trên bàn phím; gửi text rỗng bị vô hiệu hóa.
- **Component:** màn chính dùng MaterialToolbar, BottomNavigationView và RecyclerView; BottomNavigationView dùng nền kính nhẹ, viền và bóng mềm với chữ/icon theo color roles. Khi cuộn Inbox xuống, thanh điện thoại thu còn bốn biểu tượng và nút Tin nhắn mới ẩn; cuộn lên hiện lại cả nút và nhãn, tôn trọng cài đặt tắt animation. Cửa sổ dưới 500dp cao giữ nút tạo chat ẩn để tránh che danh sách; vào Danh bạ từ tab để tạo chat. Form dùng TextInputLayout với label, helper/error text; hành động chính một nút nổi bật mỗi màn. Loading lần đầu dùng progress ở vùng nội dung; Refreshing giữ danh sách; Stale giữ cache và báo Snackbar; Error không cache có nút Thử lại; empty state có mô tả và hành động phù hợp. Không tự chế spinner/dialog khác nhau giữa màn.
- **Responsive:** điện thoại portrait/landscape giữ nguyên luồng điều hướng; từ `sw600dp` inbox + chat thành hai pane bằng SlidingPaneLayout. Nội dung không bị che bởi status/navigation bar hoặc bàn phím; kiểm tra ít nhất 360dp width, landscape và tablet. ViewModel/SavedStateHandle giữ draft, bộ lọc và vị trí phát khi xoay.
- **Accessibility:** chữ thường đạt contrast tối thiểu 4.5:1, icon/viền quan trọng tối thiểu 3:1 trên cả hai theme; icon button có `contentDescription`, decoration không đọc lặp; thứ tự focus theo thứ tự nhìn; không dùng chỉ màu để báo unread/lỗi/trạng thái. Các cặp màu chính trong bảng đã được kiểm tra đạt 4.5:1 cho chữ.
- **i18n:** key chuỗi giống nhau ở `values/strings.xml` (EN) và `values-vi/strings.xml` (VI). Không hard-code text, content description hoặc chuỗi định dạng ngày giờ; dùng `strings.xml`, plural resources và locale hiện tại. Kiểm tra cả EN/VI với tên dài và font scale 1.3.
- **XML/ViewBinding:** ID dạng `fragment_<screen>`, `button_<action>`, `text_<meaning>`, `recycler_<items>`; observe bằng `getViewLifecycleOwner()`, giải phóng binding/adapter trong `onDestroyView()`.

Nguồn quy ước role và typography: [Material 3 color roles](https://m3.material.io/styles/color/the-color-system), [Material 3 typography](https://m3.material.io/styles/typography/applying-type).

## 6. Git và thay đổi hợp đồng

- Nhánh `feat/<feature>` hoặc `fix/<issue>`; mỗi PR có ít nhất một người khác review và ghi test đã chạy.
- Thay đổi interface/API/rules hoặc UI token/component style phải cập nhật SPEC + CONTRACTS trong cùng PR; đổi bố cục/hành vi màn cập nhật `UI_SPEC.md`. PR có màn hình mới kèm ảnh light/dark và EN/VI ở kích thước điện thoại; màn chat/inbox thêm ảnh tablet.
## 7. Cuộc gọi

`POST /api/calls` xác thực bằng Firebase ID token và nhận `start`, `answer`, `decline`, `end`, `heartbeat` và `ice`. `start` gửi `conversationId`, `recipientUid` và `kind` (`AUDIO` hoặc `VIDEO`). Các thao tác chuyển trạng thái dùng `callId`. Khi đang gọi, client gửi `heartbeat` mỗi 30 giây để gia hạn trạng thái bận. Action `ice` cấp danh sách ICE servers. Hai thiết bị trao đổi SDP và ICE candidates trong `calls/{callId}/signals`. [Cấu hình TURN trên Vercel](../backend/README.md#calls-api)

`POST /api/calls` nhận thêm `groupJoin`, `groupInvite`, `groupDecline`, `groupLeave` và `groupHeartbeat`, dùng Firebase ID token và `conversationId`. Các thao tác ngoài `groupJoin` yêu cầu `callId`. `groupJoin` trả `{ callId, title, url, token }`, `groupInvite` trả `{ title, remainingMs }` và các thao tác nhóm khác thành công trả `{ ok: true }`.

- Backend kiểm tra tư cách thành viên, giới hạn 8 người mỗi phòng và dùng khóa `activeCalls/{uid}` chung với gọi 1–1. Client gửi `groupHeartbeat` mỗi 25 giây để gia hạn khóa 90 giây. Chỉ backend truy cập trạng thái nhóm và yêu cầu thu hồi.
- Lỗi gọi nhóm gồm `403 NOT_PARTICIPANT`, `409 BUSY`, `409 EXPIRED`, `409 GROUP_CALL_FULL`, `409 REVOCATION_PENDING` và `503 GROUP_CALL_UNAVAILABLE` khi thiếu cấu hình LiveKit.
- `POST /api/groups` với `remove` hoặc `leave` hoàn tất thay đổi thành viên sau khi ngắt kết nối LiveKit và thu hồi token của UID trong phòng tương ứng. Khi LiveKit tạm lỗi hoặc yêu cầu trùng đang chạy, API trả `503 TEMPORARY_UNAVAILABLE`. Thành viên vẫn có trong danh sách để có thể thử lại. Backend chặn cấp token mới trong lúc chờ thu hồi.
