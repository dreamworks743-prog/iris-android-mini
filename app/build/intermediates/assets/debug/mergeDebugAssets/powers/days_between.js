// days_between — FRIDAY Powers Library (pre-installed). Do tarikhon ke beech kitne din hain, batata hai.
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
  name: "days_between",
  description: "Do tarikhon ke beech kitne din hain, batata hai.",
  keywords: ["days between","din ka antar","tarikh antar","how many days between"],
  argsHint: "from: 'YYYY-MM-DD', to: 'YYYY-MM-DD'",
  sampleArgs: {"from":"2026-01-01","to":"2026-01-31"},
  expect: "30 din",
  handler: function (args) {
    const a = parseDateSafe(args.from), b = parseDateSafe(args.to);
    if (!a || !b) return "Error: from aur to 'YYYY-MM-DD' format me do.";
    const diff = Math.round(Math.abs(b - a) / 86400000);
    return `${a.toDateString()} aur ${b.toDateString()} ke beech ${diff} din hain.`;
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
