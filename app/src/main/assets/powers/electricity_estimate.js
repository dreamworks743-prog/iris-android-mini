// electricity_estimate — FRIDAY Powers Library (pre-installed). Bijli ke units (kWh) se mahine ke bill ka estimate deta hai (slab rates ke saath).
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
  name: "electricity_estimate",
  description: "Bijli ke units (kWh) se mahine ke bill ka estimate deta hai (slab rates ke saath).",
  keywords: ["electricity bill","bijli bill","units bill","bijli ka bill kitna"],
  argsHint: "units: number",
  sampleArgs: {"units":250},
  expect: "1,360",
  handler: function (args) {
    const u = Number(args.units);
    if (isNaN(u) || u < 0) return "Error: units (kWh) number do.";
    let cost = 0, rem = u;
    const slabs = [[100, 4.0], [100, 5.5], [Infinity, 7.0]];
    const detail = [];
    for (const [size, rate] of slabs) {
      const take = Math.min(rem, size);
      if (take > 0) { cost += take * rate; detail.push(`${take} units × ₹${rate}`); rem -= take; }
      if (rem <= 0) break;
    }
    const fixed = 60, total = cost + fixed;
    return `Bijli bill estimate (${u} units): ${detail.join(" + ")} = ₹${cost.toLocaleString("en-IN")} + fixed charge ₹${fixed} = kul lagbhag ₹${total.toLocaleString("en-IN")}. Dhyaan: ye aam slab par estimate hai, asal rate rajya/board ke hisaab se alag ho sakta hai.`;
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
