package com.iris.mini.data

import android.content.Context
import android.content.SharedPreferences

/**
 * Settings store.
 *
 * The API key is encrypted with a Keystore-backed AES/GCM key ([SecureStore]); a phase-1
 * plaintext key is migrated on first read and then deleted. If a proxy is configured
 * ([serverUrl]) the key can be left empty entirely — that is the intended release mode.
 */
class Prefs(context: Context) {

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    var apiKey: String
        get() {
            val stored = sp.getString(KEY_API_ENC, "") ?: ""
            if (stored.isNotBlank()) {
                val cached = cachedApiKey
                if (cached != null && cached.first == stored) return cached.second
                val decrypted = SecureStore.decrypt(stored) ?: ""
                if (decrypted.isNotEmpty()) {
                    cachedApiKey = stored to decrypted
                }
                return decrypted
            }

            val legacy = sp.getString(KEY_API_LEGACY, "") ?: ""
            if (legacy.isNotBlank()) {
                apiKey = legacy
                sp.edit().remove(KEY_API_LEGACY).apply()
            }
            return legacy
        }
        set(value) {
            val trimmed = value.trim()
            if (trimmed.isEmpty()) {
                cachedApiKey = null
                sp.edit().remove(KEY_API_ENC).apply()
                return
            }
            val encrypted = SecureStore.encrypt(trimmed)
            if (encrypted == null) {
                // Keystore unavailable: do not silently fall back to plaintext.
                cachedApiKey = null
                sp.edit().remove(KEY_API_ENC).apply()
            } else {
                cachedApiKey = encrypted to trimmed
                sp.edit().putString(KEY_API_ENC, encrypted).apply()
            }
        }

    var model: String
        get() = sanitizeModel(sp.getString(KEY_MODEL, DEFAULT_MODEL))
        set(value) = sp.edit().putString(KEY_MODEL, value.trim().ifBlank { DEFAULT_MODEL }).apply()

    var voice: String
        get() = sanitizeVoice(sp.getString(KEY_VOICE, DEFAULT_VOICE))
        set(value) = sp.edit().putString(KEY_VOICE, sanitizeVoice(value)).apply()

    /** SAF tree Uri the file tools are allowed to touch. Empty until the user picks one. */
    var workspaceUri: String
        get() = sp.getString(KEY_WORKSPACE, "") ?: ""
        set(value) = sp.edit().putString(KEY_WORKSPACE, value).apply()

    /** Ask before write_file runs. On by default; some users want the assistant hands-off. */
    var confirmWrites: Boolean
        get() = sp.getBoolean(KEY_CONFIRM, true)
        set(value) = sp.edit().putBoolean(KEY_CONFIRM, value).apply()

    /**
     * Optional relay URL, e.g. `https://iris-proxy.example.com`. When set, the Live socket
     * goes through the proxy and no API key is needed on the device.
     */
    var serverUrl: String
        get() = sp.getString(KEY_SERVER, "") ?: ""
        set(value) = sp.edit().putString(KEY_SERVER, value.trim().trimEnd('/')).apply()

    /** Voice language: "auto", "en-IN", "hi-IN", or "hinglish". Default "auto". */
    var voiceLanguage: String
        get() = sanitizeLanguage(sp.getString(KEY_VOICE_LANGUAGE, LANG_AUTO))
        set(value) = sp.edit().putString(KEY_VOICE_LANGUAGE, sanitizeLanguage(value)).apply()

    /** Upload local crash reports to the configured relay server's POST /crash endpoint. */
    var crashUploadEnabled: Boolean
        get() = sp.getBoolean(KEY_CRASH_UPLOAD, true)
        set(value) = sp.edit().putBoolean(KEY_CRASH_UPLOAD, value).apply()

    /** Dismisses the OEM battery optimisation onboarding card once acknowledged. */
    var batteryGuideDone: Boolean
        get() = sp.getBoolean(KEY_BATTERY_GUIDE_DONE, false)
        set(value) = sp.edit().putBoolean(KEY_BATTERY_GUIDE_DONE, value).apply()

    /** Opt-in offline wake-word service ("Hey IRIS"). Off by default. */
    var wakeWordEnabled: Boolean
        get() = sp.getBoolean(KEY_WAKE_WORD_ENABLED, false)
        set(value) = sp.edit().putBoolean(KEY_WAKE_WORD_ENABLED, value).apply()

    /** When true, wake word stops automatically if the charger is unplugged. */
    var wakeWordChargingOnly: Boolean
        get() = sp.getBoolean(KEY_WAKE_WORD_CHARGING_ONLY, true)
        set(value) = sp.edit().putBoolean(KEY_WAKE_WORD_CHARGING_ONLY, value).apply()

