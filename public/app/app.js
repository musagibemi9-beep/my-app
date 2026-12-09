import { draftReply, checkPolicy, classify, privacyWarnings, POLICY_RULES, buildOutreachPlan, fmtMoney, replyPriority, repetitionCheck, dealMath, multiLocationPlan } from "/lib/reply-engine.js";

const $ = (s) => document.querySelector(s);
const $$ = (s) => Array.from(document.querySelectorAll(s));
const toast = (msg) => { const t = $("#toast"); t.textContent = msg; t.classList.add("show"); setTimeout(()=>t.classList.remove("show"), 1900); };
const esc = (s) => String(s ?? "").replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
const stars = (n) => "★".repeat(n) + "☆".repeat(Math.max(0,5-n));

let CONFIG = { supabaseUrl:"", supabaseAnonKey:"", authEnabled:false };
let SESSION = null;
let CURRENT_REPLY = "";
let LAST_PLAN = null;

async function copy(text) {
  try { await navigator.clipboard.writeText(text); toast("Copied"); }
  catch { const ta=document.createElement("textarea"); ta.value=text; document.body.appendChild(ta); ta.select(); document.execCommand("copy"); ta.remove(); toast("Copied"); }
}

/* ---------- tabs ---------- */
const tabs = $$("nav.tabs button");
function showTab(name){
  tabs.forEach(b => b.setAttribute("aria-selected", String(b.dataset.tab===name)));
  ["studio","operator","channels","learn"].forEach(t => { const el = document.getElementById("tab-"+t); if (el) el.style.display = t===name ? "" : "none"; });
  if (location.hash !== "#"+name) history.replaceState(null,"","#"+name);
}
tabs.forEach(b => b.addEventListener("click", () => showTab(b.dataset.tab)));
const HASH_TAB = (location.hash || "#studio").replace("#", "");
showTab(["studio","operator","channels","learn"].includes(HASH_TAB) ? HASH_TAB : "studio");

/* ---------- operator mode ---------- */
const opToggle = $("#operatorMode");
if (opToggle) opToggle.addEventListener("change", () => {
  $("#operatorBox").style.display = opToggle.checked ? "block" : "none";
  if (opToggle.checked) renderPriorityNow();
});

function pastReplies(){
  const raw = ($("#pastReplies")?.value || "").trim();
  if (!raw) return [];
  return raw.split(/\n\s*\n/).map(x => x.trim()).filter(Boolean);
}

function renderPriorityNow(){
  const review = { rating: Number($("#rRating").value), author: $("#rAuthor").value, text: $("#rText").value };
  const p = replyPriority(review);
  const tone = p.level === "must" ? "neg" : p.level === "should" ? "warn" : rpos();
  $("#priorityBox").innerHTML = `<div class="notice ${p.level === "must" ? "bad" : p.level === "should" ? "warn" : "ok"}" style="margin:0 0 10px">
    <b>${esc(p.label)}</b> — ${esc(p.why)}</div>`;
  function rpos(){ return "ok"; }
}

/* ---------- samples ---------- */
const SAMPLES = {
  angry: { rating:1, author:"Sarah M.", text:"Waited two hours, the staff were rude, and my car is still making the same noise after the repair. Worst experience I have had. I want my money back." },
  happy: { rating:5, author:"John K.", text:"Dr. Nakato was amazing and took time to explain everything. The clinic was spotless and the reception staff were so friendly. Highly recommend!" },
  mixed: { rating:3, author:"Amina", text:"The haircut itself was fine, but I waited 40 minutes past my appointment and nobody apologised. Pricing was okay." }
};
$$("[data-sample]").forEach(btn => btn.addEventListener("click", () => {
  const s = SAMPLES[btn.dataset.sample];
  $("#rRating").value = s.rating; $("#rAuthor").value = s.author; $("#rText").value = s.text;
  /* ---------- policy list ---------- */
const policyEl = $("#policyList");
if (policyEl) policyEl.innerHTML = POLICY_RULES.map(r => `
  <div class="kv" style="align-items:flex-start;display:block">
    <b style="display:block;font-size:13px">${esc(r.title)}</b>
    <span class="tiny muted">${esc(r.detail)}</span>
  </div>`).join("");

classifyNow();
}));

