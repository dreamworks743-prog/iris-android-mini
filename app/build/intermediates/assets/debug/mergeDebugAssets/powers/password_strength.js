// password_strength — FRIDAY Powers Library (pre-installed). Password ki mazbooti check karke score aur salah deta hai.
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
  name: "password_strength",
  description: "Password ki mazbooti check karke score aur salah deta hai.",
  keywords: ["password strength","password check","password kitna strong"],
  argsHint: "password: string",
  sampleArgs: {"password":"Frid@y2026!"},
  expect: "Score",
  handler: function (args) {
    const p = String(args.password || "");
    if (!p) return "Error: check karne ke liye password do.";
    let score = 0; const tips = [];
    if (p.length >= 8) score++; else tips.push("kam se kam 8 characters rakho");
    if (p.length >= 12) score++;
    if (/[a-z]/.test(p) && /[A-Z]/.test(p)) score++; else tips.push("chhote + bade akshar milao");
    if (/\d/.test(p)) score++; else tips.push("number jodo");
    if (/[^A-Za-z0-9]/.test(p)) score++; else tips.push("symbol jodo (!@#$...)");
    const label = ["Bahut kamzor", "Kamzor", "Theek-thaak", "Achha", "Mazboot", "Bahut mazboot"][score];
    return `Password Strength — Score: ${score}/5 (${label}), length ${p.length}.${tips.length ? " Salah: " + tips.join("; ") + "." : " Koi khaas kammi nahi."}`;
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
