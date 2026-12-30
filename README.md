# kelolakelas-android

KelolaKelas unified native Android app (**Kotlin / Jetpack Compose / Coroutines**) for Parents, Teachers, and Tenant Admins.

- **Application ID:** `com.kelolakelas.app`
- **Minimum SDK:** `26` (Android 8.0), **Target/Compile SDK:** `35`
- **App Links:** `https://www.kelolakelas.com`, `https://kelolakelas.com` (fallback scheme `kelolakelas://`)
- **Product Flavors:** `dev` (`https://dev-api.kelolakelas.com`), `staging` (`https://staging-api.kelolakelas.com`), `prod` (`https://api.kelolakelas.com`)

## Structure

- `app/src/main/java/com/kelolakelas/app/core/` — Config, DTOs, `EncryptedKeystoreTokenStore` (Tink + Android Keystore + DataStore), `TokenRefreshCoordinator` (`Mutex` single-flight refresh + logout race protection), `KelolaKelasApiClient` (OkHttp, strips `Origin` header, token redaction), `SessionManager`, `PushRegistrationManager`, `DeepLinkRouter`, WIB/Rupiah formatters, and Bahasa Indonesia error mapper.
- `app/src/main/java/com/kelolakelas/app/ui/` — Jetpack Compose auth screens, role-aware `ParentShellScreen` / `TenantOpsShellScreen`, and explicit tenant switcher confirmation dialog.
- `app/src/test/java/com/kelolakelas/app/` — JUnit + MockWebServer tests verifying single-flight refresh, logout race, header/redaction invariants, role-shell bootstrap, deep links, push registration, and formatters.

## Local Development

```bash
gradle testDevDebugUnitTest lintDevDebug assembleDevDebug
```

No secrets or `google-services.json` are committed to this repository. Push notifications and App Links activate once Firebase/SHA-256 fingerprint configuration and `.well-known/assetlinks.json` env vars are provisioned.
