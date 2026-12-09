// roman_numerals — FRIDAY Powers Library (pre-installed). Number ko Roman numerals me, ya Roman ko number me badalta hai.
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
  name: "roman_numerals",
  description: "Number ko Roman numerals me, ya Roman ko number me badalta hai.",
  keywords: ["roman numerals","roman number","roman me likho"],
  argsHint: "value?: number, roman?: string",
  sampleArgs: {"value":2026},
  expect: "MMXXVI",
  handler: function (args) {
    if (args.roman) {
      const VAL = { I: 1, V: 5, X: 10, L: 50, C: 100, D: 500, M: 1000 };
      const s = String(args.roman).toUpperCase().trim();
      if (!/^[IVXLCDM]+$/.test(s)) return "Error: sahi Roman numeral do (I, V, X, L, C, D, M).";
      let total = 0;
      for (let i = 0; i < s.length; i++) { const cur = VAL[s[i]], next = VAL[s[i + 1]] || 0; total += cur < next ? -cur : cur; }
      return `${s} = ${total}`;
    }
    let n = Math.trunc(Number(args.value));
    if (!n || n < 1 || n > 3999) return "Error: value 1-3999 ke beech do, ya roman do.";
    const TABLE = [[1000, "M"], [900, "CM"], [500, "D"], [400, "CD"], [100, "C"], [90, "XC"], [50, "L"], [40, "XL"], [10, "X"], [9, "IX"], [5, "V"], [4, "IV"], [1, "I"]];
    let out = "";
    for (const [v, r] of TABLE) { while (n >= v) { out += r; n -= v; } }
    return `${args.value} Roman me: ${out}`;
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