function classifyNow(){
  const text = $("#rText").value;
  const rating = Number($("#rRating").value);
  const c = classify({ rating, text });
  const chip = $("#classifyChip");
  chip.className = "chip " + (c.bucket==="positive"?"pos":c.bucket==="neutral"?"neu":"neg");
  chip.textContent = `${stars(rating)} · ${c.bucket}${c.severity==="critical"?" · critical":""}`;
}
["rRating","rText"].forEach(id => {
  const el = document.getElementById(id);
  el.addEventListener("input", classifyNow);
  el.addEventListener("change", classifyNow);
});

/* ---------- drafting ---------- */
function options(){
  return {
    business: $("#oBusiness").value.trim() || "our business",
    ownerName: $("#oSign").value.trim(),
    signature: $("#oSign").value.trim() ? `— ${$("#oSign").value.trim()}` : "",
    tone: $("#oTone").value,
    businessType: $("#oType").value,
    contact: ($("#oContact").value.trim() || "[your email or phone]")
  };
}

function renderReply(result){
  CURRENT_REPLY = result.reply;
  $("#replyOut").textContent = result.reply;
  $("#replyEdit").value = result.reply;
  $("#wcChip").textContent = result.wordCount + " words";
  const warns = [];
  const policy = checkPolicy(result.reply);
  if (policy.length) warns.push({ cls:"bad", text:"Policy risk: " + policy.join(", ") + " — fix before posting." });
  const pw = privacyWarnings($("#rText").value);
  for (const w of pw) warns.push({ cls:"warn", text:w });
  if (result.bucket === "negative") warns.push({ cls:"warn", text:"Negative replies should go up fast — reviewers who get a reply within an hour are far more likely to revise it. Never argue in public; move money and medical talk to a private channel." });
  if (!warns.length) warns.push({ cls:"ok", text:"No policy flags. Read it aloud once, then post." });

  // Repetition check — the documented failure mode of this whole service.
  const prev = pastReplies();
  if (prev.length) {
    const rep = repetitionCheck(result.reply, prev);
    warns.push({ cls: rep.tooSimilar ? "bad" : "ok", text: "Repetition check: " + rep.message });
  }

  $("#warnings").innerHTML = warns.map(w => `<div class="notice ${w.cls}">${esc(w.text)}</div>`).join("");
  renderPriorityNow();
}

async function maybeAI(draft){
  const endpoint = localStorage.getItem("re_endpoint");
  if (!endpoint) return draft;
  const key = localStorage.getItem("re_key") || "";
  try {
    const res = await fetch(endpoint, {
      method:"POST",
      headers:{ "content-type":"application/json", ...(key?{authorization:`Bearer ${key}`}:{}) },
      body: JSON.stringify({
        messages: [
          { role:"system", content:"You edit Google review replies. Rules: keep under 90 words, never reveal private details, never offer incentives, never promise removal, sound human and specific. Return only the edited reply." },
          { role:"user", content: draft }
        ],
        max_tokens: 300
      })
    });
    if (!res.ok) throw new Error("ai " + res.status);
    const data = await res.json();
    const text = data?.choices?.[0]?.message?.content || data?.reply || "";
    return text.trim() || draft;
  } catch (e) { toast("AI edit failed — using the built-in draft"); return draft; }
}

$("#draftBtn").addEventListener("click", async () => {
  classifyNow();
  const review = { rating:Number($("#rRating").value), author:$("#rAuthor").value, text:$("#rText").value };
  if (!review.text.trim()) { toast("Paste the review text first"); $("#rText").focus(); return; }
  const result = draftReply(review, options());
  renderReply(result);
  const aiOn = $("#aiBox").style.display !== "none" && localStorage.getItem("re_endpoint");
  if (aiOn) {
    toast("Asking AI to polish…");
    const polished = await maybeAI(result.reply);
    CURRENT_REPLY = polished;
    $("#replyOut").textContent = polished;
    $("#replyEdit").value = polished;
    $("#wcChip").textContent = polished.split(/\s+/).filter(Boolean).length + " words";
  }
});

