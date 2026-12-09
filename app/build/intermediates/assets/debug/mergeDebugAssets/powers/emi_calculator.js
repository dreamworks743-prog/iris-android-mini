// emi_calculator — FRIDAY Powers Library (pre-installed). Loan ki monthly EMI nikaalta hai.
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
  name: "emi_calculator",
  description: "Loan ki monthly EMI nikaalta hai.",
  keywords: ["emi","loan","monthly installment","kist"],
  argsHint: "principal: number, annual_rate: number (%), months: number",
  sampleArgs: {"principal":100000,"annual_rate":12,"months":12},
  expect: "8,884",
  handler: function (args) {
    const p = Number(args.principal), months = Number(args.months);
    const r = Number(args.annual_rate) / 1200;
    if ([p, r, months].some(isNaN) || months <= 0) return "Error: principal, annual_rate aur months sahi do.";
    const emi = r === 0 ? p / months : (p * r * Math.pow(1 + r, months)) / (Math.pow(1 + r, months) - 1);
    const f = (n) => n.toLocaleString("en-IN", { maximumFractionDigits: 2 });
    return `EMI: ₹${f(emi)} har mahine × ${months} mahine | Kul chukana: ₹${f(emi * months)} (byaj ₹${f(emi * months - p)})`;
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
