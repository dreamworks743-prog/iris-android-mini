// bmr_calories — FRIDAY Powers Library (pre-installed). BMR aur roz ki calorie zaroorat (TDEE) estimate karta hai.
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
  name: "bmr_calories",
  description: "BMR aur roz ki calorie zaroorat (TDEE) estimate karta hai.",
  keywords: ["bmr","calories","roz kitni calorie","tdee","calorie calculator"],
  argsHint: "weight_kg: number, height_cm: number, age: number, gender: 'male'|'female', activity?: 'sedentary'|'light'|'moderate'|'active'",
  sampleArgs: {"weight_kg":70,"height_cm":175,"age":25,"gender":"male","activity":"moderate"},
  expect: "BMR",
  handler: function (args) {
    const w = Number(args.weight_kg), h = Number(args.height_cm), a = Number(args.age);
    if (!w || !h || !a) return "Error: weight_kg, height_cm aur age do.";
    const base = 10 * w + 6.25 * h - 5 * a + (String(args.gender || "male").toLowerCase() === "female" ? -161 : 5);
    const mult = { sedentary: 1.2, light: 1.375, moderate: 1.55, active: 1.725 }[String(args.activity || "moderate").toLowerCase()] || 1.55;
    return `BMR: ${Math.round(base)} calories/din (bina activity ke) | Roz ki zaroorat (TDEE, ${args.activity || "moderate"} activity): lagbhag ${Math.round(base * mult)} calories. Ye estimate hai.`;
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
