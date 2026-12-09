// file_info — FRIDAY Powers Library (pre-installed). Ek file ki jaankari deta hai — size, kab bani, kab badli.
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
  name: "file_info",
  description: "Ek file ki jaankari deta hai — size, kab bani, kab badli.",
  keywords: ["file info","file details","file kab bani"],
  argsHint: "path: string",
  sampleArgs: {"path":"package.json"},
  expect: "Size:",
  handler: function (args) {
    const fs = require("fs");
    const p = String(args.path || "");
    if (!p || !fs.existsSync(p)) return `Error: File '${p}' nahi mili.`;
    const st = fs.statSync(p);
    const human = st.size >= 1e6 ? (st.size / 1e6).toFixed(2) + " MB" : st.size >= 1e3 ? (st.size / 1e3).toFixed(1) + " KB" : st.size + " B";
    return `File: ${p} | Size: ${human} (${st.size.toLocaleString("en-IN")} bytes) | Bani (created): ${st.birthtime.toLocaleString("en-IN")} | Aakhri badlaav (modified): ${st.mtime.toLocaleString("en-IN")} | Type: ${st.isDirectory() ? "folder" : "file"}`;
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
