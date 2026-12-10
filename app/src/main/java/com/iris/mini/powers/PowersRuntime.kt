package com.iris.mini.powers

import android.content.Context
import app.cash.quickjs.QuickJs
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.util.Locale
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

        fun fetch(url: String): String {
            if (!isAllowedExternalUrl(url)) {
                return "!Blocked URL: only public http and https URLs are allowed"
            }
            val request = try {
                Request.Builder()
                    .url(url.trim())
                    .header("User-Agent", "IRIS-Android-Powers/1.0")
                    .build()
            } catch (t: Throwable) {
                return "!Invalid URL"
            }

            return try {
                sharedClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return "!HTTP ${response.code}"
                    val body = response.body ?: return "!empty response"
                    val source = body.source()
                    source.request(MAX_BODY_BYTES.toLong() + 1L)
                    val bytes = source.buffer.clone().readByteArray(
                        minOf(source.buffer.size, MAX_BODY_BYTES.toLong()),
                    )
                    String(bytes, Charsets.UTF_8)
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

    companion object {
        private const val MAX_BODY_BYTES = 400 * 1024

        private val IPV4_REGEX = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")

        private val sharedClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .writeTimeout(8, TimeUnit.SECONDS)
                .addNetworkInterceptor { chain ->
                    val hopUrl = chain.request().url.toString()
                    if (!isAllowedExternalUrl(hopUrl)) {
                        throw IOException("Blocked redirect to non-public host")
                    }
                    chain.proceed(chain.request())
                }
                .build()
        }

        /**
         * Pure JVM-testable URL guard for sandboxed skills: requires http/https and rejects
         * loopback, private LAN, link-local, metadata, and local-domain hosts.
         */
        internal fun isAllowedExternalUrl(rawUrl: String): Boolean {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return false
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
            if (scheme != "http" && scheme != "https") return false
            val host = uri.host?.trim()?.lowercase(Locale.ROOT)?.removePrefix("[")?.removeSuffix("]")
                ?: return false
            if (host.isEmpty()) return false
            if (host == "localhost" ||
                host.endsWith(".localhost") ||
                host.endsWith(".local") ||
                host.endsWith(".internal")
            ) {
                return false
            }

            // IPv6 loopback / unspecified / unique-local / link-local checks
            if (host.contains(':')) {
                if (host == "::1" || host == "::" || host == "0:0:0:0:0:0:0:1" || host == "0:0:0:0:0:0:0:0") {
                    return false
                }
                if (host.startsWith("fc") || host.startsWith("fd") || host.startsWith("fe8") ||
                    host.startsWith("fe9") || host.startsWith("fea") || host.startsWith("feb")
                ) {
                    return false
                }
                if (host.startsWith("::ffff:")) {
                    return !isPrivateIpv4(host.removePrefix("::ffff:"))
                }
                return true
            }

            if (isPrivateIpv4(host)) return false
            // Require a valid public-looking hostname with a dot (rejects bare intranet hostnames)
            return host.contains('.')
        }

        private fun isPrivateIpv4(host: String): Boolean {
            val match = IPV4_REGEX.matchEntire(host) ?: return false
            val a = match.groupValues[1].toIntOrNull() ?: return true
            val b = match.groupValues[2].toIntOrNull() ?: return true
            val c = match.groupValues[3].toIntOrNull() ?: return true
            val d = match.groupValues[4].toIntOrNull() ?: return true
            if (a !in 0..255 || b !in 0..255 || c !in 0..255 || d !in 0..255) return true
            return when {
                a == 0 -> true
                a == 10 -> true
                a == 127 -> true
                a == 169 && b == 254 -> true
                a == 172 && b in 16..31 -> true
                a == 192 && b == 168 -> true
                a == 100 && b in 64..127 -> true
                a >= 224 -> true
                else -> false
            }
        }
    }
}
