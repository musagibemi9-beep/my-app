// Reply Studio: policy-safe reply drafting + operator deliverables.
// Pure functions, no network. Used by the browser (via /lib/reply-engine.js)
// and by the API (import). Keep it dependency-free so it runs anywhere.

export const POLICY_RULES = [
  {
    id: "no-gating",
    title: "No review gating",
    detail: "Never ask only happy customers for reviews, and never filter out unhappy ones before they reach Google. Ask everyone, the same way.",
  },
  {
    id: "no-incentive",
    title: "No incentives for reviews",
    detail: "No discounts, freebies, prizes or 'leave 5 stars and get X'. Google allows asking; it does not allow paying or rewarding.",
  },
  {
    id: "no-fake",
    title: "No fake or swapped reviews",
    detail: "Never write a review for a customer, never trade reviews with another business, never post on behalf of staff or family.",
  },
  {
    id: "no-removal-promises",
    title: "No 'guaranteed removal'",
    detail: "You can flag policy-breaking reviews. You cannot promise removal — anyone selling that is either scamming or breaking the rules.",
  },
  {
    id: "privacy",
    title: "Protect private details",
    detail: "In replies, never mention health conditions, treatments, prices, or anything that identifies a customer. Invite them to a private channel instead.",
  },
];

const NEGATIVE_WORDS = ["worst", "terrible", "awful", "rude", "scam", "fraud", "never", "dirty", "slow", "waited",
  "refund", "overpriced", "disappointed", "unprofessional", "disrespectful", "waste", "angry", "furious", "liar",
  "stole", "broken", "cold", "late", "ignored", "cheated"];

const POSITIVE_WORDS = ["great", "excellent", "amazing", "friendly", "helpful", "clean", "fast", "professional",
  "kind", "recommend", "perfect", "lovely", "best", "wonderful", "thank", "happy", "brilliant", "worth", "genuine"];

export function scoreSentiment(text = "") {
  const t = String(text).toLowerCase();
  let score = 0;
  for (const w of NEGATIVE_WORDS) if (t.includes(w)) score -= 1;
  for (const w of POSITIVE_WORDS) if (t.includes(w)) score += 1;
  return score;
}

export function checkPolicy(text = "") {
  const t = String(text).toLowerCase();
  const flags = [];
  if (/5[\s-]?star|five[\s-]?star/.test(t) && /(get|free|discount|win|prize|reward)/.test(t)) flags.push("no-incentive");
  if (/(guarantee|guaranteed).{0,20}(remov|delete)/.test(t)) flags.push("no-removal-promises");
  if (/(only|if you).{0,25}(happy|satisfied).{0,40}(review|rate)/.test(t)) flags.push("no-gating");
  if (/(write|leave).{0,20}review.{0,20}(for you|on your behalf)/.test(t)) flags.push("no-fake");
  if (/@|\+?\d[\d\s-]{8,}/.test(t) && /(patient|client|customer)/.test(t)) flags.push("privacy");
  if (/(diagnos|prescription|treatment|medical record|hiv|pregnan|therapy session)/.test(t)) flags.push("privacy");
  return [...new Set(flags)];
}

// Crude but useful detection of things a reply must never repeat in public.
export function privacyWarnings(text = "") {
  const t = String(text || "");
  const warnings = [];
  if (/\b(hiv|pregnan\w*|cancer|depress\w*|std|tuberculosis|malaria|hiv positive)\b/i.test(t))
    warnings.push("Possible health detail — do NOT mention the condition in the public reply.");
  if (/\b\d{9,}\b/.test(t) && /\b(paid|paid me|charged|price|bill|cash)\b/i.test(t))
    warnings.push("Possible payment/phone detail — keep money talk out of the reply.");
  if (/\b(angry|threatened|police|court|lawyer|sue|refund me)\b/i.test(t))
    warnings.push("Legal language — reply factually, never argue, move it to a private channel.");
  if (/\b(he|she|they)\s+(is|was)\s+(a|an)?\s*(liar|thief|drunk|crazy|stupid)\b/i.test(t))
    warnings.push("Insult in the review — don't echo it; paraphrase neutrally.");
  return warnings;
}

