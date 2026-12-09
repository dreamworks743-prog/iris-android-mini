// bio_generator — FRIDAY Powers Library (pre-installed). Role aur keywords se Instagram/YouTube bio ke options banata hai.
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
  name: "bio_generator",
  description: "Role aur keywords se Instagram/YouTube bio ke options banata hai.",
  keywords: ["bio generator","bio banao","instagram bio","profile bio"],
  argsHint: "role: string, keywords?: string",
  sampleArgs: {"role":"video editor","keywords":"AI, Python"},
  expect: "Bio options:",
  handler: function (args) {
    const role = String(args.role || "").trim();
    if (!role) return "Error: role do, jaise 'video editor'.";
    const kw = String(args.keywords || "").trim();
    const bios = [
      `🎬 ${role}${kw ? ` | ${kw}` : ""}\n📩 DM for collab\n👇 Latest video dekho`,
      `🚀 ${role} — roz nayi cheez seekhta hu${kw ? ` (${kw})` : ""}\n📍 India\n✨ Follow for daily tips`,
      `${role} 💻${kw ? ` • ${kw}` : ""}\n🎯 Helping creators grow\n⬇️ Nayi video har hafte`,
    ];
    return "Bio options:\n" + bios.map((b, i) => `--- Option ${i + 1} ---\n${b}`).join("\n");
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
