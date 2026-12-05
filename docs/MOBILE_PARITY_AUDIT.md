# ARSTARCOM Mobile Parity Audit & Architecture Evaluation

**Production Platform:** `https://arstarcom.vercel.app`  
**Source Repository:** `https://github.com/musagibemi9-beep/social-media-brandmind`  
**Verified Production Commit:** `d517fd221ee69682899562af6f31325ee7fad686`

---

## 1. Existing ARSTARCOM Platform Feature Inventory

Based on the imported source tree and live endpoint verification against `https://arstarcom.vercel.app`:

### Pages & App Router Modules
- **Public & Auth**: Landing (`/`), Login (`/login` — email/password, magic link, Google OAuth), Sign Up (`/signup`), Phone Auth (`/auth/phone`), Authenticator MFA (`/auth/verify`), Auth Callbacks (`/auth/callback`, `/auth/confirm`, `/auth/continue`, `/auth/signout`, `/auth/error`), Public Integrations (`/integrations`), Support (`/support`), Privacy Policy (`/privacy-policy`), Terms (`/terms`).
- **Workspace Core**: Workspace Dashboard (`/dashboard`), Brand & Brand Brain Management (`/dashboard/brands`), Create Studio (`/dashboard/create`), Content Library (`/dashboard/content`), Calendar & Publishing Queue (`/dashboard/calendar`), Design Studio (`/dashboard/design-studio` with `pdf-import.html` and Web Workers `design-cutout.worker.js`, `local-reasoner.worker.js`), Idea Bank (`/dashboard/ideas`), Social Channels (`/dashboard/social-accounts`), CRM (`/dashboard/crm`), Analytics (`/dashboard/analytics`), Integrations & MCP (`/dashboard/integrations`), Settings & Plans (`/dashboard/settings`), Admin Console (`/admin`).

### Backend API & Service Capabilities
- **Authentication & Workspaces**: Supabase Auth + SSR cookie sessions, workspace switching (`/api/workspace/switch`), preferences (`/api/preferences`), admin overview/audit/backups/billing/research/support/workspaces (`/api/admin/*`).
- **Brand Intelligence & AI**: Brand Brain analysis/discovery/review (`/api/brand-brain/*`), Brand knowledge export (`/api/brands/[brandId]/knowledge/export`), AI generation/decision/feedback/Cloudflare creative (`/api/ai/*`), Assistant runs (`/api/assistant/runs`), BrandMind learning cron (`/api/cron/brandmind-learning`).
- **Content & Media Storage**: Content CRUD & targets (`/api/content`, `/api/content/[contentId]`, `/api/content-drafts`, `/api/content-targets`), Media library & large media R2/Supabase hybrid uploads (`/api/media-library`, `/api/content-media`, `/api/content-media/large`, `/api/link-media`), Planning Canvas (`/api/planning-canvas`).
- **Social Integrations & OAuth (11+ Connectors)**: Accounts health/verify/inspect/candidates (`/api/social/accounts/*`, `/api/social/candidates`), OAuth start/callback for general providers, TikTok, Bluesky (client metadata + JWKS), Pinterest setup/boards, YouTube setup, Google Business setup, WhatsApp Business embedded signup + webhook + processor (`/api/social/whatsapp/*`), Canva, Google Drive, OneDrive (`/api/integrations/*`).
- **Publishing & Automation Engine**: Media readiness (`/api/publishing/media-readiness`), publish now (`/api/publishing/publish-now`), queue next & settings (`/api/publishing/queue-next`, `/api/publishing/queue-settings`), evergreen (`/api/publishing/evergreen`), processor (`/api/publishing/process`), retry (`/api/publishing/retry`), uncertain delivery recovery (`/api/publishing/resolve-uncertain`), visibility verification (`/api/publishing/verify-visibility`), operational watchdog (`/api/operations/watchdog/process`).
- **CRM & Analytics**: Instagram & Messenger read (`/api/crm/instagram/read`, `/api/crm/messenger/read`), Email drafts (`/api/crm/email/draft/[draftId]`), Website lead intake & keys (`/api/crm/website/*`), Social performance & post archive (`/api/analytics/social-performance*`, `/api/social/post-archive*`).
- **Billing, Support & MCP**: Upgrade requests, creative trial deductions, billing complaints (`/api/billing/*`), support tickets (`/api/support/*`), Streamable HTTP MCP server (`/api/mcp`, `/api/mcp/health`), OAuth 2.0 PKCE discovery (`/.well-known/oauth-authorization-server`, `/.well-known/oauth-protected-resource`), and public Integration REST API (`/api/integrations/v1/{profile,content,accounts,drafts,calendar,openapi.json}`).

---

