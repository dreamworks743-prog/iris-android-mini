// discount_calculator — FRIDAY Powers Library (pre-installed). Discount ke baad ki keemat aur bachat nikaalta hai.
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
  name: "discount_calculator",
  description: "Discount ke baad ki keemat aur bachat nikaalta hai.",
  keywords: ["discount","sale price","off","bachat","chhoot"],
  argsHint: "price: number, discount_percent: number",
  sampleArgs: {"price":1000,"discount_percent":20},
  expect: "800",
  handler: function (args) {
    const price = Number(args.price), d = Number(args.discount_percent);
    if (isNaN(price) || isNaN(d)) return "Error: price aur discount_percent chahiye.";
    const save = (price * d) / 100;
    const f = (n) => n.toLocaleString("en-IN", { maximumFractionDigits: 2 });
    return `${d}% discount ke baad keemat: ₹${f(price - save)} (bachat ₹${f(save)}, asal ₹${f(price)})`;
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
