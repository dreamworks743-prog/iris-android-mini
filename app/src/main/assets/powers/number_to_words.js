// number_to_words — FRIDAY Powers Library (pre-installed). Number ko English shabdon me likhta hai.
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
  name: "number_to_words",
  description: "Number ko English shabdon me likhta hai.",
  keywords: ["number to words","words me likho","number in words","shabdon me"],
  argsHint: "n: number",
  sampleArgs: {"n":1234},
  expect: "thousand",
  handler: function (args) {
    const n = Math.trunc(Number(args.n));
    if (isNaN(n) || Math.abs(n) > 999999999) return "Error: number do (99 karod tak).";
    const ONES = ["zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen"];
    const TENS = ["", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"];
    const two = (x) => (x < 20 ? ONES[x] : TENS[Math.floor(x / 10)] + (x % 10 ? "-" + ONES[x % 10] : ""));
    const three = (x) => (Math.floor(x / 100) ? ONES[Math.floor(x / 100)] + " hundred" + (x % 100 ? " " + two(x % 100) : "") : two(x));
    if (n === 0) return "0 = zero";
    const neg = n < 0; let m = Math.abs(n);
    const parts = [];
    const crore = Math.floor(m / 10000000); m %= 10000000;
    const lakh = Math.floor(m / 100000); m %= 100000;
    const thou = Math.floor(m / 1000); m %= 1000;
    if (crore) parts.push(two(crore) + " crore");
    if (lakh) parts.push(two(lakh) + " lakh");
    if (thou) parts.push(two(thou) + " thousand");
    if (m) parts.push(three(m));
    return `${args.n} = ${neg ? "minus " : ""}${parts.join(" ")}`;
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
