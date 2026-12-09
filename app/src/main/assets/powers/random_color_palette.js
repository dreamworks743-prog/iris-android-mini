// random_color_palette — FRIDAY Powers Library (pre-installed). Random rangon (hex codes) ki palette banata hai — design/thumbnail ke liye.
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
  name: "random_color_palette",
  description: "Random rangon (hex codes) ki palette banata hai — design/thumbnail ke liye.",
  keywords: ["color palette","rang banao","random color","hex color"],
  argsHint: "count?: number",
  sampleArgs: {"count":4},
  expect: "#",
  handler: function (args) {
    const crypto = require("crypto");
    const n = Math.min(10, Math.max(1, Math.trunc(Number(args.count) || 4)));
    const hex = () => "#" + crypto.randomBytes(3).toString("hex").toUpperCase();
    return `Color palette (${n}):\n` + Array.from({ length: n }, (_, i) => `${i + 1}. ${hex()}`).join("\n");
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
