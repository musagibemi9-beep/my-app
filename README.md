# ARSTARCOM Android

Official Android mobile client for the live **ARSTARCOM** SaaS platform (`https://arstarcom.vercel.app`), aligned with GitHub repository `musagibemi9-beep/social-media-brandmind` (65 App Router pages synced from commit `d517fd221e`).

This application is a **production-connected native Android hybrid client** (Kotlin + Jetpack Compose + Material 3) that reuses the live ARSTARCOM backend, Supabase authentication, multi-brand workspaces, publishing engine, Design Studio, Plan Studio, CRM Inboxes, analytics, AI Agents, automation workers, and MCP server directly—with **zero mock data, zero local substitute databases, and zero simulated publishing**.

See:
- [`docs/MOBILE_PARITY_AUDIT.md`](docs/MOBILE_PARITY_AUDIT.md) — 65-page feature inventory, security architecture, and honest **Tested vs. Untested on Real Device** report.
- [`docs/WEBSITE_CHANGES_REQUIRED.md`](docs/WEBSITE_CHANGES_REQUIRED.md) — Separate website-side changes (`/.well-known/assetlinks.json`, OAuth PKCE return flow, optional manifest/headers) required before real-device App Link / Google Sign-In verification.

## Security & Mobile Parity Highlights

- **Verified Android App Links (`android:autoVerify="true"`)**: Declared for `https://arstarcom.vercel.app` (`/auth/`, `/dashboard`, `/kit/`, `/l/`) and validated against the exact trusted HTTPS origin in `ArstarcomConfig.isAllowedAppLink`.
- **System Browser Auth & Restricted Popups**:
  - Providers prohibiting embedded WebViews (`accounts.google.com`, `accounts.youtube.com`, `oauth2.googleapis.com`, `appleid.apple.com`) launch in Chrome Custom Tabs with a clear session banner.
  - `window.open` / `target="_blank"` OAuth and connector popups (Facebook, Instagram, LinkedIn, X/Twitter, TikTok, Pinterest, Bluesky, Threads, Canva, Microsoft OneDrive, Supabase) open in a real modal child `WebView` preserving `window.opener` and `postMessage`, restricted strictly to an HTTPS allowlist with **zero native JS bridges**. Untrusted popup origins are redirected to Custom Tabs.
- **Hardened `blob:` / `data:` Export Bridge**:
  - Locked strictly to the exact ARSTARCOM HTTPS origin and main frame (`window === window.top`).
  - Validates MIME allowlist (`png`, `jpg`, `webp`, `svg`, `pdf`, `json`, `txt`, `csv`), enforces a **20 MB** decoded size limit, and sanitizes filenames against path traversal.
  - Saves via `MediaStore.Downloads` on Android 10+ (API 29+) and falls back to the zero-permission Android SAF file picker (`CreateDocument`) on Android 7–9 (API 24–28).
- **Onboarding, Role & Explicit Consent Preservation**:
  - Server-side onboarding locks, MFA gates, and RBAC restrictions remain enforced by the live backend. Native navigation bars automatically hide on `/login`, `/signup`, `/auth/*`, and `/dashboard/onboarding`, as well as on immersive studio canvases (`/dashboard/design-studio`, `/ideation-studio`, `/plan-studio`) where a compact top-bar directory button remains available.
  - Photos/videos shared into ARSTARCOM via Android Share Sheet (`ACTION_SEND` / `ACTION_SEND_MULTIPLE`) are staged locally and **never** auto-attached, auto-uploaded, or auto-published without explicit user approval in the consent banner.
- **Honest Production Health Telemetry**:
  - Never hides a real `DEGRADED` status from `GET /api/health` (displays a prominent warning banner and amber indicator).
  - Clearly distinguishes **Passing**, **Failing**, and **Unavailable on public endpoint** when hardened production responses omit optional `checks`, `workers`, or `incidents` fields.

## Build, Test & Release Signing Instructions

### Prerequisites
- JDK 21
- Android SDK 36 (`ANDROID_SDK_ROOT` configured)
- Gradle 9.3.1

### Configuration
Optional base URL override (defaults to `https://arstarcom.vercel.app` from `.env.example`):
```properties
ARSTARCOM_BASE_URL=https://arstarcom.vercel.app
```

### Run Automated Tests (JVM Unit + Robolectric UI Tests)
```bash
gradle :app:testDebugUnitTest
```
Test suites:
- `ExportSecurityTest`: Origin/scheme/port locks, main-frame enforcement, MIME allowlist, 20 MB cap, base64 validation, and filename path-traversal sanitization.
- `ArstarcomRoutesTest`: Primary tabs, all 65 synced GitHub routes, `ShellChromeMode`, `isExactTrustedAppOrigin`, `isTrustedPopupOrigin`, `isAllowedAppLink`, system-browser OAuth classification, and share URL encoding.
- `ArstarcomBackendClientTest`: Strict parsing of both full and hardened minimal (`degraded`) `/api/health` payloads, three-state check mapping (`PASSING` / `FAILING` / `UNAVAILABLE`), and error handling.
- `ArstarcomRobolectricTest`: Branding resources, tab navigation, 65-route directory search, onboarding/studio chrome hiding, explicit shared-media consent flow, verified App Link gating, degraded + unavailable health UI, and offline recovery.

### Build Debug & Unsigned Release APKs
```bash
# Debug APK -> app/build/outputs/apk/debug/app-debug.apk
gradle :app:assembleDebug

# Unsigned Release APK -> app/build/outputs/apk/release/app-release-unsigned.apk
gradle :app:assembleRelease
```
**Do NOT publish the unsigned release APK.** Before distributing or uploading to Google Play:
1. Sign the release build locally with your private release keystore (or Android App Bundle via `bundleRelease` + Play App Signing).
2. Publish `public/.well-known/assetlinks.json` with your release SHA-256 fingerprint (see [`docs/WEBSITE_CHANGES_REQUIRED.md`](docs/WEBSITE_CHANGES_REQUIRED.md)).
3. Complete the real-device QA checklist in [`docs/MOBILE_PARITY_AUDIT.md`](docs/MOBILE_PARITY_AUDIT.md).
