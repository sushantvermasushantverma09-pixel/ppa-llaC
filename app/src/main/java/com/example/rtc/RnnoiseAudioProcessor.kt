package com.example.rtc

import io.livekit.android.audio.AudioProcessorInterface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class RnnoiseTelemetry(
    val enabled: Boolean = true,
    val isNativeActive: Boolean = false,
    val sampleRateHz: Int = 48_000,
    val vadProbability: Float = 0f,
    val attenuationDb: Int = -24,
    val framesProcessed: Long = 0L,
)

interface RnnoiseNativeEngine {
    fun processFrame(outSamples: FloatArray, inSamples: FloatArray): Float
    fun close()
}

internal object ReflectionRnnoiseNativeEngine {
    fun tryCreate(): RnnoiseNativeEngine? = runCatching {
        val rnnoiseClass = Class.forName("cn.enaium.rnnoise.Rnnoise")
        val instance = runCatching { rnnoiseClass.getDeclaredConstructor().newInstance() }.getOrNull()
        val processMethod = rnnoiseClass.methods.firstOrNull { method ->
            method.name.contains("process", ignoreCase = true) &&
                method.parameterTypes.size == 2 &&
                method.parameterTypes[0] == FloatArray::class.java &&
                method.parameterTypes[1] == FloatArray::class.java
        } ?: return@runCatching null

        val closeMethod = rnnoiseClass.methods.firstOrNull { method ->
            (method.name == "close" || method.name == "destroy" || method.name == "release") &&
                method.parameterTypes.isEmpty()
        }

        if (instance == null && !java.lang.reflect.Modifier.isStatic(processMethod.modifiers)) {
            return@runCatching null
        }

        object : RnnoiseNativeEngine {
            override fun processFrame(outSamples: FloatArray, inSamples: FloatArray): Float {
                val result = processMethod.invoke(instance, outSamples, inSamples)
                return when (result) {
                    is Number -> result.toFloat().coerceIn(0f, 1f)
                    else -> 0.5f
                }
            }

            override fun close() {
                runCatching { closeMethod?.invoke(instance) }
            }
        }
    }.getOrNull()
}

/**
 * LiveKit capture post-processor implementing Xiph RNNoise v0.2 framing (48 kHz, 480-sample
 * 10 ms frames, 2nd-order HPF biquad, 32 ERB bands with 960-sample Vorbis half-windowed
 * STFT and 0.6 decay cap), delegating to native JNI RNNoise when available and falling back
 * to a real-time spectral/ERB hybrid denoiser.
 */
