// sunrise_sunset — FRIDAY Powers Library (pre-installed). Di gayi jagah (lat/lng) ka sunrise aur sunset time deta hai; default Deoria, UP.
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
  name: "sunrise_sunset",
  description: "Di gayi jagah (lat/lng) ka sunrise aur sunset time deta hai; default Deoria, UP.",
  keywords: ["sunrise","sunset","suraj kab niklega","suraj kab dubega"],
  argsHint: "lat?: number, lng?: number",
  sampleArgs: {"lat":26.502,"lng":83.779},
  expect: "Sunrise",
  handler: async function (args) {
    const lat = Number(args.lat != null ? args.lat : 26.502), lng = Number(args.lng != null ? args.lng : 83.779);
    try {
      const d = await fetchJson(`https://api.sunrise-sunset.org/json?lat=${lat}&lng=${lng}&formatted=0`, 10000);
      if (!d || !d.results) return "Error: Sunrise data nahi aaya.";
      const f = (iso) => new Date(iso).toLocaleTimeString("en-IN", { hour: "numeric", minute: "2-digit", hour12: true });
      return `Sunrise: ${f(d.results.sunrise)} | Sunset: ${f(d.results.sunset)} | Din ki lambai (day length): ${d.results.day_length} seconds (lagbhag ${(Number(d.results.day_length) / 3600).toFixed(1)} ghante) — jagah: lat ${lat}, lng ${lng} (time wahi ki local ghadi me hai jab device usi zone me ho).`;
    } catch (e) { return `Error: Sunrise/sunset nahi aaya (${e.message}).`; }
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
