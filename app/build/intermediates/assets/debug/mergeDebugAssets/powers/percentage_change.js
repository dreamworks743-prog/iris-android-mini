// percentage_change — FRIDAY Powers Library (pre-installed). Do values ke beech percentage badlaav (increase/decrease) batata hai.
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
  name: "percentage_change",
  description: "Do values ke beech percentage badlaav (increase/decrease) batata hai.",
  keywords: ["percentage change","increase","decrease","growth","badlaav"],
  argsHint: "from: number, to: number",
  sampleArgs: {"from":50,"to":75},
  expect: "+50",
  handler: function (args) {
    const a = Number(args.from), b = Number(args.to);
    if (isNaN(a) || isNaN(b) || a === 0) return "Error: from (0 nahi) aur to numbers chahiye.";
    const ch = ((b - a) / Math.abs(a)) * 100;
    return `${a} se ${b}: ${ch >= 0 ? "+" : ""}${parseFloat(ch.toPrecision(6))}% (${ch >= 0 ? "badha (increase)" : "ghata (decrease)"}, fark ${parseFloat((b - a).toPrecision(10))})`;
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
