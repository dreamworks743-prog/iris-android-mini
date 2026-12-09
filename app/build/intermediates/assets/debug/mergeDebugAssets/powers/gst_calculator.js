// gst_calculator — FRIDAY Powers Library (pre-installed). GST jodta hai (add) ya inclusive keemat me se GST alag karta hai (remove).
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
  name: "gst_calculator",
  description: "GST jodta hai (add) ya inclusive keemat me se GST alag karta hai (remove).",
  keywords: ["gst","tax","inclusive","exclusive"],
  argsHint: "amount: number, gst_percent: number, mode: 'add'|'remove'",
  sampleArgs: {"amount":1000,"gst_percent":18,"mode":"add"},
  expect: "1,180",
  handler: function (args) {
    const amt = Number(args.amount), g = Number(args.gst_percent);
    if (isNaN(amt) || isNaN(g)) return "Error: amount aur gst_percent chahiye.";
    const f = (n) => n.toLocaleString("en-IN", { maximumFractionDigits: 2 });
    if (String(args.mode || "add").toLowerCase() === "remove") {
      const base = amt / (1 + g / 100);
      return `₹${f(amt)} (GST samet) me asal keemat ₹${f(base)} + GST ₹${f(amt - base)} (${g}%)`;
    }
    const gst = (amt * g) / 100;
    return `₹${f(amt)} + ${g}% GST (₹${f(gst)}) = ₹${f(amt + gst)}`;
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
