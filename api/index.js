import "../lib/env.js"; // harmless on Vercel (no .env file), used locally
// Vercel serverless entry: /api/* is handled here, everything else is static.
import { json, readBody, rateLimit, clientIp, isHttpUrl } from "../lib/http.js";
import { createLink, getLink, addLead, countLeads, addPlan, listPlans, storageStatus } from "../lib/store.js";
import { bearer, authEnabled } from "../lib/auth.js";
import { draftReply } from "../public/lib/reply-engine.js";

function baseUrl(req) {
  if (process.env.PUBLIC_BASE_URL) return process.env.PUBLIC_BASE_URL.replace(/\/$/, "");
  const proto = (req.headers["x-forwarded-proto"] || (process.env.NODE_ENV === "production" ? "https" : "http")).split(",")[0].trim();
  const host = req.headers["x-forwarded-host"] || req.headers.host || "localhost:3000";
  return `${proto}://${host}`;
}

function cors(res) {
  res.setHeader("access-control-allow-origin", "*");
  res.setHeader("access-control-allow-methods", "GET,POST,OPTIONS");
  res.setHeader("access-control-allow-headers", "content-type,authorization");
}

export default async function handler(req, res) {
  cors(res);
  if (req.method === "OPTIONS") return json(res, 204, "");

  const url = new URL(req.url, baseUrl(req));
  const path = url.pathname.replace(/\/+$/, "") || "/";
  const ip = clientIp(req);

  try {
    if (path === "/api/health") {
      let leads = 0;
      try {
        leads = await countLeads();
      } catch {}
      return json(res, 200, {
        ok: true,
        service: "review-engine",
        time: new Date().toISOString(),
        storage: storageStatus().mode,
        storageDetail: storageStatus().detail,
        auth: authEnabled,
        leads,
      });
    }

    if (path === "/api/config") {
      return json(res, 200, {
        supabaseUrl: process.env.SUPABASE_URL || "",
        supabaseAnonKey: process.env.SUPABASE_ANON_KEY || process.env.SUPABASE_PUBLISHABLE_KEY || "",
        authEnabled,
        supportEmail: process.env.SUPPORT_EMAIL || "",
      });
    }

    if (path === "/api/tools/shorten" && req.method === "POST") {
      if (!rateLimit(ip, "shorten", 40, 60_000)) return json(res, 429, { error: "Slow down a moment." });
      const body = await readBody(req);
      const target = String(body.url || "").trim();
      if (!isHttpUrl(target)) return json(res, 400, { error: "Please send a valid https URL." });
      if (target.length > 1500) return json(res, 400, { error: "URL too long." });
      const code = await createLink(target);
      return json(res, 200, { slug: code, short: `${baseUrl(req)}/r/${code}` });
    }

    if (path.startsWith("/r/") && req.method === "GET") {
      const code = path.slice(3);
      const target = await getLink(code);
      if (!target) {
        res.writeHead(302, { location: "/?missing=1" });
        return res.end();
      }
      res.writeHead(302, { location: target, "cache-control": "no-store" });
      return res.end();
    }

    if (path === "/api/leads" && req.method === "POST") {
      if (!rateLimit(ip, "leads", 6, 60_000)) return json(res, 429, { error: "Too many submissions. Try again in a minute." });
      const body = await readBody(req);
      const email = String(body.email || "").trim().toLowerCase();
      const phone = String(body.phone || "").trim();
      if (!/^[^@\s]+@[^@\s]+\.[^@\s]{2,}$/.test(email)) return json(res, 400, { error: "That email looks off." });
      const row = await addLead({
        email,
        phone: phone.slice(0, 40),
        source: String(body.source || "unknown").slice(0, 40),
        business: String(body.business || "").slice(0, 120),
      });
      return json(res, 201, { ok: true, id: row.id, message: "Saved. The starter kit is sent by hand, so expect a real email (not an autoresponder) within a day." });
    }

    if (path === "/api/reply" && req.method === "POST") {
      if (!rateLimit(ip, "reply", 60, 60_000)) return json(res, 429, { error: "Slow down a moment." });
      const body = await readBody(req);
      if (!body.review || typeof body.review !== "object") return json(res, 400, { error: "Missing review." });
      const out = draftReply(body.review, body.options || {});
      return json(res, 200, out);
    }

    if (path === "/api/plans" && req.method === "POST") {
      if (!rateLimit(ip, "plans", 20, 60_000)) return json(res, 429, { error: "Slow down a moment." });
      const body = await readBody(req);
      if (!body.inputs || !body.result) return json(res, 400, { error: "Missing plan payload." });
      const saved = await addPlan({ business: String(body.business || "").slice(0, 120), inputs: body.inputs, result: body.result }, bearer(req));
      return json(res, 201, saved);
    }

    if (path === "/api/plans" && req.method === "GET") {
      const rows = await listPlans(bearer(req));
      return json(res, 200, { plans: rows });
    }

    return json(res, 404, { error: "Not found" });
  } catch (err) {
    console.error("api error", path, err.message);
    const msg = err.message === "payload_too_large" ? "Payload too large" : "Server error";
    return json(res, err.message === "payload_too_large" ? 413 : 500, { error: msg });
  }
}
