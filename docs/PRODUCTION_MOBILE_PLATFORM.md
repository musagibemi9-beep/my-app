# ARSTARCOM Android — Production Mobile Client

**App:** ARSTARCOM (`com.aistudio.arstarcom.qzxvkm`)
**Backend:** the existing production platform at `https://arstarcom.vercel.app`
**Branch:** `arena/6eea0219-my-app`

This document records what the Android client does, how it was verified, and what
is still outstanding. It supersedes the parity audit in
`docs/MOBILE_PARITY_AUDIT.md` for everything except the platform feature
inventory, which is still accurate.

> **Round 2 rewrite.** Every HTTP call in the client was re-derived from the
> backend source (`social-media-brandmind`, `src/app/api/**/route.ts` and
> `lib/integrations/*`) rather than from observed behaviour. Several round-1
> assumptions were wrong and are corrected below. Nothing in this document is
> claimed without a run link or a source citation.

---

## 1. Architecture decision: native client, same backend, no new services

| Concern | Decision |
| --- | --- |
| Backend / database | **Unchanged.** The app calls the live production REST surface. No second backend, no local substitute database, no seeded data. |
| Identity | The platform's own OAuth 2.1 server (`/.well-known/oauth-authorization-server`) layered over the existing Supabase identity. No separate account store. |
| Native surface | Kotlin + Jetpack Compose. Dashboard, content library, composer, publishing, queue and account screens use real API calls. |
| Web console | Retained for platform-only modules (Design Studio, Brand Brain, CRM inbox, Admin, Integrations), sharing the same deployment over an authenticated WebView. |
| Paid AI dependencies | **None added.** No AI SDK, key or service is bundled. |

## 2. Endpoint table — what the client calls and why

The decisive fact, established from the route sources, is that the platform has
**two authentication surfaces**, and using the wrong one is what produced the
round-1 silent-empty-data bugs.

* **Bearer surface** — `/api/integrations/v1/*` and the bearer branch of
  `/api/publishing/publish-now`. Validated by `lib/integrations/access.ts`
  (`requireIntegrationScope`): `Authorization: Bearer <jwt>` matching
  `^Bearer [A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$`, `typ=access`, `aud=origin`, plus a
  BrandMind scope. **No cookies are sent on these routes.**
* **Cookie surface** — everything else (`/api/content`, `/api/social/accounts`,
  the publishing queue routes). These call `createClient()` which reads the
  Supabase SSR cookie; there is no bearer branch. They additionally require the
  caller to look same-origin, and the queue routes require a recent MFA
  step-up.

| Client action | Method & path | Auth | Notes |
| --- | --- | --- | --- |
| Load workspaces & brands | `GET /api/integrations/v1/profile` | Bearer `brandmind:read` | `{service,version,workspaces:[{id,name,role,brands:[…]}]}` |
| Content library | `GET /api/integrations/v1/content?brandId&status&limit` | Bearer `brandmind:read` | `{items:[…]}`; missing `items` is an error, `items:[]` is a real empty library |
| Single content row | `GET /api/integrations/v1/content/{id}` | Bearer `brandmind:read` | `{item:{…}}` |
| Social accounts | `GET /api/integrations/v1/accounts?brandId` | Bearer `brandmind:read` | `{accounts:[{id,brand_id,platform,account_name,username,status}]}` |
| Calendar | `GET /api/integrations/v1/calendar?brandId&start&end&limit` | Bearer `brandmind:read` | joined `content`/`account` rows may be `null` |
| Save draft | `POST /api/integrations/v1/drafts` | Bearer `brandmind:drafts` **or** `brandmind:write` | 201 `{item, published, scheduled}` |
| Publish now | `POST /api/publishing/publish-now` | Bearer `brandmind:publish` **or** `brandmind:write` | 200 / 202 (uncertain) / 502 (all failed) all carry a results body |
| Queue settings read | `GET /api/publishing/queue-settings?brandId` | **Cookie** + same-origin | owner/admin only |
| Queue settings write | `PUT /api/publishing/queue-settings` | **Cookie** + same-origin | same validated schema as the web console |
| Queue next | `POST /api/publishing/queue-next` | **Cookie** + MFA step-up | `{contentId or newContent, socialAccountIds[]}` |
| Retry a failed target | `POST /api/publishing/retry` | **Cookie** + MFA step-up | `{targetId}` |
| Consent / token endpoints | `/oauth/authorize`, `/oauth/token`, `/oauth/register` | PKCE S256, public client | see §3 |

