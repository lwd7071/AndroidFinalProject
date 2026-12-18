# Convo full-app QA audit — 2026-12-17

## Environment and rules

- Target: Android debug app on a disposable API 36 x86_64 AVD; Firebase Auth/Firestore Emulator (`demo-android-final-project`) and the repository's local fixture API.
- Use only emulator accounts and data. Record each failure with build variant, account, steps, expected/actual result, screenshot or log, and a regression check.
- For each journey, check success, empty/invalid data, offline or server failure where relevant, return navigation, activity recreation, and account isolation. Pair device/theme/locale variants by risk instead of testing every combination.
- Status legend: **Pending**, **Pass**, **Fail**, **Blocked**. A test is Pass only after observing the app or a targeted automated test on the current build.

## Coverage matrix

| Area | Scenarios to execute | Status |
| --- | --- | --- |
| Session and account | Register, login, incomplete profile, password reset/change, logout, session restore; invalid input, offline recovery, account switch | In progress: fixture login, sign-out, peer login, invalid credentials, and return login pass; others pending |
| Inbox | All/personal/group/unread filters, search, archive/pin/mute, refresh, empty/cache/offline, badge/read persistence after restart | In progress: unread/group filters, title search, and read persistence pass; others pending |
| Contacts | Find/add contact, user profile, start direct chat, duplicate/missing user, cached offline, account isolation | In progress: seeded contact/profile/direct navigation pass; others pending |
| Direct chat | Send/receive, retry/outbox, pagination, read/delivered markers, reply/search/edit/delete/forward/reaction, draft/scroll restoration | In progress: send/receive across two accounts pass; others pending |
| Groups | Create, invite/add/remove, admin/member rights, rename/leave, concurrent permission changes, group chat | In progress: create, rename, invite rotate, promote, remove, re-add, and leave passed in app; non-admin and concurrent cases pending |
| Attachments and media | Image/file/camera/audio/video/location send and view, size/type/permission failures, draft preservation | In progress: six-option sheet, draft retention, demo location/video viewer pass; real upload/download blocked by local fixture |
| Notifications | Permission allowed/denied, foreground/background, mute, tap routing, stale notification after sign-out | Pending |
| Profile and settings | Profile/avatar edits, theme/language, privacy, blocked users, active devices, security actions | In progress: privacy persistence and empty safety screens pass; others pending |
| Device and accessibility | Phone/tablet, portrait/landscape, light/dark, English/Vietnamese, 1.3 font scale, TalkBack labels and touch targets | In progress: dark Vietnamese at 1.3 font scale renders Inbox and filter row can be horizontally scrolled; other variants pending |

## Risk-based case checklist

Each row in the matrix is exercised with these state changes where the feature supports them. A case is counted only after its expected state is observed and recorded in the results section.

| Priority | User journey | Expected state changes |
| --- | --- | --- |
| P0 | Receive → open → read → return → refresh/restart → account switch | Badge clears only for the read room, stays clear on returning to the same account, and new messages make it unread again; read receipts setting controls server visibility without losing the private local read state. |
| P0 | Sign up/sign in → profile completion → sign out → sign in as another user | Invalid and incomplete input is rejected, cached private data is removed from the visible account, and the new account sees only its own conversations, contacts, drafts and settings. |
| P0 | Direct/group send → fail/offline → retry → recipient opens | One message per client ID, clear pending/failed/sent state, recipient sees only authorized content, and draft/scroll position survives recreation. |
| P0 | Group create/member/admin/leave/invite | Only allowed people can create, join, rename, add, remove and promote; removed members cannot continue sending or reading new content. |
| P1 | Search/filter/archive/pin/mute/read | Filtered list and counts stay coherent through refresh, navigation, and a new incoming message. |
| P1 | Edit/unsend/forward/reply/reaction/poll | Timeline, preview, quoted context and recipient view update consistently; forbidden actions are hidden or rejected. |
| P1 | Image/file/audio/video/location/camera | Picker permissions, upload progress, preview/download, type/size errors, interrupted retry and recipient access work without losing text drafts. |
| P1 | Notification permission/mute/background/tap/sign-out | Only eligible messages post; duplicate events do not duplicate notifications; tap routes to the right room or safe signed-out destination. |
| P1 | Security and privacy settings | Toggle and account changes persist after recreation; blocked/discoverability/active-device states match server state; reauthentication is requested when required. |
| P2 | Phone/tablet, rotation, 1.3 font scale, light/dark, English/Vietnamese | Controls remain reachable, labels readable, focus order and touch targets remain usable, selected room and drafts survive recreation. |

## Results so far

