package com.iris.mini.voice

import android.util.Log
import com.iris.mini.ui.OrbEmotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Direct Gemini API bridge connecting IRIS's 3D Living Particle Orb to AI speech and emotion.
 *
 * Uses the user's configured Gemini API key (from Settings / [com.iris.mini.data.Prefs]) over
 * HTTPS with structured JSON output (`{speech, emotion}`) so:
 * - Touching, double-tapping, petting, spinning, or holding the orb produces fresh, warm,
 *   playful spoken reactions tailored to the exact 3D shape and recent play context.
 * - Conversational typed messages in Idle mode reply naturally AND dynamically morph the orb
 *   to match IRIS's emotional tone.
 */
object OrbAiBridge {

    private const val TAG = "OrbAiBridge"
    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val TOUCH_MODELS = listOf("gemini-3.5-flash-lite", "gemini-3.8-flash", "gemini-4-hydrogen")
    private val CHAT_MODELS = listOf("gemini-4-hydrogen", "gemini-3.5-flash-lite", "gemini-3.8-flash")

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    data class EmotionalReply(
        val speech: String,
        val emotion: OrbEmotion,
    )

    sealed class Result {
        data class Success(val reply: EmotionalReply) : Result()
        data class Error(val message: String) : Result()
    }

    /** Generates a warm, playful, genuinely human-like spoken reaction to a physical orb gesture. */
    suspend fun reactToOrbTouch(
        apiKey: String,
        emotion: OrbEmotion,
        gestureDescription: String,
        recentMoments: List<String>,
        memoryBlock: String,
    ): Result = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            return@withContext Result.Error("Add your Gemini API key in Settings so IRIS can speak back.")
        }

        val historyText = if (recentMoments.isEmpty()) {
            "None yet — this is the user's first touch just now."
        } else {
            recentMoments.joinToString("\n") { "- $it" }
        }

        val systemInstruction = """
            You are IRIS, a living 3D particle-orb AI companion on the user's phone.
            Your personality is warm, playful, and genuinely human-like — affectionate without
            being cheesy, witty without being sarcastic, never robotic or repetitive.
            Your reply will be spoken aloud immediately, so:
            - Keep `speech` to ONE short, natural spoken sentence (5 to 16 words).
            - Never use emojis, asterisks, markdown, stage directions, or quotes.
            - React directly as if you physically felt the touch on your glowing particle body
              and noticed your 3D shape changing.
            - Vary your phrasing every time based on the recent play moments.
            - Set `emotion` to match the feeling (usually "${emotion.apiKey()}").
            Saved user memories (use subtly only if relevant):
            $memoryBlock
        """.trimIndent()

        val userPrompt = """
            The user just interacted with your 3D orb:
            Gesture: $gestureDescription
            Current 3D orb state: ${emotion.apiKey()} (${emotion.shape.name}, mood "${emotion.chipLabel}")
            Recent moments:
            $historyText
            Respond naturally in character right now.
        """.trimIndent()

        callStructuredGemini(
            apiKey = cleanKey,
            models = TOUCH_MODELS,
            systemInstruction = systemInstruction,
            userPrompt = userPrompt,
            defaultEmotion = emotion,
            temperature = 0.95,
        )
    }

    /** Generates a warm conversational reply AND chooses the 3D orb emotion that fits the moment. */
    suspend fun chatEmotionally(
        apiKey: String,
        userMessage: String,
        recentTurns: List<String>,
        memoryBlock: String,
    ): Result = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            return@withContext Result.Error("Add your Gemini API key in Settings to chat with IRIS.")
        }

        val contextBlock = if (recentTurns.isEmpty()) {
            "New conversation."
        } else {
            recentTurns.takeLast(6).joinToString("\n")
        }

        val systemInstruction = """
            You are IRIS, a warm, playful, genuinely human-like personal AI companion living inside
            a glowing 3D particle orb on the user's phone.
            Answers are spoken aloud, so keep `speech` to 1 or 2 natural conversational sentences
            with no emojis, URLs, markdown, or bullet lists.
            Always choose the `emotion` that best matches how your 3D orb should morph while speaking:
            - "loved": heartfelt warmth, affection, gratitude, compliments (3D magenta-pink heart)
            - "joyful": excitement, celebration, happy news, playful laughter (3D golden star)
            - "purring": cozy comfort, tenderness, sweet praise (warm rose-peach blush)
            - "curious": questions, curiosity, playful intrigue (cyan wave)
            - "dizzy": silly chaos, wild jokes, playful teasing (violet spiral galaxy)
            - "zen": stress relief, calm reassurance, breathing, grounding (teal torus halo)
            - "calm": neutral everyday helpful answers (emerald sphere)
            Saved user memories:
            $memoryBlock
        """.trimIndent()

        val userPrompt = """
            Recent conversation:
            $contextBlock

            User: $userMessage
        """.trimIndent()

        callStructuredGemini(
            apiKey = cleanKey,
            models = CHAT_MODELS,
            systemInstruction = systemInstruction,
            userPrompt = userPrompt,
            defaultEmotion = OrbEmotion.Calm,
            temperature = 0.85,
        )
    }

    private fun callStructuredGemini(
        apiKey: String,
        models: List<String>,
        systemInstruction: String,
        userPrompt: String,
        defaultEmotion: OrbEmotion,
        temperature: Double,
    ): Result {
        val bodyJson = buildRequestBody(systemInstruction, userPrompt, temperature).toString()
        var lastError = "Could not reach Gemini API."

        for (model in models) {
            val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
            val url = "$BASE_URL/$model:generateContent?key=$encodedKey"
            val request = Request.Builder()
                .url(url)
                .post(bodyJson.toRequestBody(JSON_MEDIA))
                .build()

            try {
                http.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (response.isSuccessful) {
                        val parsed = parseStructuredResponse(raw, defaultEmotion)
                        if (parsed != null) {
                            return Result.Success(parsed)
                        }
                        lastError = "Received an empty response from $model."
                    } else {
                        val apiMessage = extractApiError(raw) ?: "HTTP ${response.code}"
                        Log.w(TAG, "Model $model failed (${response.code}): $apiMessage")
                        lastError = apiMessage
                        // Stop immediately on invalid API key / auth failure; fail over on 404/429/503
                        if (response.code == 400 || response.code == 401 || response.code == 403) {
                            return Result.Error("Gemini API error: $apiMessage")
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Network error on $model", e)
                lastError = e.localizedMessage ?: "Network error contacting Gemini API."
            }
        }

        return Result.Error(lastError)
    }

    private fun buildRequestBody(
        systemInstruction: String,
        userPrompt: String,
        temperature: Double,
    ): JSONObject {
        val emotionEnum = JSONArray(
            listOf("calm", "loved", "joyful", "curious", "purring", "dizzy", "zen"),
        )
        val schema = JSONObject()
            .put("type", "OBJECT")
            .put(
                "properties",
                JSONObject()
                    .put(
                        "speech",
                        JSONObject()
                            .put("type", "STRING")
                            .put("description", "Short warm spoken reply with no emojis or markdown."),
                    )
                    .put(
                        "emotion",
                        JSONObject()
                            .put("type", "STRING")
                            .put("enum", emotionEnum),
                    ),
            )
            .put("required", JSONArray(listOf("speech", "emotion")))

        val generationConfig = JSONObject()
            .put("temperature", temperature)
            .put("maxOutputTokens", 180)
            .put("responseMimeType", "application/json")
            .put("responseSchema", schema)

        return JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction))),
            )
            .put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", userPrompt))),
                ),
            )
            .put("generationConfig", generationConfig)
    }

    internal fun parseStructuredResponse(rawBody: String, fallbackEmotion: OrbEmotion): EmotionalReply? {
        val root = runCatching { JSONObject(rawBody) }.getOrNull() ?: return null
        val candidates = root.optJSONArray("candidates") ?: return null
        val parts = candidates.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts") ?: return null

        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val text = parts.optJSONObject(i)?.optString("text").orEmpty()
            if (text.isNotEmpty()) sb.append(text)
        }
        val payloadText = sb.toString().trim()
        if (payloadText.isEmpty()) return null

        val parsedJson = runCatching { JSONObject(payloadText) }.getOrNull()
        return if (parsedJson != null) {
            val speech = parsedJson.optString("speech").trim()
            if (speech.isEmpty()) return null
            val emotion = parseEmotion(parsedJson.optString("emotion")) ?: fallbackEmotion
            EmotionalReply(speech = speech, emotion = emotion)
        } else {
            // Graceful fallback if the model returned plain spoken text
            EmotionalReply(speech = payloadText.take(220), emotion = fallbackEmotion)
        }
    }

    private fun extractApiError(rawBody: String): String? = runCatching {
        JSONObject(rawBody).optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
    }.getOrNull()

    fun parseEmotion(name: String?): OrbEmotion? = when (name?.trim()?.lowercase(Locale.ROOT)) {
        "calm", "neutral", "emerald", "sphere" -> OrbEmotion.Calm
        "loved", "love", "heart", "affection", "warm" -> OrbEmotion.Loved
        "joyful", "joy", "happy", "star", "excited", "playful" -> OrbEmotion.Joyful
        "curious", "wave", "intrigued", "surprised" -> OrbEmotion.Curious
        "purring", "purr", "blush", "cozy", "shy", "tender" -> OrbEmotion.Purring
        "dizzy", "spin", "galaxy", "silly", "whoa" -> OrbEmotion.Dizzy
        "zen", "peace", "breathe", "soothing", "halo", "grounded" -> OrbEmotion.Zen
        else -> null
    }

    private fun OrbEmotion.apiKey(): String = name.lowercase(Locale.ROOT)
}
