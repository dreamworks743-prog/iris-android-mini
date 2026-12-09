// multiply_numbers — FRIDAY Powers Library (pre-installed). Numbers ki list ka guna (product) nikaalta hai.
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
  name: "multiply_numbers",
  description: "Numbers ki list ka guna (product) nikaalta hai.",
  keywords: ["multiply","product","guna","times"],
  argsHint: "numbers: number[]",
  sampleArgs: {"numbers":[2,3,4]},
  expect: "24",
  handler: function (args) {
    const nums = Array.isArray(args.numbers) ? args.numbers.map(Number) : String(args.numbers || "").split(/[,\s]+/).filter(Boolean).map(Number);
    if (!nums.length || nums.some(isNaN)) return "Error: numbers ki sahi list do.";
    const prod = nums.reduce((a, b) => a * b, 1);
    return `Guna (product): ${nums.join(" × ")} = ${parseFloat(prod.toPrecision(10))}`;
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
