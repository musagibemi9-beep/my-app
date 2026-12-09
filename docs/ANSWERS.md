# ANSWERS — what it solves, whether it works, how it becomes a company

This is the direct answer to three questions, with the evidence and the caveats. Nothing here is a projection dressed up as a fact.

---

## 1. What does it actually solve?

### The business's problem

A local business has reviews it never asked for, can't delete, and doesn't respond to. That has three costs:

| Cost | What it looks like | Evidence |
|---|---|---|
| **Lost customers at the moment of choice** | A prospect reads three reviews, sees one angry 1★ and no reply from the owner, and calls the competitor | 97% read reviews; 65% of consumers who rejected a business did so for a review-related reason *(BrightLocal 2026)* |
| **Invisible to people who won't take the risk** | Under 20 reviews reads as "new, unproven, maybe not real" | 47% of consumers won't use a business with fewer than 20 reviews; 47% of SMBs have fewer than 20 *(BrightLocal SMB Report 2026)* |
| **Owner time and guilt** | The owner knows they should reply; they never do; it accumulates | 89% of consumers expect a reply; only ~51% of owners regularly send one *(same report)* |

### The human problem (yours)

You have a laptop, WiFi and $0. What you don't have is a product, a reputation, or a way to get paid. What you *can* get today is a **credible reason to talk to a business owner** and a **deliverable they can see** — in about 90 minutes of work. That is the real thing this solves first.

### What it deliberately does not solve

- It does not "remove" bad reviews. Nobody can, except Google, and only for policy violations.
- It does not guarantee a star rating. Ratings move because the *mix* of reviews changes, not because anyone controls stars.
- It does not fix bad service. If the real problem is a two-hour wait, the reviews are a symptom — say so, and you'll win trust instead of losing a client in month two.

---

## 2. How is it effective? (the evidence, not the pitch)

### It works, and the effect is causal — not just correlation

The strongest study in this category is **Proserpio & Zervas, "Online Reputation Management: Estimating the Impact of Management Responses on Consumer Reviews"** (*Marketing Science*). They exploited a natural experiment: hotels respond to reviews on TripAdvisor but almost never on Expedia, so the same hotel can be compared against itself.

**Result:** hotels that start responding see **+12% more reviews** and **+0.12 stars** on average. And the mechanism is not "better service":

> Consumers with a poor experience become **less likely to leave a baseless negative review** when they see the business responding. Negative reviews that *are* left become **longer and more substantive** — more useful, less inflammatory.

That is the most defensible sentence you can say to an owner: *"Replying doesn't fake anything. It changes which reviews get written, and it gives the angry ones somewhere to go that isn't the public page."*

### But it only works if you don't overdo it

**Anderson & Han, Cornell (80 hotels, 2016)** found the effect is **curved**, not linear:

- Revenue rises as response rate rises… **only up to about 40%**.
- Beyond ~85%, revenue is **lower than not responding at all**. The authors' explanation: "consumers potentially become annoyed by all the review responses, or the responses crowd out the reviews."
- Responses to **negative** reviews lift ratings more than responses to positive ones; responding to *all* positive reviews can *lower* the average.

**And BrightLocal (2026)**: **50% of consumers say a templated or generic reply makes them less likely to choose a business.**

### What this means for how the product is built

This is why the app now does three specific things, and why my earlier "reply to everything" advice was wrong:

| App behaviour | Evidence it responds to |
|---|---|
| **Reply priority**: 1–2★ = *reply today*; 3★ = *within two days*; 4–5★ = *personal or skip* | Cornell response-curve + negative-reviews-matter-more |
| **Repetition check**: flags a draft whose opener or sign-off is ≥60% similar to something you already posted | The documented failure mode (Cornell 85% ceiling; BrightLocal 50% templated) |
| **Deal calculator**: shows how many extra customers the fee must win, instead of projecting a revenue lift | The "1 star = 5–9% revenue" figure is *hotel* data (Anderson 2012) where buyers have dozens of substitutes; a dentist on one street does not |

### The honest limits of the evidence

- Most of the rigorous work is **hotel data**. Hotels have high substitute-availability and review-driven distribution (TripAdvisor → OTA). A plumber or dentist has less review sensitivity per star, but more sensitivity to *recency* and *reply presence*.
- Effects are **modest per business**: +0.12 stars is small. It matters because ratings barely move, and because it compounds — more reviews, fresher reviews, better mix.
- **Nobody has run a clean RCT on "hiring an agency to reply."** The studies show replying helps. They do not show that *your* $150/month service produces a measurable revenue lift in a specific business. Which is exactly why you sell the fee against **break-even arithmetic**, not against a promised lift.

### The effectiveness claim you should actually make

> "I will get you from 'most reviews unanswered' to 'every complaint answered the same day, in your voice, never copy-pasted' — and I'll show you the count, the rating and the reply-time every month. Whether that turns into more customers is your business's maths, not my promise."

That's a smaller promise than an agency makes and a much harder one to break.

---

## 3. How does it scale into a big company?

Three distinct businesses, in order. Most people stop at the first and assume they've hit a wall.

### Stage 1 — Solo operator: real, but a treadmill

