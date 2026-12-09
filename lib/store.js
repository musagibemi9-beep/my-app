// Storage layer with three behaviours:
//   1. Supabase REST (SUPABASE_URL + key) — used in production; survives restarts.
//   2. Local JSON file (.data/store.json) — zero accounts needed for local dev.
//   3. Automatic fallback: if Supabase is configured but unreachable (offline
//      sandbox, bad key, paused project), writes go to the local file and the
//      app keeps working. /api/health reports which mode is live.
import fs from "node:fs";
import path from "node:path";
import { slug } from "./http.js";
import { verifyUser } from "./auth.js";

const SUPABASE_URL = (process.env.SUPABASE_URL || "").replace(/\/$/, "");
const SERVICE_KEY = process.env.SUPABASE_SERVICE_ROLE_KEY || process.env.SUPABASE_SECRET_KEY || "";
const ANON_KEY = process.env.SUPABASE_ANON_KEY || process.env.SUPABASE_PUBLISHABLE_KEY || "";
const TABLE_PREFIX = process.env.SUPABASE_TABLE_PREFIX ?? "re_";

export const supabaseConfigured = Boolean(SUPABASE_URL && (SERVICE_KEY || ANON_KEY));
let supabaseHealthy = supabaseConfigured;
let lastError = "";

const DATA_DIR = path.resolve(process.cwd(), ".data");
const DATA_FILE = path.join(DATA_DIR, "store.json");

function loadLocal() {
  try {
    return JSON.parse(fs.readFileSync(DATA_FILE, "utf8"));
  } catch {
    return { links: {}, leads: [], plans: [] };
  }
}

let local = loadLocal();
function saveLocal() {
  try {
    fs.mkdirSync(DATA_DIR, { recursive: true });
    fs.writeFileSync(DATA_FILE, JSON.stringify(local, null, 2));
  } catch (err) {
    console.error("local store write failed:", err.message);
  }
}

async function sb(pathname, { method = "GET", body, key = SERVICE_KEY || ANON_KEY, headers = {} } = {}) {
  if (!supabaseHealthy) throw new Error("supabase_unavailable");
  const res = await fetch(`${SUPABASE_URL}/rest/v1/${pathname}`, {
    method,
    headers: {
      apikey: key,
      authorization: `Bearer ${key}`,
      "content-type": "application/json",
      prefer: method === "POST" ? "return=representation" : "return=minimal",
      ...headers,
    },
    body: body ? JSON.stringify(body) : undefined,
    signal: AbortSignal.timeout(6000),
  });
  if (!res.ok) {
    const text = await res.text().catch(() => "");
    throw new Error(`supabase ${method} ${pathname} -> ${res.status} ${text.slice(0, 200)}`);
  }
  if (res.status === 204) return null;
  return res.json().catch(() => null);
}

// Try Supabase; on any failure degrade to local storage once and stay there
// until the process restarts.
async function withFallback(label, sbCall, localCall) {
  if (!supabaseHealthy) return localCall();
  try {
    return await sbCall();
  } catch (err) {
    supabaseHealthy = false;
    lastError = `${label}: ${err.message}`.slice(0, 200);
    console.warn(`[store] Supabase unavailable, using local fallback — ${lastError}`);
    return localCall();
  }
}

export function storageStatus() {
  if (!supabaseConfigured) return { mode: "local", detail: "Supabase not configured (fine for local dev)" };
  return supabaseHealthy
    ? { mode: "supabase", detail: "Connected" }
    : { mode: "local-fallback", detail: lastError || "Supabase unreachable" };
}

/* ----------------------------- short links ----------------------------- */

export async function createLink(url) {
  const code = slug(7);
  return withFallback(
    "createLink",
    async () => {
      await sb(`${TABLE_PREFIX}links`, { method: "POST", body: [{ slug: code, url }] });
      return code;
    },
    () => {
      local.links[code] = { url, created_at: new Date().toISOString() };
      saveLocal();
      return code;
    },
  );
}

export async function getLink(code) {
  if (!/^[a-z0-9]{4,12}$/.test(code)) return null;
  const fromLocal = () => local.links[code]?.url || null;
  if (!supabaseHealthy) return fromLocal();
  try {
    const rows = await sb(`${TABLE_PREFIX}links?slug=eq.${encodeURIComponent(code)}&select=url`);
    return rows?.[0]?.url || fromLocal();
  } catch (err) {
    supabaseHealthy = false;
    lastError = `getLink: ${err.message}`.slice(0, 200);
    return fromLocal();
  }
}

/* ------------------------------- leads --------------------------------- */

export async function addLead(lead) {
  const localRow = () => {
    const row = { id: "l_" + slug(12), created_at: new Date().toISOString(), ...lead };
    local.leads.push(row);
    saveLocal();
    return { id: row.id };
  };
  return withFallback(
    "addLead",
    async () => {
      const rows = await sb(`${TABLE_PREFIX}leads`, { method: "POST", body: [lead] });
      return { id: rows?.[0]?.id || null };
    },
    localRow,
  );
}

export async function countLeads() {
  if (!supabaseHealthy) return local.leads.length;
  try {
    const rows = await sb(`${TABLE_PREFIX}leads?select=id`);
    return rows?.length ?? local.leads.length;
  } catch (err) {
    supabaseHealthy = false;
    lastError = `countLeads: ${err.message}`.slice(0, 200);
    console.warn(`[store] Supabase unavailable — ${lastError}`);
    return local.leads.length;
  }
}

/* -------------------------------- plans -------------------------------- */

export async function addPlan(plan, token) {
  const user = token ? await verifyUser(token) : null;
  const localRow = () => {
    const row = {
      id: "p_" + slug(12),
      created_at: new Date().toISOString(),
      user_id: user?.id || null,
      business: plan.business,
      inputs: plan.inputs,
      plan: plan.result,
    };
    local.plans.unshift(row);
    local.plans = local.plans.slice(0, 200);
    saveLocal();
    return { id: row.id, saved: true, storage: "local" };
  };
  return withFallback(
    "addPlan",
    async () => {
      const rows = await sb(`${TABLE_PREFIX}plans`, {
        method: "POST",
        body: [{ business: plan.business, inputs: plan.inputs, plan: plan.result, user_id: user?.id || null }],
      });
      return { id: rows?.[0]?.id || null, saved: true, storage: "supabase" };
    },
    localRow,
  );
}

export async function listPlans(token) {
  const user = token ? await verifyUser(token) : null;
  if (!user) return [];
  const fromLocal = () => local.plans.filter((p) => p.user_id === user.id).slice(0, 20);
  if (!supabaseHealthy) return fromLocal();
  try {
    return (
      (await sb(
        `${TABLE_PREFIX}plans?user_id=eq.${encodeURIComponent(user.id)}&select=id,business,created_at&order=created_at.desc&limit=20`,
      )) || []
    );
  } catch (err) {
    supabaseHealthy = false;
    lastError = `listPlans: ${err.message}`.slice(0, 200);
    return fromLocal();
  }
}
