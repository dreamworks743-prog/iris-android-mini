// thumbnail_text_check — FRIDAY Powers Library (pre-installed). Thumbnail ke text ko check karta hai — kitne words, padhne me aasan hai ya nahi.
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
  name: "thumbnail_text_check",
  description: "Thumbnail ke text ko check karta hai — kitne words, padhne me aasan hai ya nahi.",
  keywords: ["thumbnail text","thumbnail check","thumbnail title"],
  argsHint: "text: string",
  sampleArgs: {"text":"CAPCUT ULTRA TRICK"},
  expect: "Thumbnail",
  handler: function (args) {
    const t = String(args.text || "").trim();
    if (!t) return "Error: thumbnail ka text do.";
    const words = t.split(/\s+/).filter(Boolean);
    const longest = Math.max(...words.map((w) => w.length));
    let verdict = "Bahut badhiya — chhota aur saaf text, phone par aaram se padhega.";
    if (words.length > 5) verdict = "Thoda lamba hai — 3-5 words sabse ache padhte hain thumbnail par.";
    if (longest > 12) verdict = "Ek shabd bahut lamba hai — chhota karne se readability badhegi.";
    return `Thumbnail text check — Words: ${words.length}, Characters: ${t.length}, sabse lamba shabd: ${longest} characters. Salah: ${verdict}`;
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
