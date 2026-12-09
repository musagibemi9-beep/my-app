# ARSTARCOM / Review Engine

This repository contains the **Review Engine** — a complete, $0-start local reputation business in a box — plus the original ARSTARCOM Android client it grew next to.

> **Short on time?** [`docs/ANSWERS.md`](docs/ANSWERS.md) answers the three real questions: what it solves, whether the research says it works (and where it stops working), and how it scales into a real company.
>
> **Want to see it first?** [`docs/WALKTHROUGH.md`](docs/WALKTHROUGH.md) has real screenshots of every screen and explains exactly what each one does. No reading required.
>
> **Start here if you're the operator:** open [`docs/PLAYBOOK.md`](docs/PLAYBOOK.md). It is the 30-day plan, the pricing, the outreach scripts, and the honest math from $0 to $20,000/month.

---

## What's in the box

| Piece | Route | What it does |
|---|---|---|
| **Landing page** | `/` | The offer, the sourced market numbers, the price ladder, and the "straight answers" FAQ. |
| **Free QR tool** | `/tool` | Paste a Google review link → printable A5 counter sheet with QR + a customer-sent WhatsApp message. Free, no signup — this is the lead magnet. |
| **Reply Studio** | `/app` → Reply Studio | Paste any review → a specific, policy-safe, non-defensive reply. Flags policy risk (gating, incentives, removal promises) and privacy risk (health, payment, legal). |
| **Operator Console** | `/app` → Operator Console | City + niche → client target, realistic timeline, pricing menu, cold email, WhatsApp follow-up, counter script, path to $20k, weekly scoreboard. |
| **Multi-Location** | `/app` → Multi-Location | The scale path: per-location pricing bands, why one 20-location network beats 47 single clients, franchisor pitch, when to make the move. |
| **Learn & Monetize** | `/app` → Learn & Monetize | Evidence correction (reply curve, repetition), deal calculator, 14-day path, sourced market data, $0 stack, skills ladder, ethics. |
| **Short links** | `/r/:code` | Turns long Google review URLs into clean, scannable links (fallback storage keeps it working with no database). |
| **API** | `/api/*` | `health`, `config`, `tools/shorten`, `leads`, `reply`, `plans`. |

Everything runs on **zero paid dependencies**: Node 22 standard library only. Storage degrades gracefully: Supabase → local JSON → in-memory.

## Run it locally

```bash
npm run dev        # http://localhost:3000
npm test           # 18 tests: reply engine + API (no network needed)
```

Optional `.env` (already used by the sandbox, never committed):

```
SUPABASE_URL=https://<project>.supabase.co
SUPABASE_ANON_KEY=...
SUPABASE_SERVICE_ROLE_KEY=...
PUBLIC_BASE_URL=https://your-domain.com
```

With no Supabase keys the app still works — it stores leads and short links in `.data/store.json`.

## Deploy free

- **Vercel:** import this repo. `vercel.json` already rewrites `/api/*` and `/r/*` to the serverless function and serves `public/` statically. Add the three env vars above in project settings.
- **Supabase:** run `supabase/schema.sql` (or create the same tables) once. The live sandbox project uses a `re_` prefix, which is why `SUPABASE_TABLE_PREFIX` exists; set it to `re_` for that project, leave it empty for a fresh one.

## API contract

```http
GET  /api/health              -> { ok, storage, auth, leads }
GET  /api/config              -> { supabaseUrl, supabaseAnonKey, authEnabled }
POST /api/tools/shorten       { url }                  -> { slug, short }
GET  /r/:slug                 -> 302 to the saved URL
POST /api/leads               { email, phone?, business?, source? } -> 201
POST /api/reply               { review, options }      -> { reply, bucket, severity, policyFlags, highlights, wordCount }
POST /api/plans               { inputs, result, business } -> 201
GET  /api/plans               (Bearer token)           -> { plans }
```

`POST /api/reply` is a pure function of the review — no account, no key, no model call required. An optional AI polish step can be configured in the browser (any OpenAI-compatible endpoint).

## Honesty notes

- The numbers on the landing page are sourced and dated in the footer and in `docs/EVIDENCE.md`.
- The reply engine is deterministic rules, not a language model. It will not write poetry; it will write something safe you can edit in 20 seconds. That is the product: **judgment plus speed, not magic**.
- Nothing here promises review removal, review gating, or incentives. Those get client profiles suspended and end businesses.

## Repository layout

```
api/index.js            serverless + local API handler
server.js               zero-dependency local server
lib/                    http helpers, storage, auth, env loader
public/                 landing, tool, app (all static, CSP-safe)
test/                   node:test suites (18 tests)
supabase/schema.sql     tables + RLS for a fresh project
docs/                   PLAYBOOK, EVIDENCE, SETUP, CURRICULUM
app/ etc.               original ARSTARCOM Android client (unchanged)
```

---

## The original ARSTARCOM Android client

The repository still contains the native Kotlin/Jetpack Compose client for the live ARSTARCOM SaaS platform (`https://arstarcom.vercel.app`). See [`docs/MOBILE_PARITY_AUDIT.md`](docs/MOBILE_PARITY_AUDIT.md) for its feature inventory and support matrix. Build with `gradle :app:assembleDebug` (JDK 21, Android SDK 36); tests with `gradle :app:testDebugUnitTest`.