export function classify(review = {}) {
  const rating = Number(review.rating) || 0;
  const sentiment = scoreSentiment(review.text);
  let bucket;
  if (rating >= 4) bucket = "positive";
  else if (rating === 3) bucket = "neutral";
  else bucket = "negative";
  const severity =
    bucket === "negative"
      ? /(scam|fraud|stole|cheat|lawyer|police|sue|health|injur|sick|hospital)/i.test(review.text || "")
        ? "critical"
        : sentiment <= -3
        ? "high"
        : "normal"
      : "normal";
  return { bucket, sentiment, severity };
}

const TONE_OPENERS = {
  warm: {
    positive: ["Thank you so much", "This made our day", "We're genuinely grateful"],
    neutral: ["Thank you for the honest feedback", "We appreciate you taking the time", "Thanks for telling us straight"],
    negative: ["We're sorry — that's not the experience we want anyone to have", "Thank you for telling us, and we're sorry", "We let you down, and we're sorry"],
  },
  formal: {
    positive: ["Thank you for your kind words", "We are grateful for your review", "Thank you for taking the time to share this"],
    neutral: ["Thank you for your feedback", "We appreciate your candid assessment", "Thank you for raising this"],
    negative: ["We sincerely apologise", "Please accept our apologies", "We are sorry to learn of your experience"],
  },
  plain: {
    positive: ["Thanks a lot", "Really appreciate this", "Thanks — this means a lot"],
    neutral: ["Thanks for being straight with us", "Appreciate the feedback", "Thanks for the note"],
    negative: ["We're really sorry", "Sorry about that", "That's on us, and we're sorry"],
  },
};

function pick(list, seed) {
  return list[Math.abs(seed) % list.length];
}

// Extract concrete things worth reflecting back (so the reply isn't generic).
export function extractHighlights(text = "", businessType = "other") {
  const t = String(text);
  const found = [];
  // Only trust names that appear in an explicit acknowledgement pattern.
  // Guessing from capitalised words produces embarrassing replies ("Thanks, Waited").
  const namePatterns = [
    /\b(?:Dr|Doctor|Nurse|Mr|Mrs|Ms|Sister|Brother|Pastor|Sheikh)\.?\s+([A-Z][a-z]{2,15})\b/,
    /\b(?:thanks|thank you|kudos|shout[\s-]?out|credit)\s+(?:to|for)\s+([A-Z][a-z]{2,15})\b/i,
    /\b([A-Z][a-z]{2,15})\s+(?:was|is|really|went|did|helped)\b(?=[^.!?]*\b(?:great|amazing|helpful|kind|professional|excellent|friendly))/,
  ];
  for (const re of namePatterns) {
    const m = t.match(re);
    if (m && m[1]) {
      found.push({ type: "name", value: m[1] });
      break;
    }
  }
  const themes = [
    ["service", /(service|staff|team|friendly|welcoming|helpful|polite)/i],
    ["speed", /(fast|quick|prompt|same day|wait|slow|delay|hours)/i],
    ["quality", /(quality|workmanship|repair|fixed|result|clean|tidy|professional)/i],
    ["value", /(price|pricing|cost|cheap|expensive|affordable|value|overpriced)/i],
    ["atmosphere", /(clean|comfortable|ambience|music|environment|space)/i],
    ["communication", /(explain|communication|update|call|inform|told|reply|respond)/i],
  ];
  const seen = new Set();
  for (const [label, re] of themes) {
    if (re.test(t) && !seen.has(label)) {
      seen.add(label);
      found.push({ type: "theme", value: label });
    }
  }
  return found.slice(0, 4);
}

const THEME_PHRASE = {
  service: "how our team treated you",
  speed: "the waiting time",
  quality: "the quality of the work",
  value: "what you paid for what you got",
  atmosphere: "the space itself",
  communication: "how clearly we explained things",
};

