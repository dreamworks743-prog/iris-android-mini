// sort_lines — FRIDAY Powers Library (pre-installed). Text ki lines ko alphabetical order me lagata hai (chahe to duplicates hata kar).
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
  name: "sort_lines",
  description: "Text ki lines ko alphabetical order me lagata hai (chahe to duplicates hata kar).",
  keywords: ["sort lines","alphabetical","lines sort","order me lagao"],
  argsHint: "text: string, unique?: boolean",
  sampleArgs: {"text":"banana\napple\ncherry"},
  expect: "apple",
  handler: function (args) {
    let lines = String(args.text || "").split("\n").map((s) => s.trim()).filter(Boolean);
    if (!lines.length) return "Error: lines wala text do (har line alag).";
    lines.sort((a, b) => a.localeCompare(b));
    if (args.unique) lines = [...new Set(lines)];
    return lines.join("\n");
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