    /** Saved transcript retention window in days (0 = keep forever). Default 30 days. */
    var transcriptRetentionDays: Int
        get() = sp.getInt(KEY_TRANSCRIPT_RETENTION_DAYS, DEFAULT_TRANSCRIPT_RETENTION_DAYS).coerceAtLeast(0)
        set(value) = sp.edit().putInt(KEY_TRANSCRIPT_RETENTION_DAYS, value.coerceAtLeast(0)).apply()

    // ---- Feature B: Presence (privacy default: strictly OFF) ----

    var presenceEnabled: Boolean
        get() = sp.getBoolean(KEY_PRESENCE_ENABLED, false)
        set(value) = sp.edit().putBoolean(KEY_PRESENCE_ENABLED, value).apply()

    var presenceAutoSpeak: Boolean
        get() = sp.getBoolean(KEY_PRESENCE_AUTO_SPEAK, false)
        set(value) = sp.edit().putBoolean(KEY_PRESENCE_AUTO_SPEAK, value).apply()

    var presenceQuietStart: Int
        get() = sp.getInt(KEY_PRESENCE_QUIET_START, 23).coerceIn(0, 23)
        set(value) = sp.edit().putInt(KEY_PRESENCE_QUIET_START, value.coerceIn(0, 23)).apply()

    var presenceQuietEnd: Int
        get() = sp.getInt(KEY_PRESENCE_QUIET_END, 7).coerceIn(0, 23)
        set(value) = sp.edit().putInt(KEY_PRESENCE_QUIET_END, value.coerceIn(0, 23)).apply()

    var presenceMaxPerHour: Int
        get() = sp.getInt(KEY_PRESENCE_MAX_PER_HOUR, 2).coerceIn(1, 6)
        set(value) = sp.edit().putInt(KEY_PRESENCE_MAX_PER_HOUR, value.coerceIn(1, 6)).apply()

    var presencePrivateApps: String
        get() = sp.getString(KEY_PRESENCE_PRIVATE_APPS, "") ?: ""
        set(value) = sp.edit().putString(KEY_PRESENCE_PRIVATE_APPS, value.trim()).apply()

    var categoryMap: String
        get() = sp.getString(KEY_CATEGORY_MAP, "") ?: ""
        set(value) = sp.edit().putString(KEY_CATEGORY_MAP, value.trim()).apply()

    var presenceLastNudgeAt: Long
        get() = sp.getLong(KEY_PRESENCE_LAST_NUDGE_AT, 0L).coerceAtLeast(0L)
        set(value) = sp.edit().putLong(KEY_PRESENCE_LAST_NUDGE_AT, value.coerceAtLeast(0L)).apply()

    var presenceNudgesToday: Int
        get() = sp.getInt(KEY_PRESENCE_NUDGES_TODAY, 0).coerceAtLeast(0)
        set(value) = sp.edit().putInt(KEY_PRESENCE_NUDGES_TODAY, value.coerceAtLeast(0)).apply()

    var presenceNudgesDay: String
        get() = sp.getString(KEY_PRESENCE_NUDGES_DAY, "") ?: ""
        set(value) = sp.edit().putString(KEY_PRESENCE_NUDGES_DAY, value).apply()

    var presenceSnoozedDay: String
        get() = sp.getString(KEY_PRESENCE_SNOOZED_DAY, "") ?: ""
        set(value) = sp.edit().putString(KEY_PRESENCE_SNOOZED_DAY, value).apply()

    fun hasCredentials(): Boolean = apiKey.isNotBlank() || serverUrl.isNotBlank()

