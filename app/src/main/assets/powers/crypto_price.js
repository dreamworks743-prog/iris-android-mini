// crypto_price — FRIDAY Powers Library (pre-installed). Cryptocurrency ki live keemat deta hai (CoinGecko).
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
  name: "crypto_price",
  description: "Cryptocurrency ki live keemat deta hai (CoinGecko).",
  keywords: ["crypto price","bitcoin price","ethereum","btc rate","crypto rate"],
  argsHint: "coin: string (bitcoin, ethereum...), currency?: string (usd/inr)",
  sampleArgs: {"coin":"bitcoin","currency":"usd"},
  expect: "Bitcoin",
  handler: async function (args) {
    const coin = String(args.coin || "bitcoin").toLowerCase().trim();
    const cur = String(args.currency || "usd").toLowerCase().trim();
    try {
      const d = await fetchJson(`https://api.coingecko.com/api/v3/simple/price?ids=${encodeURIComponent(coin)}&vs_currencies=${encodeURIComponent(cur)}&include_24hr_change=true`, 10000);
      const row = d && d[coin];
      if (!row || row[cur] == null) return `'${coin}' ki keemat nahi mili — sahi coin id do (bitcoin, ethereum, solana, dogecoin...).`;
      const ch = row[`${cur}_24h_change`];
      return `${coin.charAt(0).toUpperCase() + coin.slice(1)} ki keemat abhi: ${cur.toUpperCase()} ${Number(row[cur]).toLocaleString("en-IN")}${ch != null ? ` (pichhle 24 ghante me ${ch >= 0 ? "+" : ""}${Number(ch).toFixed(2)}%)` : ""}. Ye live rate hai, investment salah nahi.`;
    } catch (e) { return `Error: Crypto rate nahi aaya (${e.message}) — CoinGecko busy ya internet slow ho sakta hai.`; }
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
