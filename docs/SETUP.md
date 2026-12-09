# SETUP — run it locally, deploy it free, wire the database

## 1. Local (2 minutes, no accounts)

```bash
node --version   # need 20+
npm run dev      # http://localhost:3000
npm test         # 18 tests, no network required
```

Pages:

- `/` — landing
- `/tool` — free QR + WhatsApp sheet
- `/app` — Reply Studio, Operator Console, Learn & Monetize (`#studio`, `#operator`, `#learn`)

With no `.env`, leads and short links are stored in `.data/store.json`. That's fine for trying it; it is not durable across redeploys on a serverless host.

## 2. Database (Supabase free tier)

1. Create a project at supabase.com (free).
2. SQL Editor → paste `supabase/schema.sql` → run. It creates `links`, `leads`, `plans`, enables RLS, and adds a read-own-plans policy.
3. Project Settings → API → copy:
   - Project URL → `SUPABASE_URL`
   - `anon` public key → `SUPABASE_ANON_KEY` (safe to expose; used by the browser for magic links)
   - `service_role` key → `SUPABASE_SERVICE_ROLE_KEY` (**server only, never expose**)

> The connector-managed sandbox project already exists and is healthy. It uses prefixed tables (`re_links`, `re_leads`, `re_plans`) to avoid a name clash with another app in the same database. That's what `SUPABASE_TABLE_PREFIX=re_` is for. For a fresh project, leave the variable unset.

## 3. Deploy (Vercel free tier)

1. Push the branch, then in Vercel: **Add New → Project → import this repo**.
2. Framework preset: **Other**. Build command: leave empty. Output directory: leave empty. Vercel serves `public/` statically and `api/index.js` as a function.
3. Environment variables (Production + Preview):

```
SUPABASE_URL=https://<ref>.supabase.co
SUPABASE_ANON_KEY=<anon key>
SUPABASE_SERVICE_ROLE_KEY=<service key>
PUBLIC_BASE_URL=https://<your-project>.vercel.app
SUPABASE_TABLE_PREFIX=re_        # only for the connector-managed project
```

4. Deploy. Check `/api/health` — it should report `"storage": "supabase"`.

`vercel.json` already rewrites `/api/*` and `/r/*` to the function and adds basic security headers.

## 4. Auth (optional)

Magic-link sign-in uses Supabase Auth. In Supabase → Authentication → URL Configuration:

- **Site URL:** `https://<your-project>.vercel.app`
- **Redirect URLs:** `https://<your-project>.vercel.app/*`, plus `http://localhost:3000/*` for local dev.

The app stays fully usable signed out; signing in only links saved plans to an account.

## 5. Custom domain (optional, ~$12/year)

Vercel → project → Domains → add. Not needed to make money; add it once you have a paying client (a `.vercel.app` URL is fine in the first proposal).

## 6. AI polish (optional)

In `/app` → Reply Studio → **Add AI edit**, paste any OpenAI-compatible chat-completions endpoint and key. The key is stored only in that browser's `localStorage`. Without it, the deterministic rules engine still produces a safe draft.

Do not put a paid AI key in server env until you have paying clients — the free path is good enough to close the first few.

## 7. Sending the starter kit (do this by hand)

Leads are stored, not emailed — there is no mail server in this app on purpose (free tier, no spam risk). Once a day:

1. Supabase → Table editor → `leads` (or `re_leads`) → export CSV.
2. Send a real email from your own address. Subject: `The kit — [their business]`.
3. Attach or link `docs/OUTREACH.md`, `docs/PLAYBOOK.md`, and their generated plan from the Operator Console.
4. Reply to whatever they say within a day. That reply is the actual product demo.

If you prefer automation later, add a Resend/Postmark key and a `/api/kit` route — but not before your first 10 clients.

## 8. Operations checklist

- [ ] `/api/health` says `storage: supabase`
- [ ] Submit a test lead on `/app#learn` and see it in Supabase `leads`
- [ ] Create a short link on `/tool` and confirm `/r/<code>` redirects
- [ ] Run `npm test` after any change to the reply engine
- [ ] Back up `leads` occasionally (`select * from leads` → CSV) — free tier projects can be paused for inactivity

## 8. Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| Health says `local-fallback` | Supabase unreachable from the host, or wrong key | Check the URL/key; the app keeps working but data is local |
| Magic link doesn't arrive | Auth redirect URL not allowed | Add the domain to Supabase redirect URLs |
| `/tool` 404 locally | Running an old process | Restart `npm run dev` (routes are read at startup) |
| QR won't render | Link isn't a Google review URL, or is enormous | Use the `writereview?placeid=` form |
| Reply looks generic | Review text is very short | Add a detail the owner can verify in the "Your business" fields |
