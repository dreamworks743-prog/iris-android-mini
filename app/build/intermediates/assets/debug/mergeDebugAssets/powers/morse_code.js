// morse_code — FRIDAY Powers Library (pre-installed). Text ko Morse code me badalta hai ya Morse ko text me.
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
  name: "morse_code",
  description: "Text ko Morse code me badalta hai ya Morse ko text me.",
  keywords: ["morse","morse code","sos code","dot dash"],
  argsHint: "text: string, mode: 'encode'|'decode'",
  sampleArgs: {"text":"SOS","mode":"encode"},
  expect: "... --- ...",
  handler: function (args) {
    const MAP = { A: ".-", B: "-...", C: "-.-.", D: "-..", E: ".", F: "..-.", G: "--.", H: "....", I: "..", J: ".---", K: "-.-", L: ".-..", M: "--", N: "-.", O: "---", P: ".--.", Q: "--.-", R: ".-.", S: "...", T: "-", U: "..-", V: "...-", W: ".--", X: "-..-", Y: "-.--", Z: "--..", 0: "-----", 1: ".----", 2: "..---", 3: "...--", 4: "....-", 5: ".....", 6: "-....", 7: "--...", 8: "---..", 9: "----.", ".": ".-.-.-", ",": "--..--", "?": "..--..", " ": "/" };
    const t = String(args.text || "");
    if (!t.trim()) return "Error: text do.";
    if (String(args.mode || "encode").toLowerCase() === "decode") {
      const REV = Object.fromEntries(Object.entries(MAP).map(([k, v]) => [v, k]));
      return t.trim().split(/\s+/).map((code) => REV[code] || "?").join("");
    }
    return [...t.toUpperCase()].map((c) => MAP[c] || "").filter(Boolean).join(" ");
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
