// extract_hashtags — FRIDAY Powers Library (pre-installed). Text/caption me se saare hashtags alag nikaal deta hai.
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
  name: "extract_hashtags",
  description: "Text/caption me se saare hashtags alag nikaal deta hai.",
  keywords: ["extract hashtags","hashtag nikaalo","caption se hashtag"],
  argsHint: "text: string",
  sampleArgs: {"text":"hello #ai #jarvis world #tech"},
  expect: "#ai",
  handler: function (args) {
    const t = String(args.text || "");
    const tags = t.match(/#[\p{L}0-9_]+/gu) || [];
    return tags.length ? `${tags.length} hashtags mile: ${tags.join(" ")}` : "Is text me koi hashtag nahi mila.";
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
