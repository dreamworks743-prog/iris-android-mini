// convert_temperature — FRIDAY Powers Library (pre-installed). Temperature convert karta hai (Celsius, Fahrenheit, Kelvin).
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
  name: "convert_temperature",
  description: "Temperature convert karta hai (Celsius, Fahrenheit, Kelvin).",
  keywords: ["temperature convert","celsius to fahrenheit","fahrenheit","taapmaan"],
  argsHint: "value: number, from: 'C'|'F'|'K', to: 'C'|'F'|'K'",
  sampleArgs: {"value":100,"from":"C","to":"F"},
  expect: "212",
  handler: function (args) {
    const v = Number(args.value);
    const from = String(args.from || "").toUpperCase().charAt(0), to = String(args.to || "").toUpperCase().charAt(0);
    if (isNaN(v) || !"CFK".includes(from) || !"CFK".includes(to)) return "Error: value aur C/F/K units chahiye. Example: 100, from 'C', to 'F'.";
    const c = from === "C" ? v : from === "F" ? (v - 32) * 5 / 9 : v - 273.15;
    const out = to === "C" ? c : to === "F" ? c * 9 / 5 + 32 : c + 273.15;
    const names = { C: "°C Celsius", F: "°F Fahrenheit", K: "K Kelvin" };
    return `${v} ${names[from]} = ${parseFloat(out.toPrecision(6))} ${names[to]}`;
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
