# kelolakelas-android

KelolaKelas unified native Android app (**Kotlin / Jetpack Compose / Coroutines**) for Parents, Teachers, and Tenant Admins.

- **Application ID:** `com.kelolakelas.app`
- **Minimum SDK:** `26` (Android 8.0), **Target/Compile SDK:** `35`
- **App Links:** `https://www.kelolakelas.com`, `https://kelolakelas.com` (fallback scheme `kelolakelas://`)
- **Environment:** `production` (`https://api.kelolakelas.com`)

## Implemented Feature Parity

- **Public Catalog & Discovery:** Browse/search/filter/sort/paginate classes (`/kelas`), class detail with reviews, public tenant profile (`/tenant/[id]`), voucher preview, group class checkout (`Idempotency-Key`, VA/QRIS/hosted card), and private class schedule requests.
- **Auth & Onboarding:** Login, Parent & Tenant registration (with optional phone/address), Forgot/Reset password, Invitation verification & acceptance (new user registration and existing account acceptance), Platform Admin web-only handoff screen.
- **Parent Portal:** Catalog, Child Progress (sessions, attendance summary, evaluation report detail & chat link), Enrollments & Billing (VA copy, QRIS render & gallery save, card checkout, cancellation, class reviews, private schedule requests & recommendation accept/decline), Realtime Chat (with reconnect backoff & REST polling fallback), Account & full Student CRUD (add/edit/delete with nickname/gender/DOB).
- **Tenant & Teacher Ops Portal:** Overview & 30-day sales summary, Teacher Sessions (date filters, fixed bulk attendance labels, reschedule, substitute tutor), Evaluation Reports (CRUD, search, enrollment picker, report chat), Private Schedule Requests (status filter, subset approve with 409 recovery, custom reject reason & recommended slots, payment link delivery), Interactive Realtime Chat (staff/schedule-request/report/notification rooms), Enrollments monitoring, Classes/Categories/Schedules (3-step wizard & permanent schedule updates), Vouchers CRUD, Transactions/Manual Refund/CSV Export share, Finance (wallet, ledger, bank accounts, withdrawals), Members/Invitations/Owner Account Requests, Custom Roles & Permissions, and Tenant Profile/Location Settings.

## Structure

- `app/src/main/java/com/kelolakelas/app/core/` — Config, DTOs, `EncryptedKeystoreTokenStore` (Tink + Android Keystore + DataStore), `TokenRefreshCoordinator`, `KelolaKelasApiClient` (URL-encoded queries, `Origin` header stripped, HTTP 422 & domain error code mapping), `LocalCacheStore`, `SessionManager`, `PushNotificationBridge` / `NotificationChannels`, `DeepLinkRouter`, formatters.
- `app/src/main/java/com/kelolakelas/app/feature/` — Domain controllers for Auth/Invitations, Catalog, Chat (WS reconnect + polling), Parent, and all Tenant Admin modules.
- `app/src/main/java/com/kelolakelas/app/ui/` — Material 3 theme matching `kelolakelas-web` palette, adaptive vector launcher icon, shared components, Auth/Catalog/Chat screens, `ParentShellScreen`, `TenantOpsShellScreen`, and `ui/tenant/*` admin screens.
- `app/src/test/java/com/kelolakelas/app/` — JVM unit tests (JUnit + MockWebServer).

## Local Development

```bash
gradle testDebugUnitTest lintDebug assembleDebug
```

## Push Notification (FCM) Activation

No secrets or `google-services.json` are committed to this repository. To activate live FCM push delivery once Firebase is provisioned:
1. Place `google-services.json` in `app/` and apply the `com.google.gms.google-services` plugin + `firebase-messaging` dependency.
2. Add a `FirebaseMessagingService` forwarding `onNewToken` → `PushNotificationBridge.onNewFcmToken(token)` and `onMessageReceived` → `PushNotificationBridge.postLocalNotification(...)`.
3. Provision `.well-known/assetlinks.json` SHA-256 fingerprint env vars on `kelolakelas-web` to enable verified App Links.
