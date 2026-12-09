package com.iris.mini.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor

/**
 * Microphone capture: 16 kHz, mono, PCM16, 20 ms frames.
 *
 * Replaces the `decibri` dependency from the desktop build. Echo cancellation is not
 * optional: without it the assistant hears its own speaker output and interrupts itself.
 */
class AudioCapture(private val onFrame: (ByteArray) -> Unit) {

    @Volatile
    private var running = false
    private var thread: Thread? = null
    private var record: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (running) return true

        val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL, ENCODING)
        if (minBuffer <= 0) return false

        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE,
                CHANNEL,
                ENCODING,
                maxOf(minBuffer, FRAME_BYTES * 8),
            )
        } catch (t: Throwable) {
            return false
        }

        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return false
        }

        record = rec
        echoCanceler = runCatching {
            AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true }
        }.getOrNull()
        noiseSuppressor = runCatching {
            NoiseSuppressor.create(rec.audioSessionId)?.apply { enabled = true }
        }.getOrNull()

        running = true
        rec.startRecording()

        thread = Thread { readLoop(rec) }.also {
            it.name = "iris-mic"
            it.priority = Thread.MAX_PRIORITY
            it.start()
        }
        return true
    }

    private fun readLoop(rec: AudioRecord) {
        val frame = ByteArray(FRAME_BYTES)
        while (running) {
            var read = 0
            while (read < FRAME_BYTES && running) {
                val n = try {
                    rec.read(frame, read, FRAME_BYTES - read)
                } catch (t: Throwable) {
                    -1
                }
                if (n <= 0) break
                read += n
            }
            if (read == FRAME_BYTES && running) {
                onFrame(frame.copyOf())
            }
        }
    }

    fun stop() {
        running = false
        runCatching { thread?.join(400) }
        thread = null
        runCatching { record?.stop() }
        runCatching { record?.release() }
        record = null
        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
    }

    companion object {
        const val SAMPLE_RATE = 16000

        private const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT

        /** 20 ms of 16 kHz mono PCM16. */
        private const val FRAME_BYTES = SAMPLE_RATE / 50 * 2
    }
}