- **Pass:** Android JVM suite, 60 tests across 23 suites, 0 failures/skips (`:app:testDebugUnitTest --offline`).
- **Pass:** Backend API suite, 33 tests, 0 failures (`npm run test:api`), including group permissions, attachments, notification token handling, edit/unsend, reactions, polls, and invite codes.
- **Pass:** New account-cache-clear instrumentation case, 1 test, 0 failures/skips, verifies that a receipts-off private read marker survives the Room cache clearing done at sign-out and restores after sign-in.
- **Pass:** Demo build installed and launched on the QA AVD. Inbox showed three seeded conversations. After selecting Unread and allowing the list to update, only the two conversations with unread badges remained (`build/qa-screen3.png`, `build/qa-unread2.png`).
- **Pass:** Targeted `ChatSyncEmulatorTest#newerListenerRowsDoNotHideGapsAndReadMarkerTracksVisibleMessage` on the API 36 AVD: 1 test, 0 failures. The new assertions cover receipts-disabled local reads surviving sync and a newer remote marker winning.
- **Pass:** Signed in to the Firebase Emulator fixture account, opened `phase2-fixture-long` (badge 1), read its visible message, returned to Inbox (no badge), force-stopped and relaunched the app (still no badge). Evidence: `build/qa-inbox-fixture.png`, `build/qa-back-long.png`, `build/qa-reload-long2.png`.
- **Pass:** Turned Read receipts off in Privacy & Security, opened `phase2-fixture-other` (badge 1), returned to Inbox (no badge), force-stopped and relaunched (still no badge). Evidence: `build/qa-receipts-off.png`, `build/qa-before-other.png`, `build/qa-other-read.png`, `build/qa-other-reload2.png`.
- **Pass:** Opened Settings → Privacy & Security, changed online status and name discoverability, navigated away and back; both values persisted (`build/qa-privacy-rapid-reopen.png`). Blocked users and Active devices displayed their seeded empty states (`build/qa-blocked.png`, `build/qa-devices.png`).
- **Pass:** Opened seeded contact `Phase 2 peer`, navigated to its direct chat, sent a text message, and observed the outgoing bubble with a sent checkmark (`build/qa-contacts.png`, `build/qa-peer.png`, `build/qa-direct-sent.png`). Full account data isolation remains pending.
- **Pass:** Signed out with confirmation, signed in as the fixture peer on the same AVD, and observed the new message in the peer Inbox with badge 1 and in the chat timeline (`build/qa-signout-dialog.png`, `build/qa-signedout.png`, `build/qa-peer-inbox.png`, `build/qa-peer-received.png`).
- **Pass:** Peer replied; the original account saw badge 1, opened the reply, and the badge cleared without affecting unread badges in other rooms (`build/qa-peer-reply.png`, `build/qa-sender-reply-inbox.png`, `build/qa-reply-read.png`).
- **Pass:** Dark theme and Vietnamese language persisted through navigation. At system font scale 1.3, Inbox remained navigable; the filter row scrolls horizontally to expose all chips (`build/qa-dark-vi.png`, `build/qa-vi-dark-large2.png`, `build/qa-large-filter-scroll.png`).
- **Pass:** Group filter reduced the list to group rooms (`build/qa-group-filter2.png`). Create Group showed the seeded contact, but submit requires at least two selected contacts, which this fixture cannot provide (`build/qa-group-create.png`, `build/qa-group-attempt2.png`).
- **Pass:** Opened a fixture group chat and its info screen; member, search, appearance, notification, poll, and admin entry points rendered at 1.3 font scale (`build/qa-empty-group-chat.png`, `build/qa-group-info.png`, `build/qa-group-notification.png`). Server-backed group actions still need a capable local API fixture.
- **Fail:** After signing out and switching back to the original account, `phase2-fixture-other` showed unread badge 1 again despite having been read with receipts disabled before the switch (`build/qa-large-filter-scroll.png`). The sign-out path clears Room tables and the read position exists only there. Fix and account-switch regression pending.
- **Pass:** On the updated build, signed out and back into the fixture account after reading `phase2-fixture-other` with receipts off. The room remained without a badge while other unread rooms retained theirs (`build/qa-read-before-switch.png`, `build/qa-read-after-signin.png`).
- **Pass:** Invalid login showed an inline credential error and left the user on Sign in (`build/qa-invalid-login.png`).
- **Pass:** Inbox search by exact fixture room title reduced the list to that room (`build/qa-search-inbox2.png`).
- **Fixture progress:** Added a second contact to the disposable seed (`phase2-extra@example.test`). Both contacts appeared in Contacts and Create Group; selecting both enabled submit (`build/qa-contacts-three.png`, `build/qa-group-ready.png`). Before the local API was expanded, submit showed a generic failure (`build/qa-group-submit.png`); it succeeded after the fixture API restart.
- **Pass:** Extended the disposable local API to serve group actions and verified create/get/rename/invite as admin and a 403 for non-admin rename. In the app, created a 3-person group, opened its info, renamed it, rotated its invite code, promoted a member, removed and re-added another member, then left the group (`build/qa-group-created-ui.png`, `build/qa-new-group-info.png`, `build/qa-rename-success.png`, `build/qa-invite-code.png`, `build/qa-invite-rotated.png`, `build/qa-promoted.png`, `build/qa-removed-peer.png`, `build/qa-readded-peer.png`, `build/qa-left-group.png`).
- **Pass:** Settings → Manage notifications opened Android's app notification settings; turning app notifications off updated the OS switch. Restored the permission immediately after checking (`build/qa-notif-settings2.png`, `build/qa-notif-denied.png`).
- **Regression run:** `:app:connectedDebugAndroidTest` on the Firebase build finished 49 tests: 24 pass, 18 skipped (mostly demo-only), 7 fail. Three failures are UI navigation/layout waits in existing account tests, one DIRECT test selected the wrong fixture contact after the seed gained a second contact, and one unread test shared the app's persistent private read state. The unread test has been isolated and the other two test fixes are underway. Account validation and long-message geometry failures require isolated reruns before classifying them as product bugs. Source report: `android/app/build/outputs/androidTest-results/connected/debug/TEST-Convo_QA_API36(AVD) - 16-_app-.xml`.
- **Test harness note:** The first full `ChatSyncEmulatorTest` run failed in fixture sync before the new read assertions. The targeted test passed when rerun after Firebase services had fully initialized. The other three tests passed on that first run.
- **Pass (2026-12-18):** Isolated `ChatUiEmulatorTest#readingToTheEndMarksAMessageTallerThanTheChat` passed on `emulator-5554` (1/1). The tall message reached its read marker after scrolling to the end.
- **Pass (2026-12-18):** After reseeding the disposable Firebase project to remove a direct room created during manual QA, `ChatUiEmulatorTest#workerSendsFirstDirectMessageOnceAfterAirplaneMode` passed on `emulator-5554` (1/1). It verified the outbox row survives activity recreation and sends once with its original client ID after reconnecting.
- **Pass (2026-12-18):** Demo build `InboxToChatEspressoTest#attachmentSheetShowsSixOptionsAndKeepsDraft` and `#demoGroupMediaBubblesOfferShareAndCopy` passed on `emulator-5554` (2/2). This covers the six attachment entry points, draft retention, location copy/map and video missing-source feedback in demo mode.
- **Demo regression (2026-12-18):** The first full instrumentation run reported 50 tests and 3 failures. Disabling AVD animations resolved the group create/add/leave test. Reply and `@` mention failures were reproduced and fixed; their isolated checks passed. The second full demo instrumentation run reported **OK (50 tests), 0 failures** on `emulator-5554`. Firebase-only cases use assumptions in this build, so the 50 reported tests are not all feature executions.
- **Pass (2026-12-18):** Four previously failing account UI cases passed in isolation on the Firebase build: registration and name search, validation/profile save/sign-out, phone lookup and offline cached contacts, and English/Vietnamese plus landscape/large font. Their blockers were test navigation timing, a demo fixture API missing `/api/user-search`, and an outdated expectation that name search exposes a phone number. The fixture now serves privacy-filtered name search for disposable emulator accounts.
- **Firebase regression (2026-12-18):** Full direct instrumentation reported 49 tests and 2 failures. The unread pagination test saw a UUID left in a fixture room by manual QA; `seed-phase2.mjs` now deletes noncanonical messages in its four fixture rooms, and that case passed in isolation. The chat pagination/recreation case also passed in isolation after rebuilding and reinstalling the current Firebase APK; its full-suite result still needs a rerun to rule out order sensitivity.
- **Scheduler regression (2026-12-18):** A later full Firebase run reported 50 tests with only `WorkSchedulerTest` failing. The worker can finish or become unobservable by unique name before the test reads it. Work requests now carry a room-specific tag as well as the UID tag; the test holds the disposable AVD offline, verifies each room's work independently by tag, and restores connectivity in `finally`. Targeted test passed (1/1); full-suite verification remains pending.
- **Coverage limit:** Local QA API accepts text and group actions, but has no media upload/download route. Media pickers, permission denial, draft retention and demo media viewers can be checked now; full send/receive of attachments requires a disposable media backend fixture.
- **Device isolation:** A physical Android device appeared in ADB during one Gradle run and Gradle attempted the offline test there after the AVD. The attempt stopped at fixture sign-in with invalid credentials. All subsequent instrumentation is invoked with `adb -s emulator-5554`; no physical-device result is counted.
- **Environment note:** Existing `Pixel_API_36` AVD has unsupported ARM configuration. A separate x86_64 AVD was created under `build/qa-avd`. Its first boot showed a transient System UI ANR; the UI recovered after choosing Wait.

## Defects and follow-up

| ID | Finding | State |
| --- | --- | --- |
| QA-001 | Read conversation badge can reappear after sync/reload when server read marker is older than the locally stored marker. `ChatRepository.applyHeaders` previously replaced the local marker unconditionally. | Fixed for sync/reload; targeted emulator regression and two manual reload cases passed |
| QA-002 | With receipts disabled, a read badge reappears after sign-out and sign-in to the same account because sign-out clears the local read position. | Fixed; 1 targeted instrumentation test and manual sign-out/sign-in pass. Full A→B→A UI check pending |
| QA-003 | `@` mention suggestions can stay hidden after typing in a group because `TextWatcher` reads the old cursor position before selection moves. | Fixed by using the edited range end; isolated mention test and full demo instrumentation pass |
| QA-004 | The demo Reply test selected a failed message, while the demo menu never exposed Reply for sent messages without a server repository. | Demo Reply is now available for sent messages; test targets a sent message; isolated test and full demo instrumentation pass |
