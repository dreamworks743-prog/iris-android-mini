// wikipedia_summary — FRIDAY Powers Library (pre-installed). Wikipedia se kisi topic ka chhota summary laata hai.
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
  name: "wikipedia_summary",
  description: "Wikipedia se kisi topic ka chhota summary laata hai.",
  keywords: ["wikipedia","wiki","ke baare me batao","information about"],
  argsHint: "topic: string",
  sampleArgs: {"topic":"Taj Mahal"},
  expect: "Taj Mahal",
  handler: async function (args) {
    const topic = String(args.topic || "").trim();
    if (!topic) return "Error: topic do, jaise 'Taj Mahal'.";
    try {
      const data = await fetchJson(`https://en.wikipedia.org/api/rest_v1/page/summary/${encodeURIComponent(topic.replace(/\s+/g, "_"))}`);
      if (!data.extract) return `'${topic}' par Wikipedia summary nahi mila. Naam thoda badal kar try karo.`;
      return `${data.title}: ${String(data.extract).slice(0, 900)}`;
    } catch (e) { return `Error: Wikipedia se jaankari nahi aayi (${e.message}). Internet check karo.`; }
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