export function draftReply(review = {}, options = {}) {
  const { business = "our business", ownerName = "", tone = "warm", businessType = "other", signature = "" } = options;
  const text = String(review.text || "").trim();
  const reviewer = String(review.author || review.reviewer || "there").trim().split(/\s+/)[0] || "there";
  const { bucket, severity } = classify({ ...review, text });
  const highlights = extractHighlights(text, businessType);
  const seed = (text.length + reviewer.length + (Number(review.rating) || 3)) % 3;
  const opener = pick(TONE_OPENERS[tone]?.[bucket] || TONE_OPENERS.warm[bucket], seed);

  const named = highlights.find((h) => h.type === "name");
  const themes = highlights.filter((h) => h.type === "theme").map((h) => THEME_PHRASE[h.value]).filter(Boolean);
  const thanks = named ? `Please pass our thanks to ${named.value}.` : "";
  const themeLine =
    bucket === "positive"
      ? themes.length
        ? `It's good to hear ${themes.slice(0, 2).join(" and ")} landed well.`
        : ""
      : themes.length
      ? `You mentioned ${themes.slice(0, 2).join(" and ")}${bucket === "negative" ? " — that's fair, and we're fixing it." : " — we're taking that on board."}`
      : bucket === "negative"
      ? "What you described isn't the standard we hold ourselves to, and we're looking into it."
      : "";

  let body;
  if (bucket === "positive") {
    body = `${opener}, ${reviewer}. ${themeLine} ${thanks} Reviews like yours are how neighbours decide to trust ${business}, so it genuinely matters. ${
      signature || (ownerName ? `— ${ownerName}` : `— the ${business} team`)
    }`.replace(/\s+/g, " ").trim();
  } else if (bucket === "neutral") {
    body = `${opener}, ${reviewer}. ${themeLine} We'd like to earn the extra star next time — if you tell us what would have made it a 5, we'll act on it: ${
      options.contact || "[your email or phone]"
    }. ${signature || (ownerName ? `— ${ownerName}, ${business}` : `— the ${business} team`)}`.replace(/\s+/g, " ").trim();
  } else {
    const escalation = severity === "critical";
    body = `${opener}, ${reviewer}. ${themeLine} ${
      escalation
        ? "Because your safety and trust matter more than anything, we've already escalated this to the owner."
        : "We've flagged it with the owner."
    } Please contact us directly at ${options.contact || "[your email or phone]"} so we can make it right — we'd rather solve it properly than trade messages here. ${
      signature || (ownerName ? `— ${ownerName}, ${business}` : `— the ${business} team`)
    }`.replace(/\s+/g, " ").trim();
  }

  const policy = checkPolicy(body);
  if (policy.length) {
    // Never ship a reply that breaks policy; strip risky sentence.
    body = body
      .split(/(?<=\.)\s+/)
      .filter((s) => !checkPolicy(s).length)
      .join(" ");
  }

  return {
    bucket,
    severity,
    reply: body,
    highlights,
    policyFlags: policy,
    wordCount: body.split(/\s+/).filter(Boolean).length,
  };
}

/* ------------------------- operator deliverables ------------------------- */

const REPLY_RATE_ASSUMPTIONS = {
  // Conservative, sourced from published 2025–2026 benchmarks for owner-led,
  // small-volume, personalised outreach (not mass blasting).
  positiveReplyRate: 0.06, // 6% of contacted businesses reply with interest
  contactToCall: 0.6,      // 60% of interested owners take a call
  callToPaying: 0.35,      // 35% of calls become paying clients at $100–$250/mo
};

