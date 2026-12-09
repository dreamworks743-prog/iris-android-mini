// fancy_text — FRIDAY Powers Library (pre-installed). Saadhe text ko fancy Unicode styles me badalta hai (Bold, Italic, Mono, Fullwidth) — titles ke liye.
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
  name: "fancy_text",
  description: "Saadhe text ko fancy Unicode styles me badalta hai (Bold, Italic, Mono, Fullwidth) — titles ke liye.",
  keywords: ["fancy text","stylish text","bold text generator","unicode text"],
  argsHint: "text: string",
  sampleArgs: {"text":"NEURO ZX"},
  expect: "",
  handler: function (args) {
    const t = String(args.text || "");
    if (!t) return "Error: text do.";
    const shift = (s, A, a, d) => [...s].map((c) => {
      if (c >= "A" && c <= "Z") return String.fromCodePoint(A + c.charCodeAt(0) - 65);
      if (c >= "a" && c <= "z") return String.fromCodePoint(a + c.charCodeAt(0) - 97);
      if (d && c >= "0" && c <= "9") return String.fromCodePoint(d + c.charCodeAt(0) - 48);
      return c;
    }).join("");
    const bold = shift(t, 0x1D400, 0x1D41A, 0x1D7CE);
    const italic = shift(t, 0x1D434, 0x1D44E, null).replace(/\u{1D455}/gu, "ℎ");
    const mono = shift(t, 0x1D670, 0x1D68A, 0x1D7F6);
    const wide = [...t].map((c) => { const code = c.charCodeAt(0); return code >= 33 && code <= 126 ? String.fromCharCode(code + 0xFEE0) : c; }).join("");
    return `Fancy styles:\nBold: ${bold}\nItalic: ${italic}\nMono: ${mono}\nFullwidth: ${wide}`;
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
