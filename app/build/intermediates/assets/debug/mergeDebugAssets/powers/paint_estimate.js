// paint_estimate — FRIDAY Powers Library (pre-installed). Kamre ki diwaron ke liye kitna paint lagega estimate deta hai.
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
  name: "paint_estimate",
  description: "Kamre ki diwaron ke liye kitna paint lagega estimate deta hai.",
  keywords: ["paint estimate","paint kitna lagega","kamra paint","diwar paint"],
  argsHint: "length_ft: number, width_ft: number, height_ft: number, coats?: number",
  sampleArgs: {"length_ft":12,"width_ft":10,"height_ft":10,"coats":2},
  expect: "litre",
  handler: function (args) {
    const L = Number(args.length_ft), W = Number(args.width_ft), H = Number(args.height_ft);
    const coats = Math.max(1, Math.trunc(Number(args.coats) || 2));
    if (!L || !W || !H) return "Error: length_ft, width_ft aur height_ft do.";
    const wallArea = 2 * (L + W) * H;
    const litres = (wallArea * coats) / 120;
    return `Diwar area: ${wallArea} sq ft | Paint: lagbhag ${litres.toFixed(1)} litre (${coats} coats, ~120 sq ft/litre coverage par). Primer alag lagega, aur darwaze/khidkiyon ka area ghatane par thoda kam hoga.`;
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
