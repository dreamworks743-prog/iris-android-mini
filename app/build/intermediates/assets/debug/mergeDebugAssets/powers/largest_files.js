// largest_files — FRIDAY Powers Library (pre-installed). Folder ki sabse badi files ki list deta hai.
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
  name: "largest_files",
  description: "Folder ki sabse badi files ki list deta hai.",
  keywords: ["largest files","sabse badi file","big files","space kahan ja raha"],
  argsHint: "path: string, count?: number",
  sampleArgs: {"path":".","count":3},
  expect: "Sabse badi",
  handler: function (args) {
    const fs = require("fs"), path = require("path");
    const root = String(args.path || ".");
    if (!fs.existsSync(root)) return `Error: Folder '${root}' nahi mila.`;
    const found = [];
    const walk = (dir, depth) => {
      if (depth > 10 || found.length > 20000) return;
      let entries;
      try { entries = fs.readdirSync(dir, { withFileTypes: true }); } catch { return; }
      for (const e of entries) {
        const full = path.join(dir, e.name);
        if (e.isDirectory()) { if (e.name !== "node_modules" && e.name !== ".git") walk(full, depth + 1); }
        else { try { found.push({ p: full, s: fs.statSync(full).size }); } catch {} }
      }
    };
    walk(root, 0);
    found.sort((a, b) => b.s - a.s);
    const top = found.slice(0, Math.min(20, Math.trunc(Number(args.count) || 5)));
    if (!top.length) return `'${root}' me koi file nahi mili.`;
    const human = (n) => (n >= 1e9 ? (n / 1e9).toFixed(2) + " GB" : n >= 1e6 ? (n / 1e6).toFixed(2) + " MB" : n >= 1e3 ? (n / 1e3).toFixed(1) + " KB" : n + " B");
    return `Sabse badi files '${root}' me:\n` + top.map((f, i) => `${i + 1}. ${f.p} — ${human(f.s)}`).join("\n");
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
