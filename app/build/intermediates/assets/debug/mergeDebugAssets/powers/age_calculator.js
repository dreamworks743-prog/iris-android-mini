// age_calculator — FRIDAY Powers Library (pre-installed). Janm tarikh (DOB) se asal umr — saal, mahine, din — nikaalta hai.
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
  name: "age_calculator",
  description: "Janm tarikh (DOB) se asal umr — saal, mahine, din — nikaalta hai.",
  keywords: ["age","umr","age calculator","kitne saal ka","date of birth"],
  argsHint: "dob: 'YYYY-MM-DD'",
  sampleArgs: {"dob":"2000-06-15"},
  expect: "saal",
  handler: function (args) {
    const dob = parseDateSafe(args.dob);
    if (!dob) return "Error: dob 'YYYY-MM-DD' format me do, jaise 2000-06-15.";
    const now = new Date();
    if (dob > now) return "Error: DOB aaj se aage ki hai.";
    let y = now.getFullYear() - dob.getFullYear(), m = now.getMonth() - dob.getMonth(), d = now.getDate() - dob.getDate();
    if (d < 0) { m--; d += new Date(now.getFullYear(), now.getMonth(), 0).getDate(); }
    if (m < 0) { y--; m += 12; }
    const days = Math.floor((now - dob) / 86400000);
    return `Age: ${y} saal, ${m} mahine, ${d} din (kul ${days.toLocaleString("en-IN")} din). Agla birthday: ${new Date(now.getFullYear() + (now > new Date(now.getFullYear(), dob.getMonth(), dob.getDate()) ? 1 : 0), dob.getMonth(), dob.getDate()).toDateString()}.`;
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
