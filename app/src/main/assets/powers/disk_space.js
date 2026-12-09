// disk_space — FRIDAY Powers Library (pre-installed). PC ki disk (current drive) me kitni jagah khaali hai batata hai.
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
  name: "disk_space",
  description: "PC ki disk (current drive) me kitni jagah khaali hai batata hai.",
  keywords: ["disk space","kitni jagah khaali","storage full","drive space"],
  argsHint: "",
  sampleArgs: {},
  expect: "Free",
  handler: function (args) {
    const fs = require("fs");
    try {
      const st = fs.statfsSync(process.cwd());
      const total = st.blocks * st.bsize, free = st.bavail * st.bsize;
      const gb = (n) => (n / 1e9).toFixed(1);
      return `Disk: Kul ${gb(total)} GB, Free (khaali) ${gb(free)} GB, bhara hua ${gb(total - free)} GB (${(((total - free) / total) * 100).toFixed(0)}% full).`;
    } catch (e) { return `Error: Disk space nahi padh paya (${e.message}).`; }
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
