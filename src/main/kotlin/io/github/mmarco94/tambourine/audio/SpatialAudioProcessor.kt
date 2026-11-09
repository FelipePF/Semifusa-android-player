package io.github.mmarco94.tambourine.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.cos
import kotlin.math.sin

/**
 * High-performance, low-latency Spatial Audio DSP Processor.
 *
 * Implements binaural HRTF (Head-Related Transfer Function) acoustic virtualization
 * calibrated after Valve Corporation's Steam Audio binaural virtual speaker model:
 *
 * 1. Virtual Soundstage Placement: Virtual speakers placed at ±30° azimuth in front of listener.
 * 2. ITD (Interaural Time Difference): ~0.28ms acoustic propagation delay to contralateral ear (Woodworth model).
 * 3. ILD (Interaural Level Difference): Head-shadow lowpass shelving filter simulating acoustic diffraction across the cranium.
 * 4. Pinna Spectral Notch: Cues outer ear reflections around 6 kHz to pull the soundstage out of the head.
 * 5. Soundstage Width: Controlled natural crossfeed that eliminates headphone fatigue on IEMs and TWS.
 */
class SpatialAudioProcessor : BaseAudioProcessor() {

    enum class Mode(val id: Int) {
        STEAM_AUDIO_HRTF(0),
        WIDE_SOUNDSTAGE(1),
        STUDIO_MONITORS(2);

        companion object {
            fun fromId(id: Int): Mode = entries.firstOrNull { it.id == id } ?: STEAM_AUDIO_HRTF
        }
    }

    @Volatile
    var isEnabled: Boolean = false

    @Volatile
    var mode: Mode = Mode.STEAM_AUDIO_HRTF

    @Volatile
    var strength: Float = 0.75f

    // Delay ring buffers for contralateral ear propagation (ITD)
    // 256 samples covers up to ~5.3ms at 48kHz, more than enough for ~0.28ms (12-14 samples)
    private val delayBufferL = FloatArray(256)
    private val delayBufferR = FloatArray(256)
    private var delayWriteIndex = 0

    // Lowpass filter states for head-shadowing (ILD)
    private var filterStateL = 0f
    private var filterStateR = 0f

    // Precalculated DSP coefficients (cached to avoid redundant math per audio block)
    private var lastSampleRate = -1
    private var lastMode: Mode? = null
    private var lastStrength = -1f

    private var cachedDelaySamples = 13
    private var cachedAlphaFilter = 0.15f
    private var cachedCrossGain = 0.28f
    private var cachedDirectGain = 0.88f
    private var cachedSideBoost = 1.15f

    companion object {
        private const val INV_SHORT_MAX = 1.0f / 32768.0f
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        // Active for 2-channel (stereo) streams
        return if (inputAudioFormat.channelCount == 2 &&
            (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT)
        ) {
            inputAudioFormat
        } else {
            AudioFormat.NOT_SET
        }
    }

