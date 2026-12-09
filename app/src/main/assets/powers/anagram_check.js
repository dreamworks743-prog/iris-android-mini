// anagram_check — FRIDAY Powers Library (pre-installed). Batata hai do shabdon/text anagram hain ya nahi.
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
  name: "anagram_check",
  description: "Batata hai do shabdon/text anagram hain ya nahi.",
  keywords: ["anagram","anagram check"],
  argsHint: "a: string, b: string",
  sampleArgs: {"a":"listen","b":"silent"},
  expect: "anagram",
  handler: function (args) {
    const norm = (s) => String(s || "").toLowerCase().replace(/[^a-z0-9]/g, "").split("").sort().join("");
    const a = norm(args.a), b = norm(args.b);
    if (!a || !b) return "Error: a aur b dono texts do.";
    return a === b ? `Haan! '${args.a}' aur '${args.b}' anagram hain — unhi aksharon se bane hain.` : `Nahi, '${args.a}' aur '${args.b}' anagram nahi hain.`;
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
