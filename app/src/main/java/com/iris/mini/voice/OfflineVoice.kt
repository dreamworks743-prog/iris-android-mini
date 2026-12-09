package com.iris.mini.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.iris.mini.data.Prefs
import java.util.Locale

/**
 * Offline voice: the platform recogniser in, the platform voice out, [LocalRouter] in between.
 *
 * Respects [Prefs.voiceLanguage] (Auto / English / Hindi / Hinglish) for both offline STT
 * and TTS, falling back cleanly to English if the device lacks a Hindi TTS pack.
 */
class OfflineVoice(private val context: Context) {

    private val prefs = Prefs(context)
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var notedFallbackOnce = false
    private var queuedSpeech: QueuedUtterance? = null
    private var onUtteranceStart: (() -> Unit)? = null
    private var onUtteranceDone: (() -> Unit)? = null
    private var utteranceCounter = 0

    private data class QueuedUtterance(
        val text: String,
        val pitch: Float,
        val rate: Float,
        val onStart: () -> Unit,
        val onDone: () -> Unit,
    )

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

        val tag = Prefs.offlineLanguageTag(prefs.voiceLanguage)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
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
        speakEmotional(text = text, pitch = 1.0f, rate = 1.0f)
    }

    fun speakEmotional(
        text: String,
        pitch: Float = 1.0f,
        rate: Float = 1.0f,
        onStart: () -> Unit = {},
        onDone: () -> Unit = {},
    ) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        val engine = tts
        if (engine == null || !ttsReady) {
            queuedSpeech = QueuedUtterance(cleaned, pitch, rate, onStart, onDone)
            ensureTts()
            return
        }
        applyTtsLanguage(engine)
        speakNow(engine, cleaned, pitch, rate, onStart, onDone)
    }

    fun stopSpeaking() {
        queuedSpeech = null
        val done = onUtteranceDone
        onUtteranceStart = null
        onUtteranceDone = null
        runCatching { tts?.stop() }
        done?.invoke()
    }

    fun shutdown() {
        runCatching { recognizer?.destroy() }
        recognizer = null
        queuedSpeech = null
        onUtteranceStart = null
        onUtteranceDone = null
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
    }

    private fun speakNow(
        engine: TextToSpeech,
        text: String,
        pitch: Float,
        rate: Float,
        onStart: () -> Unit,
        onDone: () -> Unit,
    ) {
        onUtteranceStart = onStart
        onUtteranceDone = onDone
        runCatching {
            engine.setPitch(pitch.coerceIn(0.75f, 1.30f))
            engine.setSpeechRate(rate.coerceIn(0.75f, 1.25f))
            val id = "iris-orb-${++utteranceCounter}"
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
        }.onFailure {
            onUtteranceStart = null
            onUtteranceDone = null
            onDone()
        }
    }

    private fun ensureRecognizer(): SpeechRecognizer? {
        recognizer?.let { return it }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return null
        val created = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
        recognizer = created
        return created
    }

    private fun applyTtsLanguage(engine: TextToSpeech) {
        val tag = Prefs.offlineLanguageTag(prefs.voiceLanguage)
        val desired = Locale.forLanguageTag(tag)
        val availability = runCatching { engine.setLanguage(desired) }
            .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        if (availability == TextToSpeech.LANG_MISSING_DATA ||
            availability == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            runCatching { engine.setLanguage(Locale.ENGLISH) }
            if (!notedFallbackOnce) {
                notedFallbackOnce = true
                SessionBus.note("Offline TTS voice for $tag is not installed — using English voice.")
            }
        }
    }

    private fun ensureTts() {
        if (tts != null) return
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                runCatching {
                    val engine = tts ?: return@runCatching
                    applyTtsLanguage(engine)
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            onUtteranceStart?.invoke()
                        }

                        override fun onDone(utteranceId: String?) {
                            onUtteranceDone?.invoke()
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            onUtteranceDone?.invoke()
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            onUtteranceDone?.invoke()
                        }
                    })
                    ttsReady = true
                    queuedSpeech?.let { pending ->
                        queuedSpeech = null
                        speakNow(engine, pending.text, pending.pitch, pending.rate, pending.onStart, pending.onDone)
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
