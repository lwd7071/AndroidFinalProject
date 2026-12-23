# CONTRACTS.md — Hợp đồng chung cho nhóm 4 người

`docs/SPEC.md` là nguồn chuẩn. File này chốt ranh giới giao tiếp để TV1–TV4 làm song song; đổi chữ ký hoặc JSON phải cập nhật file này cùng PR.

## 1. Quy tắc dữ liệu và luồng gửi

- Fragment chỉ gọi ViewModel; ViewModel gọi Repository interface; UI quan sát Room bằng `LiveData`. FirebaseAuth được quan sát riêng để điều hướng phiên đăng nhập.
- `clientId` là UUIDv4 do Android sinh **một lần** khi đưa tin vào Room. Retry, kể cả sau khi khởi động lại app, giữ nguyên ID đó.
- Phase 2 gửi tin chữ qua `SendMessageWorker` và Vercel API. Client đối chiếu ID và thời gian trong phản hồi thành công trước khi cập nhật Room. FCM thất bại không làm tin `FAILED`. Upload Cloudinary và gửi media thuộc Phase 3.
- `senderId`, `senderName`, `createdAt`, `lastMessageAt` và trạng thái FCM do server quyết định. Android không gửi hoặc ghi trực tiếp các field này.
- Với chat 1-1 mới, `getOrCreateDirectConversation` tạo dòng Room trước khi điều hướng. API Vercel tạo document Firestore cha và message đầu trong một transaction.

## 2. API Vercel `POST /api/messages`

Phase 2 nhận `TEXT`. Phase 3 nhận thêm `IMAGE`, `FILE`, `AUDIO`, `VIDEO` và `LOCATION`. Các trường tùy chọn dành cho media có thể bỏ qua hoặc gửi `null` khi gửi `TEXT`.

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

