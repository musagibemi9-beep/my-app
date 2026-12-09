# What it looks like, and exactly what it does

Every image below is a real screenshot of the running app (headless Chromium, 1280px desktop / 390px mobile), not a mockup. All of them are in [`docs/screenshots/`](screenshots/).

---

## 1. The front door — `/`

![Landing hero](screenshots/02-landing-hero.png)

**What it does:** states the offer in one sentence, proves it with four sourced statistics, and gives exactly two actions. The whole page below this is the market case, the money math, three price tiers, and an FAQ that answers the objections an owner will raise.

**Who it's for:** a business owner who found you (or an operator deciding whether to trust the playbook).

---

## 2. The free tool — `/tool`

![Free QR tool](screenshots/03-free-qr-tool-full.png)

**What it does, step by step:**

1. Type the business name and paste a Google review link (`g.page/r/…`, `maps.app.goo.gl/…`, or `writereview?placeid=…`).
2. The app renders a **printable counter sheet** live on the right — brand name, one honest ask, QR code, thank-you line.
3. It creates a **short link** (`/r/abc1234`) so the QR is small enough to scan and printable at any size.
4. It generates a **WhatsApp message by business type** — the customer copies it and sends it *himself*. You never bulk-message customers, which is what gets profiles filtered.
5. **Download QR (SVG)** for print work, or **Print / Save PDF** for the sheet.

![Tool preview](screenshots/04-free-qr-tool-preview.png)

**Why it is built this way:** it asks for an *honest* review, never "leave us 5 stars". Review gating and incentives are Google policy violations that can suspend a client's profile — the tool refuses to help you do it. That's not a moral footnote; it's why the thing is safe to put your name on.

**What the business actually receives in print:**

![Printable sheet](screenshots/14-printable-review-sheet.png)

That is the free asset you hand over in a walk-in. It costs $0 and it's the reason the conversation starts.

---

## 3. Reply Studio — `/app`

Paste any review, get a reply you can post in 20 seconds.

![Reply studio negative](screenshots/05-reply-studio-negative.png)

**What it actually does with that 2★ review:**

- Reads the rating and text and classifies the review (positive / neutral / negative, plus a "critical" flag when there are legal or health signals).
- Pulls out the concrete things the customer mentioned — here, **waiting time** — and reflects them back, so the reply isn't a template.
- Apologises **once**, names the thing, says what happens next, and moves money/medical/legal talk to a private channel.
- Signs off with the owner's name, not "the team".
- Then **checks its own output** against the five policy rules and strips any sentence that breaks them.

**The review is self-verifying.** The Studio also warns you before you do something expensive:

![Warnings and policy](screenshots/06-reply-studio-warnings.png)

- Health/payment/legal detail in the review → warning not to repeat it publicly
- Negative review → reminder that speed matters (a fast reply is far more likely to be revised upward)
- The five policy rules, always visible with a one-line explanation each
- A short, honest list of when a review is genuinely removable — and the instruction to reply well instead when it isn't

A happy 5★ gets a different reply, not the same one with the words swapped:

![Positive reply](screenshots/07-reply-studio-positive.png)

> "This made our day, John. It's good to hear the service and the quality of the work landed well. **Please pass our thanks to Nakato.** Reviews like yours are how neighbours decide to trust Nakato Dental, so it genuinely matters."

**Edit it like a human** is a first-class step, not an afterthought: swap one phrase for something only your team would say. That one sentence is the difference between a reply and an obvious template — and 50% of consumers say a generic reply makes them *less* likely to choose a business.

---

## 4. Operator Console — `/app#operator`

The part that turns replies into income. You fill in five fields once.

![Operator KPIs and steps](screenshots/09-operator-kpis-steps.png)

**What it produces from "Kampala / dental clinics / 8 contacts a day / $150 / $2,000 goal":**

