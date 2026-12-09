// word_count — FRIDAY Powers Library (pre-installed). Text ke words, characters, sentences aur lines gin-ta hai.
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
  name: "word_count",
  description: "Text ke words, characters, sentences aur lines gin-ta hai.",
  keywords: ["word count","count words","shabd ginna","character count"],
  argsHint: "text: string",
  sampleArgs: {"text":"FRIDAY is a helpful assistant"},
  expect: "Words: 5",
  handler: function (args) {
    const t = String(args.text || "");
    if (!t.trim()) return "Error: text do jise ginna hai.";
    const words = t.trim().split(/\s+/).filter(Boolean).length;
    const sentences = (t.match(/[.!?]+/g) || []).length;
    return `Words: ${words} | Characters: ${t.length} (bina space ke ${t.replace(/\s/g, "").length}) | Sentences: ${sentences} | Lines: ${t.split("\n").length}`;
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
