// convert_volume — FRIDAY Powers Library (pre-installed). Volume convert karta hai (litre, gallon, ml, cup...).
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
const TABLE = {"ml":0.001,"litre":1,"liter":1,"l":1,"gallon":3.78541,"quart":0.946353,"pint":0.473176,"cup":0.236588,"tbsp":0.0147868,"tsp":0.00492892,"cubicm":1000};
module.exports = {
  name: "convert_volume",
  description: "Volume convert karta hai (litre, gallon, ml, cup...).",
  keywords: ["volume convert","litre to gallon","gallon","ml","aayatan"],
  argsHint: "value: number, from: unit, to: unit",
  sampleArgs: {"value":10,"from":"litre","to":"gallon"},
  expect: "2.64",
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
