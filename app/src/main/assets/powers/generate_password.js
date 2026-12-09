// generate_password — FRIDAY Powers Library (pre-installed). Mazboot random password banata hai (crypto-random).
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
  name: "generate_password",
  description: "Mazboot random password banata hai (crypto-random).",
  keywords: ["password banao","generate password","strong password","random password"],
  argsHint: "length?: number (8-64), symbols?: boolean",
  sampleArgs: {"length":16,"symbols":true},
  expect: "Password:",
  handler: function (args) {
    const crypto = require("crypto");
    let len = Math.min(64, Math.max(8, Math.trunc(Number(args.length) || 16)));
    let chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
    if (args.symbols !== false) chars += "!@#$%^&*()-_=+";
    let out = "";
    const bytes = crypto.randomBytes(len * 2);
    for (let i = 0; out.length < len && i < bytes.length; i++) out += chars[bytes[i] % chars.length];
    return `Password: ${out} (${len} characters, crypto-random)`;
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
