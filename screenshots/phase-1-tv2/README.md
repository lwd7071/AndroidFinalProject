# TV2 Phase 1 — Kết quả kiểm thử và ảnh đối chiếu

Chạy trên `Medium_Phone_API_37.0` với Firebase Auth + Firestore Emulator (`demo-android-final-project`). **Android: 10 pass, 0 fail, 0 skip** (7 TV2, 2 Room, 1 kết nối Firebase). Build APK debug và APK test thành công; lint **0 lỗi, 21 cảnh báo**. **7/7 unit, 6/6 Firestore Rules, 1/1 smoke backend** đều pass. Các ảnh chỉ chứa dữ liệu và tài khoản test.

## Kịch bản giao diện

| ID | Kịch bản / kết quả mong đợi | Kết quả / ảnh |
|---|---|---|
| UI-01 | Đăng nhập trống khóa nút; đăng ký hợp lệ mở màn chính | PASS · [Đăng nhập trống](01-sign-in-empty.png) · [Form đăng ký](02-registration-form.png) · [Vào màn chính](03-registration-success.png) |
| UI-02 | Đăng ký báo lỗi đúng trường khi email sai, mật khẩu ngắn, SĐT sai, email trùng hoặc SĐT trùng | PASS · [Email sai](04a-invalid-email.png) · [Mật khẩu ngắn](04b-short-password.png) · [SĐT sai](04c-invalid-phone.png) · [Email trùng](04d-email-taken.png) · [SĐT trùng](04e-registration-phone-taken.png) |
| UI-03 | Đăng nhập sai báo lỗi; thông tin đúng mở màn chính | PASS · [Thông tin sai](05-invalid-credentials.png) · [Đăng nhập thành công](05b-sign-in-success.png) |
| UI-04 | Auth tạo được tài khoản nhưng Firestore offline: chưa vào màn chính; có mạng thì hiện Hoàn tất hồ sơ với nháp tên/SĐT; hoàn tất giữ nguyên UID | PASS · [Chờ kiểm tra phiên](06-registration-offline.png) · [Hoàn tất hồ sơ](07-complete-profile.png) · [Hồ sơ đã khôi phục](08-profile-recovered.png) |
| UI-05 | Dialog đổi mật khẩu khóa nút khi thiếu; báo mật khẩu mới ngắn hoặc mật khẩu hiện tại sai; đổi đúng đóng dialog và báo **Đã lưu** | PASS · [Dialog trống](09-password-dialog-empty.png) · [Quá ngắn](09b-password-dialog-too-short.png) · [Sai mật khẩu hiện tại](10-password-wrong-current.png) · [Đã lưu](11-password-saved.png) |
| UI-06 | Tìm theo tiền tố tên: hiện danh sách, chọn để xem trước, không tự lưu; bấm Thêm thì xuất hiện trong danh bạ | PASS · [Kết quả](12-name-search-results.png) · [Xem trước](13-name-search-preview.png) · [Đã thêm](14-contact-added.png) |
| UI-07 | Đổi sang SĐT đã có chủ bị từ chối; sửa tên/SĐT hợp lệ hiển thị hồ sơ mới | PASS · [SĐT trùng](15-edit-phone-taken.png) · [Hồ sơ đã lưu](16-profile-saved.png) |
| UI-08 | Đăng xuất có xác nhận; xác nhận xong trở về Đăng nhập; đổi tài khoản không thấy liên hệ của phiên cũ | PASS · [Xác nhận](17-sign-out-confirmation.png) · [Đã đăng xuất](18-sign-out-success.png) · [Danh bạ tài khoản khác](27-another-account-empty-contacts.png) |
| UI-09 | Tra cứu phân biệt số sai, không tìm thấy, chính mình, tên không có kết quả và liên hệ đã có; chuẩn hóa `+84` | PASS · [Số sai](19-search-invalid-phone.png) · [Không thấy SĐT](20-search-phone-not-found.png) · [Chính mình](21-search-self-contact.png) · [Không thấy tên](22-search-name-not-found.png) · [Kết quả tra số](23-search-by-phone-preview.png) · [Đã có liên hệ](24-contact-already-added.png) |
| UI-10 | Tra số khi Firestore offline báo lỗi mạng; danh bạ Room vẫn hiển thị | PASS · [Thông báo](25-contact-lookup-offline.png) · [Danh bạ đã lưu](26-contacts-cached-offline.png) |
| UI-11 | Chỉnh hồ sơ có avatar và email chỉ đọc; EN/sáng và VI/tối; khi xoay ngang, font 1.3, vẫn cuộn tới nút Lưu | PASS · [EN sáng](edit-profile-light-en.png) · [VI tối, ngang, font 1.3](edit-profile-dark-vi-landscape-font-1.3.png) |

## Kết quả từng Android testcase

| Testcase | Kết quả | Bằng chứng |
|---|---|---|
| `signedOutUserCanRegisterFromUi` | PASS | UI-01, UI-05, UI-06; kiểm tra avatar và email trên form sửa hồ sơ |
| `accountValidationAndPhoneChangeShowUiFeedback` | PASS | UI-02, UI-03, UI-07, UI-08 |
| `registrationDoesNotBecomeReadyWhenFirestoreIsOffline` | PASS | UI-04; kiểm trạng thái phiên và UID bằng assertion |
| `phoneLookupShowsErrorsAndPreservesCachedContacts` | PASS | UI-08, UI-09, UI-10 |
| `accountFormSupportsBothLocalesAndLandscapeWithLargeFont` | PASS | UI-11 |
| `formKeepsOnePendingRequestAndReportsProfileRequired` | PASS | Assertion ViewModel: không submit hai lần; trả `PROFILE_REQUIRED` |
| `registerRecoverEditFindAddAndIsolateSessions` | PASS | Assertion Firebase/Room: rollback Auth, khôi phục hồ sơ, giải phóng số cũ, giữ UID, mật khẩu cũ bị từ chối, danh bạ cách ly theo phiên |
| `joinsCachedContactsAndClearsDataAtSessionBoundary` | PASS | Assertion Room: join và dọn cache |
| `duplicateClientIdDoesNotReplaceStoredMessageAndRoomDeleteCascades` | PASS | Regression Room: khóa trùng và cascade |
| `connectsToAuthAndFirestoreEmulatorsWithTheSameProject` | PASS | Assertion kết nối Auth/Firestore và ghi hồ sơ đúng project |

Unit test: `ValidatorsTest` 3/3, `InboxViewModelTest` 3/3, `ContactsViewModelTest` 1/1. Firestore Rules 6/6: transaction đăng ký, hoàn tất hồ sơ, đổi số, hồ sơ công khai không có email, quyền riêng tư contacts/device tokens, quyền phòng chat nền. Backend smoke 1/1: khôi phục tài khoản Auth-only, quyền sở hữu số và quyền riêng tư liên hệ.

**Giới hạn:** Ca mất mạng chặn Firestore trong khi giữ Auth online, trước khi ghi hồ sơ; chưa mô phỏng mất phản hồi sau khi server đã nhận commit. Ca danh bạ offline kiểm tra cache và thông báo tra cứu khi Firestore mất kết nối, không giả lập biểu tượng Wi-Fi của hệ thống. Test chạy với hai tài khoản luân phiên trên một AVD, không phải demo hai thiết bị. Test tầng dữ liệu không có màn để chụp.
