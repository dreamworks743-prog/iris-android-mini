// find_empty_folders — FRIDAY Powers Library (pre-installed). Folder ke andar khaali (empty) folders dhoondhta hai.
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
  name: "find_empty_folders",
  description: "Folder ke andar khaali (empty) folders dhoondhta hai.",
  keywords: ["empty folders","khaali folder","khali folder dhoondho"],
  argsHint: "path: string",
  sampleArgs: {"path":"."},
  expect: "empty",
  handler: function (args) {
    const fs = require("fs"), path = require("path");
    const root = String(args.path || ".");
    if (!fs.existsSync(root)) return `Error: Folder '${root}' nahi mila.`;
    const empty = [];
    const walk = (dir, depth) => {
      if (depth > 4) return;
      let entries;
      try { entries = fs.readdirSync(dir, { withFileTypes: true }); } catch { return; }
      if (dir !== root && entries.length === 0) empty.push(dir);
      for (const e of entries) if (e.isDirectory() && e.name !== "node_modules" && e.name !== ".git") walk(path.join(dir, e.name), depth + 1);
    };
    walk(root, 0);
    return empty.length ? `${empty.length} khaali (empty) folders mile:\n` + empty.slice(0, 20).join("\n") : `'${root}' me koi khaali (empty) folder nahi mila (depth 4 tak dekha).`;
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
