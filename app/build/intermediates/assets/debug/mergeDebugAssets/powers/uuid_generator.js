// uuid_generator — FRIDAY Powers Library (pre-installed). Random UUID(s) banata hai (IDs ke liye).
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
  name: "uuid_generator",
  description: "Random UUID(s) banata hai (IDs ke liye).",
  keywords: ["uuid","guid","unique id banao","random id"],
  argsHint: "count?: number",
  sampleArgs: {"count":2},
  expect: "UUID",
  handler: function (args) {
    const crypto = require("crypto");
    const n = Math.min(20, Math.max(1, Math.trunc(Number(args.count) || 1)));
    const list = Array.from({ length: n }, () => crypto.randomUUID());
    return `UUID${n > 1 ? "s" : ""}:\n` + list.join("\n");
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
