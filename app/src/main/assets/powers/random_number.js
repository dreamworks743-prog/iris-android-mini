// random_number — FRIDAY Powers Library (pre-installed). Range me random numbers banata hai.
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
  name: "random_number",
  description: "Range me random numbers banata hai.",
  keywords: ["random number","random number banao","pick number"],
  argsHint: "min: number, max: number, count?: number, unique?: boolean",
  sampleArgs: {"min":1,"max":100,"count":3},
  expect: "Random Numbers",
  handler: function (args) {
    const crypto = require("crypto");
    const min = Math.trunc(Number(args.min)), max = Math.trunc(Number(args.max));
    const count = Math.min(100, Math.max(1, Math.trunc(Number(args.count) || 1)));
    if (isNaN(min) || isNaN(max) || max < min) return "Error: min aur max sahi do (max >= min).";
    if (args.unique && max - min + 1 < count) return "Error: unique numbers ke liye range chhota hai.";
    const out = new Set();
    while (out.size < count) { const v = crypto.randomInt(min, max + 1); if (args.unique) out.add(v); else { out.add(v + Math.random()); } }
    const list = [...out].map((v) => (args.unique ? v : Math.floor(v)));
    return `Random Numbers (${min}-${max}): ${args.unique ? [...out].join(", ") : list.join(", ")}`;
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