30 clients × $300 = **$9,000/month**, and you are the bottleneck. Published agency churn data is brutal at this size: small-business client accounts have an average life of roughly **8–12 months**, and agencies under 10 employees churn **25–44% a year**. At 30 clients you must replace 2–3 every month just to stay flat.

**This is the true reason "most people tried and failed."** Not the sales — the treadmill.

### Stage 2 — A team: $20k–$40k with margin

- First part-time reply-writer at ~80 delivery hours (~$400–700/month).
- You move from *writing* to *reviewing*: spot-checking, escalating, selling.
- Gross margin stays ~85–91% because the only variable cost is that writer.
- Price climbs with proof: $150 → $250 → $400.

$400 × 50 = **$20,000/month**, ~2 writers, 30–40 hour week. **12–24 months** of consistent outreach. Not a quarter.

### Stage 3 — Multi-location: the actual big-company path

Published per-location bands for local presence work (2026 rate schedules, cross-checked across sources):

| Locations | Per location / month |
|---|---|
| 1–15 | ~$200 |
| 16–50 | ~$150 |
| 51+ | ~$125 |
| Brand-level retainer | ~$3,000–$8,000 / month |

**One 20-location network:** (20 × $150) + $4,000 brand retainer = **$7,000/month from one client** — the same revenue as **47 single-location clients**, won in ~40 hours of selling instead of ~280, on a 12–36 month contract instead of a 9-month average life.

**The category ceiling is proven, not hypothetical:**

- **Birdeye:** $100M ARR on reputation/reviews for multi-location brands, ~$409M valuation, 80k–200k businesses.
- **Podium:** ~$389M revenue, **$3B valuation**, review management for local businesses.

Both sell *per location, to brands with many locations*. Neither got there by signing one dentist at a time.

### The honest path (do not skip steps)

| When | What | Why |
|---|---|---|
| Months 1–3 | 3–5 single-location clients | You need before/after proof before corporate will take a call |
| Month 3 | Pick **one** multi-location vertical | Vertical knowledge shortens the sales cycle |
| Months 4–6 | Paid pilot, 5–10 locations, full rate | The pilot scorecard is the internal case study |
| Months 6–9 | Governance layer: scorecard per address, brand voice, escalation, approval rules | This is what multi-location buyers actually buy — control at a distance |
| Month 9+ | One writer per ~80 delivery hours | Selling faster than you can deliver kills both |

### What would make this fail at scale

- **You stay the only person who can deliver.** Founder dependency is the #1 cause of churn at agencies under 10 people.
- **You sell networks before you can deliver one.** Losing a franchise contract is not like losing a dentist; it's a reference you never get back.
- **You compete on price against $19/month tools.** You are not selling software — the software is free in this repo. You sell judgment, accountability, and the fact that it gets done.
- **You promise removals or star ratings.** Every business that promises this eventually has a client whose profile gets suspended.
- **You ignore delivery quality while chasing logos.** The 40%/85% response curve applies per location. 500 locations × copy-pasted replies is the worst possible product.

---

## 4. What I'd build next (in priority order)

If this were my company and I had to choose where the next 100 hours go:

1. **Google Business Profile API integration** (requires OAuth verification) — pull real reviews automatically per client instead of copy-paste. This is the single biggest reduction in manual work, and the gate to serving 50+ locations.
2. **Per-location scorecard export (PDF/CSV)** — the artefact franchisors actually forward internally.
3. **Agency white-label** — other agencies resell this at $99–$299/month per account. That's the software business sitting underneath the service business, and it's how you get from $40k to $400k without 10× the staff.
4. **Reply-quality scoring against the client's own past replies** — "does this sound like you?" is the objection that kills renewals.
5. **Escalation workflows with a clock** — a 1★ at 11pm is where a franchise contract is won or lost.

Everything above is only worth building *after* the first paying client. Build it in the order the customers ask for it, not the order that's fun.

---

## Sources

- Proserpio & Zervas, *Online Reputation Management: Estimating the Impact of Management Responses on Consumer Reviews*, Marketing Science — +0.12 stars, +12% reviews, mechanism = reviewer selection.
- Anderson & Han, *Hotel Performance Impact of Socially Engaging with Consumers*, Cornell Center for Hospitality Research, 2016 (80 hotels, 5 management firms) — 40% practical ceiling; worse than no response above ~85%.
- Anderson, *The Impact of Social Media on Lodging Performance*, Cornell, 2012 — hotel review-score/revenue elasticity (the origin of "1 star = 5–9% revenue"; hotel-specific).
- BrightLocal, *Local Consumer Review Survey 2026* and *Small Business Marketing Report 2026* — 97% read reviews; 47% review-count shortfall; 89% expect replies vs ~51% of owners; 65% rejection reason; 50% say templated replies deter them.
- Multi-location rate schedules published 2026 (Media Spearhead; Franchise Success Team) — $200/$150/$125 per location bands; $3k–$8k brand retainer.
- Outport Reviews 2026, Nagent/WebFX 2026 — SMB and franchise spend ranges ($100–$400/location; $50–$150 at enterprise scale).
- Focus Digital 2026, First Page Sage 2026, Swydo 2026 — agency churn benchmarks (25.9% annual retainer churn; 8–12 month average life for small clients; 44.3% annual churn for agencies under 10 employees).
- GetLatka / Sacra — Birdeye ~$100M ARR; Podium ~$389M revenue, $3B valuation.
