// simple_interest — FRIDAY Powers Library (pre-installed). Simple interest (saadharan byaj) aur kul rakam nikaalta hai.
// Gateway: search_powers / use_power. Format: evolution wala (name/description/handler).
"use strict";
async function fetchJson(url, timeoutMs) {
  const ctrl = new AbortController();
  const t = setTimeout(() => ctrl.abort(), timeoutMs || 12000);
  try {
    const res = await fetch(url, { headers: { "User-Agent": "FRIDAY-Powers/1.0" }, signal: ctrl.signal });
    if (!res.ok) throw new Error("HTTP " + res.status);
    return await res.json();
  } finally { clearTimeout(t); }
}
function parseDateSafe(s) {
  const d = new Date(String(s || ""));
  return isNaN(d.getTime()) ? null : d;
}
module.exports = {
  name: "simple_interest",
  description: "Simple interest (saadharan byaj) aur kul rakam nikaalta hai.",
  keywords: ["simple interest","byaj","interest"],
  argsHint: "principal: number, rate: number (per year %), years: number",
  sampleArgs: {"principal":10000,"rate":10,"years":2},
  expect: "2,000",
  handler: function (args) {
    const p = Number(args.principal), r = Number(args.rate), t = Number(args.years);
    if ([p, r, t].some(isNaN)) return "Error: principal, rate aur years numbers chahiye.";
    const si = (p * r * t) / 100;
    const f = (n) => n.toLocaleString("en-IN", { maximumFractionDigits: 2 });
    return `Simple Interest: ₹${f(si)} (mool ₹${f(p)}, ${r}% saalana, ${t} saal) | Kul wapas: ₹${f(p + si)}`;
  },
  selfTest: async function (ctx) {
    try {
      const r = await module.exports.handler(module.exports.sampleArgs || {}, ctx || {});
      const s = typeof r === "string" ? r : JSON.stringify(r);
      if (!s || s.startsWith("Error")) return false;
      const exp = module.exports.expect;
      if (exp && !s.includes(exp)) return false;
      return true;
    } catch { return false; }
  },
};
