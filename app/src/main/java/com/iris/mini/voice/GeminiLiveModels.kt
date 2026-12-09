package com.iris.mini.voice

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Queries the user's Gemini API key against `v1beta/models` to verify credentials and
 * discover which real-time neural audio (`bidiGenerateContent`) Live models are enabled
 * on that key.
 */
object GeminiLiveModels {

    sealed class DiscoveryResult {
        data class Success(
            val httpCode: Int,
            val liveModels: List<String>,
        ) : DiscoveryResult()

        data class Failure(
            val httpCode: Int?,
            val message: String,
        ) : DiscoveryResult()
    }

    suspend fun discoverLiveModels(apiKey: String): DiscoveryResult = withContext(Dispatchers.IO) {
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) {
            return@withContext DiscoveryResult.Failure(null, "Enter a Gemini API key first.")
        }

        val client = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()

        val encodedKey = URLEncoder.encode(trimmed, "UTF-8")
        val url = "https://generativelanguage.googleapis.com/v1beta/models?pageSize=100&key=$encodedKey"
        val request = Request.Builder().url(url).get().build()

        try {
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = GeminiLiveClient.formatFailure(
                        httpCode = response.code,
                        responseBody = raw,
                        throwableMessage = response.message,
                        apiKey = trimmed,
                    )
                    return@withContext DiscoveryResult.Failure(response.code, detail)
                }

                val discovered = rankLiveModels(parseBidiModels(raw))
                DiscoveryResult.Success(httpCode = response.code, liveModels = discovered)
            }
        } catch (t: Throwable) {
            val detail = GeminiLiveClient.formatFailure(
                httpCode = null,
                responseBody = null,
                throwableMessage = t.message ?: t.javaClass.simpleName,
                apiKey = trimmed,
            )
            DiscoveryResult.Failure(null, "Connection failed: $detail")
        } finally {
            runCatching { client.dispatcher.executorService.shutdown() }
        }
    }

    private fun parseBidiModels(rawJson: String): List<String> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val array = root.optJSONArray("models") ?: return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val methods = item.optJSONArray("supportedGenerationMethods") ?: continue
            var supportsBidi = false
            for (m in 0 until methods.length()) {
                if (methods.optString(m).equals("bidiGenerateContent", ignoreCase = true)) {
                    supportsBidi = true
                    break
                }
            }
            if (supportsBidi) {
                val name = item.optString("name").removePrefix("models/").trim()
                if (name.isNotEmpty()) out += name
            }
        }
        return out
    }

    /** Ranks discovered Live models so native-audio / latest flash-live snapshots come first. */
    internal fun rankLiveModels(models: List<String>): List<String> =
        models
            .map { it.removePrefix("models/").trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sortedWith(
                compareBy<String> { scoreModel(it) }
                    .thenByDescending { it },
            )

    private fun scoreModel(name: String): Int {
        val lower = name.lowercase(Locale.ROOT)
        return when {
            lower == "gemini-2.5-flash-native-audio-preview-12-2025" -> 0
            lower.contains("native-audio") && lower.contains("2.5") -> 1
            lower.contains("3.1-flash-live") -> 2
            lower.contains("native-audio") -> 3
            lower.contains("live") -> 4
            else -> 5
        }
    }

    /** Detects whether a WebSocket close code/reason indicates an unsupported or missing Live model. */
    internal fun isModelNotSupportedClose(code: Int, reason: String?, error: String?): Boolean {
        val combined = "${reason.orEmpty()} ${error.orEmpty()}".lowercase(Locale.ROOT)
        if (code == 1008 || code == 404) {
            if (combined.contains("model") ||
                combined.contains("not found") ||
                combined.contains("not supported") ||
                combined.contains("bidigeneratecontent")
            ) {
                return true
            }
        }
        return combined.contains("bidigeneratecontent") ||
            (combined.contains("models/") && (combined.contains("not found") || combined.contains("not supported")))
    }
}
