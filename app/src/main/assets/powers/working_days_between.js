// working_days_between — FRIDAY Powers Library (pre-installed). Do tarikhon ke beech working days (Sat-Sun chhod kar) gin-ta hai.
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
  name: "working_days_between",
  description: "Do tarikhon ke beech working days (Sat-Sun chhod kar) gin-ta hai.",
  keywords: ["working days","business days","kaam ke din","office days"],
  argsHint: "from: 'YYYY-MM-DD', to: 'YYYY-MM-DD'",
  sampleArgs: {"from":"2026-11-02","to":"2026-11-06"},
  expect: "5 working",
  handler: function (args) {
    const a = parseDateSafe(args.from), b = parseDateSafe(args.to);
    if (!a || !b) return "Error: from/to 'YYYY-MM-DD' me do.";
    let count = 0; const d = new Date(Math.min(a, b)); const end = new Date(Math.max(a, b));
    while (d <= end) { const day = d.getDay(); if (day !== 0 && day !== 6) count++; d.setDate(d.getDate() + 1); }
    return `${args.from} se ${args.to} ke beech ${count} working days hain (Saturday-Sunday chhod kar).`;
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
