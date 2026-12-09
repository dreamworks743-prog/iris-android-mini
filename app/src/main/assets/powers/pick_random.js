// pick_random — FRIDAY Powers Library (pre-installed). Di gayi list me se ek random cheez chunta hai.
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
  name: "pick_random",
  description: "Di gayi list me se ek random cheez chunta hai.",
  keywords: ["pick one","random pick","ek chun lo","kaunsi wali"],
  argsHint: "items: string[] ya 'a, b, c'",
  sampleArgs: {"items":["chai","coffee","juice"]},
  expect: "Pick:",
  handler: function (args) {
    const crypto = require("crypto");
    const items = Array.isArray(args.items) ? args.items : String(args.items || "").split(",").map((s) => s.trim()).filter(Boolean);
    if (!items.length) return "Error: items ki list do.";
    return `Pick: ${items[crypto.randomInt(0, items.length)]} (${items.length} options me se random)`;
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