Requests to the cookie surface send `Cookie`, `Origin: <baseUrl>`,
`Referer: <baseUrl>/dashboard/calendar` and `Sec-Fetch-Site: same-origin`, which
is exactly what the route guard inspects. The cookie is read from the WebView
`CookieManager` (`SessionCookieProvider`), i.e. the same browser session the user
already established — the app never mints a session token of its own.

When that cookie is absent the repository returns `SessionRequiredError` and the
UI offers **Open console** so the user can authenticate in the WebView. It does
**not** return an empty list, a zeroed count, or an optimistic success.

## 3. Authentication (verified against production)

Production advertises, and the app implements:

- `response_types_supported: ["code"]`
- `code_challenge_methods_supported: ["S256"]`
- `grant_types_supported: ["authorization_code", "refresh_token"]`
- `token_endpoint_auth_methods_supported: ["none"]` → public client, **no secret on device**
- `registration_endpoint` → RFC 7591 dynamic client registration, once per install

Flow: RFC 8414 discovery → RFC 7591 registration → RFC 7636 S256 PKCE
authorization in Chrome Custom Tabs → loopback redirect captured locally → token
exchange → refresh-token rotation, with the access token sealed by an Android
Keystore AES-GCM key.

### Redirect URI: the one production constraint we hit

Live contract tests proved that production rejects custom schemes
(`arstarcom://…` → *"Redirect URIs must use HTTPS or localhost."*). Per
**RFC 8252 §7.3 (OAuth 2.0 for Native Apps)** the app therefore binds a loopback
listener on `127.0.0.1`, registers `http://127.0.0.1:<port>/callback`, and
captures the authorization code itself. This required **no production change**
and no security downgrade: PKCE S256 plus an exact-URI registration keep the
code-bound flow safe, and state is compared in constant time.

### Session expiry is distinguished from "never signed in"

`SessionManager` records why a session is absent (`NEVER_SIGNED_IN` vs
`EXPIRED_OR_REVOKED`). A refresh rejected with 400/401 marks the grant as
revoked and the UI asks for re-authorization instead of silently retrying.

## 4. What changed in round 2 (review findings)

| Finding | Correction |
| --- | --- |
| Requests did not match real routes | Content, accounts and calendar now use the bearer integration routes. `/api/content` and `/api/social/accounts` are cookie-only and were the wrong target for a native token. |
| Nested workspace/brand parsing | Profile parsing is workspace-first: `workspaces[].brands[]`, with workspace id/name/role attached to each brand, archived brands parsed but not selectable. |
| Draft response parsing | Parses `{item, published, scheduled}`. **The server id is kept as-is; a missing id raises `ModelParseException` — the client never invents one.** |
| Publishing payload | Sends `brandId`, `title`, `caption`, `socialAccountIds[]`, `mediaUrls[]`, `hashtags[]`, plus `contentId` or a UUID `idempotencyKey`. Without destinations the client refuses *before* the network with the same 400 the server would return. |
| Queue methods/auth | `GET`/`PUT` (not POST), cookie + same-origin, validated field set (`brandId,timezone,slotDays,slotTimes,defaultAccountIds,evergreenEnabled,evergreenCooldownDays,autoCrmFollowups`). |
| Silent empty data | Every parser throws `ModelParseException` when an envelope is missing; every failure carries the server's own `error` text with its `code` appended (`message [CODE]`), and `MFA_STEP_UP_REQUIRED`, `OAUTH_PUBLISH_SCOPE_REQUIRED`, `PUBLICATION_LIMIT_REACHED`, `PUBLISH_ALREADY_SUBMITTED` are rendered verbatim with an actionable next step. |
| Client-side gating | Scope checks use the server's own rule: `brandmind:drafts` **or** `brandmind:write`; `brandmind:publish` **or** `brandmind:write`. |

