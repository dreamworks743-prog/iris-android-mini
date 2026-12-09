// travel_time — FRIDAY Powers Library (pre-installed). Distance aur speed se safar ka samay nikaalta hai.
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
  name: "travel_time",
  description: "Distance aur speed se safar ka samay nikaalta hai.",
  keywords: ["travel time","kitna time lagega","safar ka samay","pahuchne me time"],
  argsHint: "distance_km: number, speed_kmph: number",
  sampleArgs: {"distance_km":120,"speed_kmph":60},
  expect: "2 ghante",
  handler: function (args) {
    const d = Number(args.distance_km), s = Number(args.speed_kmph);
    if (!d || !s) return "Error: distance_km aur speed_kmph do.";
    const hrs = d / s;
    const h = Math.floor(hrs), min = Math.round((hrs - h) * 60);
    return `${d} km @ ${s} km/h = ${h} ghante ${min} minute (kul ${hrs.toFixed(2)} ghante, bina ruke).`;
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
