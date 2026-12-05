# ARSTARCOM Android

Official Android client for the live **ARSTARCOM** SaaS platform (`https://arstarcom.vercel.app`).

Native Kotlin + Jetpack Compose application that reuses the existing production backend,
Supabase identity, publishing engine and workspace model through the platform's own
OAuth 2.1 server — with **zero mock data, zero local substitute databases and zero
simulated publishing**.

See [`docs/PRODUCTION_MOBILE_PLATFORM.md`](docs/PRODUCTION_MOBILE_PLATFORM.md) for the
architecture record, verified test evidence and the explicit list of remaining
limitations. [`docs/MOBILE_PARITY_AUDIT.md`](docs/MOBILE_PARITY_AUDIT.md) keeps the
platform feature inventory.

## What is native today

| Area | Implementation |
| --- | --- |
| Sign-in | OAuth 2.1 authorization code + **PKCE S256**, RFC 8414 discovery, RFC 7591 dynamic public-client registration, RFC 8252 loopback redirect, refresh-token rotation |
| Credentials | Android Keystore AES-GCM sealed session (`EncryptedSessionStore`); no passwords, no client secret |
| Dashboard | Live profile, brands, content, channels and calendar from the production API |
| Library | Real content with server-side status filters and failure reasons |
| Create & publish | Draft creation, **publish-now**, retry and queue control — all real endpoints, scope-gated |
| Queue | Autopilot toggle + cadence persisted server-side |
| Console | Authenticated WebView for platform-only modules (Design Studio, Brand Brain, CRM, Admin) |
| Android integrations | Zero-permission Photo Picker & SAF uploads, authenticated downloads, `ACTION_SEND` share into Create Studio |

Publishing controls are enabled only when the token actually carries
`brandmind:publish`; otherwise the app explains the gap and offers re-authorization
instead of faking success.

## Architecture Highlights

- **Direct Production Parity**: Connects directly to `BuildConfig.ARSTARCOM_BASE_URL` (default `https://arstarcom.vercel.app`, configurable via `.env` or AI Studio Secrets panel).
- **Compact, Icon-First ARSTARCOM UI**: Uses the official ARSTARCOM Orbital Star logo (`res/drawable/arstarcom_logo.png` and adaptive launcher icon), compact top bar with live backend status indicator, adaptive bottom `NavigationBar` (phones) / `NavigationRail` (tablets/foldables), and an icon-first Modules Launcher covering all verified production routes.
- **Persistent Authenticated Sessions**: Android `WebView` with persistent `CookieManager` (first-party + third-party cookies flushed across lifecycle transitions) supporting real Supabase Email/Password, Magic Link, Phone OTP (`/auth/phone`), and MFA (`/auth/verify`).
- **OAuth & External Navigation Policy**: Keeps same-origin and social OAuth callback flows inside the authenticated session, routes Google OAuth (`accounts.google.com`) to Chrome Custom Tabs (respecting Google's WebView policy), opens external links in Custom Tabs, and blocks unsafe schemes (`javascript:`, `file:`).
- **Native Android Integrations**:
  - **Zero-Permission Photo Picker & SAF Document Picker**: Supports uploading images, videos, and PDFs (Media Library, Create Studio, Design Studio) without requesting broad storage permissions.
  - **Authenticated Downloads**: Forwards session cookies to Android `DownloadManager` for brand knowledge and studio exports.
  - **Android Share Sheet (`ACTION_SEND`)**: Share text or URLs from any Android app directly into ARSTARCOM Create Studio.
  - **Live Production Telemetry Sheet**: Queries real `GET /api/health`, `GET /api/mcp/health`, and `GET /.well-known/oauth-authorization-server` endpoints.

## Build & Test Instructions

### Prerequisites
- JDK 21
- Android SDK 36 (`ANDROID_SDK_ROOT` configured, or Android Studio)
- No `.env`, `local.properties` or keystore is required for a fresh clone.

### Configuration (optional)
Resolution order: Gradle property → environment variable → `.env` → production default.

```properties
ARSTARCOM_BASE_URL=https://arstarcom.vercel.app
```

### Build
```bash
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleRelease      # signed only when ARSTARCOM_KEYSTORE_* env vars are set
```

### Test
```bash
./gradlew :app:testDebugUnitTest                              # unit + Robolectric
./gradlew :app:testDebugUnitTest -PrunLiveContracts=true      # + live production contract tests
```

Test suites:
- `PkceFlowTest` — RFC 7636 vectors, state binding (constant time), loopback redirect policy.
- `ArstarcomOAuthClientTest` — discovery, dynamic registration, token exchange, refresh rotation.
- `RepositoryContractTest` — production response shapes for profile, content, threads, calendar, publishing, queue.
- `SessionManagerTest` — expiry, refresh rotation, refresh rejection vs. transient failure.
- `ArstarcomRoutesTest` / `ArstarcomBackendClientTest` / `ArstarcomRobolectricTest` — routing, health parsing, branding and shell UI.
- `LiveUatContractTest` — real calls to `https://arstarcom.vercel.app` proving auth gating and client registration.

### CI
`.github/workflows/android-ci.yml` builds, tests, lints and publishes
`arstarcom-debug-apk`, `arstarcom-release-apk` and `android-test-reports` on every push.
`.github/workflows/release-apk.yml` builds signed artifacts on `v*` tags when the
`ARSTARCOM_KEYSTORE_BASE64`, `ARSTARCOM_KEYSTORE_PASSWORD`, `ARSTARCOM_KEY_ALIAS` and
`ARSTARCOM_KEY_PASSWORD` secrets are configured.

## Signing (release)
1. Create a keystore and store it base64-encoded in the `ARSTARCOM_KEYSTORE_BASE64` secret.
2. Add the three password/alias secrets above.
3. Push a tag (`git tag v2.0.0 && git push --tags`) to publish the APK to a GitHub Release.

## Approval policy
This repository builds and tests automatically. **Merging and deploying require
explicit approval** — nothing here publishes to Play Store or alters production.
