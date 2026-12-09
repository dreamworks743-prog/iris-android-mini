// tip_and_split — FRIDAY Powers Library (pre-installed). Bill par tip jod kar logon me barabar baant-ta hai.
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
  name: "tip_and_split",
  description: "Bill par tip jod kar logon me barabar baant-ta hai.",
  keywords: ["tip","split bill","bill baantna","restaurant bill"],
  argsHint: "bill: number, tip_percent: number, people: number",
  sampleArgs: {"bill":1000,"tip_percent":10,"people":4},
  expect: "275",
  handler: function (args) {
    const bill = Number(args.bill), tip = Number(args.tip_percent ?? 10), people = Math.max(1, Math.trunc(Number(args.people) || 1));
    if (isNaN(bill)) return "Error: bill amount chahiye.";
    const total = bill + (bill * tip) / 100;
    const f = (n) => n.toLocaleString("en-IN", { maximumFractionDigits: 2 });
    return `Bill ₹${f(bill)} + ${tip}% tip = kul ₹${f(total)} | ${people} logon me har ek ka hissa: ₹${f(total / people)}`;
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