$("#copyReply").addEventListener("click", () => copy(CURRENT_REPLY));
$("#useEdit").addEventListener("click", () => { CURRENT_REPLY = $("#replyEdit").value; toast("Edited text set as current"); });
$("#copyEdit").addEventListener("click", () => copy($("#replyEdit").value));

$("#aiToggle").addEventListener("click", () => {
  const box = $("#aiBox");
  box.style.display = box.style.display === "none" ? "block" : "none";
  if (box.style.display === "block") {
    $("#aiEndpoint").value = localStorage.getItem("re_endpoint") || "";
    $("#aiKey").value = localStorage.getItem("re_key") || "";
  }
});
["aiEndpoint","aiKey"].forEach(id => document.getElementById(id).addEventListener("change", () => {
  localStorage.setItem(id === "aiEndpoint" ? "re_endpoint" : "re_key", document.getElementById(id).value.trim());
}));


/* ---------- operator plan ---------- */
function planInputs(){
  return {
    city: $("#pCity").value.trim() || "your city",
    niche: $("#pNiche").value.trim() || "service businesses",
    perDay: Number($("#pPerDay").value) || 8,
    avgPrice: Number($("#pPrice").value) || 150,
    goal: Number($("#pGoal").value) || 2000,
    ownerName: $("#pName").value.trim(),
    phone: $("#pPhone").value.trim()
  };
}

function renderPlan(plan){
  $("#planOut").style.display = "block";
  $("#kpiClients").textContent = plan.targetClients;
  $("#kpiDays").textContent = plan.estimatedDays;
  $("#kpiRev").textContent = fmtMoney(plan.targetClients * plan.avgPrice);

  $("#planSteps").innerHTML = plan.steps.map(s => `
    <div class="step"><div><h4>${esc(s.title)}</h4><p>${esc(s.detail)}</p><div class="t">${esc(s.time)}</div></div></div>`).join("");

  $("#planPricing").innerHTML = plan.pricing.map((p,i) => `
    <div class="price-tier ${i===1?"hot":""}">
      <div class="bar"><b>${esc(p.name)}</b><span class="grow"></span><span class="amt">${fmtMoney(p.price)}<span class="tiny muted">/mo</span></span></div>
      <ul>${p.includes.map(x=>`<li>${esc(x)}</li>`).join("")}</ul>
    </div>`).join("");

  $("#planMilestones").innerHTML = plan.milestones.map(m => `
    <tr><td>${m.month}</td><td>${fmtMoney(m.pricePerClient)}</td><td>${m.clientsNeeded}</td><td><b>${fmtMoney(m.revenue)}</b></td><td class="tiny muted">${esc(m.note)}</td></tr>`).join("");

  LAST_PLAN = plan;
  $("#savePlan").disabled = false;
  renderMessage("email");
  plan.__qr = plan.qrSheetCopy;
}

let currentMsg = "email";
function renderMessage(kind){
  currentMsg = kind;
  if (!LAST_PLAN) return;
  const html = kind==="email" ? `Subject line + email:\n\n${LAST_PLAN.proofEmail}`
    : kind==="wa" ? `WhatsApp follow-up (send only after they reply):\n\n${LAST_PLAN.whatsappFollowUp}`
    : `Counter QR sheet copy:\n\nHeadline: ${LAST_PLAN.qrSheetCopy.headline}\nSub-line: ${LAST_PLAN.qrSheetCopy.subline}\nThank-you line: ${LAST_PLAN.qrSheetCopy.thankYou}\n\n(Print the sheet from the free QR tool: /)`;
  $("#msgOut").innerHTML = `<button class="btn btn-sm copy">Copy</button>${esc(html)}`;
  $("#msgOut").querySelector(".copy").addEventListener("click", () => copy(html));
}
$$("[data-msg]").forEach(b => b.addEventListener("click", () => {
  $$("[data-msg]").forEach(x=>x.setAttribute("aria-selected", String(x===b)));
  renderMessage(b.dataset.msg);
}));

