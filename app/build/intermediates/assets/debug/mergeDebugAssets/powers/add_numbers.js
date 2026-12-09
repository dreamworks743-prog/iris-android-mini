// add_numbers — FRIDAY Powers Library (pre-installed). Numbers ki list ka jod (sum) nikaalta hai.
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
  name: "add_numbers",
  description: "Numbers ki list ka jod (sum) nikaalta hai.",
  keywords: ["add","sum","plus","jod","total"],
  argsHint: "numbers: number[]",
  sampleArgs: {"numbers":[5,10,15]},
  expect: "30",
  handler: function (args) {
    const nums = Array.isArray(args.numbers) ? args.numbers.map(Number) : String(args.numbers || "").split(/[,\s]+/).filter(Boolean).map(Number);
    if (!nums.length || nums.some(isNaN)) return "Error: numbers ki sahi list do, jaise [5, 10, 15].";
    const sum = nums.reduce((a, b) => a + b, 0);
    return `Jod (sum): ${nums.join(" + ")} = ${parseFloat(sum.toPrecision(10))}`;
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
