// add_days — FRIDAY Powers Library (pre-installed). Kisi tarikh me din jod/ghatakar nayi tarikh aur uska weekday batata hai.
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
  name: "add_days",
  description: "Kisi tarikh me din jod/ghatakar nayi tarikh aur uska weekday batata hai.",
  keywords: ["add days","din jodo","date plus days","10 din baad tarikh"],
  argsHint: "date: 'YYYY-MM-DD', days: number",
  sampleArgs: {"date":"2026-11-07","days":10},
  expect: "2026-11-17",
  handler: function (args) {
    const d = parseDateSafe(args.date);
    const n = Number(args.days);
    if (!d || isNaN(n)) return "Error: date 'YYYY-MM-DD' aur days number do.";
    d.setDate(d.getDate() + Math.trunc(n));
    const iso = d.toISOString().slice(0, 10);
    return `${args.date} ke ${n} din ${n >= 0 ? "baad" : "pehle"}: ${iso} (${d.toLocaleDateString("en-IN", { weekday: "long" })})`;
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
