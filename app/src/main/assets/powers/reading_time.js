// reading_time — FRIDAY Powers Library (pre-installed). Text ko padhne aur bolne me kitna time lagega, estimate deta hai.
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
  name: "reading_time",
  description: "Text ko padhne aur bolne me kitna time lagega, estimate deta hai.",
  keywords: ["reading time","bolne ka time","script duration","kitna time lagega"],
  argsHint: "text: string",
  sampleArgs: {"text":"Ye ek chhota sa test text hai jo reading time nikaalne ke liye likha gaya hai aur isme kuch shabd hain."},
  expect: "Reading time",
  handler: function (args) {
    const t = String(args.text || "");
    const words = t.trim() ? t.trim().split(/\s+/).length : 0;
    if (!words) return "Error: text do.";
    const readMin = words / 200, speakMin = words / 130;
    const fmt = (m) => (m < 1 ? `${Math.max(1, Math.round(m * 60))} seconds` : `${m.toFixed(1)} minutes`);
    return `Reading time: ~${fmt(readMin)} (${words} words @200 wpm) | Bolne (speaking) me: ~${fmt(speakMin)} (@130 wpm)`;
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
