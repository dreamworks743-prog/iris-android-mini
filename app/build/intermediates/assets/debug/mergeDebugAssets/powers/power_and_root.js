// power_and_root — FRIDAY Powers Library (pre-installed). Number ka square, cube, square-root aur cube-root (ya di gayi power) nikaalta hai.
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
  name: "power_and_root",
  description: "Number ka square, cube, square-root aur cube-root (ya di gayi power) nikaalta hai.",
  keywords: ["square","cube","root","power","sqrt","varg"],
  argsHint: "value: number, power?: number",
  sampleArgs: {"value":16},
  expect: "256",
  handler: function (args) {
    const v = Number(args.value);
    if (isNaN(v)) return "Error: value number chahiye.";
    const f = (n) => parseFloat(n.toPrecision(8));
    let out = `${v} ka square = ${f(v * v)}, cube = ${f(v ** 3)}`;
    if (v >= 0) out += `, square root = ${f(Math.sqrt(v))}`;
    out += `, cube root = ${f(Math.cbrt(v))}`;
    if (args.power != null && !isNaN(Number(args.power))) out += ` | ${v}^${args.power} = ${f(v ** Number(args.power))}`;
    return out;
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
