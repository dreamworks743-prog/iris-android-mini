// convert_data — FRIDAY Powers Library (pre-installed). Data size convert karta hai (KB, MB, GB, TB, bits).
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
  name: "convert_data",
  description: "Data size convert karta hai (KB, MB, GB, TB, bits).",
  keywords: ["data size","mb to gb","gb to mb","storage convert","file size convert"],
  argsHint: "value: number, from: unit, to: unit",
  sampleArgs: {"value":1024,"from":"MB","to":"GB"},
  expect: "1 GB",
  handler: function (args) {
    const table = { bit: 0.125, b: 1, byte: 1, kb: 1024, mb: 1024 ** 2, gb: 1024 ** 3, tb: 1024 ** 4, pb: 1024 ** 5 };
    const v = Number(args.value);
    const from = table[String(args.from || "").toLowerCase()], to = table[String(args.to || "").toLowerCase()];
    if (isNaN(v) || from == null || to == null) return "Error: value aur units (bit, B, KB, MB, GB, TB, PB) chahiye.";
    const out = (v * from) / to;
    return `${v} ${args.from} = ${String(parseFloat(out.toPrecision(6)))} ${args.to}`;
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
