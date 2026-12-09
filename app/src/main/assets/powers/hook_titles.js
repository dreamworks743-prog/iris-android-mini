// hook_titles — FRIDAY Powers Library (pre-installed). Topic par YouTube/Reels ke liye catchy title ideas (hooks) banata hai.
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
  name: "hook_titles",
  description: "Topic par YouTube/Reels ke liye catchy title ideas (hooks) banata hai.",
  keywords: ["title ideas","video title","hook title","youtube title","catchy title"],
  argsHint: "topic: string",
  sampleArgs: {"topic":"JARVIS AI"},
  expect: "1.",
  handler: function (args) {
    const topic = String(args.topic || "").trim();
    if (!topic) return "Error: topic do.";
    const T = topic.toUpperCase();
    const titles = [
      `I Built ${topic} and It Changed Everything! 😱`,
      `${T} — Full Tutorial in Hindi (Step by Step)`,
      `Nobody Tells You This About ${topic}!`,
      `${topic} in 5 Minutes — Beginner to Pro`,
      `I Tried ${topic} for 7 Days — Honest Result`,
      `${T} vs Reality — Sach Kya Hai?`,
    ];
    return `'${topic}' ke liye title ideas:\n` + titles.map((x, i) => `${i + 1}. ${x}`).join("\n");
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
