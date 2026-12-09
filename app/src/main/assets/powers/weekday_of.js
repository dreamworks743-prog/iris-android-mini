// weekday_of — FRIDAY Powers Library (pre-installed). Kisi tarikh ka weekday (Somvaar/Mangalvaar...) batata hai.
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
  name: "weekday_of",
  description: "Kisi tarikh ka weekday (Somvaar/Mangalvaar...) batata hai.",
  keywords: ["weekday","kis din","day of week","somvaar mangalvaar"],
  argsHint: "date: 'YYYY-MM-DD'",
  sampleArgs: {"date":"2026-11-07"},
  expect: "Saturday",
  handler: function (args) {
    const d = parseDateSafe(args.date);
    if (!d) return "Error: date 'YYYY-MM-DD' format me do.";
    const en = d.toLocaleDateString("en-IN", { weekday: "long" });
    const hi = { Monday: "Somvaar", Tuesday: "Mangalvaar", Wednesday: "Budhvaar", Thursday: "Guruvaar", Friday: "Shukravaar", Saturday: "Shanivaar", Sunday: "Ravivaar" }[en];
    return `${args.date} ko ${en} (${hi}) hai.`;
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
