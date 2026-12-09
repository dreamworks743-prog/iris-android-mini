// video_length_estimate — FRIDAY Powers Library (pre-installed). Script ke words se video ki anumaanit lambai (minutes) batata hai.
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
  name: "video_length_estimate",
  description: "Script ke words se video ki anumaanit lambai (minutes) batata hai.",
  keywords: ["video length","script duration","kitne minute ki video","video kitni lambi"],
  argsHint: "text?: string, words?: number",
  sampleArgs: {"words":260},
  expect: "2.0 minute",
  handler: function (args) {
    const words = args.words != null ? Number(args.words) : String(args.text || "").trim().split(/\s+/).filter(Boolean).length;
    if (!words) return "Error: script text ya words ki ginati do.";
    const min = words / 130;
    return `${words} words ki script takreeban ${min.toFixed(1)} minute ki video banegi (bolne ki raftaar ~130 words/minute). 1 minute ke liye ~130 words rakho.`;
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
