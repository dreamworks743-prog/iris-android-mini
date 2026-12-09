// mood_emojis — FRIDAY Powers Library (pre-installed). Mood ke hisaab se emojis ka set deta hai (caption/title me lagane ke liye).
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
  name: "mood_emojis",
  description: "Mood ke hisaab se emojis ka set deta hai (caption/title me lagane ke liye).",
  keywords: ["emoji","emojis","mood emoji","khushi wale emoji"],
  argsHint: "mood: string (happy, love, sad, cool, motivation, editing, ai, night, celebration, angry)",
  sampleArgs: {"mood":"happy"},
  expect: "Emojis",
  handler: function (args) {
    const MAP = { happy: "😊 😄 ✨ 🌟 💛", love: "❤️ 💕 😍 💖 🌹", sad: "😢 💔 🌧️ 🥺 😔", cool: "😎 🔥 💯 👑 ⚡", motivation: "🔥 💪 🚀 🏆 ⚡", editing: "🎬 ✂️ 🎥 💻 🎨", ai: "🤖 🧠 ⚡ 🌐 🔮", night: "🌙 ⭐ 😴 🌃 🦉", celebration: "🎉 🥳 🎊 🎈 🍾", angry: "😡 🔥 💢 😤 🌋", fire: "🔥 🔥 🚀 💥 ⚡" };
    const mood = String(args.mood || "happy").toLowerCase();
    const set = MAP[mood];
    if (!set) return `Error: '${args.mood}' mood nahi mila. Ye moods hain: ${Object.keys(MAP).join(", ")}`;
    return `Emojis (${mood}): ${set}`;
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
