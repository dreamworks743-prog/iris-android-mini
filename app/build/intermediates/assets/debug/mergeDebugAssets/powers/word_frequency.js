// word_frequency — FRIDAY Powers Library (pre-installed). Text me sabse zyada baar aaye shabdon ki list deta hai.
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
  name: "word_frequency",
  description: "Text me sabse zyada baar aaye shabdon ki list deta hai.",
  keywords: ["word frequency","top words","sabse zyada shabd","common words"],
  argsHint: "text: string, top?: number",
  sampleArgs: {"text":"ram shyam ram ram shyam"},
  expect: "ram — 3",
  handler: function (args) {
    const t = String(args.text || "").toLowerCase();
    const words = t.match(/[a-z0-9\u0900-\u097F]+/gi) || [];
    if (!words.length) return "Error: text do.";
    const freq = {};
    for (const w of words) freq[w] = (freq[w] || 0) + 1;
    const top = Object.entries(freq).sort((a, b) => b[1] - a[1]).slice(0, Math.min(20, Math.trunc(Number(args.top) || 10)));
    return "Sabse zyada aaye shabd:\n" + top.map(([w, c], i) => `${i + 1}. ${w} — ${c} baar`).join("\n");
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
