/**
 * CI guard for the Powers bridge.
 *
 * Mirrors PowersTransform.kt: strips each plugin's own async fetchJson, removes async/await,
 * then asks Node to parse the result. If this fails, the in-app QuickJS runtime would fail
 * too, and the Skills self-test would show it on a device.
 *
 * Run: node tools/verify-powers.mjs
 */

import { readdirSync, readFileSync, writeFileSync, mkdtempSync } from "node:fs";
import { join, basename } from "node:path";
import { tmpdir } from "node:os";
import { execFileSync } from "node:child_process";

const ASSETS = "app/src/main/assets/powers";
const FETCH_HEADER = "async function fetchJson(";

/** Same three edits as the Kotlin object. Keep them in step. */
export function transform(source) {
  let src = source;

  const start = src.indexOf(FETCH_HEADER);
  if (start >= 0) {
    const end = src.indexOf("\n}\n", start);
    if (end > start) src = src.slice(0, start) + src.slice(end + 3);
    else src = src.slice(0, start) + src.slice(start + FETCH_HEADER.length);
  }

  src = src.replaceAll("async function", "function");
  src = src.replace(/\bawait\s+/g, "");
  return src;
}

/** QuickJS has no module system, so any require() cannot be satisfied. */
export function isRunnable(source) {
  return !source.includes("require(") && source.includes("module.exports");
}

const dir = mkdtempSync(join(tmpdir(), "powers-"));
const files = readdirSync(ASSETS).filter((f) => f.endsWith(".js")).sort();

let runnable = 0;
let desktop = 0;
const failures = [];

for (const file of files) {
  const raw = readFileSync(join(ASSETS, file), "utf8");

  if (!isRunnable(raw)) {
    desktop++;
    continue;
  }
  runnable++;

  const wrapped = `(function(){
var module = { exports: {} };
var exports = module.exports;
function __irisFetch(url) { return "{}"; }
${transform(raw)}
})();
`;
  const target = join(dir, file);
  writeFileSync(target, wrapped);

  try {
    execFileSync(process.execPath, ["--check", target], { stdio: "pipe" });
  } catch (error) {
    const message = (error.stderr?.toString() || error.message).split("\n").slice(0, 3).join(" ");
    failures.push(`${file}: ${message}`);
  }
}

console.log(`plugins: ${files.length} · runnable on Android: ${runnable} · desktop-only: ${desktop}`);
console.log(`node --check: ${runnable - failures.length} parsed, ${failures.length} failed`);

if (failures.length > 0) {
  for (const failure of failures) console.error("  " + failure);
  process.exit(1);
}
console.log("Powers transform is clean for every runnable plugin.");
