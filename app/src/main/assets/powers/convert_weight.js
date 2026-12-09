// convert_weight — FRIDAY Powers Library (pre-installed). Wajan convert karta hai (kg, pound, gram, ounce...).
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
const TABLE = {"mg":0.000001,"g":0.001,"gram":0.001,"kg":1,"kilogram":1,"tonne":1000,"lb":0.45359237,"pound":0.45359237,"oz":0.0283495231,"ounce":0.0283495231,"stone":6.35029};
module.exports = {
  name: "convert_weight",
  description: "Wajan convert karta hai (kg, pound, gram, ounce...).",
  keywords: ["convert weight","kg to pound","pound to kg","gram","wajan","weight convert"],
  argsHint: "value: number, from: unit, to: unit",
  sampleArgs: {"value":1,"from":"kg","to":"lb"},
  expect: "2.204",
  handler: function (args) {
    const v = Number(args.value);
    const norm = (u) => String(u || "").toLowerCase().replace(/s$/, "").trim();
    const from = TABLE[norm(args.from)], to = TABLE[norm(args.to)];
    if (isNaN(v)) return "Error: value number chahiye.";
    if (from == null || to == null) return `Error: unit samajh nahi aaya. Chal sakne wale units: ${Object.keys(TABLE).join(", ")}`;
    const out = (v * from) / to;
    const f = (n) => String(parseFloat(n.toPrecision(6)));
    return `${f(v)} ${args.from} = ${f(out)} ${args.to}`;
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
