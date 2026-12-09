// caption_stats — FRIDAY Powers Library (pre-installed). Caption ka hisaab deta hai — characters, words, hashtags, mentions (Instagram limits ke saath).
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
  name: "caption_stats",
  description: "Caption ka hisaab deta hai — characters, words, hashtags, mentions (Instagram limits ke saath).",
  keywords: ["caption count","caption stats","caption kitna bada"],
  argsHint: "caption: string",
  sampleArgs: {"caption":"Hello #ai #jarvis @princezx_01"},
  expect: "Hashtags: 2",
  handler: function (args) {
    const t = String(args.caption || "");
    if (!t) return "Error: caption do.";
    const hashtags = (t.match(/#[\p{L}0-9_]+/gu) || []).length;
    const mentions = (t.match(/@[\w.]+/g) || []).length;
    const words = t.trim().split(/\s+/).filter(Boolean).length;
    return `Caption stats — Characters: ${t.length}/2200 | Words: ${words} | Hashtags: ${hashtags}/30 | Mentions: ${mentions} | Lines: ${t.split("\n").length}`;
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
