# ARSTARCOM Mobile Parity Audit & Verification Report

**Production Platform:** `https://arstarcom.vercel.app` (live commit observed during audit: `0e58eee691a5a53240f0e3067173b609d8c0c1c4`)  
**GitHub Repository:** `https://github.com/musagibemi9-beep/social-media-brandmind` (65 App Router pages synced from commit `d517fd221ee69682899562af6f31325ee7fad686`)  
**Separate Website Changes Guide:** [`docs/WEBSITE_CHANGES_REQUIRED.md`](WEBSITE_CHANGES_REQUIRED.md)

---

## 1. Complete 65-Page GitHub Feature Inventory

Every App Router page from the synced GitHub tree is mapped inside the Android shell:

- **Primary Daily Navigation (Workspace Mode Bottom Bar / Tablet Rail)**:
  - Workspace Home (`/dashboard`), Create Studio (`/dashboard/create`), Publish & Calendar (`/dashboard/calendar`), Engage Inbox (`/dashboard/crm/inbox`).
- **Core & Channels**:
  - Social Channels (`/dashboard/social-accounts`), Analytics (`/dashboard/analytics`), All Tools (`/dashboard/tools`), LinkedIn Pages (`/dashboard/linkedin-pages`).
- **Creative Studios** (`IMMERSIVE_STUDIO` hides bottom bar on Design Studio & Plan Studio while keeping a top-bar directory button):
  - Content Studio (`/dashboard/content-studio`), Plan Studio (`/ideation-studio`, `/plan-studio`), Design Studio (`/dashboard/design-studio`), Content Library (`/dashboard/content`), Idea Bank (`/dashboard/ideas`).
- **Brand & Customers**:
  - Brands & Brain (`/dashboard/brands`), Brand Intelligence (`/dashboard/intelligence`), CRM Pipeline (`/dashboard/crm`), Instagram/Messenger/WhatsApp CRM & WhatsApp Inbox, Community (`/dashboard/community`), dynamic brand-scoped routes (`/dashboard/brands/[brandId]/*`), and CRM contact details (`/dashboard/crm/contacts/[leadId]`).
- **Publishing & Insights**:
  - Social History, Publishing Recovery, Visibility Checks, Provider Certification, YouTube Analytics, Growth Hub.
- **Intelligence & Access**:
  - AI Agents, Usage & Plans, Integrations & MCP, Settings, Auto-Replies, Developer Settings, Admin Console (`/admin`), Onboarding (`/dashboard/onboarding`), Pilot Demos.
- **Auth, Public & Deep-Link Routes** (`AUTH_OR_ONBOARDING` hides workspace chrome so server-side onboarding/MFA locks are never bypassed):
  - Landing (`/`), Sign In (`/login`), Sign Up (`/signup`), Phone Sign-In (`/auth/phone`), MFA Verification (`/auth/verify`), Auth Continue/Confirm/Callback/Error (`/auth/*`), Public Integrations, Features, Workflows, Public Ideas, Support, Privacy, Terms, Brand Media Kits (`/kit/[slug]`), Smart Links (`/l/[slug]`).

---

## 2. Hardened Security & Phone-to-Web Connection Summary

1. **Verified Android App Links & Exact-Origin Gating**:
   - `AndroidManifest.xml` declares `android:autoVerify="true"` HTTPS filters for `arstarcom.vercel.app` (`/auth/`, `/dashboard`, `/kit/`, `/l/`).
   - `ArstarcomConfig.isAllowedAppLink` rejects non-HTTPS or foreign origins before loading.
   - *Website prerequisite:* `/.well-known/assetlinks.json` currently returns `404` on production; see `docs/WEBSITE_CHANGES_REQUIRED.md`.
2. **System Browser Auth & Restricted Connector Popups**:
   - Google (`accounts.google.com`, `accounts.youtube.com`, `oauth2.googleapis.com`) and Apple (`appleid.apple.com`) launch in Chrome Custom Tabs.
   - `onCreateWindow` / `onCloseWindow` renders a real modal child `WebView` preserving `window.opener` **only** for exact-origin ARSTARCOM URLs or explicitly allowlisted HTTPS connector domains, with **zero native JS bridges** registered on popup WebViews.
3. **Origin-Locked Export Bridge + API 24–28 Fallback**:
   - `ArstarcomExportBridge` is injected only on the main WebView and validated in `ExportSecurity.validateExportRequest` for `isMainFrame == true`, exact ARSTARCOM HTTPS origin, MIME allowlist, 20 MB cap, and safe filename sanitization.
   - Saves via `MediaStore.Downloads` on API 29+ and falls back to zero-permission SAF `CreateDocument` file picker on API 24–28.
