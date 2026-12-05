# ARSTARCOM Android

Official Android mobile client for the live **ARSTARCOM** SaaS platform (`https://arstarcom.vercel.app`).

This application is a **production-connected native Android hybrid client** (Kotlin + Jetpack Compose + Material 3) that reuses the live ARSTARCOM backend, Supabase authentication, multi-brand workspaces, publishing engine, Design Studio, CRM, analytics, automation workers, and MCP server directly—with **zero mock data, zero local substitute databases, and zero simulated publishing**.

See [`docs/MOBILE_PARITY_AUDIT.md`](docs/MOBILE_PARITY_AUDIT.md) for the complete platform feature inventory, gap analysis against the removed prototype, architectural comparison (Capacitor vs. Native vs. PWA), and feature support matrix.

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
- Android SDK 36 (`ANDROID_SDK_ROOT` configured)
- Gradle 9.3.1

### Configuration
Optional base URL override (defaults to `https://arstarcom.vercel.app` from `.env.example`):
```properties
ARSTARCOM_BASE_URL=https://arstarcom.vercel.app
```

### Build Debug APK
```bash
gradle :app:assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`

### Run Automated Tests (JVM Unit + Robolectric UI Tests)
```bash
gradle :app:testDebugUnitTest
```
Test suites:
- `ArstarcomRoutesTest`: Verified route resolution, longest-prefix matching, OAuth/security URL classification, share intent encoding.
- `ArstarcomBackendClientTest`: Strict JSON parsing and failure handling against live `/api/health`, `/api/mcp/health`, and OAuth discovery schemas.
- `ArstarcomRobolectricTest`: Android resource/logo verification and Compose UI Critical User Journeys (tab navigation, module launcher, offline recovery).