## 2. Gap Analysis: Prior Simulated Prototype vs. Real ARSTARCOM Platform

The previous offline prototype was **completely removed** because it lacked parity across every critical area:
- **Authentication**: Had none (vs. real Supabase Email/Password, Magic Link, Phone OTP, Google OAuth, MFA).
- **Data Persistence**: Used a local seeded JSON file with fake brands/posts/leads (vs. real Supabase + R2 backend).
- **Publishing & Social Channels**: Simulated status changes locally (vs. 11 real OAuth connectors, publishing-processor worker, media readiness, and live publishing).
- **Design Studio & Media**: Missing entirely (no canvas editor, PDF import, cutout worker, large media upload, Canva/Drive/OneDrive connectors).
- **CRM Integrations**: Missing Instagram/Messenger inbox reads, email drafts, and website lead intake keys.
- **AI, Brand Brain, Analytics, Admin, Billing, MCP**: Missing or stubbed statically.

---

## 3. Architecture Evaluation (Capacitor vs. Pure Native vs. PWA vs. Native Android Hybrid)

| Approach | Functional Parity | Backend Reuse | Production Changes Needed | Verdict |
| :--- | :--- | :--- | :--- | :--- |
| **PWA / Trusted Web Activity (TWA)** | High | 100% | **Required**: `/manifest.json`, `/manifest.webmanifest`, and `/.well-known/assetlinks.json` currently return `404` on production. | Not viable without modifying production first. |
| **Capacitor** | High (via `server.url`) | 100% | None (if pointing at live URL), because Next.js App Router + 80+ API routes cannot be statically exported. | Adds Node/Capacitor build toolchain overhead on top of Gradle while still using Android WebView under the hood. |
| **Pure Native Rewrite (Kotlin only)** | **Low** | **Partial** | **Major**: Public `/api/integrations/v1/*` explicitly excludes scheduling, publishing, CRM, Design Studio, OAuth, and admin APIs. | Would require building a brand-new mobile REST API on production and duplicating Design Studio & 11 OAuth flows. |
| **Native Android Hybrid Shell (Selected)** | **~95%+ immediate parity** | **100%** | **Zero production changes required.** | **Best choice**: Pure Gradle/Kotlin Jetpack Compose app hosting the live production web runtime with persistent cookies, native compact navigation, zero-permission Photo Picker, DownloadManager, Share Sheet, Custom Tabs, and live `/api/health` telemetry. |

---

## 4. Live Verification & Feature Status Matrix

### Verified Working Today
- **Live Production Connectivity**: Verified HTTP 200 on `/`, `/login`, `/signup`, `/auth/phone`, `/integrations`, `/support`, `/privacy-policy`, `/terms`, `/api/health`, `/api/mcp/health`, `/.well-known/oauth-authorization-server`, and `/api/integrations/v1/openapi.json`.
- **Real Auth Guard Enforcement**: Verified HTTP 307 redirect to `/login` on all protected `/dashboard/*` and `/admin` routes, and HTTP 401 on protected `/api/*` endpoints without a session.
- **Native Shell & Capabilities**: Official ARSTARCOM Orbital Star adaptive launcher icon and in-app branding, compact icon-first navigation across all 15 verified routes, persistent WebView cookie storage, zero-permission Android Photo Picker & SAF document uploads, authenticated `DownloadManager` downloads, Android `ACTION_SEND` Share Sheet into Create Studio, offline recovery overlay, live production health & worker status sheet, and automated JVM + Robolectric test suite.

### Incomplete / Pending User Input or Approval
- **Authenticated Demo Account End-to-End Test (Requirement #8)**: No dedicated demo account credentials were provided, and creating an unapproved account on production was intentionally avoided per the instruction not to modify production without approval. Once demo credentials are supplied, email/password sign-in and workspace data retrieval can be verified immediately against `https://arstarcom.vercel.app/login`.
- **Google OAuth Inside Embedded WebView**: Google enforces `403 disallowed_useragent` inside Android WebViews. The app detects `accounts.google.com` and opens Chrome Custom Tabs with a clear notice banner. Email/password, magic link, and phone sign-in work directly inside the app; returning a Google OAuth Custom Tab session back into the app seamlessly requires adding `/.well-known/assetlinks.json` (Android App Links) or a native mobile OAuth callback route on production (with your approval).

### Unsupported Without Production Server Changes
- **True Offline Editing & Background Push Notifications**: Requires adding a Web Push / FCM device-token registration endpoint on production and offline sync APIs.
- **Hardware Camera Capture Inside WebView**: Production currently sends header `permissions-policy: camera=(), microphone=(), geolocation=()`, which blocks WebView `getUserMedia`. Users can still upload photos/videos captured with the device camera via the integrated Android Photo Picker.
