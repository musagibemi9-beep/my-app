# ARSTARCOM Android — Production Mobile Client

**App:** ARSTARCOM (`com.aistudio.arstarcom.qzxvkm`)
**Backend:** the existing production platform at `https://arstarcom.vercel.app`
**Branch:** `arena/6eea0219-my-app`

This document records what the Android client now does, how it was verified, and
what is still outstanding. It supersedes the parity audit in
`docs/MOBILE_PARITY_AUDIT.md` for everything except the platform feature
inventory, which is still accurate.

---

## 1. Architecture decision: native client, same backend, no new services

| Concern | Decision |
| --- | --- |
| Backend / database | **Unchanged.** The app calls the live production REST surface. No second backend, no local substitute database, no seeded data. |
| Identity | The platform's own OAuth 2.1 server (`/.well-known/oauth-authorization-server`), which is layered over the existing Supabase identity. No separate account store. |
| Native surface | Kotlin + Jetpack Compose. Dashboard, content library, composer, publishing, queue and account screens use real API calls. |
| Web console | Retained for platform-only modules (Design Studio, Brand Brain, CRM inbox, Admin, Integrations), sharing the same deployment over an authenticated WebView. |
| Paid AI dependencies | **None added.** No AI SDK, key or service is bundled; all AI work stays server-side on the existing platform. |

The previous revision was a WebView-only shell. It was functionally complete for
browsing but had no native data access, so this work adds a real client layer on
top of the preserved backend.

## 2. Authentication (verified against production)

Production advertises, and the app implements:

- `response_types_supported: ["code"]`
- `code_challenge_methods_supported: ["S256"]`
- `grant_types_supported: ["authorization_code", "refresh_token"]`
- `token_endpoint_auth_methods_supported: ["none"]` → public client, **no secret on device**
- `registration_endpoint` → RFC 7591 dynamic client registration, once per install

Flow: RFC 8414 discovery → RFC 7591 registration → RFC 7636 S256 PKCE
authorization in Chrome Custom Tabs → redirect captured locally → token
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

## 3. What is native and real

| Screen | Real behaviour |
| --- | --- |
| **Dashboard** | `GET /api/integrations/v1/profile` (+ `/api/preferences` fallback), content, social accounts and calendar for the selected brand. Counts and health are computed from server data only. |
| **Brands** | Brand switcher driven by the profile payload; selection is persisted locally and used for every subsequent request. |
| **Library** | `GET /api/content` (falls back to `/api/integrations/v1/content`), server-side status filters, real failure reasons. |
| **Create & publish** | Draft creation via `POST /api/integrations/v1/drafts`; **Publish now** via `POST /api/publishing/publish-now`; **Retry** via `POST /api/publishing/retry`. The UI renders the server's acknowledgement or error verbatim. |
| **Queue** | `GET`/`POST /api/publishing/queue-settings` (autopilot toggle + cadence) and `POST /api/publishing/queue-next`. |
| **Account** | Granted scopes from the token, re-authorization, sign-out, and a link to the full console. |
| **Share sheet** | `ACTION_SEND` text opens the authenticated Create Studio with the text prefilled. |

### Scope gating instead of fake success

Publishing controls are only enabled when the token actually carries
`brandmind:publish`. When it does not, the screen says so and offers
re-authorization; it never shows a simulated "Published" state. This matters
because the platform's own OpenAPI document states that scheduling and
publishing are not part of the public integrations API — those capabilities are
plan- and scope-gated by the server, and the app respects that boundary.

## 4. Test evidence

Latest green run: `.github/workflows/android-ci.yml` (job *Build, test & package APK*).

```
UNIT totals            65 tests, 0 failed, 0 errors, 10 skipped
LiveUatContractTest    10 tests, 0 failed, 0 errors, 0 skipped
ArstarcomRoutesTest     5 tests, 0 failed
ArstarcomRobolectricTest 3 tests, 0 failed
ArstarcomBackendClientTest 3 tests, 0 failed
SessionManagerTest      7 tests, 0 failed
RepositoryContractTest 17 tests, 0 failed
PkceFlowTest           11 tests, 0 failed
ArstarcomOAuthClientTest 9 tests, 0 failed
```

The 10 skipped entries in the unit total are the live tests, which are skipped by
default (`-PrunLiveContracts=false`) and executed separately in CI.

**Live production contract tests** (run on every push with `-PrunLiveContracts=true`)
assert against the real deployment:

