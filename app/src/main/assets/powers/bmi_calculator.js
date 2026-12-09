// bmi_calculator — FRIDAY Powers Library (pre-installed). Height aur wajan se BMI aur category batata hai.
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
  name: "bmi_calculator",
  description: "Height aur wajan se BMI aur category batata hai.",
  keywords: ["bmi","body mass index","wajan theek hai","motapa check"],
  argsHint: "weight_kg: number, height_cm: number",
  sampleArgs: {"weight_kg":70,"height_cm":175},
  expect: "BMI",
  handler: function (args) {
    const w = Number(args.weight_kg), h = Number(args.height_cm) / 100;
    if (!w || !h) return "Error: weight_kg aur height_cm do.";
    const bmi = w / (h * h);
    const cat = bmi < 18.5 ? "Kam wajan (Underweight)" : bmi < 25 ? "Normal (theek)" : bmi < 30 ? "Zyada wajan (Overweight)" : "Motapa (Obese)";
    return `BMI: ${bmi.toFixed(1)} — Category: ${cat}. (Wajan ${w} kg, height ${args.height_cm} cm.) Ye general jaankari hai, doctor ki salah nahi.`;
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
