// inspirational_quote — FRIDAY Powers Library (pre-installed). Ek inspirational quote laata hai.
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
  name: "inspirational_quote",
  description: "Ek inspirational quote laata hai.",
  keywords: ["quote","inspirational","motivation quote","suvichaar"],
  argsHint: "",
  sampleArgs: {},
  expect: "—",
  handler: async function (args) {
    try {
      const d = await fetchJson("https://dummyjson.com/quotes/random", 8000);
      if (d && d.quote) return `"${d.quote}" — ${d.author}`;
    } catch (e) { return `Error: Quote nahi aaya (${e.message}).`; }
    return "Error: Quote service abhi jawab nahi de rahi.";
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
