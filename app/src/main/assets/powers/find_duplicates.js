// find_duplicates — FRIDAY Powers Library (pre-installed). Folder me ek jaisi content wali duplicate files dhoondhta hai (size + hash se).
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
  name: "find_duplicates",
  description: "Folder me ek jaisi content wali duplicate files dhoondhta hai (size + hash se).",
  keywords: ["duplicate files","duplicate dhoondho","same file do baar"],
  argsHint: "path: string",
  sampleArgs: {"path":"data"},
  expect: "duplicate",
  handler: function (args) {
    const fs = require("fs"), path = require("path"), crypto = require("crypto");
    const root = String(args.path || ".");
    if (!fs.existsSync(root)) return `Error: Folder '${root}' nahi mila.`;
    const bySize = new Map();
    let scanned = 0;
    const walk = (dir, depth) => {
      if (depth > 8 || scanned > 2000) return;
      let entries;
      try { entries = fs.readdirSync(dir, { withFileTypes: true }); } catch { return; }
      for (const e of entries) {
        const full = path.join(dir, e.name);
        if (e.isDirectory()) { if (e.name !== "node_modules" && e.name !== ".git") walk(full, depth + 1); }
        else { try { const s = fs.statSync(full).size; if (s > 0) { if (!bySize.has(s)) bySize.set(s, []); bySize.get(s).push(full); scanned++; } } catch {} }
      }
    };
    walk(root, 0);
    const groups = [];
    for (const files of bySize.values()) {
      if (files.length < 2) continue;
      const byHash = new Map();
      for (const f of files) {
        try { const h = crypto.createHash("md5").update(fs.readFileSync(f)).digest("hex"); if (!byHash.has(h)) byHash.set(h, []); byHash.get(h).push(f); } catch {}
      }
      for (const g of byHash.values()) if (g.length > 1) groups.push(g);
    }
    if (!groups.length) return `'${root}' me koi duplicate file nahi mili (${scanned} files check hui).`;
    return `${groups.length} duplicate groups mile:\n` + groups.slice(0, 10).map((g, i) => `${i + 1}. ${g.join("  |  ")}`).join("\n");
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
