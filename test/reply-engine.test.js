import test from "node:test";
import assert from "node:assert/strict";
import {
  draftReply,
  classify,
  checkPolicy,
  privacyWarnings,
  buildOutreachPlan,
  POLICY_RULES,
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