$("#planBtn").addEventListener("click", () => {
  const inputs = planInputs();
  const plan = buildOutreachPlan(inputs);
  renderPlan(plan);
  $("#planSavedNote").style.display = "none";
  window.__inputs = inputs;
  toast("Plan built");
});

$("#printPlan").addEventListener("click", () => { if (!LAST_PLAN) return toast("Build the plan first"); window.print(); });

$("#savePlan").addEventListener("click", async () => {
  if (!LAST_PLAN) return;
  $("#savePlan").disabled = true;
  try {
    const res = await fetch("/api/plans", {
      method:"POST",
      headers:{ "content-type":"application/json", ...(SESSION?.access_token?{authorization:`Bearer ${SESSION.access_token}`}:{}) },
      body: JSON.stringify({ business:$("#oBusiness").value || $("#pNiche").value, inputs:window.__inputs || planInputs(), result:LAST_PLAN })
    });
    if (!res.ok) throw new Error("save failed");
    $("#planSavedNote").style.display = "block";
  } catch { toast("Couldn't save — check your connection or sign in"); }
  $("#savePlan").disabled = false;
});

/* ---------- scoreboard ---------- */
const SB_KEYS = ["sbContacted","sbReplied","sbClients"];
function sbUpdate(){
  const c = Number($("#sbContacted").value)||0, r = Number($("#sbReplied").value)||0, cl = Number($("#sbClients").value)||0;
  localStorage.setItem("re_sb", JSON.stringify({c,r,cl}));
  $("#sbReplyRate").textContent = c ? (r/c*100).toFixed(1)+"%" : "—";
  $("#sbConvRate").textContent = c ? (cl/c*100).toFixed(2)+"%" : "—";
  const goal = Number($("#pGoal").value)||2000, price = Number($("#pPrice").value)||150;
  const need = Math.max(1, Math.ceil(goal/price));
  const pct = Math.min(100, (cl/need)*100);
  $("#sbBar").style.width = pct+"%"; $("#sbPct").textContent = Math.round(pct)+"% of the way to "+need+" clients";
  $("#sbNext").textContent = cl ? `Keep going — ${need - cl > 0 ? need-cl : 0} more client${need-cl===1?"":"s"} to hit ${fmtMoney(need*price)}/mo` : `Contact ${Math.ceil(need/Math.max(0.01,(c?cl/c:0.02)))} businesses at your current conversion to reach the goal`;
}
SB_KEYS.forEach(id => document.getElementById(id).addEventListener("input", sbUpdate));
$("#sbReset").addEventListener("click", () => { SB_KEYS.forEach(id => document.getElementById(id).value = 0); sbUpdate(); });
try { const sb = JSON.parse(localStorage.getItem("re_sb")||"{}"); if(sb){ if(sb.c!=null)$("#sbContacted").value=sb.c; if(sb.r!=null)$("#sbReplied").value=sb.r; if(sb.cl!=null)$("#sbClients").value=sb.cl; } } catch {}
sbUpdate();

