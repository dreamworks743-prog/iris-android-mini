// cat_fact — FRIDAY Powers Library (pre-installed). Billi (cat) ke baare me ek random mazedaar fact deta hai.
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
  name: "cat_fact",
  description: "Billi (cat) ke baare me ek random mazedaar fact deta hai.",
  keywords: ["cat fact","billi fact","cat ke baare me"],
  argsHint: "",
  sampleArgs: {},
  expect: "Fact:",
  handler: async function (args) {
    try {
      const d = await fetchJson("https://catfact.ninja/fact", 8000);
      if (d && d.fact) return `Cat Fact: ${d.fact}`;
    } catch (e) { return `Error: Cat fact nahi aaya (${e.message}).`; }
    return "Error: Cat fact service jawab nahi de rahi.";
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