- discovery document is valid and advertises S256, `none` auth and refresh tokens;
- dynamic client registration **is accepted** for the loopback redirect URI;
- a freshly registered client **reaches login/consent** instead of `invalid_client`;
- an unregistered client is rejected without issuing a token;
- a bogus CID/redeemer pair is refused at the token endpoint with a 4xx, no token;
- `/api/integrations/v1/{profile,content,accounts,calendar}` return **401** unauthenticated;
- `/api/publishing/{publish-now,queue-next,retry,queue-settings}` refuse unauthenticated writes;
- a forged bearer token yields **401**, not 500;
- MCP `initialize` is reachable on the transport while protected tools do not succeed unauthenticated, and protected-resource metadata is published;
- `/api/health` answers 200 or 503 with a JSON body.

Artifacts per run: `arstarcom-debug-apk`, `arstarcom-release-apk`,
`android-test-reports`.

## 5. Build reproducibility

The previous revision **could not** build from a fresh clone:

1. `signingConfigs { create("debugConfig") { storeFile = file("${rootDir}/debug.keystore") } }`
   referenced a keystore that was never committed and is ignored by `.gitignore`.
2. `secrets { propertiesFileName = ".env"; defaultPropertiesFileName = ".env.example" }`
   referenced a template that did not exist and was excluded by `.env*` in
   `.gitignore`, so `BuildConfig.ARSTARCOM_BASE_URL` had no source.
3. No CI existed, so nothing proved a build ever succeeded.

Now:

- the base URL resolves from Gradle property → environment variable → optional
  `.env` → the official production default, and is written with
  `buildConfigField`, so **no `local.properties` or `.env` is required**;
- debug builds are signed by AGP's auto-generated debug keystore;
- release builds read signing material from `ARSTARCOM_KEYSTORE_*` environment
  variables and stay buildable (unsigned) when it is absent;
- `.gitignore` excludes keystores, `.env` and build output; `.env.example` is
  committed as documentation;
- CI verifies `./gradlew help` on a clean checkout before compiling.

## 6. Remaining limitations (explicit)

1. **Native parity for platform-only modules.** Design Studio (canvas, PDF
   import, workers), Brand Brain review, CRM inbox and Admin remain web-only.
   They are reached through the in-app console. A native rebuild of these is a
   separate, larger piece of work and needs product sign-off.
2. **Publishing entitlement.** `brandmind:publish` is granted by the platform's
   consent screen according to the user's plan. The app requests the scope, but
   the server decides. Without it, publish/queue controls stay disabled by design.
3. **Push notifications.** No FCM device-token endpoint exists on production, so
   there are no publishing-status push notifications. Adding them requires a
   server-side registration route (a production change, needs approval).
4. **Offline mode.** The client is online-only; there is no offline cache or
   queueing. This is deliberate — offline publishing would be simulated behaviour.
5. **Play Store distribution.** No Play Console account or upload step is
   configured; APKs are produced as CI artifacts and (on tags) GitHub Releases.
6. **Device-level sign-in test.** The full consent round-trip was verified up to
   the production consent screen by the live tests, but not completed with a real
   user account, because no test credentials were provided and creating an
   account on production without approval was avoided. Once credentials exist,
   the round-trip is a two-minute manual check (see §7).

## 7. Manual verification checklist (needs a real account)

1. Install `arstarcom-debug-apk` on a device with Chrome.
2. Tap **Sign in securely** → a Custom Tab opens the ARSTARCOM consent screen.
3. Approve → the tab shows "Authorization received" and closes.
4. The dashboard lists the account's real brands; switch brands and confirm the
   content list changes.
5. Save a draft in **Create & publish** and confirm it appears in the web console
   at `/dashboard/content`.
6. If the account's plan grants `brandmind:publish`, publish an item and confirm
   the status changes in the web console (the app never writes status locally).

## 8. Shared-interface coordination notes

Anything the platform team may want to align on:

- **Redirect URI policy.** Production accepts only HTTPS/localhost. The loopback
  flow works today; if the platform later wants App Links instead,
  `/.well-known/assetlinks.json` plus a verified `https` redirect would let the
  app drop the listener. Both paths are already abstracted behind
  `OAuthEndpoints` + `LoopbackRedirectServer`.
- **Publish/queue scope grants.** The app requests `brandmind:read`,
  `brandmind:drafts`, `brandmind:schedule`, `brandmind:publish`. If the consent
  screen should expose a narrower default for mobile, only
  `ArstarcomNativeViewModel.REQUESTED_SCOPES` changes.
- **Response envelopes.** The parsers tolerate `{data:…}`, `{content:…}`,
  `{accounts:…}`, bare arrays and Supabase-style snake_case rows. A published
  response schema for `/api/content` and `/api/social/accounts` would let these
  tolerances be tightened.
