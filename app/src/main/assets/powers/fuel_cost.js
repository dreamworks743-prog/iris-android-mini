// fuel_cost — FRIDAY Powers Library (pre-installed). Trip ke liye petrol/diesel ka kharcha aur fuel ki matra nikaalta hai.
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
  name: "fuel_cost",
  description: "Trip ke liye petrol/diesel ka kharcha aur fuel ki matra nikaalta hai.",
  keywords: ["fuel cost","petrol kharcha","trip fuel","petrol kitna lagega"],
  argsHint: "distance_km: number, mileage: number (km/litre), fuel_price: number (₹/litre)",
  sampleArgs: {"distance_km":100,"mileage":20,"fuel_price":105},
  expect: "525",
  handler: function (args) {
    const d = Number(args.distance_km), m = Number(args.mileage), p = Number(args.fuel_price);
    if (!d || !m || !p) return "Error: distance_km, mileage aur fuel_price do.";
    const litres = d / m;
    return `${d} km ke liye fuel: ${litres.toFixed(2)} litre (mileage ${m} km/l) | Kharcha: ₹${(litres * p).toLocaleString("en-IN", { maximumFractionDigits: 0 })} (₹${p}/litre par)`;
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
