// qr_code_link — FRIDAY Powers Library (pre-installed). Kisi text/URL ke QR code ki image link banata hai.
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
  name: "qr_code_link",
  description: "Kisi text/URL ke QR code ki image link banata hai.",
  keywords: ["qr code","qr banao","qr link"],
  argsHint: "text: string",
  sampleArgs: {"text":"https://youtube.com/@neurozx0"},
  expect: "api.qrserver.com",
  handler: function (args) {
    const t = String(args.text || "").trim();
    if (!t) return "Error: QR ke liye text ya URL do.";
    return `QR code taiyaar hai — image link: https://api.qrserver.com/v1/create-qr-code/?size=300x300&data=${encodeURIComponent(t)} (browser me kholo, image save kar lo). Content: ${t}`;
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
