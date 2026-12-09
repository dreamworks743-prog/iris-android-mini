// binary_codec — FRIDAY Powers Library (pre-installed). Text ko binary (0/1) me badalta hai ya binary ko text me.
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
  name: "binary_codec",
  description: "Text ko binary (0/1) me badalta hai ya binary ko text me.",
  keywords: ["binary","text to binary","binary to text","0 1 code"],
  argsHint: "text: string, mode: 'encode'|'decode'",
  sampleArgs: {"text":"Hi","mode":"encode"},
  expect: "01001000",
  handler: function (args) {
    const t = String(args.text || "");
    if (!t) return "Error: text do.";
    if (String(args.mode || "encode").toLowerCase() === "decode") {
      const bytes = t.trim().split(/\s+/).map((b) => parseInt(b, 2));
      if (bytes.some(isNaN)) return "Error: sahi binary do (8-bit groups, space se alag).";
      return String.fromCharCode(...bytes);
    }
    return [...t].map((c) => c.charCodeAt(0).toString(2).padStart(8, "0")).join(" ");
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
