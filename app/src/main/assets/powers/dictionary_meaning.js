// dictionary_meaning — FRIDAY Powers Library (pre-installed). English shabd ka matlab, pronunciation aur example deta hai.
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
  name: "dictionary_meaning",
  description: "English shabd ka matlab, pronunciation aur example deta hai.",
  keywords: ["meaning","dictionary","matlab","shabd ka arth","definition"],
  argsHint: "word: string",
  sampleArgs: {"word":"serene"},
  expect: "serene",
  handler: async function (args) {
    const word = String(args.word || "").trim();
    if (!word) return "Error: word do.";
    try {
      let data;
      try {
        data = await fetchJson(`https://api.dictionaryapi.dev/api/v2/entries/en/${encodeURIComponent(word.toLowerCase())}`);
      } catch (firstErr) {
        // Dictionary API kabhi kabhi 502 deti hai — ek retry asal fix hai.
        await new Promise((r) => setTimeout(r, 1500));
        data = await fetchJson(`https://api.dictionaryapi.dev/api/v2/entries/en/${encodeURIComponent(word.toLowerCase())}`);
      }
      const entry = Array.isArray(data) ? data[0] : null;
      if (!entry) return `'${word}' ka matlab dictionary me nahi mila.`;
      const parts = [];
      for (const m of (entry.meanings || []).slice(0, 2)) {
        const def = m.definitions && m.definitions[0];
        if (def) parts.push(`${m.partOfSpeech}: ${def.definition}${def.example ? ` (Example: ${def.example})` : ""}`);
      }
      return `${entry.word}${entry.phonetic ? ` (${entry.phonetic})` : ""} — ${parts.join(" | ") || "matlab nahi mila"}`;
    } catch (e) { return `Error: Dictionary se matlab nahi aaya (${e.message}).`; }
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
