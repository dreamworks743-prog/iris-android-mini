// subtitle_split — FRIDAY Powers Library (pre-installed). Lambi script ko subtitle-size tukdon me baant-ta hai (har tukda max N characters).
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
  name: "subtitle_split",
  description: "Lambi script ko subtitle-size tukdon me baant-ta hai (har tukda max N characters).",
  keywords: ["subtitle split","captions split","subtitle banao","text tod do"],
  argsHint: "text: string, max_chars?: number",
  sampleArgs: {"text":"Ye ek lambi script hai jise subtitle ke chhote tukdon me baantna hai taaki screen par saaf dikhe.","max_chars":40},
  expect: "1.",
  handler: function (args) {
    const t = String(args.text || "").trim();
    const max = Math.min(100, Math.max(10, Math.trunc(Number(args.max_chars) || 40)));
    if (!t) return "Error: text do.";
    const words = t.split(/\s+/);
    const chunks = [];
    let cur = "";
    for (const w of words) {
      if ((cur + " " + w).trim().length > max && cur) { chunks.push(cur.trim()); cur = w; }
      else cur += " " + w;
    }
    if (cur.trim()) chunks.push(cur.trim());
    return `Subtitle chunks (${chunks.length}):\n` + chunks.map((c, i) => `${i + 1}. ${c}`).join("\n");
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
