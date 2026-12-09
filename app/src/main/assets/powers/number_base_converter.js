// number_base_converter — FRIDAY Powers Library (pre-installed). Number ko binary/octal/decimal/hex ke beech convert karta hai.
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
  name: "number_base_converter",
  description: "Number ko binary/octal/decimal/hex ke beech convert karta hai.",
  keywords: ["binary convert","hex convert","base converter","decimal to binary","hexadecimal"],
  argsHint: "value: string, from_base: number, to_base: number",
  sampleArgs: {"value":"255","from_base":10,"to_base":16},
  expect: "FF",
  handler: function (args) {
    const from = Number(args.from_base), to = Number(args.to_base);
    if (![2, 8, 10, 16].includes(from) || ![2, 8, 10, 16].includes(to)) return "Error: bases 2, 8, 10 ya 16 me se do.";
    const dec = parseInt(String(args.value || ""), from);
    if (isNaN(dec)) return `Error: '${args.value}' base ${from} me sahi number nahi hai.`;
    return `${args.value} (base ${from}) = ${dec.toString(to).toUpperCase()} (base ${to})`;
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
