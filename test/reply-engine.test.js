import test from "node:test";
import assert from "node:assert/strict";
import {
  draftReply,
  classify,
  checkPolicy,
  privacyWarnings,
  buildOutreachPlan,
  POLICY_RULES,
  replyPriority,
  similarity,
  repetitionCheck,
  dealMath,
  multiLocationPlan,
} from "../public/lib/reply-engine.js";

test("classifies by rating", () => {
  assert.equal(classify({ rating: 5, text: "great" }).bucket, "positive");
  assert.equal(classify({ rating: 3, text: "fine" }).bucket, "neutral");
  assert.equal(classify({ rating: 1, text: "bad" }).bucket, "negative");
});

test("flags critical negatives", () => {
  const c = classify({ rating: 1, text: "This is a scam, I will sue you" });
  assert.equal(c.severity, "critical");
});

test("negative reply is specific, apologetic and includes contact", () => {
  const out = draftReply(
    { rating: 2, author: "Brenda K", text: "Waited 90 minutes and the staff were rude." },
    { business: "Nakato Dental", contact: "hello@nakato.co" },
  );
  assert.equal(out.bucket, "negative");
  assert.match(out.reply, /sorry/i);
  assert.match(out.reply, /Brenda/);
  assert.match(out.reply, /hello@nakato\.co/);
  assert.match(out.reply, /wait/i);
  assert.ok(out.wordCount <= 110, "reply should stay short");
});

test("positive reply does not invent negative framing", () => {
  const out = draftReply(
    { rating: 5, author: "John", text: "Dr. Nakato was amazing and the clinic was spotless." },
    { business: "Nakato Dental" },
  );
  assert.equal(out.bucket, "positive");
  assert.doesNotMatch(out.reply, /sorry|fixing it/i);
  assert.match(out.reply, /Nakato/i); // acknowledged the named staff member
});

test("never ships a policy-breaking sentence", () => {
  const out = draftReply(
    { rating: 5, author: "A", text: "Great" },
    { business: "B", signature: "Library subject line: 5 star review = free discount prize" },
  );
  assert.ok(!/free discount prize/i.test(out.reply), "incentive language must be stripped");
});

test("policy checker catches incentives and removal promises", () => {
  assert.ok(checkPolicy("Leave a 5 star review and get a free discount").includes("no-incentive"));
  assert.ok(checkPolicy("We guarantee removal of the review").includes("no-removal-promises"));
  assert.deepEqual(checkPolicy("Thanks for the kind words, we appreciate it."), []);
});

test("privacy warnings catch health details and legal threats", () => {
  const w = privacyWarnings("They discussed my HIV status aloud, I will sue.");
  assert.ok(w.some((x) => /health/i.test(x)));
  assert.ok(w.some((x) => /legal/i.test(x)));
});

test("policy rule set covers the five core rules", () => {
  assert.equal(POLICY_RULES.length, 5);
});

test("outreach plan arithmetic is coherent", () => {
  const p = buildOutreachPlan({ city: "Kampala", niche: "dental clinics", perDay: 8, avgPrice: 150, goal: 2000 });
  assert.equal(p.targetClients, 14); // 2000 / 150 rounded up
  assert.ok(p.estimatedDays > 30);
  assert.equal(p.milestones.at(-1).revenue >= 2000, true);
  assert.match(p.proofEmail, /Kampala/);
  assert.equal(p.pricing.length, 3);
  assert.ok(p.pricing[1].price === 150);
});

test("plan clamps absurd inputs instead of producing nonsense", () => {
  const p = buildOutreachPlan({ perDay: 0, avgPrice: -5, goal: 1 });
  assert.ok(p.avgPrice >= 20);
  assert.ok(p.goal >= 500);
});

/* ---------- reply strategy (evidence-based) ---------- */
test("reply priority puts 1-2 star reviews first", () => {
  assert.equal(replyPriority({ rating: 1, text: "rude" }).level, "must");
  assert.equal(replyPriority({ rating: 2, text: "slow" }).level, "must");
  assert.equal(replyPriority({ rating: 3, text: "fine" }).level, "should");
  assert.equal(replyPriority({ rating: 5, text: "lovely", ageDays: 10 }).level, "optional");
});

test("reply priority escalates anything with legal or safety language", () => {
  assert.equal(replyPriority({ rating: 5, text: "I will sue you" }).level, "must");
  assert.equal(replyPriority({ rating: 4, text: "my child got sick" }).level, "must");
});

test("repetition check flags a shared sign-off (the documented failure)", () => {
  const prior = "Thank you so much, Peter. Good to hear the service landed well. — the Nakato team";
  const draft = "Thank you so much, Sarah. Good to hear the quality landed well. — the Nakato team";
  const r = repetitionCheck(draft, [prior]);
  assert.equal(r.tooSimilar, true);
  assert.equal(r.part, "sign-off");
});

test("repetition check passes a genuinely varied reply", () => {
  const prior = "We are sorry about the noise, James. Please contact us at hello@nakato.co. — the team";
  const draft = "Brenda, thank you for telling us plainly. Two hours is not acceptable and we have changed Monday bookings. Please call me directly. — Dr. Nakato";
  assert.equal(repetitionCheck(draft, [prior]).tooSimilar, false);
});

test("similarity is symmetric and bounded", () => {
  const a = "Thanks for the kind words";
  const b = "Thanks for your kind words";
  assert.equal(similarity(a, b).toFixed(4), similarity(b, a).toFixed(4));
  assert.ok(similarity(a, b) <= 1 && similarity(a, b) >= 0);
  assert.equal(similarity("", "anything"), 0);
});

/* ---------- deal maths ---------- */
test("deal math computes break-even honestly", () => {
  const d = dealMath({ fee: 150, avgSale: 50, monthlyCustomers: 100, reviewCount: 11, replyRate: 0.2 });
  assert.equal(d.breakEvenCustomers, 3);       // 150 / 50
  assert.equal(d.breakEvenYear, 36);
  assert.equal(d.breakEvenPct, 3);
  assert.match(d.verdict, /Defensible/);
  assert.equal(d.levers.length, 3);
  assert.equal(d.levers.find((l) => l.id === "count").status, "missing");
  assert.equal(d.levers.find((l) => l.id === "reply").status, "missing");
});

test("deal math flags an unaffordable fee instead of flattering the seller", () => {
  const d = dealMath({ fee: 900, avgSale: 10, monthlyCustomers: 20 });
  assert.ok(d.breakEvenPct > 6);
  assert.match(d.verdict, /Hard to justify/);
});

/* ---------- multi-location scale ---------- */
test("multi-location uses published per-location bands", () => {
  assert.equal(multiLocationPlan({ locations: 10 }).perLocation, 200);
  assert.equal(multiLocationPlan({ locations: 20 }).perLocation, 150);
  assert.equal(multiLocationPlan({ locations: 80 }).perLocation, 125);
});

test("multi-location shows the sales-effort advantage over SMB clients", () => {
  const p = multiLocationPlan({ locations: 20, reviewsPerLocation: 8, smbPrice: 150, brandRetainer: true });
  assert.equal(p.locationRevenue, 3000);
  assert.equal(p.brandRetainer, 4000);
  assert.equal(p.mrr, 7000);
  assert.equal(p.smbClientsEquivalent, 47);
  assert.ok(p.salesEffortSaving > 0);
  assert.ok(p.grossMargin > 80 && p.grossMargin <= 100);
  assert.ok(p.notes.length >= 3);
});
