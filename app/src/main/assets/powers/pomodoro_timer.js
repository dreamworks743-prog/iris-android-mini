// pomodoro_timer — FRIDAY Powers Library (pre-installed). Pomodoro focus timer set karta hai — time pura hone par FRIDAY khud bolkar yaad dilayegi (reminder engine se).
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
  name: "pomodoro_timer",
  description: "Pomodoro focus timer set karta hai — time pura hone par FRIDAY khud bolkar yaad dilayegi (reminder engine se).",
  keywords: ["pomodoro","focus timer","25 minute timer","padhai timer"],
  argsHint: "minutes?: number, label?: string",
  sampleArgs: {"minutes":25,"label":"test"},
  expect: "Pomodoro",
  handler: function (args, ctx) {
    const minutes = Math.min(240, Math.max(1, Number(args.minutes) || 25));
    const label = String(args.label || "focus time").trim();
    if (ctx && typeof ctx.setReminder === "function") {
      const r = ctx.setReminder(`Pomodoro khatam — ${label}. Ab chhota sa break lo!`, minutes);
      return `Pomodoro set ho gaya: ${minutes} minute (${label}) — id ${r.id}. Time pura hote hi main bolkar bata dungi.`;
    }
    return `Pomodoro: ${minutes} minute ka timer (${label}) — reminder engine abhi judaa nahi hai, isliye FRIDAY ko set_reminder bolkar ye lagane ko kaho: '${label} — pomodoro khatam', ${minutes} minutes.`;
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