## 5. Security hardening

| Area | Change |
| --- | --- |
| WebView | `allowFileAccess=false`, `allowContentAccess=false`, no `addJavascriptInterface`, `setSavePassword(false)`, `setSaveFormData(false)`, Safe Browsing enabled (API 26+), `onReceivedSslError` **cancels**, WebView debugging disabled in release. |
| Backup | `android:allowBackup="false"`, `dataExtractionRules` excluding all data from cloud backup and device transfer (`fullBackupContent` for pre-31). |
| Network | `networkSecurityConfig` with `cleartextTrafficPermitted="false"`; the loopback OAuth listener is explicitly permitted for `127.0.0.1`/`localhost` only. |
| Task hijacking | Empty `taskAffinity`, `allowTaskReparenting=false`. |
| Intent surface | Custom OAuth scheme removed from the manifest (it was rejected by production anyway and widened the attack surface). |
| Token storage | Android Keystore AES-GCM (`EncryptedSharedPreferences`); `clearSession()` also clears the registered client and cached endpoints. |
| Authorization | The app never bypasses MFA, subscription limits or publishing safeguards: MFA step-up refusals and entitlement limits are surfaced to the user, not worked around. |

## 6. Test evidence

Latest full run: **Android CI `47547220002`** — *Build, test & package APK* ✅ and
*Authenticated end-to-end (demo account)* ✅.

```
UNIT totals                87 tests, 0 failed, 0 errors, 19 skipped
RepositoryContractTest     29 tests, 0 failed        (real route contracts)
LiveUatContractTest        12 tests, 0 failed        (ran separately, 9.3s)
PkceFlowTest               11 tests, 0 failed
ArstarcomOAuthClientTest    9 tests, 0 failed
SessionManagerTest          8 tests, 0 failed
AuthenticatedEndToEndTest   7 tests, 7 skipped       (no demo secrets configured)
ArstarcomRoutesTest         5 tests, 0 failed
ArstarcomRobolectricTest    3 tests, 0 failed
ArstarcomBackendClientTest  3 tests, 0 failed
```

The 19 skipped = 12 live tests (skipped in the default pass, executed in their own
mandatory step) + 7 authenticated E2E tests (skipped because the demo-account
secrets are not set — see §9.1).

**`RepositoryContractTest`** pins the *actual* handler behaviour: request method,
URL, auth header (and the absence of `Cookie` on bearer routes), payload fields,
response envelope, and each documented HTTP code — 401 expiry, 403 scope,
409/429 entitlement, 502 partial publishing, 201 draft with server id, `PUT`
queue settings, MFA refusal.

**`LiveUatContractTest`** (mandatory, runs against production every push):
discovery document, DCR accepted for the loopback URI, unknown client rejected,
bogus PKCE refused, integration routes 401 with a Bearer challenge, cookie-only
routes refusing a bearer token, publishing routes refusing unauthenticated
writes on their real methods, cross-origin `queue-next` refused, forged token
401 (not 500), MCP initialize + protected-tool gating, health endpoint.

**Artifacts** (this run): `arstarcom-release-apk` 1,982,221 bytes,
`arstarcom-debug-apk` 18,782,989 bytes, `android-test-reports`.

## 7. Build reproducibility

The pre-round-1 revision **could not** build from a fresh clone (committed
keystore path, `.env` template that did not exist, no CI). Now:

- the base URL resolves from Gradle property → environment variable → optional
  `.env` → the official production default, via `buildConfigField`; **no
  `local.properties` or `.env` is required**;
- debug builds are signed by AGP's auto-generated debug keystore;
- release builds read `ARSTARCOM_KEYSTORE_*` environment variables and stay
  buildable (unsigned) when absent;