/* ---------- multi-location console ---------- */
function renderMulti(){
  const plan = multiLocationPlan({
    locations: Number($("#mlLocations").value) || 10,
    reviewsPerLocation: Number($("#mlReviews").value) || 8,
    smbPrice: Number($("#mlSmb").value) || 150,
    brandRetainer: $("#mlBrand").checked,
  });
  $("#mlOut").style.display = "block";
  $("#mlMrr").textContent = fmtMoney(plan.mrr);
  $("#mlPerLoc").textContent = fmtMoney(plan.perLocation);
  $("#mlBand").textContent = plan.band;
  $("#mlMargin").textContent = plan.grossMargin.toFixed(0) + "%";
  $("#mlRev").textContent = fmtMoney(plan.mrr) + "/mo";
  $("#mlSmbEq").textContent = plan.smbClientsEquivalent + " clients";
  $("#mlEntHours").textContent = "~" + plan.enterpriseSalesHours + "h";
  $("#mlSmbHours").textContent = "~" + plan.smbSalesHours + "h";
  $("#mlSaved").textContent = "~" + Math.max(0, plan.salesEffortSaving) + "h";
  $("#mlReplies").textContent = plan.repliesPerMonth;
  $("#mlHours").textContent = plan.hoursPerMonth + "h";
  $("#mlWriters").textContent = plan.writersNeeded;
  $("#mlCost").textContent = fmtMoney(plan.contractorCost) + "/mo";
  $("#mlNotes").innerHTML = plan.notes.map(n => `<div class="notice ok" style="margin-top:8px">${esc(n)}</div>`).join("");

  const pitch = `Subject: ${plan.locations} locations, ${plan.repliesPerMonth} reviews a month — one scorecard

Hi {{franchisor_name}},

I looked at your store locator and pulled a sample of ${Math.min(plan.locations, 10)} locations.
{{N}} of them have reviews sitting with no reply, and {{oldest_month}} is the oldest.

I run review response and review generation per location under your brand rules:
- every 1-2 star review answered the same day, in approved brand voice
- 3 stars within two days; positive reviews personal, never templated
- one scorecard per address: rating, count, reply rate, reply time
- escalation to corporate when a location goes viral for the wrong reason

Pricing is per location with volume bands: ${fmtMoney(plan.perLocation)}/location/month at your
size${plan.brandRetainer ? `, plus ${fmtMoney(plan.brandRetainer)}/month for the brand layer (templates, governance, roll-up reporting)` : ""}.
A 5-location paid pilot at the same rate is how I'd start — you see the scorecard before any roll-out.

Want the sample replies for those {{N}} locations? I'll send them free either way.

${$("#pName")?.value || "— your name"}
${$("#pPhone")?.value || ""}`;
  const box = $("#mlPitch");
  if (box) { box.innerHTML = `<button class="btn btn-sm copy">Copy</button>${esc(pitch)}`; box.querySelector(".copy").addEventListener("click", () => copy(pitch)); }
}
const mlBtn = $("#mlBtn");
if (mlBtn) mlBtn.addEventListener("click", () => { renderMulti(); toast("Network modelled"); });
["mlLocations","mlReviews","mlSmb"].forEach(id => { const el = document.getElementById(id); if (el) el.addEventListener("change", () => { if ($("#mlOut").style.display !== "none") renderMulti(); }); });
const mlBrand = $("#mlBrand");
if (mlBrand) mlBrand.addEventListener("change", () => { if ($("#mlOut").style.display !== "none") renderMulti(); });

/* ---------- deal calculator ---------- */
const dmBtn = $("#dmBtn");
if (dmBtn) dmBtn.addEventListener("click", () => {
  const d = dealMath({
    fee: Number($("#dmFee").value) || 150,
    avgSale: Number($("#dmSale").value) || 40,
    monthlyCustomers: Number($("#dmCust").value) || 100,
    rating: Number($("#dmRating").value) || 4.2,
    reviewCount: Number($("#dmReviews").value) || 0,
    replyRate: (Number($("#dmReplyRate").value) || 0) / 100,
  });
  $("#dmOut").style.display = "block";
  $("#dmBreakEven").textContent = d.breakEvenCustomers;
  $("#dmYear").textContent = d.breakEvenYear;
  $("#dmPct").textContent = d.breakEvenPct + "%";
  const v = $("#dmVerdict");
  v.textContent = d.verdict;
  v.className = "notice " + (d.breakEvenPct <= 2 ? "ok" : d.breakEvenPct <= 6 ? "warn" : "bad");
  v.style.marginTop = "12px";
  $("#dmLevers").innerHTML = d.levers.map(l => `
    <div class="kv" style="align-items:flex-start;display:block">
      <b style="font-size:13px">${l.status === "already" ? "✔" : l.status === "missing" ? "✖" : "•"} ${esc(l.title)}</b>
      <span class="tiny muted">${esc(l.detail)}</span>
    </div>`).join("");
  toast("Numbers done");
});

