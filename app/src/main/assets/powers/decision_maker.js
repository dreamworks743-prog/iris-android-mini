// decision_maker — FRIDAY Powers Library (pre-installed). Haan/Naa/Shayad me random faisla deta hai jab user confuse ho.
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
  name: "decision_maker",
  description: "Haan/Naa/Shayad me random faisla deta hai jab user confuse ho.",
  keywords: ["decide karo","haan ya naa","decision","confuse hu"],
  argsHint: "question?: string",
  sampleArgs: {"question":"Aaj video upload karu?"},
  expect: "Jawaab:",
  handler: function (args) {
    const crypto = require("crypto");
    const options = ["Haan, bilkul kar do!", "Haan, aaj hi sahi din hai.", "Nahi, aaj रहने do.", "Nahi, kal par taalo.", "Shayad — pehle ek chhota step lo, phir dekho.", "50-50 hai — dil ki suno, ek coin flip bhi kar sakte ho."];
    const pick = options[crypto.randomInt(0, options.length)];
    return `Jawaab: ${pick}${args.question ? ` (Sawaal: ${args.question})` : ""} — ye mazakiya random faisla hai, aakhri faisla tumhara.`;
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