    companion object {
        @Volatile
        private var cachedApiKey: Pair<String, String>? = null

        private const val NAME = "iris_prefs"
        private const val KEY_API_ENC = "api_key_enc"
        private const val KEY_API_LEGACY = "api_key"
        private const val KEY_MODEL = "model"
        private const val KEY_VOICE = "voice"
        private const val KEY_WORKSPACE = "workspace_uri"
        private const val KEY_CONFIRM = "confirm_writes"
        private const val KEY_SERVER = "server_url"
        private const val KEY_VOICE_LANGUAGE = "voice_language"
        private const val KEY_CRASH_UPLOAD = "crash_upload_enabled"
        private const val KEY_BATTERY_GUIDE_DONE = "battery_guide_done"
        private const val KEY_WAKE_WORD_ENABLED = "wake_word_enabled"
        private const val KEY_WAKE_WORD_CHARGING_ONLY = "wake_word_charging_only"
        private const val KEY_TRANSCRIPT_RETENTION_DAYS = "transcript_retention_days"
        private const val KEY_PRESENCE_ENABLED = "presence_enabled"
        private const val KEY_PRESENCE_AUTO_SPEAK = "presence_auto_speak"
        private const val KEY_PRESENCE_QUIET_START = "presence_quiet_start"
        private const val KEY_PRESENCE_QUIET_END = "presence_quiet_end"
        private const val KEY_PRESENCE_MAX_PER_HOUR = "presence_max_per_hour"
        private const val KEY_PRESENCE_PRIVATE_APPS = "presence_private_apps"
        private const val KEY_CATEGORY_MAP = "category_map"
        private const val KEY_PRESENCE_LAST_NUDGE_AT = "presence_last_nudge_at"
        private const val KEY_PRESENCE_NUDGES_TODAY = "presence_nudges_today"
        private const val KEY_PRESENCE_NUDGES_DAY = "presence_nudges_day"
        private const val KEY_PRESENCE_SNOOZED_DAY = "presence_snoozed_day"

        private const val LEGACY_UNSUPPORTED_MODEL = "gemini-3.8-live"
        private const val LEGACY_UNSUPPORTED_VOICE = "Lyra"

        /** Verified public Gemini Live API native audio model. Override in Settings if needed. */
        const val DEFAULT_MODEL = "gemini-2.5-flash-native-audio-preview-12-2025"

        const val DEFAULT_VOICE = "Aoede"

        /** Verified standard Gemini Live API prebuilt neural voices. */
        val VOICES = listOf("Aoede", "Puck", "Kore", "Zephyr")

        const val LANG_AUTO = "auto"
        const val LANG_EN_IN = "en-IN"
        const val LANG_HI_IN = "hi-IN"
        const val LANG_HINGLISH = "hinglish"

        val VOICE_LANGUAGES = listOf(
            LANG_AUTO to "Auto",
            LANG_EN_IN to "English",
            LANG_HI_IN to "Hindi",
            LANG_HINGLISH to "Hinglish",
        )

        const val DEFAULT_TRANSCRIPT_RETENTION_DAYS = 30

        internal fun sanitizeModel(raw: String?): String {
            val trimmed = raw?.trim().orEmpty()
            return when {
                trimmed.isEmpty() -> DEFAULT_MODEL
                trimmed.equals(LEGACY_UNSUPPORTED_MODEL, ignoreCase = true) -> DEFAULT_MODEL
                else -> trimmed
            }
        }

        internal fun sanitizeVoice(raw: String?): String {
            val trimmed = raw?.trim().orEmpty()
            return when {
                trimmed.isEmpty() -> DEFAULT_VOICE
                trimmed.equals(LEGACY_UNSUPPORTED_VOICE, ignoreCase = true) -> DEFAULT_VOICE
                else -> trimmed
            }
        }

        fun sanitizeLanguage(raw: String?): String = when (raw?.trim()) {
            LANG_EN_IN -> LANG_EN_IN
            LANG_HI_IN -> LANG_HI_IN
            LANG_HINGLISH -> LANG_HINGLISH
            else -> LANG_AUTO
        }

        /** Maps the user's voice language setting to Gemini Live `speechConfig.languageCode` (null = omit). */
        fun liveLanguageCode(language: String): String? = when (sanitizeLanguage(language)) {
            LANG_EN_IN -> LANG_EN_IN
            LANG_HI_IN, LANG_HINGLISH -> LANG_HI_IN
            else -> null
        }

        /** Prepended to the system prompt so the model always follows the chosen language style. */
        fun languagePersonaBlock(language: String): String = when (sanitizeLanguage(language)) {
            LANG_HINGLISH ->
                "Reply in Hinglish: Hindi grammar and everyday words, English for technical terms, " +
                    "written in Latin letters. Never switch to Devanagari."
            LANG_HI_IN ->
                "Reply in natural spoken Hindi. Devanagari is fine for text, but keep sentences short."
            LANG_EN_IN ->
                "Reply in Indian English."
            else ->
                "Match the language the user speaks; if they mix Hindi and English, reply in the same mix."
        }

        /** Language tag for Android SpeechRecognizer and TextToSpeech. */
        fun offlineLanguageTag(language: String, defaultTag: String = java.util.Locale.getDefault().toLanguageTag()): String =
            when (sanitizeLanguage(language)) {
                LANG_HI_IN, LANG_HINGLISH -> LANG_HI_IN
                LANG_EN_IN -> LANG_EN_IN
                else -> defaultTag
            }
    }
}
