package com.iris.mini.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Offline voice: the platform recogniser in, the platform voice out, [LocalRouter] in between.
 *
 * No model, no network, no cost. It only understands the deterministic commands the router
 * knows — which is the honest limit of an offline assistant without a local LLM (plan §4.8).
 * Must be created and used on the main thread.
 */
class OfflineVoice(private val context: Context) {

    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var queuedSpeech: String? = null

    fun prepare() {
        ensureRecognizer()
        ensureTts()
    }

    fun listen(onResult: (String) -> Unit, onError: (String) -> Unit) {
        val engine = ensureRecognizer()
        if (engine == null) {
            onError("This phone has no speech recogniser installed.")
            return
        }

        engine.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                if (text.isNullOrBlank()) onError("I did not catch that.") else onResult(text)
            }

            override fun onError(error: Int) {
                onError(errorText(error))
            }

            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)

        runCatching { engine.startListening(intent) }
            .onFailure { onError("Could not start listening: ${it.message}") }
    }

    fun stopListening() {
        runCatching { recognizer?.stopListening() }
    }

    fun speak(text: String) {
        val engine = tts
        if (engine == null || !ttsReady) {
            queuedSpeech = text
            ensureTts()
            return
        }
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "iris-offline")
    }

    fun shutdown() {
        runCatching { recognizer?.destroy() }
        recognizer = null
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
    }

    private fun ensureRecognizer(): SpeechRecognizer? {
        recognizer?.let { return it }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return null
        val created = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
        recognizer = created
        return created
    }

    private fun ensureTts() {
        if (tts != null) return
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                runCatching {
                    tts?.language = Locale.ENGLISH
                    ttsReady = true
                    queuedSpeech?.let { pending ->
                        queuedSpeech = null
                        tts?.speak(pending, TextToSpeech.QUEUE_FLUSH, null, "iris-offline")
                    }
                }
            }
        }
    }

    private fun errorText(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH -> "I did not catch that."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I heard nothing."
        SpeechRecognizer.ERROR_AUDIO -> "Microphone error."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Offline recognition is not available for this language — install the offline speech pack in Android settings."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is missing."
        else -> "Speech recognition failed (code $code)."
    }
}