4. **Explicit Consent for Shared Photos/Videos**:
   - `ACTION_SEND` and `ACTION_SEND_MULTIPLE` (`image/*`, `video/*`) stage incoming URIs in `ArstarcomShellViewModel` with `sharedMediaConsentGranted = false`.
   - Files are never auto-attached, auto-uploaded, or auto-published; the user must explicitly tap **Approve for next upload** in `SharedMediaConsentBanner` and still trigger the web app's own upload/publish controls.
5. **Honest Degraded Health & Unavailable Diagnostics**:
   - Live production (`0e58eee691`) returns minimal JSON (`{"status":"degraded", ...}`) omitting `checks`, `workers`, and `incidents`.
   - `ProductionStatusSheet` prominently displays a `DEGRADED` warning banner (`health_degraded_warning_card`) and shows a neutral `Unavailable on public endpoint` notice (`health_diagnostics_unavailable_card`) rather than falsely marking omitted diagnostics as passing or failing.

---

## 3. Honest Verification Matrix (Automated vs. Real Device)

> **Environment Boundary:** This cloud build environment has **no physical Android device, no ADB, and no interactive emulator access**, and no live user credentials were provided. Every journey requiring a physical device or authenticated production session is explicitly marked **UNTESTED ON REAL DEVICE** below.

| Journey / Area | Automated Unit / Robolectric Tests | Real-Device Verification | Status & Notes |
|---|---|---|---|
| **65 GitHub Route Mapping & Chrome Modes** | **PASSED** (`ArstarcomRoutesTest`, `ArstarcomRobolectricTest`) | Not run in container | Verifies `WORKSPACE`, `AUTH_OR_ONBOARDING`, and `IMMERSIVE_STUDIO` chrome behavior. |
| **Export Bridge Security (Origin, Main Frame, MIME, 20 MB, Filename)** | **PASSED** (`ExportSecurityTest`) | **UNTESTED ON REAL DEVICE** | Needs physical device test on API 29+ (`MediaStore`) and API 24–28 (`CreateDocument`) exporting PNG/PDF from Design Studio. |
| **Popup Allowlist & System Browser OAuth Classification** | **PASSED** (`ArstarcomRoutesTest`) | **UNTESTED ON REAL DEVICE** | Needs physical device test of Facebook/Canva/OneDrive popup `window.opener` handoff and Google/Apple Custom Tab launch. |
| **Email/Password Login, Phone OTP & MFA** | State/chrome tested in Robolectric | **UNTESTED ON REAL DEVICE** | Requires real Android device + dedicated demo account credentials. |
| **Google Sign-In & Magic Link End-to-End Return** | App Link origin gating **PASSED** | **UNTESTED ON REAL DEVICE (BLOCKED ON WEB `assetlinks.json`)** | Do **not** claim end-to-end completion until `/.well-known/assetlinks.json` and PKCE return flow are deployed and tested on hardware. |
| **Onboarding Restrictions & Role Permissions** | Chrome hiding **PASSED** (`ArstarcomRobolectricTest`) | **UNTESTED ON REAL DEVICE** | Server enforces redirects/RBAC; requires live new-user + non-admin device walkthrough. |
| **Media Sharing (`ACTION_SEND` / `ACTION_SEND_MULTIPLE`) & Explicit Consent** | Staging, refusal before consent, approval & discard **PASSED** (`ArstarcomRobolectricTest`) | **UNTESTED ON REAL DEVICE** | Requires sharing real gallery photos/videos from Android Gallery/Files into Create Studio and confirming upload. |
| **Account / Brand Switching** | Dynamic brand URL sync **PASSED** | **UNTESTED ON REAL DEVICE** | Requires multi-brand authenticated session walkthrough on device. |
| **Live Social Publishing & Recovery** | Route/UI tested | **UNTESTED ON REAL DEVICE** | Requires authenticated workspace with connected test social channel and explicit publish confirmation. |
| **Degraded Health & Unavailable Diagnostics** | **PASSED** (`ArstarcomBackendClientTest`, `ArstarcomRobolectricTest`) | Verified JSON schema against live `/api/health` | Correctly preserves `DEGRADED` warning and distinguishes unavailable public diagnostics from failed checks. |
| **Debug & Unsigned Release APK Compilation** | **PASSED** (`assembleDebug`, `assembleRelease`) | **NOT SIGNED / NOT PUBLISHED** | Unsigned release APK must be signed with private keystore and verified on hardware before Play upload. |

---

## 4. GitHub Push Boundary

The repository `https://github.com/musagibemi9-beep/social-media-brandmind` is private and this sandboxed build container has no authenticated `.git` remote or GitHub push credentials. Export the reviewed workspace from AI Studio (or use AI Studio's GitHub integration) to commit and push these changes to your branch/PR after review.
