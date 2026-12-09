// prime_check — FRIDAY Powers Library (pre-installed). Batata hai number prime hai ya nahi; composite ho to factors bhi.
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
  name: "prime_check",
  description: "Batata hai number prime hai ya nahi; composite ho to factors bhi.",
  keywords: ["prime","prime number","abhajya"],
  argsHint: "n: number",
  sampleArgs: {"n":29},
  expect: "prime",
  handler: function (args) {
    const n = Math.trunc(Number(args.n));
    if (!Number.isInteger(n) || n < 2) return "Error: 2 ya usse bada poora number do.";
    const factors = [];
    let m = n;
    for (let p = 2; p * p <= m; p++) { while (m % p === 0) { factors.push(p); m /= p; } }
    if (m > 1) factors.push(m);
    if (factors.length === 1) return `${n} ek prime number hai (sirf 1 aur khud se bhaag hota hai).`;
    return `${n} prime nahi hai. Factors: ${factors.join(" × ")} = ${n}.`;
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
