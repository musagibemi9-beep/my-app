# ARSTARCOM Android

Official Android client for the live **ARSTARCOM** SaaS platform (`https://arstarcom.vercel.app`).

Native Kotlin + Jetpack Compose application that reuses the existing production backend,
Supabase identity, publishing engine and workspace model through the platform's own
OAuth 2.1 server — with **zero mock data, zero local substitute databases and zero
simulated publishing**.

See [`docs/PRODUCTION_MOBILE_PLATFORM.md`](docs/PRODUCTION_MOBILE_PLATFORM.md) for the
architecture record, the endpoint/auth table, verified test evidence and the explicit
list of remaining limitations. [`docs/MOBILE_PARITY_AUDIT.md`](docs/MOBILE_PARITY_AUDIT.md)
keeps the platform feature inventory.

## What is native today

| Area | Implementation |
| --- | --- |
| Sign-in | OAuth 2.1 authorization code + **PKCE S256**, RFC 8414 discovery, RFC 7591 dynamic public-client registration, RFC 8252 loopback redirect, refresh-token rotation |
| Credentials | Android Keystore AES-GCM sealed session (`EncryptedSessionStore`); no passwords, no client secret, `allowBackup=false` |
| Dashboard | Live workspaces → brands → content → channels → calendar from the production API |
| Library | Real content with server-side status filters and real failure reasons |
| Create & publish | Draft creation and **publish-now** against the real routes, per-destination results, scope-gated |
| Queue | The console's queue settings/queue-next are browser-session routes; the app shows the real settings when the WebView session is present and otherwise says so and opens the console |
| Console | Authenticated, hardened WebView for platform-only modules (Design Studio, Brand Brain, CRM, Admin) |
| Android integrations | Zero-permission Photo Picker & SAF uploads, authenticated downloads, `ACTION_SEND` share into Create Studio |

Publishing controls are enabled only when the token actually carries
`brandmind:publish` (or `brandmind:write`, which the backend accepts); otherwise the app
explains the gap and offers re-authorization instead of faking success.

## Architecture Highlights

- **Routes verified against the backend source.** The platform has two auth surfaces and
  the client uses each correctly: bearer `/api/integrations/v1/*` + `publish-now` for
  content, brands, accounts, drafts and publishing; the Supabase cookie session (read
  from the WebView `CookieManager`) for the publishing-queue routes, which are
  browser-only and MFA step-up protected.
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
./gradlew :app:testDebugUnitTest -PrunLiveContracts=true --tests "com.arstarcom.mobile.live.*"
./gradlew :app:testDebugUnitTest -PrunAuthenticatedE2e=true --tests "com.arstarcom.mobile.e2e.*"
#   ^ requires ARSTARCOM_DEMO_EMAIL / ARSTARCOM_DEMO_PASSWORD in the environment
```

Test suites:
- `PkceFlowTest` — RFC 7636 vectors, state binding (constant time), loopback redirect policy.
- `ArstarcomOAuthClientTest` — discovery, dynamic registration, token exchange, refresh rotation.
- `RepositoryContractTest` — the **actual** route contracts: method, path, auth mechanism, payload and response envelope for profile, content, accounts, calendar, drafts, publish-now, retry, queue settings and queue-next, plus each documented HTTP error.
- `SessionManagerTest` — expiry, refresh rotation, refresh rejection vs. transient failure, draft/publish scope rules.
- `AuthenticatedEndToEndTest` — real Supabase sign-in with the demo account, real OAuth consent, and proof that unauthorized draft/publish/queue calls are refused.
- `ArstarcomRoutesTest` / `ArstarcomBackendClientTest` / `ArstarcomRobolectricTest` — routing, health parsing, branding and shell UI.
- `LiveUatContractTest` — real calls to `https://arstarcom.vercel.app` proving auth gating, client registration, method/auth surface separation and cross-origin refusal.

### CI
`.github/workflows/android-ci.yml` builds, tests, lints and publishes
`arstarcom-debug-apk`, `arstarcom-release-apk` and `android-test-reports` on every push.

**All gates are mandatory:** compile, unit tests, live production contract tests
(`-PrunLiveContracts=true`), and Android lint (`-PciLintGate=true`). A separate
`authenticated-e2e` job runs the demo-account suite when `ARSTARCOM_DEMO_EMAIL` /
`ARSTARCOM_DEMO_PASSWORD` repository secrets exist; until then it warns and skips
rather than pretending to pass.

`.github/workflows/release-apk.yml` builds signed artifacts on `v*` tags when the
`ARSTARCOM_KEYSTORE_BASE64`, `ARSTARCOM_KEYSTORE_PASSWORD`, `ARSTARCOM_KEY_ALIAS` and
`ARSTARCOM_KEY_PASSWORD` secrets are configured.

## Signing (release)
1. Create a keystore and store it base64-encoded in the `ARSTARCOM_KEYSTORE_BASE64` secret.
2. Add the three password/alias secrets above.
3. Push a tag (`git tag v2.0.0 && git push --tags`) to publish the APK to a GitHub Release.

## Approval policy
This repository builds and tests automatically. **Merging and deploying require
explicit approval and an independent review** — nothing here publishes to Play Store or
alters production.
