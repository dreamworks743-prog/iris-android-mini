// countdown_to — FRIDAY Powers Library (pre-installed). Di gayi tarikh-time tak kitna samay baaki hai (din, ghante, minute) batata hai.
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
  name: "countdown_to",
  description: "Di gayi tarikh-time tak kitna samay baaki hai (din, ghante, minute) batata hai.",
  keywords: ["countdown","kitna time baaki","time remaining","kab tak"],
  argsHint: "date: 'YYYY-MM-DD' ya ISO datetime",
  sampleArgs: {"date":"2030-01-01"},
  expect: "baaki",
  handler: function (args) {
    const d = parseDateSafe(args.date);
    if (!d) return "Error: date 'YYYY-MM-DD' ya ISO datetime do.";
    let diff = d.getTime() - Date.now();
    if (diff <= 0) return `${args.date} ka samay ho gaya / guzar chuka hai.`;
    const days = Math.floor(diff / 86400000); diff %= 86400000;
    const hrs = Math.floor(diff / 3600000); diff %= 3600000;
    const min = Math.floor(diff / 60000); const sec = Math.floor((diff % 60000) / 1000);
    return `${args.date} tak baaki: ${days} din, ${hrs} ghante, ${min} minute, ${sec} second.`;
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
