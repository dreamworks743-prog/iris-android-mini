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
            if (stored.isNotBlank()) return SecureStore.decrypt(stored) ?: ""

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
                sp.edit().remove(KEY_API_ENC).apply()
                return
            }
            val encrypted = SecureStore.encrypt(trimmed)
            if (encrypted == null) {
                // Keystore unavailable: do not silently fall back to plaintext.
                sp.edit().remove(KEY_API_ENC).apply()
            } else {
                sp.edit().putString(KEY_API_ENC, encrypted).apply()
            }
        }

    var model: String
        get() = sp.getString(KEY_MODEL, DEFAULT_MODEL) ?: DEFAULT_MODEL
        set(value) = sp.edit().putString(KEY_MODEL, value.trim().ifBlank { DEFAULT_MODEL }).apply()

    var voice: String
        get() = sp.getString(KEY_VOICE, VOICES.first()) ?: VOICES.first()
        set(value) = sp.edit().putString(KEY_VOICE, value).apply()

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

    fun hasCredentials(): Boolean = apiKey.isNotBlank() || serverUrl.isNotBlank()

    companion object {
        private const val NAME = "iris_prefs"
        private const val KEY_API_ENC = "api_key_enc"
        private const val KEY_API_LEGACY = "api_key"
        private const val KEY_MODEL = "model"
        private const val KEY_VOICE = "voice"
        private const val KEY_WORKSPACE = "workspace_uri"
        private const val KEY_CONFIRM = "confirm_writes"
        private const val KEY_SERVER = "server_url"

        /** Default Live model. Override in Settings if your account uses another one. */
        const val DEFAULT_MODEL = "gemini-3.8-live"

        val VOICES = listOf("Lyra", "Puck")
    }
}