- `TEXT` cần `text` từ 1–4000 ký tự sau trim. Tùy chọn `replyToId` phải là document ID hợp lệ, khác `clientId`; phòng và tin gốc phải tồn tại, chưa bị thu hồi (`unsentAt == null`) và không phải `SYSTEM` (vi phạm trả `400 INVALID_PAYLOAD`). `IMAGE`, `FILE`, `AUDIO` và `VIDEO` dùng header `X-Convo-Media: 1`, `fileName` tối đa 255 ký tự và `content` Base64 của tệp tối đa 3 MiB. `IMAGE` nhận JPG, PNG hoặc WebP. `AUDIO` và `VIDEO` lần lượt nhận M4A và MP4. Server ký upload Cloudinary kiểu `authenticated` và lưu metadata hiển thị trong message. `LOCATION` nhận cặp số `latitude` (−90 đến 90) và `longitude` (−180 đến 180). `peerUserId` phải tồn tại và khác người gửi, ngoại trừ phòng Tin nhắn đã lưu của chính tài khoản. [Hướng dẫn media riêng tư](../backend/README.md#ảnh-và-tệp-riêng-tư-trong-chat)
- `GET /api/chat-media?id=…&clientId=…` yêu cầu Firebase ID token và quyền thành viên ở thời điểm tải. Tin thu hồi, người ngoài và người vừa bị xóa nhận `403`. Ảnh/tệp cũ trả dữ liệu với `Cache-Control: private, no-store`; audio/video upload trực tiếp trả URL Cloudinary có hạn.
- `POST /api/media-upload` yêu cầu Firebase ID token để cấp chữ ký upload Cloudinary cho `AUDIO`, `VIDEO`, `AVATAR` và `GROUP_IMAGE`. Server kiểm tra quyền và kích thước khai báo tối đa 20 MB. Sau upload, audio/video được xác nhận qua `POST /api/messages`; avatar/ảnh nhóm qua `action: "confirm"`.
- Thành công trả HTTP `200` với `{ "clientId": "...", "conversationId": "...", "createdAtEpochMs": 0, "created": true }` (`createdAtEpochMs` là số nguyên epoch millis không âm, `created` là boolean). Lặp lại cùng `(conversationId, clientId)` và cùng nội dung trả `200`, `created: false`, cùng timestamp; không ghi thêm message, không cập nhật header hay gửi lại FCM.
- Lỗi trả `{ "code": "...", "message": "..." }`: `400 INVALID_PAYLOAD`, `401 UNAUTHENTICATED`, `403 NOT_PARTICIPANT` (không phải thành viên, nhóm không tồn tại hoặc hồ sơ peer DIRECT không tồn tại), `403 PROFILE_REQUIRED` (thành viên gửi tin chưa có hồ sơ `users/{uid}` hợp lệ), `405 METHOD_NOT_ALLOWED` (kèm header `Allow: POST`), `409 CLIENT_ID_CONFLICT` (ID đã có nhưng nội dung hoặc người gửi khác), `429 ATTACHMENT_RATE_LIMITED` (giới hạn 3 giây giữa các lần giữ chỗ upload ảnh/tệp mới với `X-Convo-Media: 1`), `503 TEMPORARY_UNAVAILABLE`. Worker thử tối đa **3 lượt gửi** (`OutboxDelivery.MAX_ATTEMPTS = 3`), retry khi lỗi mạng, timeout, `408`, `425`, `429` hoặc `5xx`. Gặp `401` thì lấy Firebase ID token mới và gửi lại **một lần**. Với lỗi `4xx` khác dừng gửi, UI hiển thị lý do và bỏ nút Thử lại. Nếu trước đó đã có lần gửi chưa rõ kết quả, Worker xác minh theo `clientId` trước khi kết luận thất bại.
- Server xác thực token bằng Firebase Admin, đọc `users/{uid}` và membership bằng Admin SDK. Trong transaction, tạo message theo `clientId`, cập nhật `lastMessage*` và `lastMessageAt` bằng thời gian server; với DIRECT mới tạo document cha. Sau commit, đọc `createdAt` từ message đã lưu và lập lịch gửi FCM data `{conversationId, clientId}` tới thiết bị của thành viên khác bất đồng bộ (qua Vercel `waitUntil`), trả HTTP `200` ngay mà không chờ FCM hoàn tất. Lỗi FCM được ghi log nhưng không làm thất bại phản hồi; push là *best effort*.
- Vercel giữ `FIREBASE_SERVICE_ACCOUNT_JSON`, `FIREBASE_PROJECT_ID`, `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` và `CRON_SECRET` trong environment variables. Không commit giá trị thật. Deploy từ `backend/`; Vercel Function được gọi bằng HTTP, không phải Firestore trigger.

### 2.1 Các endpoint Vercel bổ trợ (cùng `MESSAGE_API_BASE_URL` và Bearer token)

| Endpoint | Payload / Query chính | Hành vi & mã lỗi chính |
|---|---|---|
| `POST /api/groups` | `{ id, action, title?, members?, member?, code? }` với `action ∈ {create, get, rename, add, remove, promote, leave, invite, revokeInvite, join}` | Quản lý nhóm (tối đa 50 thành viên, `create` cần `id` bắt đầu bằng `group_` và `≥ 2` liên hệ, còn ít nhất 1 admin trước khi rời; nhóm cũ thiếu `adminIds` được chuẩn hóa thành `[]`). `invite`/`revokeInvite` (chỉ admin) tạo/đổi mã mời 8 ký tự `[A-Z2-9]`; `join` nhận `code` để tham gia nhóm. Lỗi chuẩn `{ code, message }`: `400`, `401`, `403 GROUP_FORBIDDEN`, `404 INVITE_NOT_FOUND`, `405 METHOD_NOT_ALLOWED` (`Allow: POST`), `409 GROUP_ID_CONFLICT / GROUP_CAPACITY / GROUP_NEEDS_ADMIN`, `503`. [Chi tiết API nhóm](../backend/README.md#api-nhóm-post-apigroups) |
| `POST /api/message-actions` | `{ id, clientId, operationId, action, expectedVersion, text?, optionIndex? }` với `action ∈ {edit, unsend, reaction, pin, unpin, vote}` | Idempotent theo `operationId`, khóa lạc quan `expectedVersion` cho `edit`/`unsend`. `edit` chỉ cho tin `TEXT` của tác giả trong 48h (`403 EDIT_EXPIRED`). `reaction` nhận `👍 ❤️ 😂 😮 😢 🙏` hoặc chuỗi rỗng để gỡ. `vote` nhận `optionIndex` (hoặc `""` để bỏ chọn) cho tin `POLL` trong nhóm. `pin` tối đa 5 tin/phòng (`409 PIN_LIMIT`; nhóm cần admin). Trả `200 { version }`. |
| `POST /api/conversation-preferences` | `{ id, operationId, action, value }` với `action ∈ {pin, archive, mute, hide, hideHistory}` | Idempotent theo `operationId`. `mute` nhận `0 \| 1 \| 8 \| 24 \| -1`; `hide` nhận mảng tối đa 50 `clientId`; `pin`/`archive`/`hideHistory` nhận boolean. Trả `200 { id }`; lỗi chuẩn `{ code, message }`: `400`, `401`, `403 NOT_PARTICIPANT`, `405 METHOD_NOT_ALLOWED` (`Allow: POST`), `409 PREFERENCE_CONFLICT / MESSAGE_UNAVAILABLE`, `503`. [Chi tiết API tùy chọn](../backend/README.md#api-tùy-chọn-hội-thoại-post-apiconversation-preferences) |
| `POST /api/message-search` | `{ id, query, after? }` (`query ≤ 80` ký tự) | Tìm trong phòng theo từng trang 100 tin (chuẩn hóa tiếng Việt không dấu, bỏ tin đã ẩn/thu hồi/`SYSTEM`). Trả `200 { matches, scanned, after }`; lỗi `409 SEARCH_CURSOR_EXPIRED`, `429 SEARCH_QUOTA_EXCEEDED`. |
| `PATCH` hoặc `POST /api/appearance` | `{ id, operationId, themePresetId, wallpaper, assetId?, expectedVersion, policy? }` | `themePresetId ∈ {DEFAULT, OCEAN, PLUM}`, `wallpaper ∈ {DEFAULT, SOLID, PATTERN, PHOTO}`, `policy ∈ {MEMBERS, ADMINS}`. Cập nhật `conversations/{id}.appearance`, ghi tin hệ thống `APPEARANCE_CHANGED`, trả `200 { version }`; lỗi `403 APPEARANCE_FORBIDDEN`, `409 APPEARANCE_CHANGED`. |
| `POST` / `GET /api/wallpaper` & cron `/api/wallpaper-cleanup` | `POST { id, operationId, image }` (JPEG Base64 ≤ 1 MB, ≤ 1600×1600); `GET ?id=…&assetId=…` | Upload ảnh nền kiểu Cloudinary `authenticated` (rate-limit 15s, trả `{ assetId }`); tải ảnh kiểm tra thành viên và `appearance.assetId` với `Cache-Control: private, no-store`. Cron chạy `17 3 * * *` (xác thực `CRON_SECRET`) dọn tối đa 50 asset hết hạn/ngày. |

## 3. Repository interfaces và kiểu kết quả

Mọi callback hoàn tất trên main thread; IO/Firestore chạy ở executor tương ứng. `ApiResult<T>` là `Success(value)` hoặc `Failure(code, message)`; không throw lỗi mạng lên Fragment. `UiState<T>` gồm `Loading`, `Content(data)`, `Refreshing(data)`, `Stale(data, message)`, `Error(message)`; khi có cache, lỗi mạng chuyển `Stale`, không xóa danh sách.

Trong Phase 1, `AppContainer.userRepository()` trả `FirebaseAccounts` (Firebase Auth/Firestore + Room); `CachedUserRepository` vẫn cung cấp các luồng chỉ đọc Room và được dùng độc lập trong bản `-PdemoInbox=true`. Danh bạ và hồ sơ người khác không phụ thuộc Firebase trực tiếp.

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
    void updateAvatar(String mediaUrl, ResultCallback<Void> callback); // Phase 3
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

interface MediaRepository {
    void prepare(Uri source, MessageType type, ResultCallback<String> callback); // localMediaPath
    void upload(String localMediaPath, MessageType type, ResultCallback<String> callback); // secure_url
}
```

`NEEDS_PROFILE` chỉ được phát khi Firebase Auth đã có phiên và server xác nhận chưa có hồ sơ. Khi khôi phục phiên chưa biết trạng thái hồ sơ, dùng `CHECKING_PROFILE` đến khi có kết quả hoặc hồ sơ cache của cùng UID. `signIn` trả `Failure("PROFILE_REQUIRED", ...)` khi cần điều hướng sang Hoàn tất hồ sơ. `completeProfile` sử dụng UID của phiên hiện tại và chỉ phát `READY` sau khi transaction thành công và Room đã nhận hồ sơ. `User.email` chỉ lấy từ Firebase Auth cho chính tài khoản đang đăng nhập. Hồ sơ người khác và kết quả danh bạ có `email = null`.

`sendText()` tự sinh ID và enqueue Worker sau khi Room ghi thành công. `retry()` giữ ID và đối chiếu Firestore trước khi gửi lại. Khi app mở lại, Room là nguồn khôi phục các dòng `SENDING` của UID hiện tại. TV2 giữ thao tác tạo/sửa/rời nhóm trong repository quản lý nhóm. `MessageDraft` cho media sẽ mở rộng hợp đồng ở Phase 3.

### 3.1 Bàn giao Inbox TV3 → TV1

- PR Inbox dùng `InboxRepository.observeInbox()` (đọc Room, theo vòng đời màn), một phần chỉ đọc của hợp đồng `ConversationRepository` ở trên. Mỗi `InboxItem` có ID phòng, tên hiển thị (tên nhóm hoặc tên peer), preview và tên người gửi nếu có, thời điểm epoch millis (`0` nếu chưa có tin), `unreadCount`. Không lấy UID làm tên hiển thị. Room phải được cô lập theo phiên trước khi nối Auth/sync; không giữ cache tài khoản trước khi đổi UID.
- Snapshot sắp `lastMessageAt DESC, id ASC`. ViewModel lọc trên snapshot: `unreadCount > 0`; tìm chuỗi con theo tiêu đề hoặc preview, trim, chuẩn hóa Unicode NFC và không phân biệt hoa thường; vẫn phân biệt dấu. Kết hợp tìm kiếm và bộ lọc bằng AND. Danh sách rỗng khác với không khớp bộ lọc.
- `UiState`: Loading trước snapshot đầu tiên; Content kể cả rỗng; Refreshing giữ Room; Stale giữ danh sách khi lỗi đồng bộ; Error khi lỗi và chưa có hội thoại cache. Pull-to-refresh và Thử lại gọi `syncAll`. Banner offline theo kết nối hệ thống.
- Inbox và hồ sơ người khác mở Chat bằng `conversationId`; hồ sơ người khác gọi `getOrCreateDirectConversation()` trước khi mở. Build thường quan sát Room và dùng composer gửi chữ khi có `MESSAGE_API_BASE_URL`. Build `-PdemoInbox=true` giữ luồng demo riêng với dữ liệu trong bộ nhớ. Màn tạo và quản lý nhóm được tích hợp từ phần việc TV2–TV3.

## 4. Đồng bộ, cursor và chưa đọc

- Chat quan sát tối đa 50 tin mới nhất lúc mở màn và tăng giới hạn theo từng lượt vuốt. `loadOlder()` tận dụng Room trước. Nếu Room chưa có thêm tin, truy vấn theo `createdAt DESC, documentId DESC`, trang 50, `startAfter(DocumentSnapshot cuối trang)`. Giới hạn và dòng đang xem được giữ khi Activity tạo lại. Tin server cũ nhất trong Room cung cấp `clientId` để khôi phục snapshot.
- `syncMissedMessages()` dùng thứ tự tăng của cặp đó và lưu riêng `catchUpClientId` theo phòng trong Room, cùng giao dịch với mỗi trang đã lưu liên tục. Listener 50 tin mới nhất chỉ cập nhật message. Khi chưa có checkpoint hoặc document biên đã mất, bắt đầu từ trang ASC đầu và upsert an toàn. `syncAll()` làm việc này cho mọi phòng còn tham gia sau đăng nhập, mở app hoặc kết nối lại.
- `markAsRead()` nhận ID của tin đã hiển thị và chỉ tiến qua đoạn lịch sử đã bắt kịp. Firestore ghi đúng cặp `lastReadAt[uid]` và `lastReadIds[uid]` theo timestamp tài liệu và ID tin. DAO tính `unreadCount` của tin server do người khác gửi trong đoạn đã đồng bộ liên tục, dùng thứ tự chính xác theo microsecond rồi `clientId`.
- Truy vấn danh sách phòng chỉ dùng `array-contains` theo UID và sắp xếp Inbox trong Room. Truy vấn tin dùng `createdAt` và ID theo cùng chiều. Các truy vấn hiện tại dùng index mặc định. Bổ sung composite index cùng PR khi có truy vấn yêu cầu thêm index.

- **`POST /api/profile-avatar`** (Phase 3): yêu cầu `Authorization: Bearer <Firebase ID token>`, body JSON `{ "jpeg": "<base64>" }` (JPEG tối đa 512 KiB). Trả `200 { "avatarUrl": "https://res.cloudinary.com/..." }` sau khi upload Cloudinary thành công và cập nhật `users/{uid}.avatarUrl`. Lỗi chuẩn `{ "code", "message" }`: `400 INVALID_AVATAR`, `401 UNAUTHENTICATED`, `403 PROFILE_REQUIRED`, `405 METHOD_NOT_ALLOWED` (kèm `Allow: POST`), `503 UNAVAILABLE`. Firestore Rules không cho client tự ghi `avatarUrl`.
- **`POST /api/user-search`**: yêu cầu `Authorization: Bearer <Firebase ID token>`, body JSON `{ "query": "<1-60 chars>" }`. Tìm người dùng khớp tiền tố `displayNameLower` (tối đa 20), tự loại trừ bản thân, user đã chặn 2 chiều và user tắt `discoverableByName`; không trả `phone`. Có rate limit (`429 RATE_LIMITED` + `Retry-After`).
- **`POST /api/safety`**: yêu cầu `Authorization: Bearer <Firebase ID token>`, body JSON `{ "action": "block" | "unblock" | "report", "targetUid": "<uid>", "reason"?: "SPAM"|"HARASSMENT"|"SCAM"|"INAPPROPRIATE"|"OTHER", "details"?: "<=500 chars>", "conversationId"?: "<id>" }`. Thực thi chặn 2 chiều (`users/{uid}/blocked` và `users/{targetUid}/blockedBy`), lưu báo cáo vào `reports/`, áp rate limit cho `report`. `POST /api/messages` và `POST /api/groups` từ chối thao tác giữa cặp tài khoản đã chặn (`403 USER_BLOCKED`) và tôn trọng `groupInvitePolicy` (`403 PRIVACY_RESTRICTED`).
- **`POST /api/username`**: quản lý và xác thực đăng nhập theo username (`[a-zA-Z][a-zA-Z0-9_]{2,23}`), có áp rate limit. Trả `405 METHOD_NOT_ALLOWED` (kèm `Allow: POST`) cho method khác.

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
- **Spacing:** lề ngang 16dp và nhịp 4dp. Vùng chạm icon/nút tối thiểu 48×48dp. Inbox có hàng tối thiểu 60dp, Danh bạ 80dp. Thanh tab cao 58dp, cách đáy 10dp và chiếm 86% bề rộng an toàn trên điện thoại. Tablet đặt thanh rộng 440dp trong luồng bố cục. Xem [bộ quy tắc compact của Convo](../design-system/convo/MASTER.md) cho token Inbox, Hồ sơ và thanh tab.
- **Typography:** Roboto hệ thống, `sp` và Material text appearances: tiêu đề màn `titleLarge` (22sp), tên hội thoại `titleMedium` (16sp, medium), nội dung tin `bodyLarge` (16sp), preview/thời gian `bodyMedium` (14sp), trạng thái tin `labelSmall` (12sp). Không đặt chiều cao cố định cho text; cho phép font scale, tên dài tối đa 2 dòng rồi ellipsize.
- **Chat:** tin mình gửi căn phải dùng `colorPrimaryContainer/onPrimaryContainer`; tin nhận căn trái dùng `colorSurfaceVariant/onSurfaceVariant` (từng phòng chat có thể áp dụng preset màu/hình nền dùng chung `DEFAULT`/`OCEAN`/`PLUM` và `DEFAULT`/`SOLID`/`PATTERN`/`PHOTO` mà vẫn giữ contrast chữ). Bong bóng rộng tối đa 80% vùng chat, radius 16dp; khoảng tin cùng người 4dp, khác người 12dp. Nhóm hiện tên người gửi trên cụm tin; timestamp và `PENDING/SENDING/SENT/DELIVERED/READ/FAILED` dùng chữ/biểu tượng, không chỉ màu. Trạng thái thường cao tối thiểu 24dp, riêng Thử lại giữ vùng chạm 48dp. Composer có ô nhập nền `colorSurfaceVariant` bo 24dp, cách nút Gửi 12dp và bám đáy phía trên bàn phím; gửi text rỗng bị vô hiệu hóa.
- **Component:** màn chính dùng MaterialToolbar, BottomNavigationView và RecyclerView; BottomNavigationView dùng nền kính nhẹ, viền và bóng mềm với chữ/icon theo color roles. Khi cuộn Inbox xuống, thanh điện thoại thu còn ba biểu tượng trong 208dp và nút Tin nhắn mới ẩn; cuộn lên hiện lại cả nút và nhãn, tôn trọng cài đặt tắt animation. Cửa sổ dưới 500dp cao giữ nút tạo chat ẩn để tránh che danh sách; vào Danh bạ từ tab để tạo chat. Form dùng TextInputLayout với label, helper/error text; hành động chính một nút nổi bật mỗi màn. Loading lần đầu dùng progress ở vùng nội dung; Refreshing giữ danh sách; Stale giữ cache và báo Snackbar; Error không cache có nút Thử lại; empty state có mô tả và hành động phù hợp. Không tự chế spinner/dialog khác nhau giữa màn.
- **Responsive:** điện thoại portrait/landscape giữ nguyên luồng điều hướng; từ `sw600dp` inbox + chat thành hai pane bằng SlidingPaneLayout. Nội dung không bị che bởi status/navigation bar hoặc bàn phím; kiểm tra ít nhất 360dp width, landscape và tablet. ViewModel/SavedStateHandle giữ draft, bộ lọc và vị trí phát khi xoay.
- **Accessibility:** chữ thường đạt contrast tối thiểu 4.5:1, icon/viền quan trọng tối thiểu 3:1 trên cả hai theme; icon button có `contentDescription`, decoration không đọc lặp; thứ tự focus theo thứ tự nhìn; không dùng chỉ màu để báo unread/lỗi/trạng thái. Các cặp màu chính trong bảng đã được kiểm tra đạt 4.5:1 cho chữ.
- **i18n:** key chuỗi giống nhau ở `values/strings.xml` (EN) và `values-vi/strings.xml` (VI). Không hard-code text, content description hoặc chuỗi định dạng ngày giờ; dùng `strings.xml`, plural resources và locale hiện tại. Kiểm tra cả EN/VI với tên dài và font scale 1.3.
- **XML/ViewBinding:** ID dạng `fragment_<screen>`, `button_<action>`, `text_<meaning>`, `recycler_<items>`; observe bằng `getViewLifecycleOwner()`, giải phóng binding/adapter trong `onDestroyView()`.

Nguồn quy ước role và typography: [Material 3 color roles](https://m3.material.io/styles/color/the-color-system), [Material 3 typography](https://m3.material.io/styles/typography/applying-type).

## 6. Git và thay đổi hợp đồng

- Nhánh `feat/<feature>` hoặc `fix/<issue>`; mỗi PR có ít nhất một người khác review và ghi test đã chạy.
- Thay đổi interface/API/rules hoặc UI token/component style phải cập nhật SPEC + CONTRACTS trong cùng PR; đổi bố cục/hành vi màn cập nhật `UI_SPEC.md`. PR có màn hình mới kèm ảnh light/dark và EN/VI ở kích thước điện thoại; màn chat/inbox thêm ảnh tablet.
## 7. Cuộc gọi

`POST /api/calls` accepts authenticated `start`, `answer`, `decline`, `end`, `heartbeat` and `ice` actions for one-to-one voice and video calls. The `start` payload contains `conversationId`, `recipientUid` and `kind` (`AUDIO` or `VIDEO`). Transitions use `callId`; active clients renew busy locks with `heartbeat` every 30 seconds. Firebase clients exchange SDP and ICE candidates in the call's `signals` subcollection.

`POST /api/calls` nhận thêm `groupJoin`, `groupInvite`, `groupDecline`, `groupLeave` và `groupHeartbeat`, dùng Firebase ID token và `conversationId`. Các thao tác ngoài `groupJoin` yêu cầu `callId`. `groupJoin` trả `{ callId, title, url, token }`, `groupInvite` trả `{ title, remainingMs }` và các thao tác nhóm khác thành công trả `{ ok: true }`.

- Backend kiểm tra tư cách thành viên, giới hạn 8 người mỗi phòng và dùng khóa `activeCalls/{uid}` chung với gọi 1–1. Client gửi `groupHeartbeat` mỗi 25 giây để gia hạn khóa 90 giây. Chỉ backend truy cập trạng thái nhóm và yêu cầu thu hồi.
- Lỗi gọi nhóm gồm `403 NOT_PARTICIPANT`, `409 BUSY`, `409 EXPIRED`, `409 GROUP_CALL_FULL`, `409 REVOCATION_PENDING` và `503 GROUP_CALL_UNAVAILABLE` khi thiếu cấu hình LiveKit.
- `POST /api/groups` với `remove` hoặc `leave` hoàn tất thay đổi thành viên sau khi ngắt kết nối LiveKit và thu hồi token của UID trong phòng tương ứng. Khi LiveKit tạm lỗi hoặc yêu cầu trùng đang chạy, API trả `503 TEMPORARY_UNAVAILABLE`. Thành viên vẫn có trong danh sách để có thể thử lại. Backend chặn cấp token mới trong lúc chờ thu hồi.
