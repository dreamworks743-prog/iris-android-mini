// caesar_cipher — FRIDAY Powers Library (pre-installed). Caesar cipher se text ko shift karke encode/decode karta hai.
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
  name: "caesar_cipher",
  description: "Caesar cipher se text ko shift karke encode/decode karta hai.",
  keywords: ["caesar cipher","cipher","shift code","secret code"],
  argsHint: "text: string, shift: number, mode: 'encode'|'decode'",
  sampleArgs: {"text":"abc","shift":2,"mode":"encode"},
  expect: "cde",
  handler: function (args) {
    const t = String(args.text || "");
    let shift = Math.trunc(Number(args.shift) || 0) % 26;
    if (String(args.mode || "encode").toLowerCase() === "decode") shift = -shift;
    if (!t) return "Error: text do.";
    return t.replace(/[a-zA-Z]/g, (c) => {
      const base = c <= "Z" ? 65 : 97;
      return String.fromCharCode(((c.charCodeAt(0) - base + shift + 26) % 26) + base);
    });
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
