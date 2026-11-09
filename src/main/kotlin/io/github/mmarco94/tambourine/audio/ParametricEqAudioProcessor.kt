package io.github.mmarco94.tambourine.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.*

enum class ParametricEqFilterType(val id: Int) {
    PEAK(0),
    LOW_SHELF(1),
    HIGH_SHELF(2),
    LOW_PASS(3),
    HIGH_PASS(4);

    companion object {
        fun fromId(id: Int): ParametricEqFilterType = entries.firstOrNull { it.id == id } ?: PEAK
    }
}

data class ParametricBand(
    val id: Int,
    val enabled: Boolean = true,
    val frequencyHz: Float,
    val gainDb: Float = 0.0f,
    val q: Float = 1.41f,
    val filterType: ParametricEqFilterType = ParametricEqFilterType.PEAK,
)

/**
 * Audiophile-Grade Parametric Equalizer DSP Processor.
 *
 * Implements Robert Bristow-Johnson (RBJ) Biquad IIR filters in Direct Form II Transposed.
 * Direct Form II Transposed ensures minimal round-off noise, superior numerical precision,
 * and high stability for 64-bit / 32-bit floating point audio streams.
 */
class ParametricEqAudioProcessor : BaseAudioProcessor() {

    @Volatile
    var isEnabled: Boolean = false

    @Volatile
    var preampDb: Float = 0.0f

    @Volatile
    private var bands: List<ParametricBand> = defaultBands()

    // Biquad coefficients per active band
    private class BiquadCoeffs {
        var b0: Float = 1f
        var b1: Float = 0f
        var b2: Float = 0f
        var a1: Float = 0f
        var a2: Float = 0f
    }

    // Direct Form II Transposed filter states
    private class BiquadState {
        var s1L: Float = 0f
        var s2L: Float = 0f
        var s1R: Float = 0f
        var s2R: Float = 0f

        fun reset() {
            s1L = 0f
            s2L = 0f
            s1R = 0f
            s2R = 0f
        }
    }

    private val filterCoeffs = Array(12) { BiquadCoeffs() }
    private val filterStates = Array(12) { BiquadState() }
    private var activeBandCount: Int = 0

    @Volatile
    private var needsCoeffRecalc: Boolean = true
    private var lastSampleRate: Int = 48000
    private var preampLinear: Float = 1.0f

