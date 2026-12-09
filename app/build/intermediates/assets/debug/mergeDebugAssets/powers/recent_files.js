// recent_files — FRIDAY Powers Library (pre-installed). Folder me haal me badli (modified) files dikhata hai.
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
  name: "recent_files",
  description: "Folder me haal me badli (modified) files dikhata hai.",
  keywords: ["recent files","haal ki files","abhi badli files","latest files"],
  argsHint: "path: string, days?: number",
  sampleArgs: {"path":".","days":3650},
  expect: "Recent files",
  handler: function (args) {
    const fs = require("fs"), path = require("path");
    const root = String(args.path || ".");
    if (!fs.existsSync(root)) return `Error: Folder '${root}' nahi mila.`;
    const cutoff = Date.now() - Math.max(1, Number(args.days) || 7) * 86400000;
    const found = [];
    const walk = (dir, depth) => {
      if (depth > 8) return;
      let entries;
      try { entries = fs.readdirSync(dir, { withFileTypes: true }); } catch { return; }
      for (const e of entries) {
        const full = path.join(dir, e.name);
        if (e.isDirectory()) { if (e.name !== "node_modules" && e.name !== ".git") walk(full, depth + 1); }
        else { try { const st = fs.statSync(full); if (st.mtimeMs >= cutoff) found.push({ p: full, t: st.mtimeMs }); } catch {} }
      }
    };
    walk(root, 0);
    found.sort((a, b) => b.t - a.t);
    const top = found.slice(0, 10);
    if (!top.length) return `Recent files: pichhle ${args.days || 7} din me '${root}' me kuch nahi badla.`;
    return `Recent files (sabse nayi pehle):\n` + top.map((f, i) => `${i + 1}. ${f.p} — ${new Date(f.t).toLocaleString("en-IN")}`).join("\n");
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