- **14 clients needed**, **~139 realistic days** of outreach at a 6% positive-reply assumption, and **$2,100** at that price — the plan never promises a number it can't back with arithmetic.
- **Five concrete steps** with time estimates: find 20 targets you can walk to → build free proof for 5 → contact 8/day → free 7-day trial → raise price on proof.
- **A three-tier price menu** ($98 / $150 / $270 here) where the middle tier is highlighted, because the cheap tier exists to make the middle obvious.

**Copy-paste outreach that names the market:**

![Outreach copy](screenshots/10-operator-pricing-outreach.png)

The cold email opens with an observation the owner can verify in ten seconds — *"Kampala — 3 unanswered reviews on {{business_name}}'s Google listing"* — not an introduction of you. There are three tabs: cold email, WhatsApp follow-up, counter QR copy. Each has a copy button.

**And the path to $20k, stated plainly:**

![Milestones](screenshots/11-operator-milestones.png)

Price × clients, month by month, with what has to change at each stage. No "passive income" language.

**Also in this tab:** a weekly scoreboard (contacted / replied / paying) that computes your reply rate, your contact→client rate, and tells you the next number to hit. If reply rate is under 5%, the note tells you to fix the first sentence rather than send more email.

---

## 5. Learn & Monetize — `/app#learn`

![Learn tab](screenshots/12-learn-top.png)

**The 14-day path to a first paying client**, with hours attached to each step, followed by:

![Market data](screenshots/13-learn-market-data.png)

- **What the market pays** (with sources), **the demand in numbers**, and **why most people fail** — including the uncomfortable one: they buy tools first and talk to customers never.
- The **$0 stack**: everything free until a client's first payment; the paid items listed with the rule "spend only from a client's first payment".
- The **skills ladder** (week 1 → month 6+) — the transferable skill is clarity, not software.
- **Ethics & legality** in plain language, so a client request to fake reviews doesn't end your business.
- A starter-kit capture form.

---

## 6. On a phone (this is how most owners will see it)

<table>
<tr>
<td><img src="screenshots/15-mobile-landing.png" width="260" alt="Mobile landing"></td>
<td><img src="screenshots/16-mobile-tool.png" width="260" alt="Mobile tool"></td>
<td><img src="screenshots/17-mobile-app.png" width="260" alt="Mobile reply studio"></td>
</tr>
</table>

Everything is single-column, the tab bar scrolls horizontally, and the primary action stays above the fold. The operator console works the same way:

![Mobile operator](screenshots/18-mobile-operator.png)

---

## 7. What happens under the hood (for the record)

| Action on screen | What the server does |
|---|---|
| Paste a long Google link | `POST /api/tools/shorten` → creates a 7-char slug, returns `/r/<slug>` |
| Someone scans the QR | `GET /r/<slug>` → `302` to the real Google URL (no tracking, no interstitial) |
| Click **Draft reply** | Runs `draftReply()` in the browser — **no network, no API key, no model call** |
| Save a plan | `POST /api/plans` → Supabase (falls back to local JSON if the DB is unreachable) |
| Submit the starter-kit form | `POST /api/leads` → Supabase `re_leads` |
| `/api/health` | Reports `storage: "supabase"` or `"local-fallback"` so you always know where data is going |

The reply engine is deterministic rules — not a language model. That is deliberate: it produces something *safe* you can edit in 20 seconds, it works offline, and it costs nothing per reply. An optional AI polish step exists (any OpenAI-compatible endpoint), but the product you sell is judgment plus speed, not magic.

---

## The one-minute version

1. **`/tool`** — give a business a free QR sheet + WhatsApp message. That's the door opener.
2. **`/app` → Reply Studio** — paste their unanswered reviews, hand them the drafts. That's the proof.
3. **`/app` → Operator Console** — 8 contacts a day, a free week, then $150/month. That's the business.
4. **`/app` → Learn** — the order to do it in, and the numbers to sanity-check yourself.

If you only look at one thing: open `/tool`, type a business you know, and look at the sheet it produces. That sheet is the whole business in a single image.
