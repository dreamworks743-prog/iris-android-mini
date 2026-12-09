// world_clock — FRIDAY Powers Library (pre-installed). Duniya ke shehron ka abhi ka time batata hai (London, Dubai, New York...).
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
  name: "world_clock",
  description: "Duniya ke shehron ka abhi ka time batata hai (London, Dubai, New York...).",
  keywords: ["world clock","time in london","dubai time","america time","time zone"],
  argsHint: "city: string (London, Dubai, New York, Tokyo, Singapore, Sydney, Paris, Los Angeles) ya IANA zone",
  sampleArgs: {"city":"London"},
  expect: "London",
  handler: function (args) {
    const ZONES = { london: "Europe/London", dubai: "Asia/Dubai", "new york": "America/New_York", tokyo: "Asia/Tokyo", singapore: "Asia/Singapore", sydney: "Australia/Sydney", paris: "Europe/Paris", "los angeles": "America/Los_Angeles", india: "Asia/Kolkata", delhi: "Asia/Kolkata", pakistan: "Asia/Karachi", bangladesh: "Asia/Dhaka", nepal: "Asia/Kathmandu", china: "Asia/Shanghai", beijing: "Asia/Shanghai", toronto: "America/Toronto", chicago: "America/Chicago" };
    const q = String(args.city || "").trim();
    const zone = ZONES[q.toLowerCase()] || (q.includes("/") ? q : null);
    if (!zone) return `Error: '${q}' ke liye time zone nahi mila. In me se puchho: ${Object.keys(ZONES).join(", ")} — ya seedha IANA zone do jaise 'Europe/London'.`;
    try {
      const t = new Date().toLocaleString("en-IN", { timeZone: zone, weekday: "long", day: "numeric", month: "short", hour: "numeric", minute: "2-digit", second: "2-digit", hour12: true });
      return `${q} me abhi: ${t} (${zone})`;
    } catch { return `Error: zone '${zone}' galat hai.`; }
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
