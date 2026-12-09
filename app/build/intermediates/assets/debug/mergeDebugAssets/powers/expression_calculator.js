// expression_calculator — FRIDAY Powers Library (pre-installed). Poora maths expression hisaab karta hai (brackets, + − × ÷, power) — surakshit parser se.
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
  name: "expression_calculator",
  description: "Poora maths expression hisaab karta hai (brackets, + − × ÷, power) — surakshit parser se.",
  keywords: ["calculate","hisaab karo","calculator","expression","maths karo"],
  argsHint: "expression: string, e.g. '2 + 3 * (4 - 1)'",
  sampleArgs: {"expression":"2 + 3 * (4 - 1)"},
  expect: "= 11",
  handler: function (args) {
    const src = String(args.expression || "").replace(/×/g, "*").replace(/÷/g, "/").replace(/\^/g, "**");
    if (!src.trim() || /[^0-9+\-*/().\s%]/.test(src.replace("**", ""))) return "Error: expression me sirf numbers, + - * / % ** aur brackets chalte hain.";
    let pos = 0;
    const skipWs = () => { while (src[pos] === " ") pos++; };
    const eat = (ch) => { skipWs(); if (src[pos] === ch) { pos++; return true; } return false; };
    function parseExpr() { let v = parseTerm(); for (;;) { skipWs(); if (eat("+")) v += parseTerm(); else if (eat("-")) v -= parseTerm(); else return v; } }
    function parseTerm() { let v = parseFactor(); for (;;) { skipWs(); if (src.startsWith("**", pos)) { pos += 2; v = Math.pow(v, parseFactor()); } else if (eat("*")) v *= parseFactor(); else if (eat("/")) v /= parseFactor(); else if (eat("%")) v %= parseFactor(); else return v; } }
    function parseFactor() {
      skipWs();
      if (eat("(")) { const v = parseExpr(); skipWs(); eat(")"); return v; }
      if (eat("-")) return -parseFactor();
      if (eat("+")) return parseFactor();
      skipWs();
      let num = "";
      while (pos < src.length && /[0-9.]/.test(src[pos])) num += src[pos++];
      if (!num) throw new Error("number expected");
      return parseFloat(num);
    }
    try {
      const val = parseExpr();
      skipWs();
      if (pos < src.length) return "Error: expression aadha parse hua — brackets check karo.";
      return `${args.expression} = ${parseFloat(val.toPrecision(10))}`;
    } catch (e) { return `Error: expression samajh nahi aaya (${e.message}).`; }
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
