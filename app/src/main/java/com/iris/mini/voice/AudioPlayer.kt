package com.iris.mini.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Playback of the model's 24 kHz mono PCM16 stream.
 *
 * All writes go through one executor so a flush can never interleave with a half-written
 * buffer — that interleaving is what produces the clicks you hear on a bad barge-in.
 */
class AudioPlayer(
    private val voiceCommunication: Boolean = false,
) {

    private var track: AudioTrack? = null
    private var executor: ExecutorService? = null

    fun start(): Boolean {
        if (track != null) return true
        if (executor == null) {
            executor = Executors.newSingleThreadExecutor { r ->
                Thread(r, "iris-speaker").apply { priority = Thread.NORM_PRIORITY }
            }
        }

        val minBuffer = AudioTrack.getMinBufferSize(
            OUT_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val usage = if (voiceCommunication) {
            AudioAttributes.USAGE_VOICE_COMMUNICATION
        } else {
            AudioAttributes.USAGE_ASSISTANT
        }
        val built = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(OUT_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .setBufferSizeInBytes(maxOf(minBuffer, OUT_RATE / 5 * 2))
                .build()
        } catch (t: Throwable) {
            return false
        }

        track = built
        runCatching { built.play() }
        return true
    }

    fun write(pcm: ByteArray) {
        val t = track ?: return
        executor?.execute { runCatching { t.write(pcm, 0, pcm.size) } }
    }

    /** Barge-in: drop everything queued and keep the track usable. */
    fun flush() {
        val t = track ?: return
        executor?.execute {
            runCatching {
                t.pause()
                t.flush()
                t.play()
            }
        }
    }

    fun stop() {
        val t = track
        track = null
        executor?.execute {
            runCatching { t?.pause() }
            runCatching { t?.flush() }
            runCatching { t?.release() }
        }
        executor?.shutdown()
        executor = null
    }

    companion object {
        const val OUT_RATE = 24000
    }
}
