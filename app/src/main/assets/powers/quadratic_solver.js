// quadratic_solver — FRIDAY Powers Library (pre-installed). Quadratic equation (ax² + bx + c = 0) ke roots nikaalta hai.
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
  name: "quadratic_solver",
  description: "Quadratic equation (ax² + bx + c = 0) ke roots nikaalta hai.",
  keywords: ["quadratic","equation roots","ax2 bx c","roots nikaalo"],
  argsHint: "a: number, b: number, c: number",
  sampleArgs: {"a":1,"b":-3,"c":2},
  expect: "x1 = 2",
  handler: function (args) {
    const a = Number(args.a), b = Number(args.b), c = Number(args.c);
    if (!a || [a, b, c].some(isNaN)) return "Error: a (0 nahi), b aur c numbers do.";
    const d = b * b - 4 * a * c;
    const f = (n) => parseFloat(n.toPrecision(8));
    if (d < 0) return `Discriminant ${f(d)} negative hai — asal (real) roots nahi hain, complex roots honge.`;
    const x1 = (-b + Math.sqrt(d)) / (2 * a), x2 = (-b - Math.sqrt(d)) / (2 * a);
    return `${a}x² + ${b}x + ${c} = 0 ke roots: x1 = ${f(x1)}, x2 = ${f(x2)}`;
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
