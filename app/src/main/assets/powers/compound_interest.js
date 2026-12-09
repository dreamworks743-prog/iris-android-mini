// compound_interest — FRIDAY Powers Library (pre-installed). Compound interest (chakravriddhi byaj) nikaalta hai.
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
  name: "compound_interest",
  description: "Compound interest (chakravriddhi byaj) nikaalta hai.",
  keywords: ["compound interest","chakravriddhi","byaj"],
  argsHint: "principal: number, rate: number (%), years: number",
  sampleArgs: {"principal":10000,"rate":10,"years":2},
  expect: "2,100",
  handler: function (args) {
    const p = Number(args.principal), r = Number(args.rate), t = Number(args.years);
    if ([p, r, t].some(isNaN)) return "Error: principal, rate aur years numbers chahiye.";
    const total = p * Math.pow(1 + r / 100, t);
    const f = (n) => n.toLocaleString("en-IN", { maximumFractionDigits: 2 });
    return `Compound Interest: ₹${f(total - p)} | Kul rakam ${t} saal baad: ₹${f(total)} (mool ₹${f(p)}, ${r}% saalana)`;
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