export function buildOutreachPlan(input = {}) {
  const city = String(input.city || "your city").trim();
  const niche = String(input.niche || "service businesses").trim();
  const perDay = Math.max(3, Math.min(30, Number(input.perDay) || 8));
  const avgPrice = Math.max(20, Math.min(1000, Number(input.avgPrice) || 150));
  const goal = Math.max(500, Math.min(20000, Number(input.goal) || 2000));
  const targetClients = Math.ceil(goal / avgPrice);
  const daysToGoal =
    targetClients / (perDay * REPLY_RATE_ASSUMPTIONS.positiveReplyRate * REPLY_RATE_ASSUMPTIONS.contactToCall * REPLY_RATE_ASSUMPTIONS.callToPaying);

  const proofEmail = `Subject: ${city} — 3 unanswered reviews on {{business_name}}'s Google listing

Hi {{owner_name}},

I looked at {{business_name}}'s Google listing this morning ({{review_count}} reviews, {{rating}}★). Three reviews have no reply from you — including one 1-star from {{month}} that's still on page one.

I'm not selling ads. I answer every 1-2 star review the same day, every 3 star within two days, and thank happy customers personally — never with a template — and I run a quiet QR + WhatsApp request at your counter so the review count grows without anyone nagging customers.

First week is free. If the replies look right on Monday, we go monthly. If not, you owe nothing.

Want me to start with the three unanswered ones? Just reply "yes".

${input.ownerName || "— Your name"}
${input.phone || "{{your phone / WhatsApp}}"}`;

  const whatsappFollowUp = `Hi {{owner_name}}, it's ${input.ownerName || "[your name]"} — I replied to the 3 unanswered reviews on ${niche === "your niche" ? "your Google listing" : `{{business_name}}'s Google listing`} so you can see the style. Have a 6-minute look? If you like it, I'll keep going at ${fmtMoney(avgPrice)}/month. If not, no hard feelings and you keep the replies.`;

  const qrSheetCopy = {
    headline: "Happy with your visit? Leave us an honest review.",
    subline: "Scan with your phone camera → tap the Google link. Takes 30 seconds.",
    thankYou: String(input.thanks || "Thank you — the whole team reads these."),
  };

  const pricing = [
    { name: "Starter", price: Math.round(avgPrice * 0.65), includes: ["Every 1-2★ answered same day", "3★ within two days, varied personal replies", "Monthly review report", "QR sheet + WhatsApp message refresh"] },
    { name: "Growth", price: avgPrice, includes: ["Starter + review request system at the counter", "Negative-review escalation within 1 hour", "Weekly WhatsApp summary", "Competitor review snapshot"] },
    { name: "Local Pro", price: Math.round(avgPrice * 1.8), includes: ["Growth + Google Business Profile posts (4/mo)", "Photo refresh", "WhatsApp upsell script for the owner", "Quarterly local search report"] },
  ];

  const steps = [
    {
      n: 1,
      title: "Pick 20 targets you can walk to",
      detail: `Search Google Maps for "${niche} in ${city}". Keep the ones with a 3.5–4.6 rating and 5+ unanswered reviews — they have pain they can feel. Ignore anyone already at 4.9★ with 300 reviews; they don't need you.`,
      time: "45 minutes",
    },
    {
      n: 2,
      title: "Build proof for 5 of them, free",
      detail: "Use the Reply Studio on their 3 oldest unanswered reviews (including the angry one). Save each as a PDF/WhatsApp screenshot. You now have something better than a pitch: a finished sample.",
      time: "1 hour",
    },
    {
      n: 3,
      title: "Contact them like a human, not a bot",
      detail: `Walk in, call, or send the WhatsApp template. Lead with the observation ("three reviews have no reply"), not your offer. ${REPLY_RATE_ASSUMPTIONS.positiveReplyRate * 100}% positive reply on ${perDay} contacts/day is the realistic planning number.`,
      time: `${perDay} contacts/day`,
    },
    {
      n: 4,
      title: "Sell the first month as free, then convert",
      detail: "Do the replies for 7 days free. On day 8 show the before/after and ask for month 1. First price should be uncomfortable for you but easy for them — $100–$150 in most cities; more in wealthier ones.",
      time: "day 8",
    },
    {
      n: 5,
      title: "Raise price with proof, add services",
      detail: "After 2 months with visible results, move the client to Growth, then add Google posts/photos (Local Pro). Price increases follow proof, never the calendar.",
      time: "month 3+",
    },
  ];

  const milestones = [];
  const tiers = [
    { m: 1, price: avgPrice, label: "offer proven once; start repeating it" },
    { m: 3, price: avgPrice * 1.4, label: "price rises on visible results; referrals begin" },
    { m: 6, price: avgPrice * 1.8, label: "add GBP posts to justify the higher tier" },
    { m: 12, price: avgPrice * 2.2, label: "first reply-writer hired; capacity stops limiting you" },
  ];
  for (const t of tiers) {
    const clients = Math.ceil(goal / t.price);
    milestones.push({ month: t.m, pricePerClient: Math.round(t.price), clientsNeeded: clients, revenue: clients * Math.round(t.price), note: t.label });
  }

  return {
    targetClients,
    estimatedDays: Math.ceil(daysToGoal),
    assumptions: REPLY_RATE_ASSUMPTIONS,
    proofEmail,
    whatsappFollowUp,
    qrSheetCopy,
    pricing,
    steps,
    milestones,
    goal,
    avgPrice,
    city,
    niche,
  };
}

