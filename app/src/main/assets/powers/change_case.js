// change_case — FRIDAY Powers Library (pre-installed). Text ka case badalta hai (UPPER, lower, Title, camelCase, snake_case, kebab-case).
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
  name: "change_case",
  description: "Text ka case badalta hai (UPPER, lower, Title, camelCase, snake_case, kebab-case).",
  keywords: ["uppercase","lowercase","title case","camelcase","snake case","case change","bade akshar"],
  argsHint: "text: string, mode: 'upper'|'lower'|'title'|'camel'|'snake'|'kebab'",
  sampleArgs: {"text":"hello world from friday","mode":"title"},
  expect: "Hello World",
  handler: function (args) {
    const t = String(args.text || "");
    const mode = String(args.mode || "upper").toLowerCase();
    if (!t) return "Error: text do.";
    const words = t.toLowerCase().split(/[^a-zA-Z0-9]+/).filter(Boolean);
    switch (mode) {
      case "upper": return t.toUpperCase();
      case "lower": return t.toLowerCase();
      case "title": return t.toLowerCase().replace(/\b\w/g, (c) => c.toUpperCase());
      case "camel": return words.map((w, i) => (i ? w.charAt(0).toUpperCase() + w.slice(1) : w)).join("");
      case "snake": return words.join("_");
      case "kebab": return words.join("-");
      default: return "Error: mode upper, lower, title, camel, snake ya kebab me se do.";
    }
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
