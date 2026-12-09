// exchange_rate — FRIDAY Powers Library (pre-installed). Currency exchange rate deta hai (USD se INR waghera, live).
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
  name: "exchange_rate",
  description: "Currency exchange rate deta hai (USD se INR waghera, live).",
  keywords: ["exchange rate","dollar rate","usd to inr","currency convert live","dollar kitne ka hai"],
  argsHint: "from: string (USD), to: string (INR), amount?: number",
  sampleArgs: {"from":"USD","to":"INR","amount":1},
  expect: "INR",
  handler: async function (args) {
    const from = String(args.from || "USD").toUpperCase(), to = String(args.to || "INR").toUpperCase();
    const amount = Number(args.amount) || 1;
    try {
      const d = await fetchJson(`https://open.er-api.com/v6/latest/${from}`, 10000);
      const rate = d && d.rates && d.rates[to];
      if (!rate) return `${from} se ${to} ka rate nahi mila — currency code check karo (USD, INR, EUR...).`;
      return `${amount} ${from} = ${(amount * rate).toLocaleString("en-IN", { maximumFractionDigits: 2 })} ${to} (live rate: 1 ${from} = ${rate} ${to})`;
    } catch (e) { return `Error: Exchange rate nahi aaya (${e.message}).`; }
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
