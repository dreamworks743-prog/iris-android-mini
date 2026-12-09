// random_joke — FRIDAY Powers Library (pre-installed). Ek saaf-suthra random joke sunata hai.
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
  name: "random_joke",
  description: "Ek saaf-suthra random joke sunata hai.",
  keywords: ["joke","joke sunao","hasao","funny"],
  argsHint: "",
  sampleArgs: {},
  expect: "Joke:",
  handler: async function (args) {
    try {
      const d = await fetchJson("https://official-joke-api.appspot.com/random_joke", 8000);
      if (d && d.setup) return `Joke: ${d.setup} — ${d.punchline}`;
      throw new Error("empty");
    } catch {}
    try {
      const d2 = await fetchJson("https://icanhazdadjoke.com/", 8000);
      if (d2 && d2.joke) return `Joke: ${d2.joke}`;
    } catch (e) { return `Error: Joke nahi aaya (${e.message}) — internet slow lagta hai.`; }
    return "Error: Joke service abhi jawab nahi de rahi.";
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
