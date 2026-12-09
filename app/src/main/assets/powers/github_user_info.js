// github_user_info — FRIDAY Powers Library (pre-installed). GitHub user ki public jaankari deta hai (repos, followers...).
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
  name: "github_user_info",
  description: "GitHub user ki public jaankari deta hai (repos, followers...).",
  keywords: ["github user","github profile","github jankari"],
  argsHint: "username: string",
  sampleArgs: {"username":"torvalds"},
  expect: "torvalds",
  handler: async function (args) {
    const u = String(args.username || "").trim();
    if (!u) return "Error: GitHub username do.";
    try {
      const d = await fetchJson(`https://api.github.com/users/${encodeURIComponent(u)}`, 10000);
      if (!d || !d.login) return `'${u}' naam ka GitHub user nahi mila.`;
      return `GitHub: ${d.login}${d.name ? ` (${d.name})` : ""} — Public repos: ${d.public_repos}, Followers: ${d.followers}, Following: ${d.following}${d.company ? `, Company: ${d.company}` : ""}${d.location ? `, Location: ${d.location}` : ""} | Profile: ${d.html_url}`;
    } catch (e) { return `Error: GitHub jaankari nahi aayi (${e.message}).`; }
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