export function fmtMoney(n) {
  return "$" + Number(n).toLocaleString("en-US");
}

/* ======================= reply strategy (evidence-based) ======================= */
// Evidence driving this section:
//  - Proserpio & Zervas (Marketing Science): once a business starts responding,
//    it receives ~12% more reviews and its rating rises ~0.12 stars.
//  - Anderson & Han (Cornell 2016): responses help only up to ~40% response
//    rate; past ~85% responses (identical, carpet-bombed) revenue is LOWER than
//    not responding at all.
//  - BrightLocal 2026: 50% of consumers say a templated/generic reply makes them
//    less likely to choose a business.
// So: prioritise negative/neutral, be substantive, and never post the same reply twice.

const CRITICAL_PATTERNS = /(scam|fraud|stole|cheat|lawyer|police|sue|court|health|injur|sick|hospital|discriminat|assault|harass|child|food poison)/i;

export function replyPriority(review = {}) {
  const rating = Number(review.rating) || 0;
  const text = String(review.text || "");
  const ageDays = Number(review.ageDays);
  if (rating <= 2 || CRITICAL_PATTERNS.test(text)) {
    return {
      level: "must",
      label: "Reply today",
      why:
        rating <= 2
          ? "1–2★ reviews are the ones prospective customers actually read, and a fast substantive reply is the single highest-value thing you can do. Target: same day."
          : "This review contains legal, safety or health language. Reply factually, never argue, and move the conversation to a private channel.",
    };
  }
  if (rating === 3 || (rating === 4 && /but|however|wait|price|slow|rude|dirty/i.test(text))) {
    return {
      level: "should",
      label: "Reply within 2 days",
      why: "3★ and mixed 4★ reviews are undecided buyers. A specific, non-defensive reply often converts the reader even when it doesn't convert the reviewer.",
    };
  }
  if (Number.isFinite(ageDays) && ageDays > 120) {
    return {
      level: "optional",
      label: "Reply — or skip",
      why: "Old, positive review. A personal thank-you is fine, but a wall of near-identical 5★ replies reads as automated and can hurt you more than silence.",
    };
  }
  return {
    level: "optional",
    label: "Short personal thank-you",
    why: "Positive review. Keep these genuinely varied — evidence shows identical, carpet-bombed responses reduce revenue compared with not responding.",
  };
}

