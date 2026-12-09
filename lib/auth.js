// Optional Supabase auth. If no Supabase project is configured, everything
// still works anonymously (the cockpit just won't save plans to an account).
const SUPABASE_URL = (process.env.SUPABASE_URL || "").replace(/\/$/, "");
const ANON_KEY = process.env.SUPABASE_ANON_KEY || process.env.SUPABASE_PUBLISHABLE_KEY || "";

export const authEnabled = Boolean(SUPABASE_URL && ANON_KEY);

export async function verifyUser(token) {
  if (!authEnabled || !token) return null;
  try {
    const res = await fetch(`${SUPABASE_URL}/auth/v1/user`, {
      headers: { apikey: ANON_KEY, authorization: `Bearer ${token}` },
    });
    if (!res.ok) return null;
    const user = await res.json();
    return user?.id ? user : null;
  } catch {
    return null;
  }
}

export function bearer(req) {
  const h = req.headers.authorization || "";
  return h.startsWith("Bearer ") ? h.slice(7).trim() : "";
}
