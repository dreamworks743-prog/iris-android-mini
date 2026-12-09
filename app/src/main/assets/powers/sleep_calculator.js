// sleep_calculator — FRIDAY Powers Library (pre-installed). Uthne ke time se 90-minute sleep cycles par sone ke sahi time batata hai.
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
  name: "sleep_calculator",
  description: "Uthne ke time se 90-minute sleep cycles par sone ke sahi time batata hai.",
  keywords: ["sleep time","kab so jau","sleep cycle","neend"],
  argsHint: "wake_time: 'HH:MM'",
  sampleArgs: {"wake_time":"06:30"},
  expect: "Bedtime",
  handler: function (args) {
    const m = String(args.wake_time || "").match(/^(\d{1,2}):(\d{2})$/);
    if (!m) return "Error: wake_time 'HH:MM' me do, jaise 06:30.";
    const wake = new Date(); wake.setHours(Number(m[1]), Number(m[2]), 0, 0);
    const opts = [6, 5, 4].map((cycles) => {
      const bed = new Date(wake.getTime() - cycles * 90 * 60000 - 15 * 60000);
      return `${cycles} cycles (${(cycles * 1.5).toFixed(1)} ghante neend): ${bed.toLocaleTimeString("en-IN", { hour: "numeric", minute: "2-digit", hour12: true })}`;
    });
    return `${args.wake_time} uthna hai to Bedtime options (soone me ~15 min lagta hai):\n` + opts.join("\n");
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
