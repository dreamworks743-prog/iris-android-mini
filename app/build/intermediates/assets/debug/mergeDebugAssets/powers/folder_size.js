// folder_size — FRIDAY Powers Library (pre-installed). Ek folder ka kul size aur file count batata hai.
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
  name: "folder_size",
  description: "Ek folder ka kul size aur file count batata hai.",
  keywords: ["folder size","folder kitna bada","directory size"],
  argsHint: "path: string",
  sampleArgs: {"path":"."},
  expect: "Size:",
  handler: function (args) {
    const fs = require("fs"), path = require("path");
    const root = String(args.path || ".");
    if (!fs.existsSync(root)) return `Error: Folder '${root}' nahi mila.`;
    let bytes = 0, files = 0, skipped = 0;
    const walk = (dir, depth) => {
      if (depth > 12 || files > 50000) return;
      let entries;
      try { entries = fs.readdirSync(dir, { withFileTypes: true }); } catch { skipped++; return; }
      for (const e of entries) {
        const full = path.join(dir, e.name);
        if (e.isDirectory()) { if (e.name !== "node_modules" && e.name !== ".git") walk(full, depth + 1); }
        else { try { bytes += fs.statSync(full).size; files++; } catch { skipped++; } }
      }
    };
    walk(root, 0);
    const human = bytes >= 1e9 ? (bytes / 1e9).toFixed(2) + " GB" : bytes >= 1e6 ? (bytes / 1e6).toFixed(2) + " MB" : bytes >= 1e3 ? (bytes / 1e3).toFixed(1) + " KB" : bytes + " B";
    return `Folder '${root}' ka Size: ${human} (${bytes.toLocaleString("en-IN")} bytes), kul ${files} files${skipped ? `, ${skipped} skip hue` : ""}. (node_modules aur .git gin-ti me nahi liye.)`;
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
