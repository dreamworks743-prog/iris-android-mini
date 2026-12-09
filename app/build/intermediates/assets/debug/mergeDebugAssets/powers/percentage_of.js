// percentage_of — FRIDAY Powers Library (pre-installed). Kisi value ka percentage nikaalta hai (X% of Y).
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
  name: "percentage_of",
  description: "Kisi value ka percentage nikaalta hai (X% of Y).",
  keywords: ["percent","percentage","of","pratishat"],
  argsHint: "percent: number, value: number",
  sampleArgs: {"percent":25,"value":800},
  expect: "200",
  handler: function (args) {
    const p = Number(args.percent), v = Number(args.value);
    if (isNaN(p) || isNaN(v)) return "Error: percent aur value dono numbers chahiye.";
    return `${p}% of ${v} = ${parseFloat(((p / 100) * v).toPrecision(10))}`;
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
