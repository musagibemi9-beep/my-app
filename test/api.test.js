import test from "node:test";
import assert from "node:assert/strict";
import http from "node:http";

process.env.SUPABASE_URL = "";
process.env.SUPABASE_ANON_KEY = "";
process.env.SUPABASE_SERVICE_ROLE_KEY = "";
process.env.NODE_ENV = "test";

const { default: handler } = await import("../api/index.js");

const server = http.createServer((req, res) => handler(req, res));
await new Promise((r) => server.listen(0, "127.0.0.1", r));
const base = `http://127.0.0.1:${server.address().port}`;

test.after(() => server.close());

async function post(path, body) {
  const res = await fetch(base + path, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify(body),
  });
  return { status: res.status, body: await res.json().catch(() => null), headers: res.headers };
}

test("health reports service and storage mode", async () => {
  const res = await fetch(base + "/api/health");
  const body = await res.json();
  assert.equal(res.status, 200);
  assert.equal(body.ok, true);
  assert.ok(["local", "supabase", "local-fallback"].includes(body.storage));
});

test("shorten rejects non-http urls", async () => {
  const bad = await post("/api/tools/shorten", { url: "javascript:alert(1)" });
  assert.equal(bad.status, 400);
});

test("shorten returns a resolvable redirect", async () => {
  const target = "https://search.google.com/local/writereview?placeid=TEST";
  const ok = await post("/api/tools/shorten", { url: target });
  assert.equal(ok.status, 200);
  assert.match(ok.body.short, /\/r\/[a-z0-9]+$/);
  const r = await fetch(ok.body.short, { redirect: "manual" });
  assert.equal(r.status, 302);
  assert.equal(r.headers.get("location"), target);
});

test("unknown short code redirects home instead of crashing", async () => {
  const r = await fetch(base + "/r/zzzzzzz", { redirect: "manual" });
  assert.equal(r.status, 302);
  assert.equal(r.headers.get("location"), "/?missing=1");
});

test("leads validate email", async () => {
  const bad = await post("/api/leads", { email: "not-an-email" });
  assert.equal(bad.status, 400);
  const ok = await post("/api/leads", { email: "a@b.co", source: "test" });
  assert.equal(ok.status, 201);
  assert.equal(ok.body.ok, true);
});

test("reply endpoint returns a draft", async () => {
  const res = await post("/api/reply", {
    review: { rating: 1, author: "Test", text: "Rude staff and long wait." },
    options: { business: "Demo", contact: "x@y.co" },
  });
  assert.equal(res.status, 200);
  assert.equal(res.body.bucket, "negative");
  assert.ok(res.body.reply.length > 60);
});

test("plans require a payload", async () => {
  const bad = await post("/api/plans", {});
  assert.equal(bad.status, 400);
});

test("unknown api route is a 404, not a crash", async () => {
  const res = await fetch(base + "/api/nope");
  assert.equal(res.status, 404);
});
