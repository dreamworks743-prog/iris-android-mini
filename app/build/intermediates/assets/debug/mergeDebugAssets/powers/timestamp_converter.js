// timestamp_converter — FRIDAY Powers Library (pre-installed). Unix timestamp ko human date me, ya date ko timestamp me badalta hai.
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
  name: "timestamp_converter",
  description: "Unix timestamp ko human date me, ya date ko timestamp me badalta hai.",
  keywords: ["unix timestamp","epoch","timestamp to date","date to timestamp"],
  argsHint: "timestamp?: number (seconds), date?: 'YYYY-MM-DD'",
  sampleArgs: {"timestamp":1762347600},
  expect: "2025",
  handler: function (args) {
    if (args.timestamp != null && !isNaN(Number(args.timestamp))) {
      const d = new Date(Number(args.timestamp) * 1000);
      return `Timestamp ${args.timestamp} = ${d.toLocaleString("en-IN")} (UTC: ${d.toUTCString()})`;
    }
    const d = parseDateSafe(args.date);
    if (d) return `${args.date} ka Unix timestamp: ${Math.floor(d.getTime() / 1000)} seconds`;
    return "Error: timestamp (seconds) ya date do.";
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
