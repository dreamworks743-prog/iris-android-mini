// convert_angle — FRIDAY Powers Library (pre-installed). Angle convert karta hai (degree, radian, gradian, turn).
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
const TABLE = {"degree":1,"deg":1,"radian":57.29578,"rad":57.29578,"gradian":0.9,"turn":360};
module.exports = {
  name: "convert_angle",
  description: "Angle convert karta hai (degree, radian, gradian, turn).",
  keywords: ["angle convert","degree to radian","radian","kon"],
  argsHint: "value: number, from: unit, to: unit",
  sampleArgs: {"value":180,"from":"degree","to":"radian"},
  expect: "3.141",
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
