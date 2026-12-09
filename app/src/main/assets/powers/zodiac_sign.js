// zodiac_sign — FRIDAY Powers Library (pre-installed). Janm tarikh se zodiac sign (rashi) batata hai.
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
  name: "zodiac_sign",
  description: "Janm tarikh se zodiac sign (rashi) batata hai.",
  keywords: ["zodiac","rashi","star sign","sunsign"],
  argsHint: "dob: 'YYYY-MM-DD'",
  sampleArgs: {"dob":"2000-08-15"},
  expect: "Leo",
  handler: function (args) {
    const d = parseDateSafe(args.dob);
    if (!d) return "Error: dob 'YYYY-MM-DD' format me do.";
    const m = d.getMonth() + 1, day = d.getDate();
    const signs = [["Capricorn", 19], ["Aquarius", 18], ["Pisces", 20], ["Aries", 19], ["Taurus", 20], ["Gemini", 20], ["Cancer", 22], ["Leo", 22], ["Virgo", 22], ["Libra", 22], ["Scorpio", 21], ["Sagittarius", 21], ["Capricorn", 31]];
    const sign = day < signs[m - 1][1] ? signs[m - 1][0] : signs[m][0];
    return `Zodiac sign: ${sign} (DOB ${args.dob})`;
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
