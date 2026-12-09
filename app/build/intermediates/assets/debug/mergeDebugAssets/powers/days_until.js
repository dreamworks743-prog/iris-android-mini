// days_until — FRIDAY Powers Library (pre-installed). Aaj se di gayi tarikh tak kitne din baaki hain (countdown).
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
  name: "days_until",
  description: "Aaj se di gayi tarikh tak kitne din baaki hain (countdown).",
  keywords: ["days until","kitne din baaki","countdown din","kab hai"],
  argsHint: "date: 'YYYY-MM-DD'",
  sampleArgs: {"date":"2030-01-01"},
  expect: "din baaki",
  handler: function (args) {
    const d = parseDateSafe(args.date);
    if (!d) return "Error: date 'YYYY-MM-DD' format me do.";
    const today = new Date(); today.setHours(0, 0, 0, 0);
    const target = new Date(d); target.setHours(0, 0, 0, 0);
    const diff = Math.round((target - today) / 86400000);
    if (diff === 0) return `${args.date} AAJ hi hai!`;
    return diff > 0 ? `${args.date} aane me ${diff} din baaki hain.` : `${args.date} ko ${Math.abs(diff)} din ho gaye (guzar chuki hai).`;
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
