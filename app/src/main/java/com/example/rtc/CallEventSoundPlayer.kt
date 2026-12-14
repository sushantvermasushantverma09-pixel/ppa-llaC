package com.example.rtc

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.util.Log
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Plays crisp tactile call join ("tuk") and leave ("khat") sound effects over
 * USAGE_VOICE_COMMUNICATION_SIGNALLING so they route cleanly through the active
 * call device (earbuds, speaker, or earpiece) without interrupting WebRTC/LiveKit audio focus.
 */
object CallEventSoundPlayer {
    private const val TAG = "CallEventSound"
    private const val SAMPLE_RATE = 44100

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "QuadCall-SoundCue").apply { isDaemon = true }
    }

    private val joinTukPcm: ShortArray by lazy { synthesizeJoinTukPcm() }
    private val leaveKhatPcm: ShortArray by lazy { synthesizeLeaveKhatPcm() }

    fun playJoinTuk() {
        executor.execute {
            playPcmSamples(joinTukPcm)
        }
    }

    fun playLeaveKhat() {
        executor.execute {
            playPcmSamples(leaveKhatPcm)
        }
    }

    private fun playPcmSamples(samples: ShortArray) {
        var track: AudioTrack? = null
        try {
            val bufferBytes = samples.size * 2
            val minBytes = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val finalBytes = maxOf(bufferBytes, minBytes.coerceAtLeast(bufferBytes))

            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val format = AudioFormat.Builder()
                .setSampleRate(SAMPLE_RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            val builder = AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setBufferSizeInBytes(finalBytes)
                .setTransferMode(AudioTrack.MODE_STATIC)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            }

            track = builder.build()
            if (track.state != AudioTrack.STATE_INITIALIZED) {
                track.release()
                return
            }
            track.write(samples, 0, samples.size)
            track.play()

            val durationMs = (samples.size * 1000L / SAMPLE_RATE) + 45L
            Thread.sleep(durationMs)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to play call cue sound: ${e.message}")
        } finally {
            runCatching {
                track?.stop()
            }
            runCatching {
                track?.release()
            }
        }
    }

    /**
     * Crisp wooden-pop "tuk" upward chime (~130 ms) when someone joins the call.
     */
    private fun synthesizeJoinTukPcm(): ShortArray {
        val count = (SAMPLE_RATE * 0.135).toInt()
        val out = ShortArray(count)
        var phaseMain = 0.0
        var phaseHarmonic = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            // Sharp "tuk" percussive wooden body rising from 420Hz -> 760Hz
            val freqMain = 420.0 + 340.0 * (1.0 - exp(-t / 0.018))
            val freqHarm = 840.0 + 260.0 * (1.0 - exp(-t / 0.022))
            phaseMain += 2.0 * PI * freqMain / SAMPLE_RATE
            phaseHarmonic += 2.0 * PI * freqHarm / SAMPLE_RATE

            val attack = (t / 0.003).coerceIn(0.0, 1.0)
            val tukBody = sin(phaseMain) * exp(-t / 0.026) * 0.72
            val chimeTail = sin(phaseHarmonic) * exp(-t / 0.052) * 0.28
            val release = if (i > count - 400) ((count - i) / 400.0).coerceIn(0.0, 1.0) else 1.0

            val sample = ((tukBody + chimeTail) * attack * release * 0.85 * Short.MAX_VALUE).toInt()
            out[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    /**
     * Crisp tactile click-drop "khat" tone (~115 ms) when someone leaves the call.
     */
    private fun synthesizeLeaveKhatPcm(): ShortArray {
        val count = (SAMPLE_RATE * 0.115).toInt()
        val out = ShortArray(count)
        var phaseDrop = 0.0
        var phaseSnap = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            // Crisp mechanical "khat" snap: quick downward sweep 580Hz -> 165Hz + transient click
            val freqDrop = 165.0 + 415.0 * exp(-t / 0.014)
            val freqSnap = 1320.0 * exp(-t / 0.009) + 320.0
            phaseDrop += 2.0 * PI * freqDrop / SAMPLE_RATE
            phaseSnap += 2.0 * PI * freqSnap / SAMPLE_RATE

            val attack = (t / 0.0015).coerceIn(0.0, 1.0)
            val snapClick = sin(phaseSnap) * exp(-t / 0.007) * 0.48
            val dropBody = sin(phaseDrop) * exp(-t / 0.032) * 0.62
            val release = if (i > count - 350) ((count - i) / 350.0).coerceIn(0.0, 1.0) else 1.0

            val sample = ((snapClick + dropBody) * attack * release * 0.88 * Short.MAX_VALUE).toInt()
            out[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }
}
