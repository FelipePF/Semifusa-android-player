package io.github.felipepf.semifusa.audio

import android.os.Build
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.nio.ShortBuffer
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

enum class SpatialAudioMode(val id: Int) {
    STEAM_AUDIO_HRTF(0),
    WIDE_SOUNDSTAGE(1),
    STUDIO_MONITORS(2),
    DOLBY_ATMOS(3);

    companion object {
        fun fromId(id: Int): SpatialAudioMode = entries.firstOrNull { it.id == id } ?: STEAM_AUDIO_HRTF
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
 * Unified Audiophile-Grade DSP Pipeline (Parametric EQ + Spatial Binaural HRTF + Mono + Audio Lab Tap).
 *
 * Key optimizations ("escovação de bit"):
 * 1. Single-pass pipeline: merges 4 separate BaseAudioProcessors into 1, eliminating 3 intermediate
 *    ByteBuffer copies in bypass mode and 3 redundant 16-bit <-> float requantization stages when active.
 * 2. Loop-inverted 64-bit (Double) Direct Form II Transposed Biquads: processes L1-cache-sized blocks
 *    (512 frames) with band in the outer loop and sample in the inner loop, keeping filter states and
 *    coefficients in CPU registers and preserving full low-frequency precision at 31 Hz / 63 Hz.
 * 3. Smooth parameter & coefficient ramping: slews preamp gain and interpolates biquad coefficients
 *    across block frames when sliders move, preventing zipper noise and clicks.
 * 4. Block-boundary denormal flushing: zeroes subnormal filter states (< 1e-30) once per block outside
 *    the inner loop, preventing FPU subnormal stalls during silence at zero per-sample cost.
 * 5. Transparent true-overs limiter + TPDF dither: stays 100% linear up to -0.13 dBFS (0.985) with a
 *    C1-continuous rational soft knee above it, and applies triangular (TPDF) dither on 16-bit output.
 */
class ParametricEqAudioProcessor : BaseAudioProcessor() {

    @Volatile
    var isEnabled: Boolean = false

    @Volatile
    var preampDb: Float = 0.0f

    @Volatile
    private var bands: List<ParametricBand> = defaultBands()

    @Volatile
    var isSpatialEnabled: Boolean = false

    @Volatile
    var spatialMode: SpatialAudioMode = SpatialAudioMode.STEAM_AUDIO_HRTF

    @Volatile
    var spatialStrength: Float = 0.75f

    @Volatile
    var isMonoEnabled: Boolean = false

    @Volatile
    var isLabCapturing: Boolean = false

    // 64-bit biquad coefficients with smooth interpolation targets
    private class BiquadCoeffs {
        var b0: Double = 1.0
        var b1: Double = 0.0
        var b2: Double = 0.0
        var a1: Double = 0.0
        var a2: Double = 0.0

        var targetB0: Double = 1.0
        var targetB1: Double = 0.0
        var targetB2: Double = 0.0
        var targetA1: Double = 0.0
        var targetA2: Double = 0.0

        var isRamping: Boolean = false
        var initialized: Boolean = false

        fun setTarget(nb0: Double, nb1: Double, nb2: Double, na1: Double, na2: Double, snap: Boolean) {
            targetB0 = nb0
            targetB1 = nb1
            targetB2 = nb2
            targetA1 = na1
            targetA2 = na2
            if (snap || !initialized) {
                b0 = nb0
                b1 = nb1
                b2 = nb2
                a1 = na1
                a2 = na2
                isRamping = false
                initialized = true
            } else {
                val diff = abs(b0 - nb0) + abs(b1 - nb1) + abs(b2 - nb2) + abs(a1 - na1) + abs(a2 - na2)
                isRamping = diff > 1e-7
            }
        }

        fun reset() {
            b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
            targetB0 = 1.0; targetB1 = 0.0; targetB2 = 0.0; targetA1 = 0.0; targetA2 = 0.0
            isRamping = false
            initialized = false
        }
    }

    // 64-bit Direct Form II Transposed filter states
    private class BiquadState {
        var s1L: Double = 0.0
        var s2L: Double = 0.0
        var s1R: Double = 0.0
        var s2R: Double = 0.0

        fun reset() {
            s1L = 0.0
            s2L = 0.0
            s1R = 0.0
            s2R = 0.0
        }
    }

    private val filterCoeffs = Array(MAX_BANDS) { BiquadCoeffs() }
    private val filterStates = Array(MAX_BANDS) { BiquadState() }
    private var activeBandCount: Int = 0

    @Volatile
    private var needsCoeffRecalc: Boolean = true
    private var snapNextCoeffs: Boolean = true
    private var lastSampleRate: Int = 48000

    private var currentPreampLinear: Double = 1.0
    @Volatile
    private var targetPreampLinear: Double = 1.0

    // Pre-allocated L1-cache-friendly block buffers (512 stereo frames = 8 KB total)
    private val blockL = DoubleArray(BLOCK_FRAMES)
    private val blockR = DoubleArray(BLOCK_FRAMES)
    // Pre-allocated bulk transfer scratch buffers (eliminates ~1,024 ByteBuffer bounds-checked calls per block)
    private val pcmShortScratch = ShortArray(BLOCK_FRAMES * 2)
    private val pcmFloatScratch = FloatArray(BLOCK_FRAMES * 2)

    // Spatial Audio (Binaural HRTF) state
    private val delayBufferL = DoubleArray(DELAY_BUFFER_SIZE)
    private val delayBufferR = DoubleArray(DELAY_BUFFER_SIZE)
    private var delayWriteIndex = 0
    private var spatialFilterStateL = 0.0
    private var spatialFilterStateR = 0.0
    private var lastSpatialSampleRate = -1
    private var lastSpatialMode: SpatialAudioMode? = null
    private var lastSpatialStrength = -1f
    private var cachedDelaySamples = 13
    private var cachedAlphaFilter = 0.15
    private var cachedCrossGain = 0.28
    private var cachedDirectGain = 0.88
    private var cachedSideBoost = 1.15

    // Fast PRNG state for TPDF dither (Xorshift32)
    private var ditherRng: Int = 0x6D2B79F5

    companion object {
        private const val MAX_BANDS = 12
        private const val BLOCK_FRAMES = 512
        private const val DELAY_BUFFER_SIZE = 256
        private const val INV_SHORT_MAX = 1.0 / 32768.0
        private const val DENORMAL_THRESHOLD = 1.0e-30
        // Maps 32-bit signed int in [-2^31, 2^31-1] to [-0.5, 0.5]
        private const val DITHER_SCALE = 1.0 / 4294967296.0
        private val USE_FMA = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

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
        targetPreampLinear = 10.0.pow(db.toDouble() / 20.0)
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        return if ((inputAudioFormat.channelCount == 1 || inputAudioFormat.channelCount == 2) &&
            (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT)
        ) {
            inputAudioFormat
        } else {
            AudioFormat.NOT_SET
        }
    }

    override fun onFlush() {
        resetDspState(snapCoeffs = false)
    }

    override fun onReset() {
        resetDspState(snapCoeffs = true)
        AudioLabManager.clear()
    }

    private fun resetDspState(snapCoeffs: Boolean) {
        for (state in filterStates) {
            state.reset()
        }
        if (snapCoeffs) {
            for (coeff in filterCoeffs) {
                coeff.reset()
            }
        }
        delayBufferL.fill(0.0)
        delayBufferR.fill(0.0)
        delayWriteIndex = 0
        spatialFilterStateL = 0.0
        spatialFilterStateR = 0.0
        lastSpatialSampleRate = -1
        snapNextCoeffs = snapCoeffs
        needsCoeffRecalc = true
    }

    private fun recomputeCoefficients(sampleRate: Int) {
        val sampleRateChanged = sampleRate != lastSampleRate
        lastSampleRate = sampleRate
        val currentBands = bands
        val prevActiveCount = activeBandCount
        var count = 0
        val fs = sampleRate.toDouble()
        val snap = snapNextCoeffs || sampleRateChanged

        for (band in currentBands) {
            if (!band.enabled || (band.gainDb == 0.0f &&
                    (band.filterType == ParametricEqFilterType.PEAK ||
                        band.filterType == ParametricEqFilterType.LOW_SHELF ||
                        band.filterType == ParametricEqFilterType.HIGH_SHELF))
            ) {
                continue
            }
            if (count >= filterCoeffs.size) break

            val f0 = band.frequencyHz.toDouble().coerceIn(10.0, fs * 0.49)
            val q = band.q.toDouble().coerceIn(0.1, 15.0)
            val gainDb = band.gainDb.toDouble().coerceIn(-24.0, 24.0)

            // If a newly activated band slot wasn't active before, snap its coeffs & zero its state
            val snapBand = snap || count >= prevActiveCount
            if (count >= prevActiveCount) {
                filterStates[count].reset()
            }

            computeBiquadCoefficients(
                target = filterCoeffs[count],
                type = band.filterType,
                f0 = f0,
                fs = fs,
                q = q,
                gainDb = gainDb,
                snap = snapBand,
            )
            count++
        }

        // Clear unused band states
        for (i in count until prevActiveCount) {
            filterStates[i].reset()
            filterCoeffs[i].reset()
        }

        activeBandCount = count
        targetPreampLinear = 10.0.pow(preampDb.toDouble() / 20.0)
        if (snap) {
            currentPreampLinear = targetPreampLinear
        }
        snapNextCoeffs = false
        needsCoeffRecalc = false
    }

    private fun updateSpatialCoefficientsIfNeeded(sampleRate: Int, mode: SpatialAudioMode, strength: Float) {
        if (mode == SpatialAudioMode.DOLBY_ATMOS) {
            return
        }
        if (sampleRate == lastSpatialSampleRate && mode == lastSpatialMode && strength == lastSpatialStrength) {
            return
        }
        lastSpatialSampleRate = sampleRate
        lastSpatialMode = mode
        lastSpatialStrength = strength

        cachedDelaySamples = when (mode) {
            SpatialAudioMode.STEAM_AUDIO_HRTF -> (0.00028 * sampleRate).toInt().coerceIn(6, 48)
            SpatialAudioMode.WIDE_SOUNDSTAGE -> (0.00038 * sampleRate).toInt().coerceIn(8, 64)
            SpatialAudioMode.STUDIO_MONITORS -> (0.00024 * sampleRate).toInt().coerceIn(5, 40)
            SpatialAudioMode.DOLBY_ATMOS -> 0
        }

        val cutoffHz = when (mode) {
            SpatialAudioMode.STEAM_AUDIO_HRTF -> 1100.0
            SpatialAudioMode.WIDE_SOUNDSTAGE -> 1600.0
            SpatialAudioMode.STUDIO_MONITORS -> 950.0
            SpatialAudioMode.DOLBY_ATMOS -> 1100.0
        }
        val rc = 1.0 / (2.0 * Math.PI * cutoffHz)
        val dt = 1.0 / sampleRate
        cachedAlphaFilter = (dt / (rc + dt)).coerceIn(0.01, 0.99)

        val str = strength.toDouble()
        cachedCrossGain = when (mode) {
            SpatialAudioMode.STEAM_AUDIO_HRTF -> 0.38 * str
            SpatialAudioMode.WIDE_SOUNDSTAGE -> 0.26 * str
            SpatialAudioMode.STUDIO_MONITORS -> 0.44 * str
            SpatialAudioMode.DOLBY_ATMOS -> 0.0
        }
        cachedDirectGain = 1.0 - (cachedCrossGain * 0.42)

        cachedSideBoost = when (mode) {
            SpatialAudioMode.STEAM_AUDIO_HRTF -> 1.08 + (0.15 * str)
            SpatialAudioMode.WIDE_SOUNDSTAGE -> 1.18 + (0.28 * str)
            SpatialAudioMode.STUDIO_MONITORS -> 1.02
            SpatialAudioMode.DOLBY_ATMOS -> 1.0
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val sampleRate = if (inputAudioFormat.sampleRate > 0) inputAudioFormat.sampleRate else 48000
        val channels = inputAudioFormat.channelCount
        val encoding = inputAudioFormat.encoding

        if (isEnabled && (needsCoeffRecalc || sampleRate != lastSampleRate)) {
            recomputeCoefficients(sampleRate)
        }

        val eqActive = isEnabled && (activeBandCount > 0 ||
            abs(targetPreampLinear - 1.0) > 1e-4 ||
            abs(currentPreampLinear - 1.0) > 1e-4)
        val spatialActive = isSpatialEnabled &&
            spatialMode != SpatialAudioMode.DOLBY_ATMOS &&
            spatialStrength > 0.01f &&
            channels == 2
        val monoActive = isMonoEnabled && channels == 2
        val labActive = isLabCapturing

        // 1. Pure bit-perfect bypass when no DSP stage is active
        if (!eqActive && !spatialActive && !monoActive) {
            if (labActive) {
                try {
                    AudioLabManager.feedAudio(inputBuffer.duplicate(), inputAudioFormat)
                } catch (_: Throwable) {
                }
            }
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        // 2. Fast integer/float mono-only path when EQ and Spatial are off
        if (!eqActive && !spatialActive && monoActive) {
            processMonoOnly(inputBuffer, remaining, encoding, labActive)
            return
        }

        // 3. Full unified 64-bit DSP block pipeline
        if (spatialActive) {
            updateSpatialCoefficientsIfNeeded(
                sampleRate = sampleRate,
                mode = spatialMode,
                strength = spatialStrength.coerceIn(0.1f, 1.0f),
            )
        }

        val bytesPerSample = if (encoding == C.ENCODING_PCM_16BIT) 2 else 4
        val bytesPerFrame = bytesPerSample * channels
        val totalFrames = remaining / bytesPerFrame
        val processedBytes = totalFrames * bytesPerFrame
        val out = replaceOutputBuffer(remaining)

        val inShort: ShortBuffer? = if (encoding == C.ENCODING_PCM_16BIT) inputBuffer.asShortBuffer() else null
        val outShort: ShortBuffer? = if (encoding == C.ENCODING_PCM_16BIT) out.asShortBuffer() else null
        val inFloat: FloatBuffer? = if (encoding != C.ENCODING_PCM_16BIT) inputBuffer.asFloatBuffer() else null
        val outFloat: FloatBuffer? = if (encoding != C.ENCODING_PCM_16BIT) out.asFloatBuffer() else null

        val bufL = blockL
        val bufR = blockR
        var framesLeft = totalFrames

        while (framesLeft > 0) {
            val chunk = min(framesLeft, BLOCK_FRAMES)
            framesLeft -= chunk

            // Stage A: Bulk-unpack PCM -> 64-bit Double & apply click-free preamp ramp
            unpackBlockWithPreamp(
                inShort = inShort,
                inFloat = inFloat,
                channels = channels,
                chunk = chunk,
                eqActive = eqActive,
                bufL = bufL,
                bufR = bufR,
            )

            // Stage B: Loop-inverted 64-bit Biquad EQ cascade (band outer, sample inner, FMA on API 33+)
            if (eqActive) {
                processEqBlock(bufL, bufR, chunk, channels)
            }

            // Stage C: Spatial Audio binaural HRTF (in-place 64-bit floating point)
            if (spatialActive) {
                processSpatialBlock(bufL, bufR, chunk, spatialStrength.coerceIn(0.1f, 1.0f).toDouble())
            }

            // Stage D: Mono downmix (in-place)
            if (monoActive) {
                for (i in 0 until chunk) {
                    val m = (bufL[i] + bufR[i]) * 0.5
                    bufL[i] = m
                    bufR[i] = m
                }
            }

            // Stage E + F: When Audio Lab is active, limit before tapping; otherwise fuse limiter into packBlock
            // to eliminate one full read+write memory pass over blockL/blockR.
            if (labActive) {
                for (i in 0 until chunk) {
                    bufL[i] = limitTrueOvers(bufL[i])
                }
                if (channels == 2) {
                    for (i in 0 until chunk) {
                        bufR[i] = limitTrueOvers(bufR[i])
                    }
                } else {
                    bufL.copyInto(bufR, 0, 0, chunk)
                }
                AudioLabManager.feedAudioBlock(bufL, bufR, chunk, sampleRate)
            }

            packBlock(
                outShort = outShort,
                outFloat = outFloat,
                channels = channels,
                chunk = chunk,
                applyLimiter = !labActive,
                bufL = bufL,
                bufR = bufR,
            )
        }

        inputBuffer.position(inputBuffer.position() + processedBytes)
        out.position(processedBytes)
        if (inputBuffer.hasRemaining()) {
            out.put(inputBuffer)
        }
        out.flip()
    }

    private fun processMonoOnly(
        inputBuffer: ByteBuffer,
        remaining: Int,
        encoding: Int,
        labActive: Boolean,
    ) {
        val out: ByteBuffer = when (encoding) {
            C.ENCODING_PCM_16BIT -> {
                val totalFrames = remaining / 4
                val processedBytes = totalFrames * 4
                val buf = replaceOutputBuffer(remaining)
                val inShort = inputBuffer.asShortBuffer()
                val outShort = buf.asShortBuffer()
                val scratch = pcmShortScratch
                var framesLeft = totalFrames
                while (framesLeft > 0) {
                    val chunk = min(framesLeft, BLOCK_FRAMES)
                    framesLeft -= chunk
                    val samples = chunk * 2
                    inShort.get(scratch, 0, samples)
                    var idx = 0
                    while (idx < samples) {
                        val mono = ((scratch[idx].toInt() + scratch[idx + 1].toInt()) shr 1).toShort()
                        scratch[idx] = mono
                        scratch[idx + 1] = mono
                        idx += 2
                    }
                    outShort.put(scratch, 0, samples)
                }
                inputBuffer.position(inputBuffer.position() + processedBytes)
                buf.position(processedBytes)
                if (inputBuffer.hasRemaining()) buf.put(inputBuffer)
                buf.flip()
                buf
            }
            C.ENCODING_PCM_FLOAT -> {
                val totalFrames = remaining / 8
                val processedBytes = totalFrames * 8
                val buf = replaceOutputBuffer(remaining)
                val inFloat = inputBuffer.asFloatBuffer()
                val outFloat = buf.asFloatBuffer()
                val scratch = pcmFloatScratch
                var framesLeft = totalFrames
                while (framesLeft > 0) {
                    val chunk = min(framesLeft, BLOCK_FRAMES)
                    framesLeft -= chunk
                    val samples = chunk * 2
                    inFloat.get(scratch, 0, samples)
                    var idx = 0
                    while (idx < samples) {
                        val mono = (scratch[idx] + scratch[idx + 1]) * 0.5f
                        scratch[idx] = mono
                        scratch[idx + 1] = mono
                        idx += 2
                    }
                    outFloat.put(scratch, 0, samples)
                }
                inputBuffer.position(inputBuffer.position() + processedBytes)
                buf.position(processedBytes)
                if (inputBuffer.hasRemaining()) buf.put(inputBuffer)
                buf.flip()
                buf
            }
            else -> {
                val buf = replaceOutputBuffer(remaining)
                buf.put(inputBuffer)
                buf.flip()
                buf
            }
        }
        if (labActive) {
            try {
                AudioLabManager.feedAudio(out.duplicate(), inputAudioFormat)
            } catch (_: Throwable) {
            }
        }
    }

    private fun unpackBlockWithPreamp(
        inShort: ShortBuffer?,
        inFloat: FloatBuffer?,
        channels: Int,
        chunk: Int,
        eqActive: Boolean,
        bufL: DoubleArray,
        bufR: DoubleArray,
    ) {
        var curGain = if (eqActive) currentPreampLinear else 1.0
        val tgtGain = if (eqActive) targetPreampLinear else 1.0
        val rampingGain = abs(tgtGain - curGain) > 1e-6
        val gainStep = if (rampingGain) (tgtGain - curGain) / chunk.toDouble() else 0.0

        if (inShort != null) {
            val scratch = pcmShortScratch
            if (channels == 2) {
                inShort.get(scratch, 0, chunk * 2)
                var idx = 0
                if (rampingGain) {
                    for (i in 0 until chunk) {
                        curGain += gainStep
                        val scale = INV_SHORT_MAX * curGain
                        bufL[i] = scratch[idx] * scale
                        bufR[i] = scratch[idx + 1] * scale
                        idx += 2
                    }
                    currentPreampLinear = tgtGain
                } else {
                    val scale = INV_SHORT_MAX * curGain
                    for (i in 0 until chunk) {
                        bufL[i] = scratch[idx] * scale
                        bufR[i] = scratch[idx + 1] * scale
                        idx += 2
                    }
                }
            } else {
                inShort.get(scratch, 0, chunk)
                if (rampingGain) {
                    for (i in 0 until chunk) {
                        curGain += gainStep
                        val s = scratch[i] * (INV_SHORT_MAX * curGain)
                        bufL[i] = s
                        bufR[i] = s
                    }
                    currentPreampLinear = tgtGain
                } else {
                    val scale = INV_SHORT_MAX * curGain
                    for (i in 0 until chunk) {
                        val s = scratch[i] * scale
                        bufL[i] = s
                        bufR[i] = s
                    }
                }
            }
        } else if (inFloat != null) {
            val scratch = pcmFloatScratch
            if (channels == 2) {
                inFloat.get(scratch, 0, chunk * 2)
                var idx = 0
                if (rampingGain) {
                    for (i in 0 until chunk) {
                        curGain += gainStep
                        bufL[i] = scratch[idx].toDouble() * curGain
                        bufR[i] = scratch[idx + 1].toDouble() * curGain
                        idx += 2
                    }
                    currentPreampLinear = tgtGain
                } else if (abs(curGain - 1.0) > 1e-6) {
                    for (i in 0 until chunk) {
                        bufL[i] = scratch[idx].toDouble() * curGain
                        bufR[i] = scratch[idx + 1].toDouble() * curGain
                        idx += 2
                    }
                } else {
                    for (i in 0 until chunk) {
                        bufL[i] = scratch[idx].toDouble()
                        bufR[i] = scratch[idx + 1].toDouble()
                        idx += 2
                    }
                }
            } else {
                inFloat.get(scratch, 0, chunk)
                if (rampingGain) {
                    for (i in 0 until chunk) {
                        curGain += gainStep
                        val s = scratch[i].toDouble() * curGain
                        bufL[i] = s
                        bufR[i] = s
                    }
                    currentPreampLinear = tgtGain
                } else if (abs(curGain - 1.0) > 1e-6) {
                    for (i in 0 until chunk) {
                        val s = scratch[i].toDouble() * curGain
                        bufL[i] = s
                        bufR[i] = s
                    }
                } else {
                    for (i in 0 until chunk) {
                        val s = scratch[i].toDouble()
                        bufL[i] = s
                        bufR[i] = s
                    }
                }
            }
        }
    }

    private fun processEqBlock(
        bufL: DoubleArray,
        bufR: DoubleArray,
        chunk: Int,
        channels: Int,
    ) {
        val activeCount = activeBandCount
        for (b in 0 until activeCount) {
            val c = filterCoeffs[b]
            val st = filterStates[b]

            // Load filter states into CPU registers
            var s1L = st.s1L
            var s2L = st.s2L
            var s1R = st.s1R
            var s2R = st.s2R

            if (c.isRamping) {
                val invChunk = 1.0 / chunk.toDouble()
                var b0 = c.b0
                var b1 = c.b1
                var b2 = c.b2
                var a1 = c.a1
                var a2 = c.a2
                val db0 = (c.targetB0 - b0) * invChunk
                val db1 = (c.targetB1 - b1) * invChunk
                val db2 = (c.targetB2 - b2) * invChunk
                val da1 = (c.targetA1 - a1) * invChunk
                val da2 = (c.targetA2 - a2) * invChunk

                if (channels == 2) {
                    for (i in 0 until chunk) {
                        b0 += db0; b1 += db1; b2 += db2; a1 += da1; a2 += da2

                        val xL = bufL[i]
                        val yL = b0 * xL + s1L
                        s1L = b1 * xL - a1 * yL + s2L
                        s2L = b2 * xL - a2 * yL
                        bufL[i] = yL

                        val xR = bufR[i]
                        val yR = b0 * xR + s1R
                        s1R = b1 * xR - a1 * yR + s2R
                        s2R = b2 * xR - a2 * yR
                        bufR[i] = yR
                    }
                } else {
                    for (i in 0 until chunk) {
                        b0 += db0; b1 += db1; b2 += db2; a1 += da1; a2 += da2
                        val xL = bufL[i]
                        val yL = b0 * xL + s1L
                        s1L = b1 * xL - a1 * yL + s2L
                        s2L = b2 * xL - a2 * yL
                        bufL[i] = yL
                    }
                }

                c.b0 = c.targetB0
                c.b1 = c.targetB1
                c.b2 = c.targetB2
                c.a1 = c.targetA1
                c.a2 = c.targetA2
                c.isRamping = false
            } else {
                // Steady state: all 5 coefficients and 4 state variables live in local registers
                val b0 = c.b0
                val b1 = c.b1
                val b2 = c.b2
                val a1 = c.a1
                val a2 = c.a2

                if (USE_FMA) {
                    // Hardware FMADD on ARMv8/v9: fewer FP instructions & single rounding per stage
                    val negA1 = -a1
                    val negA2 = -a2
                    if (channels == 2) {
                        for (i in 0 until chunk) {
                            val xL = bufL[i]
                            val yL = java.lang.Math.fma(b0, xL, s1L)
                            s1L = java.lang.Math.fma(b1, xL, java.lang.Math.fma(negA1, yL, s2L))
                            s2L = java.lang.Math.fma(b2, xL, negA2 * yL)
                            bufL[i] = yL

                            val xR = bufR[i]
                            val yR = java.lang.Math.fma(b0, xR, s1R)
                            s1R = java.lang.Math.fma(b1, xR, java.lang.Math.fma(negA1, yR, s2R))
                            s2R = java.lang.Math.fma(b2, xR, negA2 * yR)
                            bufR[i] = yR
                        }
                    } else {
                        for (i in 0 until chunk) {
                            val xL = bufL[i]
                            val yL = java.lang.Math.fma(b0, xL, s1L)
                            s1L = java.lang.Math.fma(b1, xL, java.lang.Math.fma(negA1, yL, s2L))
                            s2L = java.lang.Math.fma(b2, xL, negA2 * yL)
                            bufL[i] = yL
                        }
                    }
                } else {
                    if (channels == 2) {
                        for (i in 0 until chunk) {
                            val xL = bufL[i]
                            val yL = b0 * xL + s1L
                            s1L = b1 * xL - a1 * yL + s2L
                            s2L = b2 * xL - a2 * yL
                            bufL[i] = yL

                            val xR = bufR[i]
                            val yR = b0 * xR + s1R
                            s1R = b1 * xR - a1 * yR + s2R
                            s2R = b2 * xR - a2 * yR
                            bufR[i] = yR
                        }
                    } else {
                        for (i in 0 until chunk) {
                            val xL = bufL[i]
                            val yL = b0 * xL + s1L
                            s1L = b1 * xL - a1 * yL + s2L
                            s2L = b2 * xL - a2 * yL
                            bufL[i] = yL
                        }
                    }
                }
            }

            // Flush denormals once per block boundary (zero overhead inside the sample loop)
            st.s1L = if (abs(s1L) < DENORMAL_THRESHOLD) 0.0 else s1L
            st.s2L = if (abs(s2L) < DENORMAL_THRESHOLD) 0.0 else s2L
            st.s1R = if (abs(s1R) < DENORMAL_THRESHOLD) 0.0 else s1R
            st.s2R = if (abs(s2R) < DENORMAL_THRESHOLD) 0.0 else s2R
        }
    }

    private fun processSpatialBlock(
        bufL: DoubleArray,
        bufR: DoubleArray,
        chunk: Int,
        strength: Double,
    ) {
        val delaySamples = cachedDelaySamples
        val alphaFilter = cachedAlphaFilter
        val crossGain = cachedCrossGain
        val directGain = cachedDirectGain
        val halfSideBoost = 0.5 * cachedSideBoost
        val pinnaScale = 0.12 * strength

        val dBufL = delayBufferL
        val dBufR = delayBufferR
        val mask = DELAY_BUFFER_SIZE - 1
        var writeIdx = delayWriteIndex
        var fL = spatialFilterStateL
        var fR = spatialFilterStateR

        if (USE_FMA) {
            val negPinnaScale = -pinnaScale
            for (i in 0 until chunk) {
                val rawL = bufL[i]
                val rawR = bufR[i]

                dBufL[writeIdx] = rawL
                dBufR[writeIdx] = rawR

                val readIdx = (writeIdx - delaySamples + DELAY_BUFFER_SIZE) and mask
                val delayedL = dBufL[readIdx]
                val delayedR = dBufR[readIdx]

                writeIdx = (writeIdx + 1) and mask

                // Head-shadow low-pass filter (ILD) with hardware FMADD
                fL = java.lang.Math.fma(alphaFilter, delayedL - fL, fL)
                fR = java.lang.Math.fma(alphaFilter, delayedR - fR, fR)

                // Pinna outer-ear spectral cue + binaural mix
                val pinnaL = java.lang.Math.fma(negPinnaScale, fR, rawL)
                val pinnaR = java.lang.Math.fma(negPinnaScale, fL, rawR)
                val binL = java.lang.Math.fma(directGain, pinnaL, crossGain * fR)
                val binR = java.lang.Math.fma(directGain, pinnaR, crossGain * fL)

                // M/S spatial expansion
                val mid = (binL + binR) * 0.5
                val side = (binL - binR) * halfSideBoost
                bufL[i] = mid + side
                bufR[i] = mid - side
            }
        } else {
            for (i in 0 until chunk) {
                val rawL = bufL[i]
                val rawR = bufR[i]

                dBufL[writeIdx] = rawL
                dBufR[writeIdx] = rawR

                val readIdx = (writeIdx - delaySamples + DELAY_BUFFER_SIZE) and mask
                val delayedL = dBufL[readIdx]
                val delayedR = dBufR[readIdx]

                writeIdx = (writeIdx + 1) and mask

                // Head-shadow low-pass filter (ILD)
                fL += alphaFilter * (delayedL - fL)
                fR += alphaFilter * (delayedR - fR)

                // Pinna outer-ear spectral cue
                val pinnaL = rawL - (fR * pinnaScale)
                val pinnaR = rawR - (fL * pinnaScale)

                // Binaural mix
                val binL = (directGain * pinnaL) + (crossGain * fR)
                val binR = (directGain * pinnaR) + (crossGain * fL)

                // M/S spatial expansion
                val mid = (binL + binR) * 0.5
                val side = (binL - binR) * halfSideBoost
                bufL[i] = mid + side
                bufR[i] = mid - side
            }
        }

        delayWriteIndex = writeIdx
        spatialFilterStateL = if (abs(fL) < DENORMAL_THRESHOLD) 0.0 else fL
        spatialFilterStateR = if (abs(fR) < DENORMAL_THRESHOLD) 0.0 else fR
    }

    private fun roundAndClampPcm16(v: Double): Short {
        val shifted = v + 32768.5
        return when {
            shifted >= 65535.0 -> Short.MAX_VALUE
            shifted > 0.5 -> (shifted.toInt() - 32768).toShort()
            shifted <= 0.5 -> Short.MIN_VALUE
            else -> 0.toShort() // NaN-safe silence
        }
    }

    private fun packBlock(
        outShort: ShortBuffer?,
        outFloat: FloatBuffer?,
        channels: Int,
        chunk: Int,
        applyLimiter: Boolean,
        bufL: DoubleArray,
        bufR: DoubleArray,
    ) {
        if (outShort != null) {
            // TPDF dithered 16-bit quantization using local Xorshift32 register + single bulk ShortBuffer put
            // Loop-specialized on applyLimiter to eliminate 1,024 inner-loop branches per block.
            val scratch = pcmShortScratch
            var rng = ditherRng
            if (channels == 2) {
                var idx = 0
                if (applyLimiter) {
                    for (i in 0 until chunk) {
                        rng = rng xor (rng shl 13); rng = rng xor (rng ushr 17); rng = rng xor (rng shl 5)
                        val r1 = rng
                        rng = rng xor (rng shl 13); rng = rng xor (rng ushr 17); rng = rng xor (rng shl 5)
                        val r2 = rng
                        val ditherL = (r1.toLong() - r2.toLong()).toDouble() * DITHER_SCALE

                        rng = rng xor (rng shl 13); rng = rng xor (rng ushr 17); rng = rng xor (rng shl 5)
                        val r3 = rng
                        val ditherR = (r2.toLong() - r3.toLong()).toDouble() * DITHER_SCALE

                        val sL = limitTrueOvers(bufL[i])
                        val sR = limitTrueOvers(bufR[i])
                        scratch[idx] = roundAndClampPcm16(sL * 32767.0 + ditherL)
                        scratch[idx + 1] = roundAndClampPcm16(sR * 32767.0 + ditherR)
                        idx += 2
                    }
                } else {
                    for (i in 0 until chunk) {
                        rng = rng xor (rng shl 13); rng = rng xor (rng ushr 17); rng = rng xor (rng shl 5)
                        val r1 = rng
                        rng = rng xor (rng shl 13); rng = rng xor (rng ushr 17); rng = rng xor (rng shl 5)
                        val r2 = rng
                        val ditherL = (r1.toLong() - r2.toLong()).toDouble() * DITHER_SCALE

                        rng = rng xor (rng shl 13); rng = rng xor (rng ushr 17); rng = rng xor (rng shl 5)
                        val r3 = rng
                        val ditherR = (r2.toLong() - r3.toLong()).toDouble() * DITHER_SCALE

                        scratch[idx] = roundAndClampPcm16(bufL[i] * 32767.0 + ditherL)
                        scratch[idx + 1] = roundAndClampPcm16(bufR[i] * 32767.0 + ditherR)
                        idx += 2
                    }
                }
                outShort.put(scratch, 0, chunk * 2)
            } else {
                if (applyLimiter) {
                    for (i in 0 until chunk) {
                        rng = rng xor (rng shl 13); rng = rng xor (rng ushr 17); rng = rng xor (rng shl 5)
                        val r1 = rng
                        rng = rng xor (rng shl 13); rng = rng xor (rng ushr 17); rng = rng xor (rng shl 5)
                        val r2 = rng
                        val dither = (r1.toLong() - r2.toLong()).toDouble() * DITHER_SCALE
                        scratch[i] = roundAndClampPcm16(limitTrueOvers(bufL[i]) * 32767.0 + dither)
                    }
                } else {
                    for (i in 0 until chunk) {
                        rng = rng xor (rng shl 13); rng = rng xor (rng ushr 17); rng = rng xor (rng shl 5)
                        val r1 = rng
                        rng = rng xor (rng shl 13); rng = rng xor (rng ushr 17); rng = rng xor (rng shl 5)
                        val r2 = rng
                        val dither = (r1.toLong() - r2.toLong()).toDouble() * DITHER_SCALE
                        scratch[i] = roundAndClampPcm16(bufL[i] * 32767.0 + dither)
                    }
                }
                outShort.put(scratch, 0, chunk)
            }
            ditherRng = rng
        } else if (outFloat != null) {
            val scratch = pcmFloatScratch
            if (channels == 2) {
                var idx = 0
                if (applyLimiter) {
                    for (i in 0 until chunk) {
                        scratch[idx] = limitTrueOvers(bufL[i]).toFloat()
                        scratch[idx + 1] = limitTrueOvers(bufR[i]).toFloat()
                        idx += 2
                    }
                } else {
                    for (i in 0 until chunk) {
                        scratch[idx] = bufL[i].toFloat()
                        scratch[idx + 1] = bufR[i].toFloat()
                        idx += 2
                    }
                }
                outFloat.put(scratch, 0, chunk * 2)
            } else {
                if (applyLimiter) {
                    for (i in 0 until chunk) {
                        scratch[i] = limitTrueOvers(bufL[i]).toFloat()
                    }
                } else {
                    for (i in 0 until chunk) {
                        scratch[i] = bufL[i].toFloat()
                    }
                }
                outFloat.put(scratch, 0, chunk)
            }
        }
    }

    /**
     * Transparent true-overs mastering limiter.
     * 100% linear (identity) for |x| <= 0.985 (-0.13 dBFS); C1-continuous rational soft knee
     * above 0.985 that asymptotically approaches ±1.0 without hard clipping.
     */
    private fun limitTrueOvers(x: Double): Double {
        val ax = abs(x)
        if (ax <= 0.985) return x
        val excess = (ax - 0.985) * (1.0 / 0.015)
        val compressed = 0.985 + 0.015 * (excess / (1.0 + excess))
        return if (x >= 0.0) compressed else -compressed
    }

    private fun computeBiquadCoefficients(
        target: BiquadCoeffs,
        type: ParametricEqFilterType,
        f0: Double,
        fs: Double,
        q: Double,
        gainDb: Double,
        snap: Boolean,
    ) {
        val w0 = 2.0 * Math.PI * f0 / fs
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val aLinear = 10.0.pow(gainDb / 40.0)
        val alpha = sinW0 / (2.0 * q)

        val b0: Double
        val b1: Double
        val b2: Double
        val a0: Double
        val a1: Double
        val a2: Double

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
                val shelfTerm = ((aLinear + 1.0 / aLinear) * (1.0 / q - 1.0) + 2.0).coerceAtLeast(0.0)
                val alphaShelf = sinW0 / 2.0 * sqrt(shelfTerm)
                b0 = aLinear * ((aLinear + 1.0) - (aLinear - 1.0) * cosW0 + 2.0 * sqrtA * alphaShelf)
                b1 = 2.0 * aLinear * ((aLinear - 1.0) - (aLinear + 1.0) * cosW0)
                b2 = aLinear * ((aLinear + 1.0) - (aLinear - 1.0) * cosW0 - 2.0 * sqrtA * alphaShelf)
                a0 = (aLinear + 1.0) + (aLinear - 1.0) * cosW0 + 2.0 * sqrtA * alphaShelf
                a1 = -2.0 * ((aLinear - 1.0) + (aLinear + 1.0) * cosW0)
                a2 = (aLinear + 1.0) + (aLinear - 1.0) * cosW0 - 2.0 * sqrtA * alphaShelf
            }

            ParametricEqFilterType.HIGH_SHELF -> {
                val sqrtA = sqrt(aLinear)
                val shelfTerm = ((aLinear + 1.0 / aLinear) * (1.0 / q - 1.0) + 2.0).coerceAtLeast(0.0)
                val alphaShelf = sinW0 / 2.0 * sqrt(shelfTerm)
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
        target.setTarget(
            nb0 = b0 * invA0,
            nb1 = b1 * invA0,
            nb2 = b2 * invA0,
            na1 = a1 * invA0,
            na2 = a2 * invA0,
            snap = snap,
        )
    }
}