    companion object {
        private const val INV_SHORT_MAX = 1.0f / 32768.0f

        fun defaultBands(): List<ParametricBand> = listOf(
            ParametricBand(1, true, 31f, 0.0f, 1.0f, ParametricEqFilterType.LOW_SHELF),
            ParametricBand(2, true, 63f, 0.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(3, true, 125f, 0.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(4, true, 250f, 0.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(5, true, 1000f, 0.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(6, true, 2500f, 0.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(7, true, 6000f, 0.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(8, true, 14000f, 0.0f, 1.0f, ParametricEqFilterType.HIGH_SHELF),
        )
    }

    fun updateBands(newBands: List<ParametricBand>) {
        bands = newBands
        needsCoeffRecalc = true
    }

    fun updatePreamp(db: Float) {
        preampDb = db
        preampLinear = 10.0f.pow(db / 20.0f)
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        // Active for stereo PCM streams
        return if (inputAudioFormat.channelCount == 2 &&
            (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT)
        ) {
            inputAudioFormat
        } else {
            AudioFormat.NOT_SET
        }
    }

    override fun onReset() {
        for (state in filterStates) {
            state.reset()
        }
        needsCoeffRecalc = true
    }

    private fun recomputeCoefficients(sampleRate: Int) {
        lastSampleRate = sampleRate
        val currentBands = bands
        var count = 0
        val fs = sampleRate.toFloat()

        for (band in currentBands) {
            if (!band.enabled || (band.gainDb == 0.0f && band.filterType == ParametricEqFilterType.PEAK)) {
                continue
            }
            if (count >= filterCoeffs.size) break

            val f0 = band.frequencyHz.coerceIn(10f, fs * 0.49f)
            val q = band.q.coerceIn(0.1f, 15.0f)
            val gainDb = band.gainDb.coerceIn(-24f, 24f)

            computeBiquadCoefficients(
                target = filterCoeffs[count],
                type = band.filterType,
                f0 = f0,
                fs = fs,
                q = q,
                gainDb = gainDb,
            )
            count++
        }

        activeBandCount = count
        preampLinear = 10.0f.pow(preampDb / 20.0f)
        needsCoeffRecalc = false
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        if (!isEnabled || (activeBandCount == 0 && abs(preampDb) < 0.05f && !needsCoeffRecalc)) {
            // Bit-perfect bypass
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val sampleRate = if (inputAudioFormat.sampleRate > 0) inputAudioFormat.sampleRate else 48000
        if (needsCoeffRecalc || sampleRate != lastSampleRate) {
            recomputeCoefficients(sampleRate)
        }

        val activeCount = activeBandCount
        val gainPre = preampLinear

        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> {
                val frames = remaining / 4
                val out = replaceOutputBuffer(frames * 4)

                for (i in 0 until frames) {
                    var sL = (inputBuffer.short * INV_SHORT_MAX) * gainPre
                    var sR = (inputBuffer.short * INV_SHORT_MAX) * gainPre

                    for (b in 0 until activeCount) {
                        val c = filterCoeffs[b]
                        val st = filterStates[b]

                        // Left Channel - Direct Form II Transposed
                        val yL = c.b0 * sL + st.s1L
                        st.s1L = c.b1 * sL - c.a1 * yL + st.s2L
                        st.s2L = c.b2 * sL - c.a2 * yL
                        sL = yL

                        // Right Channel - Direct Form II Transposed
                        val yR = c.b0 * sR + st.s1R
                        st.s1R = c.b1 * sR - c.a1 * yR + st.s2R
                        st.s2R = c.b2 * sR - c.a2 * yR
                        sR = yR
                    }

                    // Audiophile soft clip limiter
                    val outL = softLimit(sL)
                    val outR = softLimit(sR)

                    out.putShort((outL * 32767f).toInt().coerceIn(-32768, 32767).toShort())
                    out.putShort((outR * 32767f).toInt().coerceIn(-32768, 32767).toShort())
                }

                if (inputBuffer.hasRemaining()) {
                    out.put(inputBuffer)
                }
                out.flip()
            }

            C.ENCODING_PCM_FLOAT -> {
                val frames = remaining / 8
                val out = replaceOutputBuffer(frames * 8)

                for (i in 0 until frames) {
                    var sL = inputBuffer.float * gainPre
                    var sR = inputBuffer.float * gainPre

                    for (b in 0 until activeCount) {
                        val c = filterCoeffs[b]
                        val st = filterStates[b]

                        val yL = c.b0 * sL + st.s1L
                        st.s1L = c.b1 * sL - c.a1 * yL + st.s2L
                        st.s2L = c.b2 * sL - c.a2 * yL
                        sL = yL

                        val yR = c.b0 * sR + st.s1R
                        st.s1R = c.b1 * sR - c.a1 * yR + st.s2R
                        st.s2R = c.b2 * sR - c.a2 * yR
                        sR = yR
                    }

                    out.putFloat(softLimit(sL))
                    out.putFloat(softLimit(sR))
                }

                if (inputBuffer.hasRemaining()) {
                    out.put(inputBuffer)
                }
                out.flip()
            }

            else -> {
                val out = replaceOutputBuffer(remaining)
                out.put(inputBuffer)
                out.flip()
            }
        }
    }

    private fun softLimit(x: Float): Float {
        return when {
            x > 1.25f -> 0.999f
            x < -1.25f -> -0.999f
            x > 0.85f -> {
                val excess = x - 0.85f
                0.85f + (excess / (1f + excess * excess)) * 0.4f
            }
            x < -0.85f -> {
                val excess = x + 0.85f
                -0.85f + (excess / (1f + excess * excess)) * 0.4f
            }
            else -> x
        }
    }

    private fun computeBiquadCoefficients(
        target: BiquadCoeffs,
        type: ParametricEqFilterType,
        f0: Float,
        fs: Float,
        q: Float,
        gainDb: Float,
    ) {
        val w0 = 2.0 * Math.PI * f0 / fs
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val aLinear = 10.0.pow(gainDb / 40.0)
        val alpha = sinW0 / (2.0 * q)

        var b0: Double
        var b1: Double
        var b2: Double
        var a0: Double
        var a1: Double
        var a2: Double

        when (type) {
            ParametricEqFilterType.PEAK -> {
                b0 = 1.0 + alpha * aLinear
                b1 = -2.0 * cosW0
                b2 = 1.0 - alpha * aLinear
                a0 = 1.0 + alpha / aLinear
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha / aLinear
            }

            ParametricEqFilterType.LOW_SHELF -> {
                val sqrtA = sqrt(aLinear)
                val alphaShelf = sinW0 / 2.0 * sqrt((aLinear + 1.0 / aLinear) * (1.0 / q - 1.0) + 2.0)
                b0 = aLinear * ((aLinear + 1.0) - (aLinear - 1.0) * cosW0 + 2.0 * sqrtA * alphaShelf)
                b1 = 2.0 * aLinear * ((aLinear - 1.0) - (aLinear + 1.0) * cosW0)
                b2 = aLinear * ((aLinear + 1.0) - (aLinear - 1.0) * cosW0 - 2.0 * sqrtA * alphaShelf)
                a0 = (aLinear + 1.0) + (aLinear - 1.0) * cosW0 + 2.0 * sqrtA * alphaShelf
                a1 = -2.0 * ((aLinear - 1.0) + (aLinear + 1.0) * cosW0)
                a2 = (aLinear + 1.0) + (aLinear - 1.0) * cosW0 - 2.0 * sqrtA * alphaShelf
            }

            ParametricEqFilterType.HIGH_SHELF -> {
                val sqrtA = sqrt(aLinear)
                val alphaShelf = sinW0 / 2.0 * sqrt((aLinear + 1.0 / aLinear) * (1.0 / q - 1.0) + 2.0)
                b0 = aLinear * ((aLinear + 1.0) + (aLinear - 1.0) * cosW0 + 2.0 * sqrtA * alphaShelf)
                b1 = -2.0 * aLinear * ((aLinear - 1.0) + (aLinear + 1.0) * cosW0)
                b2 = aLinear * ((aLinear + 1.0) + (aLinear - 1.0) * cosW0 - 2.0 * sqrtA * alphaShelf)
                a0 = (aLinear + 1.0) - (aLinear - 1.0) * cosW0 + 2.0 * sqrtA * alphaShelf
                a1 = 2.0 * ((aLinear - 1.0) - (aLinear + 1.0) * cosW0)
                a2 = (aLinear + 1.0) - (aLinear - 1.0) * cosW0 - 2.0 * sqrtA * alphaShelf
            }

            ParametricEqFilterType.LOW_PASS -> {
                b0 = (1.0 - cosW0) / 2.0
                b1 = 1.0 - cosW0
                b2 = (1.0 - cosW0) / 2.0
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }

            ParametricEqFilterType.HIGH_PASS -> {
                b0 = (1.0 + cosW0) / 2.0
                b1 = -(1.0 + cosW0)
                b2 = (1.0 + cosW0) / 2.0
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }
        }

        val invA0 = 1.0 / a0
        target.b0 = (b0 * invA0).toFloat()
        target.b1 = (b1 * invA0).toFloat()
        target.b2 = (b2 * invA0).toFloat()
        target.a1 = (a1 * invA0).toFloat()
        target.a2 = (a2 * invA0).toFloat()
    }
}
