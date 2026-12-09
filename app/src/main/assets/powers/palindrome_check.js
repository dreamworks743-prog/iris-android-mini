// palindrome_check — FRIDAY Powers Library (pre-installed). Batata hai text palindrome hai ya nahi (aage-peeche ek jaisa).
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
  name: "palindrome_check",
  description: "Batata hai text palindrome hai ya nahi (aage-peeche ek jaisa).",
  keywords: ["palindrome","palindrome check"],
  argsHint: "text: string",
  sampleArgs: {"text":"Madam"},
  expect: "palindrome hai",
  handler: function (args) {
    const raw = String(args.text || "");
    const clean = raw.toLowerCase().replace(/[^a-z0-9]/g, "");
    if (!clean) return "Error: text do.";
    const rev = [...clean].reverse().join("");
    return clean === rev ? `Haan, '${raw}' ek palindrome hai — aage se aur peeche se ek jaisa padha jata hai.` : `Nahi, '${raw}' palindrome nahi hai (ulta: ${[...raw].reverse().join("")}).`;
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