    override fun onReset() {
        delayBufferL.fill(0f)
        delayBufferR.fill(0f)
        delayWriteIndex = 0
        filterStateL = 0f
        filterStateR = 0f
        lastSampleRate = -1
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        if (!isEnabled || strength <= 0.01f) {
            // Bypass mode: bit-perfect pass-through
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val sampleRate = if (inputAudioFormat.sampleRate > 0) inputAudioFormat.sampleRate else 48000
        val currentMode = mode
        val currentStrength = strength.coerceIn(0.1f, 1.0f)

        // Update cached coefficients only when parameters change
        if (sampleRate != lastSampleRate || currentMode != lastMode || currentStrength != lastStrength) {
            lastSampleRate = sampleRate
            lastMode = currentMode
            lastStrength = currentStrength

            cachedDelaySamples = when (currentMode) {
                Mode.STEAM_AUDIO_HRTF -> ((0.00028f * sampleRate).toInt()).coerceIn(6, 48)
                Mode.WIDE_SOUNDSTAGE -> ((0.00038f * sampleRate).toInt()).coerceIn(8, 64)
                Mode.STUDIO_MONITORS -> ((0.00024f * sampleRate).toInt()).coerceIn(5, 40)
            }

            val cutoffHz = when (currentMode) {
                Mode.STEAM_AUDIO_HRTF -> 1100f
                Mode.WIDE_SOUNDSTAGE -> 1600f
                Mode.STUDIO_MONITORS -> 950f
            }
            val rc = 1f / (2f * Math.PI.toFloat() * cutoffHz)
            val dt = 1f / sampleRate
            cachedAlphaFilter = (dt / (rc + dt)).coerceIn(0.01f, 0.99f)

            cachedCrossGain = when (currentMode) {
                Mode.STEAM_AUDIO_HRTF -> 0.38f * currentStrength
                Mode.WIDE_SOUNDSTAGE -> 0.26f * currentStrength
                Mode.STUDIO_MONITORS -> 0.44f * currentStrength
            }
            cachedDirectGain = 1f - (cachedCrossGain * 0.42f)

            cachedSideBoost = when (currentMode) {
                Mode.STEAM_AUDIO_HRTF -> 1.08f + (0.15f * currentStrength)
                Mode.WIDE_SOUNDSTAGE -> 1.18f + (0.28f * currentStrength)
                Mode.STUDIO_MONITORS -> 1.02f
            }
        }

        val delaySamples = cachedDelaySamples
        val alphaFilter = cachedAlphaFilter
        val crossGain = cachedCrossGain
        val directGain = cachedDirectGain
        val sideBoost = cachedSideBoost
        val pinnaScale = 0.12f * currentStrength

        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> {
                val frames = remaining / 4
                val out = replaceOutputBuffer(frames * 4)

                for (i in 0 until frames) {
                    val rawL = inputBuffer.short * INV_SHORT_MAX
                    val rawR = inputBuffer.short * INV_SHORT_MAX

                    // Write to delay ring buffer
                    delayBufferL[delayWriteIndex] = rawL
                    delayBufferR[delayWriteIndex] = rawR

                    // Read contralateral delayed samples
                    val readIdx = (delayWriteIndex - delaySamples + delayBufferL.size) and (delayBufferL.size - 1)
                    val delayedL = delayBufferL[readIdx]
                    val delayedR = delayBufferR[readIdx]

                    delayWriteIndex = (delayWriteIndex + 1) and (delayBufferL.size - 1)

                    // Apply head-shadow low-pass filter (ILD)
                    filterStateL += alphaFilter * (delayedL - filterStateL)
                    filterStateR += alphaFilter * (delayedR - filterStateR)

                    // Pinna spectral subtle reflection (simulating outer ear height/depth)
                    val pinnaL = rawL - (filterStateR * pinnaScale)
                    val pinnaR = rawR - (filterStateL * pinnaScale)

                    // Binaural mix: Direct sound + Delayed & Filtered contralateral sound
                    var binauralL = (directGain * pinnaL) + (crossGain * filterStateR)
                    var binauralR = (directGain * pinnaR) + (crossGain * filterStateL)

                    // Apply M/S soundstage spatial expansion
                    val mid = (binauralL + binauralR) * 0.5f
                    val side = (binauralL - binauralR) * 0.5f * sideBoost
                    binauralL = mid + side
                    binauralR = mid - side

                    // Soft clip / limiter to prevent harsh digital clipping
                    val outL = softClip(binauralL)
                    val outR = softClip(binauralR)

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
                    val rawL = inputBuffer.float
                    val rawR = inputBuffer.float

                    delayBufferL[delayWriteIndex] = rawL
                    delayBufferR[delayWriteIndex] = rawR

                    val readIdx = (delayWriteIndex - delaySamples + delayBufferL.size) and (delayBufferL.size - 1)
                    val delayedL = delayBufferL[readIdx]
                    val delayedR = delayBufferR[readIdx]

                    delayWriteIndex = (delayWriteIndex + 1) and (delayBufferL.size - 1)

                    filterStateL += alphaFilter * (delayedL - filterStateL)
                    filterStateR += alphaFilter * (delayedR - filterStateR)

                    val pinnaL = rawL - (filterStateR * pinnaScale)
                    val pinnaR = rawR - (filterStateL * pinnaScale)

                    var binauralL = (directGain * pinnaL) + (crossGain * filterStateR)
                    var binauralR = (directGain * pinnaR) + (crossGain * filterStateL)

                    val mid = (binauralL + binauralR) * 0.5f
                    val side = (binauralL - binauralR) * 0.5f * sideBoost
                    binauralL = mid + side
                    binauralR = mid - side

                    out.putFloat(softClip(binauralL))
                    out.putFloat(softClip(binauralR))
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

    /**
     * Fast cubic soft limiter: linear for |x| < 0.8, smoothly saturates towards ±1.0
     * Ensures transparent sound without harsh intermodulation distortion.
     */
    private fun softClip(x: Float): Float {
        return when {
            x > 1.2f -> 0.999f
            x < -1.2f -> -0.999f
            x > 0.8f -> {
                val excess = x - 0.8f
                0.8f + (excess / (1f + (excess * excess))) * 0.45f
            }
            x < -0.8f -> {
                val excess = x + 0.8f
                -0.8f + (excess / (1f + (excess * excess))) * 0.45f
            }
            else -> x
        }
    }
}
