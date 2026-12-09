// average_numbers — FRIDAY Powers Library (pre-installed). List ka average (mean), median, mode, min aur max batata hai.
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
  name: "average_numbers",
  description: "List ka average (mean), median, mode, min aur max batata hai.",
  keywords: ["average","mean","median","mode","ausat"],
  argsHint: "numbers: number[]",
  sampleArgs: {"numbers":[10,20,30]},
  expect: "20",
  handler: function (args) {
    const nums = (Array.isArray(args.numbers) ? args.numbers.map(Number) : String(args.numbers || "").split(/[,\s]+/).filter(Boolean).map(Number)).filter((n) => !isNaN(n));
    if (!nums.length) return "Error: numbers ki list do.";
    const sorted = [...nums].sort((a, b) => a - b);
    const mean = nums.reduce((a, b) => a + b, 0) / nums.length;
    const mid = Math.floor(sorted.length / 2);
    const median = sorted.length % 2 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) / 2;
    const freq = {}; let mode = sorted[0], best = 0;
    for (const n of nums) { freq[n] = (freq[n] || 0) + 1; if (freq[n] > best) { best = freq[n]; mode = n; } }
    const f = (n) => parseFloat(n.toPrecision(8));
    return `Average (mean): ${f(mean)} | Median: ${f(median)} | Mode: ${f(mode)} | Sabse chhota: ${f(sorted[0])} | Sabse bada: ${f(sorted[sorted.length - 1])} | Kul numbers: ${nums.length}`;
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
