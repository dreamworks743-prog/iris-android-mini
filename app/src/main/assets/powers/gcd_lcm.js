// gcd_lcm — FRIDAY Powers Library (pre-installed). Do numbers ka GCD (sabse bada common divisor) aur LCM nikaalta hai.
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
  name: "gcd_lcm",
  description: "Do numbers ka GCD (sabse bada common divisor) aur LCM nikaalta hai.",
  keywords: ["gcd","lcm","hcf","divisor"],
  argsHint: "a: number, b: number",
  sampleArgs: {"a":12,"b":18},
  expect: "36",
  handler: function (args) {
    let a = Math.abs(Math.trunc(Number(args.a))), b = Math.abs(Math.trunc(Number(args.b)));
    if (!a || !b) return "Error: a aur b non-zero pure numbers chahiye.";
    const x = a, y = b;
    while (b) { const t = b; b = a % b; a = t; }
    const gcd = a, lcm = (x * y) / gcd;
    return `${x} aur ${y} ka GCD = ${gcd}, LCM = ${lcm}`;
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
