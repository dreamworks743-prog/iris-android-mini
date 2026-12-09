// coin_flip — FRIDAY Powers Library (pre-installed). Sikka uchhaalta hai (heads/tails) — ek ya kai baar.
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
  name: "coin_flip",
  description: "Sikka uchhaalta hai (heads/tails) — ek ya kai baar.",
  keywords: ["coin flip","sikka","heads tails","toss"],
  argsHint: "times?: number",
  sampleArgs: {"times":5},
  expect: "Heads",
  handler: function (args) {
    const crypto = require("crypto");
    const n = Math.min(100, Math.max(1, Math.trunc(Number(args.times) || 1)));
    const results = Array.from({ length: n }, () => (crypto.randomInt(0, 2) === 0 ? "Heads" : "Tails"));
    const h = results.filter((r) => r === "Heads").length;
    return `Coin flip × ${n}: ${results.join(", ")} | Heads: ${h}, Tails: ${n - h}`;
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
