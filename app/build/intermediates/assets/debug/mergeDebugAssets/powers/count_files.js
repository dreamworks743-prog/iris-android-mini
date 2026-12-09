// count_files — FRIDAY Powers Library (pre-installed). Folder me kitni files hain (chahe to ek extension ki) gin-ta hai.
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
  name: "count_files",
  description: "Folder me kitni files hain (chahe to ek extension ki) gin-ta hai.",
  keywords: ["count files","kitni files","file count","files ginna"],
  argsHint: "path: string, extension?: string (e.g. '.mp4')",
  sampleArgs: {"path":"."},
  expect: "files",
  handler: function (args) {
    const fs = require("fs"), path = require("path");
    const root = String(args.path || ".");
    if (!fs.existsSync(root)) return `Error: Folder '${root}' nahi mila.`;
    const ext = args.extension ? String(args.extension).toLowerCase() : null;
    let count = 0;
    const walk = (dir, depth) => {
      if (depth > 12 || count > 100000) return;
      let entries;
      try { entries = fs.readdirSync(dir, { withFileTypes: true }); } catch { return; }
      for (const e of entries) {
        const full = path.join(dir, e.name);
        if (e.isDirectory()) { if (e.name !== "node_modules" && e.name !== ".git") walk(full, depth + 1); }
        else if (!ext || e.name.toLowerCase().endsWith(ext)) count++;
      }
    };
    walk(root, 0);
    return `'${root}' me kul ${count} files hain${ext ? ` (${ext} wali)` : ""} (node_modules/.git chhod kar).`;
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