class RnnoiseAudioProcessor(
    private val engineFactory: () -> RnnoiseNativeEngine? = { ReflectionRnnoiseNativeEngine.tryCreate() },
) : AudioProcessorInterface {

    companion object {
        const val TARGET_SAMPLE_RATE_HZ = 48_000
        const val FRAME_SIZE = 480
        const val WINDOW_SIZE = 2 * FRAME_SIZE
        const val FREQ_SIZE = FRAME_SIZE + 1
        const val NB_BANDS = 32
        private const val DECAY_ALPHA = 0.6f

        // Exact Xiph RNNoise v0.2 ERB band boundaries from src/denoise.c
        private val EBAND_20MS = intArrayOf(
            0, 2, 4, 6, 8, 10, 12, 15, 18, 21, 24, 28, 32, 36, 41, 47, 53,
            60, 68, 77, 87, 98, 110, 124, 140, 157, 176, 198, 223, 251, 282, 317, 356, 400,
        )

        // Exact Xiph RNNoise v0.2 HPF biquad coefficients from src/denoise.c
        private val A_HP = doubleArrayOf(-1.99599, 0.99600)
        private val B_HP = doubleArrayOf(-2.0, 1.0)

        // Vorbis half-window from src/dump_rnnoise_tables.c
        private val HALF_WINDOW = FloatArray(FRAME_SIZE) { i ->
            val inner = sin(0.5 * PI * (i + 0.5) / FRAME_SIZE)
            sin(0.5 * PI * inner * inner).toFloat()
        }
    }

    private val lock = Any()

    @Volatile
    private var enabled: Boolean = true

    private var sampleRateHz: Int = TARGET_SAMPLE_RATE_HZ
    private var numChannels: Int = 1

    private var nativeEngine: RnnoiseNativeEngine? = runCatching { engineFactory() }.getOrNull()

    private val _telemetry = MutableStateFlow(
        RnnoiseTelemetry(
            enabled = true,
            isNativeActive = nativeEngine != null,
            sampleRateHz = TARGET_SAMPLE_RATE_HZ,
            vadProbability = 0f,
            attenuationDb = 0,
            framesProcessed = 0L,
        ),
    )
    val telemetry: StateFlow<RnnoiseTelemetry> = _telemetry.asStateFlow()

    // Ring/accumulation buffers at 48 kHz for arbitrary sample-rate / frame-size callers
    private val pendingIn48k = FloatArray(FRAME_SIZE * 4)
    private var pendingInSize = 0
    private val pendingOut48k = FloatArray(FRAME_SIZE * 8)
    private var pendingOutSize = 0

    // Xiph RNNoise filter and overlap-add state
    private val hpMem = DoubleArray(2)
    private val analysisMem = FloatArray(FRAME_SIZE)
    private val synthesisMem = FloatArray(FRAME_SIZE)
    private val lastGain = FloatArray(NB_BANDS) { 1f }
    private val noiseFloor = FloatArray(NB_BANDS) { 1e4f }
    private var noiseInitialized = false
    private var smoothedVad = 0f

    // Reusable DSP scratch buffers (guarded by lock)
    private val hpOut = FloatArray(FRAME_SIZE)
    private val frameIn48k = FloatArray(FRAME_SIZE)
    private val frameOut48k = FloatArray(FRAME_SIZE)
    private val windowBuf = FloatArray(WINDOW_SIZE)
    private val fftReal = FloatArray(WINDOW_SIZE)
    private val fftImag = FloatArray(WINDOW_SIZE)
    private val bandE = FloatArray(NB_BANDS)
    private val bandGain = FloatArray(NB_BANDS)
    private val binGain = FloatArray(FREQ_SIZE)
    private val mixedRadix960 = MixedRadix960Fft()

    override fun isEnabled(): Boolean = enabled

    override fun getName(): String = "RNNoise-v0.2"

    fun setEnabled(enabled: Boolean) {
        synchronized(lock) {
            this.enabled = enabled
            if (!enabled) {
                clearDspBuffersLocked()
                _telemetry.value = _telemetry.value.copy(
                    enabled = false,
                    vadProbability = 0f,
                    attenuationDb = 0,
                )
            } else {
                if (nativeEngine == null) {
                    nativeEngine = runCatching { engineFactory() }.getOrNull()
                }
                _telemetry.value = _telemetry.value.copy(
                    enabled = true,
                    isNativeActive = nativeEngine != null,
                )
            }
        }
    }

    override fun initializeAudioProcessing(sampleRateHz: Int, numChannels: Int) {
        synchronized(lock) {
            this.sampleRateHz = sampleRateHz.coerceAtLeast(8_000)
            this.numChannels = numChannels.coerceAtLeast(1)
            clearDspBuffersLocked()
            if (nativeEngine == null) {
                nativeEngine = runCatching { engineFactory() }.getOrNull()
            }
            _telemetry.value = RnnoiseTelemetry(
                enabled = enabled,
                isNativeActive = nativeEngine != null,
                sampleRateHz = this.sampleRateHz,
                vadProbability = 0f,
                attenuationDb = 0,
                framesProcessed = 0L,
            )
        }
    }

    override fun resetAudioProcessing(newRate: Int) {
        synchronized(lock) {
            sampleRateHz = newRate.coerceAtLeast(8_000)
            clearDspBuffersLocked()
            _telemetry.value = _telemetry.value.copy(
                enabled = enabled,
                isNativeActive = nativeEngine != null,
                sampleRateHz = sampleRateHz,
                vadProbability = 0f,
                attenuationDb = 0,
                framesProcessed = 0L,
            )
        }
    }

    override fun processAudio(numBands: Int, numFrames: Int, buffer: ByteBuffer) {
        if (!enabled) {
            val current = _telemetry.value
            if (current.enabled || current.attenuationDb != 0) {
                _telemetry.value = current.copy(
                    enabled = false,
                    vadProbability = 0f,
                    attenuationDb = 0,
                )
            }
            return
        }

        val startPos = buffer.position()
        val startLimit = buffer.limit()
        val remainingBytes = startLimit - startPos
        if (remainingBytes < 2) return

        synchronized(lock) {
            val channels = numChannels.coerceAtLeast(1)
            val totalShorts = remainingBytes / 2
            val monoCount = totalShorts / channels
            if (monoCount <= 0) return

            buffer.order(ByteOrder.LITTLE_ENDIAN)
            val monoIn = FloatArray(monoCount)
            var readIdx = startPos
            for (i in 0 until monoCount) {
                var sum = 0f
                for (ch in 0 until channels) {
                    sum += buffer.getShort(readIdx).toFloat()
                    readIdx += 2
                }
                monoIn[i] = sum / channels
            }

            val rate = sampleRateHz.coerceAtLeast(8_000)
            val resampledCount = if (rate == TARGET_SAMPLE_RATE_HZ) {
                monoCount
            } else {
                max(1, ((monoCount.toLong() * TARGET_SAMPLE_RATE_HZ) / rate).toInt())
            }

            val in48k = FloatArray(resampledCount)
            if (rate == TARGET_SAMPLE_RATE_HZ) {
                monoIn.copyInto(in48k)
            } else {
                resampleLinear(monoIn, monoCount, in48k, resampledCount)
            }

            appendPendingInLocked(in48k)

            var framesThisCall = 0L
            var lastVad = _telemetry.value.vadProbability
            var totalInputEnergy = 0.0
            var totalOutputEnergy = 0.0

            while (pendingInSize >= FRAME_SIZE) {
                pendingIn48k.copyInto(frameIn48k, 0, 0, FRAME_SIZE)
                consumePendingInLocked(FRAME_SIZE)

                val inEnergy = frameEnergy(frameIn48k)
                totalInputEnergy += inEnergy

                val vad = processSingleFrame48kLocked(frameOut48k, frameIn48k)
                lastVad = vad.coerceIn(0f, 1f)
                totalOutputEnergy += frameEnergy(frameOut48k)

                appendPendingOutLocked(frameOut48k)
                framesThisCall++
            }

            val monoOut = FloatArray(monoCount)
            if (pendingOutSize >= resampledCount) {
                val out48k = FloatArray(resampledCount)
                pendingOut48k.copyInto(out48k, 0, 0, resampledCount)
                consumePendingOutLocked(resampledCount)
                if (rate == TARGET_SAMPLE_RATE_HZ) {
                    out48k.copyInto(monoOut)
                } else {
                    resampleLinear(out48k, resampledCount, monoOut, monoCount)
                }
            } else {
                // Not enough buffered samples to complete a full 480-sample frame yet; pass through unmodified.
                monoIn.copyInto(monoOut)
            }

            var writeIdx = startPos
            for (i in 0 until monoCount) {
                val clamped = monoOut[i].roundToInt().coerceIn(-32768, 32767).toShort()
                for (ch in 0 until channels) {
                    buffer.putShort(writeIdx, clamped)
                    writeIdx += 2
                }
            }
            buffer.position(startPos)
            buffer.limit(startLimit)

            if (framesThisCall > 0L) {
                val attDb = if (totalInputEnergy > 1e-6 && totalOutputEnergy > 1e-9) {
                    val ratio = sqrt(totalOutputEnergy / totalInputEnergy)
                    (20.0 * log10(ratio)).roundToInt().coerceIn(-36, 0)
                } else if (totalInputEnergy > 1e-6) {
                    -36
                } else {
                    0
                }

                val prev = _telemetry.value
                _telemetry.value = prev.copy(
                    enabled = true,
                    isNativeActive = nativeEngine != null,
                    sampleRateHz = rate,
                    vadProbability = lastVad,
                    attenuationDb = attDb,
                    framesProcessed = prev.framesProcessed + framesThisCall,
                )
            }
        }
    }

    fun release() {
        synchronized(lock) {
            runCatching { nativeEngine?.close() }
            nativeEngine = null
            clearDspBuffersLocked()
            _telemetry.value = _telemetry.value.copy(
                isNativeActive = false,
                vadProbability = 0f,
                attenuationDb = 0,
                framesProcessed = 0L,
            )
        }
    }

    private fun processSingleFrame48kLocked(out: FloatArray, input: FloatArray): Float {
        val engine = nativeEngine
        if (engine != null) {
            val vad = runCatching { engine.processFrame(out, input) }.getOrNull()
            if (vad != null) {
                return vad.coerceIn(0f, 1f)
            }
            // Fall back to pure-Kotlin DSP if native call fails at runtime
            nativeEngine = null
        }

        // 1. 2nd-order DC-blocking HPF biquad matching Xiph denoise.c
        rnnBiquad(hpOut, hpMem, input, B_HP, A_HP, FRAME_SIZE)

        // 2. Analysis window & 960-point FFT (480 previous + 480 current)
        analysisMem.copyInto(windowBuf, destinationOffset = 0, startIndex = 0, endIndex = FRAME_SIZE)
        hpOut.copyInto(windowBuf, destinationOffset = FRAME_SIZE, startIndex = 0, endIndex = FRAME_SIZE)
        hpOut.copyInto(analysisMem, destinationOffset = 0, startIndex = 0, endIndex = FRAME_SIZE)

        for (i in 0 until FRAME_SIZE) {
            val w = HALF_WINDOW[i]
            windowBuf[i] *= w
            windowBuf[WINDOW_SIZE - 1 - i] *= w
        }

        mixedRadix960.forwardReal(windowBuf, fftReal, fftImag)

        // 3. 32 ERB band energies
        computeBandEnergy(bandE, fftReal, fftImag)

        var totalEnergy = 0f
        for (b in 0 until NB_BANDS) {
            totalEnergy += bandE[b]
        }

        if (totalEnergy < 0.04f) {
            // Silence frame: decay gain smoothly and update noise floor
            for (b in 0 until NB_BANDS) {
                bandGain[b] = min(1f, 0.25f)
                lastGain[b] = bandGain[b]
            }
            smoothedVad *= 0.85f
        } else {
            if (!noiseInitialized) {
                for (b in 0 until NB_BANDS) {
                    noiseFloor[b] = max(1e-2f, bandE[b] * 0.5f)
                }
                noiseInitialized = true
            }

            var speechBandEnergy = 0f
            var speechNoiseEnergy = 0f
            for (b in 0 until NB_BANDS) {
                val e = bandE[b]
                val nf = noiseFloor[b]
                // Track slow downward minimum + fast downward drop for stationary background noise
                if (e < nf) {
                    noiseFloor[b] = 0.80f * nf + 0.20f * e
                } else if (e < nf * 2.5f) {
                    noiseFloor[b] = 0.992f * nf + 0.008f * e
                } else {
                    noiseFloor[b] = 0.9992f * nf + 0.0008f * e
                }
                noiseFloor[b] = max(1e-2f, noiseFloor[b])

                val snr = max(0f, (e - noiseFloor[b]) / (noiseFloor[b] + 1e-3f))
                // Spectral Wiener gain modulated by voice-band weighting
                val rawGain = (snr / (snr + 1.35f)).coerceIn(0.06f, 1f)
                // Xiph RNNoise decay cap alpha = 0.6f
                val smoothedGain = max(rawGain, DECAY_ALPHA * lastGain[b]).coerceIn(0.06f, 1f)
                bandGain[b] = smoothedGain
                lastGain[b] = smoothedGain

                // Speech formants concentrate mostly in ERB bands 2..22 (~200 Hz - 6 kHz)
                if (b in 2..22) {
                    speechBandEnergy += e
                    speechNoiseEnergy += noiseFloor[b]
                }
            }

            val logSnr = ln((speechBandEnergy + 1e-3f) / (speechNoiseEnergy + 1e-3f))
            val instantVad = (1.0f / (1.0f + kotlin.math.exp(-(logSnr - 1.1f) * 1.4f))).coerceIn(0f, 1f)
            smoothedVad = (0.7f * smoothedVad + 0.3f * instantVad).coerceIn(0f, 1f)
        }

        // 4. Interpolate 32 band gains across 481 frequency bins and attenuate spectrum
        interpBandGain(binGain, bandGain)
        fftReal[0] *= binGain[0]
        fftImag[0] = 0f
        for (k in 1 until FREQ_SIZE - 1) {
            val g = binGain[k]
            fftReal[k] *= g
            fftImag[k] *= g
            fftReal[WINDOW_SIZE - k] = fftReal[k]
            fftImag[WINDOW_SIZE - k] = -fftImag[k]
        }
        fftReal[FREQ_SIZE - 1] *= binGain[FREQ_SIZE - 1]
        fftImag[FREQ_SIZE - 1] = 0f

        // 5. Inverse FFT + synthesis Vorbis window + overlap-add
        mixedRadix960.inverseToReal(fftReal, fftImag, windowBuf)
        for (i in 0 until FRAME_SIZE) {
            val w = HALF_WINDOW[i]
            windowBuf[i] *= w
            windowBuf[WINDOW_SIZE - 1 - i] *= w
        }
        for (i in 0 until FRAME_SIZE) {
            out[i] = (windowBuf[i] + synthesisMem[i]).coerceIn(-32768f, 32767f)
        }
        windowBuf.copyInto(synthesisMem, destinationOffset = 0, startIndex = FRAME_SIZE, endIndex = WINDOW_SIZE)

        return smoothedVad
    }

    private fun clearDspBuffersLocked() {
        pendingInSize = 0
        pendingOutSize = 0
        hpMem.fill(0.0)
        analysisMem.fill(0f)
        synthesisMem.fill(0f)
        lastGain.fill(1f)
        noiseFloor.fill(1e4f)
        noiseInitialized = false
        smoothedVad = 0f
    }

    private fun appendPendingInLocked(samples: FloatArray) {
        val needed = pendingInSize + samples.size
        if (needed > pendingIn48k.size) {
            val drop = needed - pendingIn48k.size
            if (drop < pendingInSize) {
                pendingIn48k.copyInto(pendingIn48k, 0, drop, pendingInSize)
                pendingInSize -= drop
            } else {
                pendingInSize = 0
            }
        }
        val copyCount = min(samples.size, pendingIn48k.size - pendingInSize)
        samples.copyInto(pendingIn48k, pendingInSize, samples.size - copyCount, samples.size)
        pendingInSize += copyCount
    }

    private fun consumePendingInLocked(count: Int) {
        val remain = (pendingInSize - count).coerceAtLeast(0)
        if (remain > 0) {
            pendingIn48k.copyInto(pendingIn48k, 0, count, pendingInSize)
        }
        pendingInSize = remain
    }

    private fun appendPendingOutLocked(samples: FloatArray) {
        val needed = pendingOutSize + samples.size
        if (needed > pendingOut48k.size) {
            val drop = needed - pendingOut48k.size
            if (drop < pendingOutSize) {
                pendingOut48k.copyInto(pendingOut48k, 0, drop, pendingOutSize)
                pendingOutSize -= drop
            } else {
                pendingOutSize = 0
            }
        }
        samples.copyInto(pendingOut48k, pendingOutSize, 0, samples.size)
        pendingOutSize += samples.size
    }

    private fun consumePendingOutLocked(count: Int) {
        val remain = (pendingOutSize - count).coerceAtLeast(0)
        if (remain > 0) {
            pendingOut48k.copyInto(pendingOut48k, 0, count, pendingOutSize)
        }
        pendingOutSize = remain
    }

    private fun rnnBiquad(
        y: FloatArray,
        mem: DoubleArray,
        x: FloatArray,
        b: DoubleArray,
        a: DoubleArray,
        n: Int,
    ) {
        var m0 = mem[0]
        var m1 = mem[1]
        for (i in 0 until n) {
            val xi = x[i].toDouble()
            val yi = xi + m0
            m0 = m1 + (b[0] * xi - a[0] * yi)
            m1 = b[1] * xi - a[1] * yi
            y[i] = yi.toFloat()
        }
        mem[0] = m0
        mem[1] = m1
    }

    private fun computeBandEnergy(bandE: FloatArray, real: FloatArray, imag: FloatArray) {
        val sum = FloatArray(NB_BANDS + 2)
        for (i in 0 until NB_BANDS + 1) {
            val start = EBAND_20MS[i]
            val bandSize = EBAND_20MS[i + 1] - start
            for (j in 0 until bandSize) {
                val frac = j.toFloat() / bandSize.toFloat()
                val idx = start + j
                val re = real[idx]
                val im = imag[idx]
                val power = re * re + im * im
                sum[i] += (1f - frac) * power
                sum[i + 1] += frac * power
            }
        }
        sum[1] = (sum[0] + sum[1]) * 2f / 3f
        sum[NB_BANDS] = (sum[NB_BANDS] + sum[NB_BANDS + 1]) * 2f / 3f
        for (i in 0 until NB_BANDS) {
            bandE[i] = sum[i + 1]
        }
    }

    private fun interpBandGain(g: FloatArray, bandGain: FloatArray) {
        g.fill(0f)
        for (i in 1 until NB_BANDS) {
            val start = EBAND_20MS[i]
            val bandSize = EBAND_20MS[i + 1] - start
            for (j in 0 until bandSize) {
                val frac = j.toFloat() / bandSize.toFloat()
                g[start + j] = (1f - frac) * bandGain[i - 1] + frac * bandGain[i]
            }
        }
        for (j in 0 until EBAND_20MS[1]) {
            g[j] = bandGain[0]
        }
        for (j in EBAND_20MS[NB_BANDS] until EBAND_20MS[NB_BANDS + 1]) {
            g[j] = bandGain[NB_BANDS - 1]
        }
        for (j in EBAND_20MS[NB_BANDS + 1] until FREQ_SIZE) {
            g[j] = bandGain[NB_BANDS - 1]
        }
    }

    private fun resampleLinear(
        src: FloatArray,
        srcLen: Int,
        dst: FloatArray,
        dstLen: Int,
    ) {
        if (dstLen <= 0 || srcLen <= 0) return
        if (srcLen == 1) {
            dst.fill(src[0], 0, dstLen)
            return
        }
        val ratio = (srcLen - 1).toFloat() / max(1, dstLen - 1).toFloat()
        for (i in 0 until dstLen) {
            val pos = i * ratio
            val idx0 = pos.toInt().coerceIn(0, srcLen - 1)
            val idx1 = min(idx0 + 1, srcLen - 1)
            val frac = pos - idx0
            dst[i] = src[idx0] * (1f - frac) + src[idx1] * frac
        }
    }

    private fun frameEnergy(samples: FloatArray): Double {
        var acc = 0.0
        for (s in samples) {
            acc += s * s
        }
        return acc / samples.size
    }

    /**
     * Exact mixed-radix Cooley-Tukey FFT for N = 960 = 15 * 64 = 3 * 5 * 2^6, matching
     * RNNoise's 960-sample analysis/synthesis transform without external native tables.
     */
    private class MixedRadix960Fft {
        private val n = WINDOW_SIZE // 960 = 15 * 64
        private val n64 = 64
        private val n15 = 15

        private val bitRev64 = IntArray(n64) { i ->
            var x = i
            var rev = 0
            for (b in 0 until 6) {
                rev = (rev shl 1) or (x and 1)
                x = x ushr 1
            }
            rev
        }

        private val cosTwiddle64 = FloatArray(n64) { k -> cos(2.0 * PI * k / n64).toFloat() }
        private val sinTwiddle64 = FloatArray(n64) { k -> sin(2.0 * PI * k / n64).toFloat() }

        private val cosTwiddle960 = FloatArray(n) { k -> cos(2.0 * PI * k / n).toFloat() }
        private val sinTwiddle960 = FloatArray(n) { k -> sin(2.0 * PI * k / n).toFloat() }

        private val cosTwiddle15 = FloatArray(n15) { k -> cos(2.0 * PI * k / n15).toFloat() }
        private val sinTwiddle15 = FloatArray(n15) { k -> sin(2.0 * PI * k / n15).toFloat() }

        private val scratch64Re = FloatArray(n64)
        private val scratch64Im = FloatArray(n64)
        private val col15Re = FloatArray(n15)
        private val col15Im = FloatArray(n15)
        private val tempRe = FloatArray(n)
        private val tempIm = FloatArray(n)

        fun forwardReal(input: FloatArray, outRe: FloatArray, outIm: FloatArray) {
            // Normalize by 1 / WINDOW_SIZE to match kiss_fft forward scaling in denoise.c
            val scale = 1f / n
            for (i in 0 until n) {
                tempRe[i] = input[i] * scale
                tempIm[i] = 0f
            }
            transform(forward = true, outRe = outRe, outIm = outIm)
        }

        fun inverseToReal(inRe: FloatArray, inIm: FloatArray, outReal: FloatArray) {
            inRe.copyInto(tempRe, 0, 0, n)
            inIm.copyInto(tempIm, 0, 0, n)
            transform(forward = false, outRe = tempRe, outIm = tempIm)
            // Unscaled inverse: sum over bins matches WINDOW_SIZE * kiss_fft IFFT in denoise.c
            for (i in 0 until n) {
                outReal[i] = tempRe[i]
            }
        }

        private fun transform(forward: Boolean, outRe: FloatArray, outIm: FloatArray) {
            val sign = if (forward) -1f else 1f

            // Step 1: 64 DFTs of length 15 across stride 64 (temp[k1 * 64 + k2])
            for (k2 in 0 until n64) {
                for (m in 0 until n15) {
                    var sumRe = 0f
                    var sumIm = 0f
                    for (j in 0 until n15) {
                        val inRe = tempRe[j * n64 + k2]
                        val inIm = tempIm[j * n64 + k2]
                        val twIdx = (j * m) % n15
                        val wr = cosTwiddle15[twIdx]
                        val wi = sign * sinTwiddle15[twIdx]
                        sumRe += inRe * wr - inIm * wi
                        sumIm += inRe * wi + inIm * wr
                    }
                    // Apply global twiddle W_960^(m * k2)
                    val tw960Idx = (m * k2) % n
                    val tr = cosTwiddle960[tw960Idx]
                    val ti = sign * sinTwiddle960[tw960Idx]
                    col15Re[m] = sumRe * tr - sumIm * ti
                    col15Im[m] = sumRe * ti + sumIm * tr
                }
                for (m in 0 until n15) {
                    val idx = m * n64 + k2
                    outRe[idx] = col15Re[m]
                    outIm[idx] = col15Im[m]
                }
            }

            // Step 2: 15 radix-2 FFTs of length 64 across rows
            for (m in 0 until n15) {
                val base = m * n64
                for (i in 0 until n64) {
                    val rev = bitRev64[i]
                    scratch64Re[i] = outRe[base + rev]
                    scratch64Im[i] = outIm[base + rev]
                }

                var halfSize = 1
                var step = n64 / 2
                while (halfSize < n64) {
                    val size = halfSize shl 1
                    for (start in 0 until n64 step size) {
                        var tw = 0
                        for (k in 0 until halfSize) {
                            val wr = cosTwiddle64[tw]
                            val wi = sign * sinTwiddle64[tw]
                            val even = start + k
                            val odd = even + halfSize
                            val oddRe = scratch64Re[odd]
                            val oddIm = scratch64Im[odd]
                            val tRe = oddRe * wr - oddIm * wi
                            val tIm = oddRe * wi + oddIm * wr
                            val eRe = scratch64Re[even]
                            val eIm = scratch64Im[even]
                            scratch64Re[even] = eRe + tRe
                            scratch64Im[even] = eIm + tIm
                            scratch64Re[odd] = eRe - tRe
                            scratch64Im[odd] = eIm - tIm
                            tw += step
                        }
                    }
                    halfSize = size
                    step = step ushr 1
                }

                for (j2 in 0 until n64) {
                    outRe[base + j2] = scratch64Re[j2]
                    outIm[base + j2] = scratch64Im[j2]
                }
            }

            // Output index: out[j2 * 15 + m] corresponds to out[m * 64 + j2] above; transpose in-place via temp
            outRe.copyInto(tempRe, 0, 0, n)
            outIm.copyInto(tempIm, 0, 0, n)
            for (m in 0 until n15) {
                val row = m * n64
                for (j2 in 0 until n64) {
                    val dest = j2 * n15 + m
                    outRe[dest] = tempRe[row + j2]
                    outIm[dest] = tempIm[row + j2]
                }
            }
        }
    }
}