/* ---------- lead form ---------- */
$("#leadForm").addEventListener("submit", async (e) => {
  e.preventDefault();
  const email = $("#lEmail").value.trim();
  try {
    const res = await fetch("/api/leads", { method:"POST", headers:{"content-type":"application/json"},
      body: JSON.stringify({ email, phone:$("#lPhone").value, business:$("#lBiz").value, source:"learn-tab" }) });
    const data = await res.json();
    if (!res.ok) throw new Error(data.error || "failed");
    $("#leadNote").style.display = "block";
    $("#leadNote").textContent = data.message || "Saved.";
    $("#leadForm").reset();
  } catch (err) { toast(err.message || "Could not save"); }
});

/* ---------- auth ---------- */
async function loadConfig(){
  try { CONFIG = await (await fetch("/api/config")).json(); } catch {}
  if (!CONFIG.authEnabled) { $("#authWarn").style.display = "block"; return; }
  const saved = localStorage.getItem("re_session");
  if (saved) { try { SESSION = JSON.parse(saved); $("#authBtn").textContent = "Account"; $("#signOutBtn").style.display="inline-flex"; } catch {} }
}
loadConfig();

$("#authBtn").addEventListener("click", () => { $("#authModal").style.display="block"; });
$("#closeAuth").addEventListener("click", () => { $("#authModal").style.display="none"; });
$("#magicBtn").addEventListener("click", async () => {
  if (!CONFIG.authEnabled) { $("#authWarn").style.display="block"; return; }
  const email = $("#aEmail").value.trim();
  if (!email) return toast("Enter your email");
  try {
    const res = await fetch(`${CONFIG.supabaseUrl}/auth/v1/otp`, {
      method:"POST",
      headers:{ "content-type":"application/json", apikey:CONFIG.supabaseAnonKey },
      body: JSON.stringify({ email, create_user:true })
    });
    if (!res.ok) throw new Error("send failed");
    const m = $("#authMsg"); m.style.display="block"; m.textContent = "Magic link sent. Check your email on this device.";
  } catch { toast("Couldn't send the link — check Supabase settings"); }
});
$("#signOutBtn").addEventListener("click", () => {
  localStorage.removeItem("re_session"); SESSION=null; $("#authBtn").textContent="Sign in"; $("#signOutBtn").style.display="none"; toast("Signed out");
});

// Handle the magic-link return (Supabase puts tokens in the URL hash)
(function handleHash(){
  if (!location.hash.includes("access_token")) return;
  const params = new URLSearchParams(location.hash.slice(1));
  const token = params.get("access_token");
  if (!token) return;
  SESSION = { access_token: token, refresh_token: params.get("refresh_token") };
  localStorage.setItem("re_session", JSON.stringify(SESSION));
  $("#authBtn").textContent = "Account"; $("#signOutBtn").style.display="inline-flex";
  history.replaceState(null,"","#studio");
  toast("Signed in");
})();

/* ---------- offline ---------- */
function net(){ document.body.dataset.offline = navigator.onLine ? "0" : "1"; }
window.addEventListener("online", net); window.addEventListener("offline", net); net();
/* ---------- policy list ---------- */
const policyEl = $("#policyList");
if (policyEl) policyEl.innerHTML = POLICY_RULES.map(r => `
  <div class="kv" style="align-items:flex-start;display:block">
    <b style="display:block;font-size:13px">${esc(r.title)}</b>
    <span class="tiny muted">${esc(r.detail)}</span>
  </div>`).join("");

classifyNow();
