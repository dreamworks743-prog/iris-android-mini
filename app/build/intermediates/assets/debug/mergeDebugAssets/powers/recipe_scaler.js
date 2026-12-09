// recipe_scaler — FRIDAY Powers Library (pre-installed). Recipe ki matra ko factor se badha/ghatakar nayi matrayein deta hai.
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
  name: "recipe_scaler",
  description: "Recipe ki matra ko factor se badha/ghatakar nayi matrayein deta hai.",
  keywords: ["recipe scaler","recipe badhao","double recipe","matra badlo"],
  argsHint: "text: string (e.g. '200g flour, 2 eggs'), factor: number",
  sampleArgs: {"text":"200g flour, 2 eggs, 100ml milk","factor":2},
  expect: "400g",
  handler: function (args) {
    const t = String(args.text || "");
    const f = Number(args.factor);
    if (!t || !f) return "Error: recipe text aur factor do (2 = double).";
    const scaled = t.replace(/(\d+(?:\.\d+)?)(\s*(?:g|kg|ml|l|cups?|tbsp|tsp|pcs?|pinch)?)/gi, (m, num, unit) => {
      const v = parseFloat(num) * f;
      return `${parseFloat(v.toFixed(2))}${unit}`;
    });
    return `Recipe × ${f}:\n${scaled}`;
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