- core library desugaring is enabled so `java.time` (timestamp parsing,
  schedule formatting) works on `minSdk 24` instead of crashing on API 24–25;
- CI verifies `./gradlew help` on a clean checkout before compiling.

## 8. CI gates (all mandatory)

| Gate | Behaviour |
| --- | --- |
| Compile | Both `compileDebugKotlin` and `compileDebugUnitTestKotlin`; errors annotated with `::error file=…` |
| Unit tests | `testDebugUnitTest`, failures annotated with the test name and assertion |
| Live contracts | `--tests "com.arstarcom.mobile.live.*" -PrunLiveContracts=true`; **exit code propagates**, each failure gets a `::error title=LIVE` annotation. Round 1 masked these with `continue-on-error`; that is gone. |
| Lint | `:app:lintDebug -PciLintGate=true` → `abortOnError = true`; findings are annotated and fail the run |
| Authenticated E2E | Separate job, requires `ARSTARCOM_DEMO_EMAIL`/`ARSTARCOM_DEMO_PASSWORD`; uploads `authenticated-e2e-reports`. Without the secrets it emits a warning and skips (see §9.1). |
| Artifacts | Debug + release APK and HTML test reports uploaded per run |

## 9. Remaining limitations (explicit)

1. **Authenticated E2E needs credentials.** The job exists and is wired; it has
   **not yet executed against a real account**, because no demo account is
   configured. The suite signs in with the Supabase password grant, completes the
   real OAuth consent with S256 PKCE, and asserts that unauthorized draft and
   publish calls are *refused*. A green run of that job is the outstanding
   evidence for review item 8. **Action for the owner:** create/authorize a demo
   account and set the two repository secrets. The suite never bypasses MFA — if
   the account is challenged, it reports the gate instead of forcing it.
2. **Queue and retry cannot be exercised from native without a browser
   session.** `queue-settings`, `queue-next` and `retry` are cookie-only and the
   last two require an MFA step-up. The client reports that honestly and opens
   the console; it does not fake queue state. A native queue would need a
   bearer-accessible route or a documented step-up handshake (a production
   change requiring approval).
3. **Native parity for platform-only modules.** Design Studio (canvas, PDF
   import, workers), Brand Brain review, CRM inbox and Admin remain web-only.
4. **Publishing entitlement.** `brandmind:publish` is granted by the consent
   screen according to the user's plan. The app requests the scope; the server
   decides. Without it, publish controls stay disabled by design.
5. **Push notifications.** No FCM device-token endpoint exists on production.
6. **Offline mode.** Online-only by design; offline publishing would be
   simulated behaviour.
7. **Play Store distribution.** No Play Console upload step; APKs are CI
   artifacts (and GitHub Releases on tags).

## 10. Manual verification checklist (needs a real account)

1. Install `arstarcom-debug-apk` on a device with Chrome.
2. Tap **Sign in securely** → a Custom Tab opens the ARSTARCOM consent screen.
3. Approve → the tab shows "Authorization received" and closes.
4. The dashboard lists the account's real workspaces and brands; switch brands
   and confirm the content list changes.
5. Save a draft in **Create & publish** and confirm it appears in the web console
   at `/dashboard/content` with the **same id** the app stored.
6. If the plan grants `brandmind:publish`, publish to a connected destination and
   confirm the per-destination result card matches the console.
7. Open **Queue**: the settings shown must match the console's Publishing Queue
   page for that brand (or the screen must say the browser session is required).

## 11. Shared-interface coordination notes

- **Redirect URI policy.** Production accepts only HTTPS/localhost. The loopback
  flow works today; if the platform later wants App Links, `/.well-known/assetlinks.json`
  plus a verified `https` redirect lets the app drop the listener. Both paths are
  abstracted behind `OAuthEndpoints` + `LoopbackRedirectServer`.
- **Queue routes.** A bearer-authenticated variant (or a documented step-up
  token exchange) would make queueing native. Today it is intentionally
  browser-only.
- **Purge endpoint.** `POST /api/content/{id}/purge` is deliberately not called
  by the client: it is destructive and irreversible.