// Trigram similarity — used to stop you posting the same reply twice.
export function similarity(a = "", b = "") {
  const norm = (t) =>
    String(t)
      .toLowerCase()
      .replace(/[^a-z0-9\s']/g, " ")
      .replace(/\s+/g, " ")
      .trim();
  const grams = (t) => {
    const s = norm(t);
    const out = new Set();
    for (let i = 0; i < s.length - 2; i++) out.add(s.slice(i, i + 3));
    return out;
  };
  const A = grams(a);
  const B = grams(b);
  if (!A.size || !B.size) return 0;
  let inter = 0;
  for (const g of A) if (B.has(g)) inter++;
  return inter / (A.size + B.size - inter);
}

export function repetitionCheck(draft, previous = [], threshold = 0.6) {
  const parts = (t) => {
    const words = String(t).trim().split(/\s+/).filter(Boolean);
    return {
      full: t,
      opener: words.slice(0, 12).join(" "),
      closer: words.slice(-10).join(" "),
    };
  };
  const d = parts(draft);

  let worst = { score: 0, index: -1, part: "full" };
  previous.forEach((p, i) => {
    const q = parts(p);
    const full = similarity(d.full, q.full);
    const opener = similarity(d.opener, q.opener);
    const closer = similarity(d.closer, q.closer);
    const top = Math.max(full, opener, closer);
    const part = top === opener ? "opening" : top === closer ? "sign-off" : "whole reply";
    if (top > worst.score) worst = { score: top, index: i, part };
  });

  const pct = Math.round(worst.score * 100);
  const tooSimilar = worst.score >= threshold;
  return {
    score: Number(worst.score.toFixed(2)),
    tooSimilar,
    against: worst.index,
    part: worst.part,
    message: tooSimilar
      ? `The ${worst.part} of this draft is ${pct}% similar to a reply you already posted. Identical openers and sign-offs are the documented failure mode — Cornell (2016) found revenues drop once responses pass ~85% because they read as automated, and half of consumers say a templated reply makes them less likely to choose the business. Change the opening and one concrete detail.`
      : `Different enough from your recent replies (closest: ${pct}% on the ${worst.part}).`,
  };
}

/* ============================ the deal math ============================ */

// What the fee has to be worth. Deliberately conservative and honest:
// we do NOT project a revenue number from a rating study. We compute the
// number of extra customers the business must win for the fee to pay for
// itself, then show the documented levers that affect that.
export function dealMath(input = {}) {
  const fee = Math.max(20, Math.min(2000, Number(input.fee) || 150));
  const avgSale = Math.max(1, Number(input.avgSale) || 40);
  const monthlyCustomers = Math.max(1, Number(input.monthlyCustomers) || 100);
  const rating = Math.max(1, Math.min(5, Number(input.rating) || 4.2));
  const reviewCount = Math.max(0, Number(input.reviewCount) || 0);
  const replyRate = Math.max(0, Math.min(1, Number(input.replyRate ?? 0.5)));

  const monthlyRevenue = avgSale * monthlyCustomers;
  const breakEvenCustomers = fee / avgSale;            // per month
  const breakEvenYear = breakEvenCustomers * 12;
  const breakEvenPct = (breakEvenCustomers / monthlyCustomers) * 100;

  const levers = [
    {
      id: "count",
      title: "Review count crosses the credibility line",
      status: reviewCount >= 20 ? "already" : "missing",
      detail:
        reviewCount >= 20
          ? `At ${reviewCount} reviews, the "too few reviews" objection is behind them.`
          : `Only ${reviewCount} reviews. 47% of consumers will not use a business with fewer than 20 reviews — this is a step change, not a percentage.`,
    },
    {
      id: "reply",
      title: "Owner replies to reviews",
      status: replyRate >= 0.9 ? "already" : "missing",
      detail:
        replyRate >= 0.9
          ? "Responding consistently — the rating and review-volume gains are already being captured."
          : `Reply rate ~${Math.round(replyRate * 100)}%. 42% of consumers are unlikely to use a business that never replies, and simply starting to respond tends to add ~0.12 stars and ~12% more reviews (Proserpio & Zervas).`,
    },
    {
      id: "fresh",
      title: "Reviews are recent",
      status: "check",
      detail: "Consumers filter by recency. A steady trickle beats a burst six months ago — the counter QR + WhatsApp request is what fixes this.",
    },
  ];

  const verdict =
    breakEvenPct <= 2
      ? "Easy to justify: the fee is a rounding error on monthly revenue."
      : breakEvenPct <= 6
      ? "Defensible: a handful of extra customers a month covers it."
      : "Hard to justify at this price. Either the fee is too high for their size, or you're selling the wrong tier.";

  return {
    fee,
    avgSale,
    monthlyCustomers,
    monthlyRevenue,
    breakEvenCustomers: Number(breakEvenCustomers.toFixed(2)),
    breakEvenYear: Math.ceil(breakEvenYear),
    breakEvenPct: Number(breakEvenPct.toFixed(2)),
    levers,
    verdict,
  };
}

/* ========================= multi-location (the scale) ========================= */

// Published market bands for per-location local presence work:
//   1–15 locations  ~$200/location/mo
//   16–50 locations ~$150/location/mo
//   51+ locations   ~$125/location/mo
// Mid-market agencies also charge a brand-level retainer of roughly $3k–$8k/mo.
// Source: multi-location agency rate schedules published 2026 (Media Spearhead,
// Franchise Success Team), cross-checked against Outport Reviews per-location
// ranges ($100–$400) and enterprise bands ($50–$150).
export function multiLocationPlan(input = {}) {
  const locations = Math.max(1, Math.min(2000, Number(input.locations) || 10));
  const repliesPerLocation = Math.max(1, Math.min(200, Number(input.reviewsPerLocation) || 8));
  const brandRetainer = Boolean(input.brandRetainer);
  const smbPrice = Math.max(20, Number(input.smbPrice) || 150);
  const hoursPerLocation = 0.5;                  // setup + monthly review work
  const capacityHoursPerWriter = 80;             // part-time contractor, per month

  const band =
    locations <= 15
      ? { name: "1–15 locations", perLocation: 200 }
      : locations <= 50
      ? { name: "16–50 locations", perLocation: 150 }
      : { name: "51+ locations", perLocation: 125 };

  const locationRevenue = locations * band.perLocation;
  const retainer = brandRetainer ? (locations <= 15 ? 3000 : locations <= 50 ? 4000 : 6000) : 0;
  const mrr = locationRevenue + retainer;
  const repliesPerMonth = locations * repliesPerLocation;
  const hoursPerMonth = locations * hoursPerLocation + 6; // + reporting/brand layer
  const writersNeeded = Math.max(1, Math.ceil(hoursPerMonth / capacityHoursPerWriter));
  const contractorCost = writersNeeded * 600; // assumption: $600/mo per part-time writer
  const grossMargin = mrr > 0 ? ((mrr - contractorCost) / mrr) * 100 : 0;

  // Compare with the same revenue earned one SMB at a time.
  const smbClientsEquivalent = Math.ceil(mrr / smbPrice);
  const smbSalesHours = smbClientsEquivalent * 6; // ~6h to find + close one SMB
  const enterpriseSalesHours = 40;                // one multi-location deal ≈ a week of work

  return {
    locations,
    band: band.name,
    perLocation: band.perLocation,
    locationRevenue,
    brandRetainer: retainer,
    mrr,
    annual: mrr * 12,
    repliesPerMonth,
    hoursPerMonth: Number(hoursPerMonth.toFixed(1)),
    writersNeeded,
    contractorCost,
    grossMargin: Number(grossMargin.toFixed(1)),
    smbClientsEquivalent,
    smbSalesHours,
    enterpriseSalesHours,
    salesEffortSaving: smbSalesHours - enterpriseSalesHours,
    notes: [
      `One ${locations}-location deal bills ${fmtMoney(mrr)}/mo — the same revenue as ${smbClientsEquivalent} single-location clients at ${fmtMoney(smbPrice)}.`,
      `Sales effort: ~${enterpriseSalesHours}h for the one deal vs ~${smbSalesHours}h to win ${smbClientsEquivalent} separate SMBs. That is the whole argument for going upmarket.`,
      `Churn maths: small-business accounts in agencies churn fastest (published agency data: ~8–12 months average life for small clients, 25–44% annual churn). Multi-location contracts are typically 12–36 months, so one franchise deal can be worth 3–5 SMB lifetimes.`,
      `Delivery: ${repliesPerMonth} replies/month across ${locations} locations. At ~${capacityHoursPerWriter}h per writer you need ${writersNeeded} part-timer(s); contractor cost is the only real variable cost, so gross margin stays ~${grossMargin.toFixed(0)}%.`,
    ],
  };
}
