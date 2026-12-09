// dice_roll — FRIDAY Powers Library (pre-installed). Dice roll karta hai (jaise 2d6 — 2 dice, 6 side wale) aur har roll + total deta hai.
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
  name: "dice_roll",
  description: "Dice roll karta hai (jaise 2d6 — 2 dice, 6 side wale) aur har roll + total deta hai.",
  keywords: ["dice","dice roll","pansa","roll karo"],
  argsHint: "dice?: '2d6', sides?: number, count?: number",
  sampleArgs: {"dice":"2d6"},
  expect: "Total",
  handler: function (args) {
    const crypto = require("crypto");
    let count = 1, sides = 6;
    const m = String(args.dice || "").match(/^(\d+)\s*d\s*(\d+)$/i);
    if (m) { count = Number(m[1]); sides = Number(m[2]); }
    else { count = Math.trunc(Number(args.count) || 1); sides = Math.trunc(Number(args.sides) || 6); }
    if (count < 1 || count > 50 || sides < 2 || sides > 1000) return "Error: dice 1-50 aur sides 2-1000 ke beech do (jaise 2d6).";
    const rolls = Array.from({ length: count }, () => crypto.randomInt(1, sides + 1));
    return `Dice (${count}d${sides}): ${rolls.join(", ")} | Total: ${rolls.reduce((a, b) => a + b, 0)}`;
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
