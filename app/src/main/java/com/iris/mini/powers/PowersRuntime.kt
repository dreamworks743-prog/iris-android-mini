package com.iris.mini.powers

import android.content.Context
import app.cash.quickjs.QuickJs
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Runs the 108 Powers plugins unchanged, inside QuickJS.
 *
 * Two problems had to be solved to keep the sources verbatim:
 *
 * 1. Every plugin is `async` and calls a Node-style `fetch` through its own local
 *    `fetchJson` helper. There is no job queue to pump here, so [transform] strips that
 *    helper and turns the file synchronous; [Bridge.fetch] then supplies the HTTP result
 *    directly. The plugin files on disk are untouched — the rewrite happens in memory.
 * 2. Plugins that `require("fs")` or `require("path")` are desktop-only. They are marked in
 *    [PowersCatalog] and never executed, instead of failing mysteriously at runtime.
 *
 * Every call creates its own runtime and closes it, because QuickJS is thread-affine and
 * this runs on whatever IO thread the caller happens to be on.
 */
class PowersRuntime(private val context: Context) {

    data class Result(val ok: Boolean, val value: String)

    /** What the sandbox exposes to JavaScript: one blocking HTTP call, nothing else. */
    class Bridge {

        private val client = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()

        fun fetch(url: String): String {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "IRIS-Android-Powers/1.0")
                .build()

            return try {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return "!HTTP ${response.code}"
                    val body = response.body?.string() ?: return "!empty response"
                    if (body.length > 400_000) body.substring(0, 400_000) else body
                }
            } catch (t: Throwable) {
                "!${t.message ?: t.javaClass.simpleName}"
            }
        }
    }

    private val bridge = Bridge()

    fun run(power: Power, argsJson: String): Result {
        if (power.desktopOnly) {
            return Result(false, "This one needs desktop file access, so it does not run on Android.")
        }
        val source = readSource(power.id) ?: return Result(false, "Could not read that plugin.")
        val args = argsJson.ifBlank { "{}" }

        val call = """
            var r = module.exports.handler(JSON.parse(${JSONObject.quote(args)}));
            return JSON.stringify({ ok: true, value: (typeof r === "string") ? r : JSON.stringify(r) });
        """.trimIndent()

        return evaluate(source, call)
    }

    fun selfTest(power: Power): Result {
        if (power.desktopOnly) {
            return Result(false, "Skipped: desktop-only plugin.")
        }
        val source = readSource(power.id) ?: return Result(false, "Could not read that plugin.")

        val call = """
            var r = module.exports.selfTest({});
            return JSON.stringify({ ok: true, value: String(!!r) });
        """.trimIndent()

        return evaluate(source, call)
    }

    private fun evaluate(source: String, call: String): Result {
        val script = buildScript(PowersTransform.transform(source), call)

        val runtime = try {
            QuickJs.create()
        } catch (t: Throwable) {
            return Result(false, "JS engine unavailable on this device: ${t.message}")
        }

        return try {
            runtime.set("__IrisBridge", Bridge::class.java, bridge)
            val raw = runtime.evaluate(script) as? String
                ?: return Result(false, "The plugin returned nothing.")
            val json = JSONObject(raw)
            Result(json.optBoolean("ok", false), json.optString("value", ""))
        } catch (t: Throwable) {
            Result(false, "Runtime error: ${t.message ?: t.javaClass.simpleName}")
        } finally {
            runCatching { runtime.close() }
        }
    }

    private fun buildScript(source: String, call: String): String = """
        (function () {
          var module = { exports: {} };
          var exports = module.exports;
          var console = {
            log: function () {}, warn: function () {}, error: function () {}, info: function () {}
          };
          function setTimeout() { return 0; }
          function clearTimeout() {}
          function setInterval() { return 0; }
          function clearInterval() {}
          function __irisFetch(url) { return __IrisBridge.fetch(String(url)); }
          $source
          try {
            $call
          } catch (e) {
            return JSON.stringify({ ok: false, value: String((e && e.message) || e) });
          }
        })()
    """.trimIndent()

    private fun readSource(id: String): String? = runCatching {
        context.assets.open("powers/$id.js").bufferedReader().use { it.readText() }
    }.getOrNull()
}
