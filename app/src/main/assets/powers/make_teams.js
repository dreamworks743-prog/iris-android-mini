// make_teams — FRIDAY Powers Library (pre-installed). Logon/cheezon ki list ko random teams me baant-ta hai.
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
  name: "make_teams",
  description: "Logon/cheezon ki list ko random teams me baant-ta hai.",
  keywords: ["make teams","team banao","teams divide","group banao"],
  argsHint: "items: list, teams: number",
  sampleArgs: {"items":["Aman","Ravi","Sita","Gita"],"teams":2},
  expect: "Team 1",
  handler: function (args) {
    const crypto = require("crypto");
    const items = [...(Array.isArray(args.items) ? args.items : String(args.items || "").split(",").map((s) => s.trim()).filter(Boolean))];
    const n = Math.trunc(Number(args.teams) || 2);
    if (items.length < n || n < 2) return "Error: teams kam se kam 2 aur items teams se zyada chahiye.";
    for (let i = items.length - 1; i > 0; i--) { const j = crypto.randomInt(0, i + 1); [items[i], items[j]] = [items[j], items[i]]; }
    const teams = Array.from({ length: n }, () => []);
    items.forEach((it, idx) => teams[idx % n].push(it));
    return teams.map((t, i) => `Team ${i + 1}: ${t.join(", ")}`).join("\n");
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
