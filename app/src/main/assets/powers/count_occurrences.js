// count_occurrences — FRIDAY Powers Library (pre-installed). Text me koi shabd kitni baar aaya hai, gin-ta hai.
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
  name: "count_occurrences",
  description: "Text me koi shabd kitni baar aaya hai, gin-ta hai.",
  keywords: ["count occurrences","kitni baar","word frequency one","shabd kitni baar aaya"],
  argsHint: "text: string, word: string",
  sampleArgs: {"text":"ram ram ram shyam","word":"ram"},
  expect: "3 baar",
  handler: function (args) {
    const t = String(args.text || ""), w = String(args.word || "");
    if (!t || !w) return "Error: text aur word dono do.";
    const count = t.split(new RegExp(w.replace(/[.*+?^${}()|[\]\\]/g, "\\$&"), "gi")).length - 1;
    return `'${w}' is text me ${count} baar aaya hai.`;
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
