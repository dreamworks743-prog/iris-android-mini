// sip_calculator — FRIDAY Powers Library (pre-installed). Monthly SIP ka future value estimate nikaalta hai.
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
  name: "sip_calculator",
  description: "Monthly SIP ka future value estimate nikaalta hai.",
  keywords: ["sip","mutual fund","investment","monthly investment"],
  argsHint: "monthly: number, annual_rate: number (%), years: number",
  sampleArgs: {"monthly":5000,"annual_rate":12,"years":10},
  expect: "6,00,000",
  handler: function (args) {
    const m = Number(args.monthly), years = Number(args.years);
    const r = Number(args.annual_rate) / 1200, n = years * 12;
    if ([m, r, n].some(isNaN) || n <= 0) return "Error: monthly, annual_rate aur years sahi do.";
    const fv = r === 0 ? m * n : m * ((Math.pow(1 + r, n) - 1) / r) * (1 + r);
    const invested = m * n;
    const f = (x) => Math.round(x).toLocaleString("en-IN");
    return `SIP ₹${f(m)}/mahina × ${years} saal: lagaya ₹${f(invested)}, anumaanit value ₹${f(fv)} (munafa ₹${f(fv - invested)}, ${args.annual_rate}% saalana return par). Ye estimate hai, guarantee nahi.`;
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
