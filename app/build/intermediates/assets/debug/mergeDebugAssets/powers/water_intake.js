// water_intake — FRIDAY Powers Library (pre-installed). Wajan ke hisaab se roz kitna paani peena chahiye batata hai.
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
  name: "water_intake",
  description: "Wajan ke hisaab se roz kitna paani peena chahiye batata hai.",
  keywords: ["water intake","paani kitna peena","hydration"],
  argsHint: "weight_kg: number",
  sampleArgs: {"weight_kg":70},
  expect: "litre",
  handler: function (args) {
    const w = Number(args.weight_kg);
    if (!w) return "Error: weight_kg do.";
    const litres = (w * 35) / 1000;
    return `Roz ka paani: lagbhag ${litres.toFixed(2)} litre (takreeban ${Math.round(litres / 0.25)} glass), ${w} kg wajan par (35 ml per kg). Garmi/exercise me thoda zyada.`;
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
