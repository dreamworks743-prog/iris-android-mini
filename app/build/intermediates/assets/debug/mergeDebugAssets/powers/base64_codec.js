// base64_codec — FRIDAY Powers Library (pre-installed). Text ko Base64 encode ya decode karta hai.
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
  name: "base64_codec",
  description: "Text ko Base64 encode ya decode karta hai.",
  keywords: ["base64","encode base64","decode base64"],
  argsHint: "text: string, mode: 'encode'|'decode'",
  sampleArgs: {"text":"FRIDAY","mode":"encode"},
  expect: "RlJJREFZ",
  handler: function (args) {
    const t = String(args.text || "");
    if (!t) return "Error: text do.";
    try {
      return String(args.mode || "encode").toLowerCase() === "decode"
        ? Buffer.from(t, "base64").toString("utf-8")
        : Buffer.from(t, "utf-8").toString("base64");
    } catch (e) { return `Error: Base64 ${args.mode} fail: ${e.message}`; }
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
