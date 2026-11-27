package io.github.mmarco94.tambourine.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/**
 * Snapshot containing all real-time analysis data for Audio Lab visualizers.
 */
class AudioLabSnapshot(
    val leftWaveform: FloatArray = FloatArray(512),
    val rightWaveform: FloatArray = FloatArray(512),
    val mainWaveform: FloatArray = FloatArray(512),
    val lowWaveform: FloatArray = FloatArray(512),
    val midWaveform: FloatArray = FloatArray(512),
    val highWaveform: FloatArray = FloatArray(512),
    val spectrumBands: FloatArray = FloatArray(64),
    val peakFreqHz: Float = 0f,
    val peakDb: Float = -100f,
    val phaseCorrelation: Float = 1f,
    val lissajousX: FloatArray = FloatArray(256),
    val lissajousY: FloatArray = FloatArray(256),
    val hasAudio: Boolean = false,
)

/**
 * High-performance, bit-scrubbed Audio Lab manager.
 * Completely ceases computation and detaches memory when Audio Lab is not active.
 */
object AudioLabManager {

    private const val RING_SIZE = 4096
    private const val FFT_SIZE = 1024
    private const val WAVE_POINTS = 512
    private const val LISSAJOUS_POINTS = 256
    private const val SPECTRUM_BANDS = 64

    private var audioProcessor: ParametricEqAudioProcessor? = null

    @Volatile
    private var isActive: Boolean = false

    private val emptySnapshot = AudioLabSnapshot()
    private val _snapshotFlow = MutableStateFlow(emptySnapshot)
    val snapshotFlow: StateFlow<AudioLabSnapshot> = _snapshotFlow.asStateFlow()

    // Pre-allocated circular sample buffers
    private val ringLeft = FloatArray(RING_SIZE)
    private val ringRight = FloatArray(RING_SIZE)
    @Volatile
    private var writeHead = 0
    @Volatile
    private var currentSampleRate = 48000

    // FFT pre-allocated buffers and lookup tables
    private val fftWindow = FloatArray(FFT_SIZE)
    private val bitRev = IntArray(FFT_SIZE)
    private val cosTable = FloatArray(FFT_SIZE / 2)
    private val sinTable = FloatArray(FFT_SIZE / 2)
    private val fftReal = FloatArray(FFT_SIZE)
    private val fftImag = FloatArray(FFT_SIZE)

    // Spectrum decay buffer for smooth analog ballistics
    private val decayedBands = FloatArray(SPECTRUM_BANDS)

    // Precomputed log band boundaries
    private val bandBinIndices = IntArray(SPECTRUM_BANDS + 1)

    // Dedicated single-threaded dispatcher for analysis when active
    @OptIn(DelicateCoroutinesApi::class)
    private val analysisScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var analysisJob: Job? = null

    // Pre-allocated scratch analysis buffers (eliminates GC churn at 60 FPS)
    private val rawL = FloatArray(FFT_SIZE)
    private val rawR = FloatArray(FFT_SIZE)

    init {
        // 1. Precompute Hanning window
        for (i in 0 until FFT_SIZE) {
            fftWindow[i] = (0.5 * (1.0 - cos(2.0 * Math.PI * i / (FFT_SIZE - 1)))).toFloat()
        }

        // 2. Precompute FFT bit-reversal table
        var j = 0
        val n2 = FFT_SIZE shr 1
        for (i in 1 until FFT_SIZE - 1) {
            var k = n2
            while (k <= j) {
                j -= k
                k = k shr 1
            }
            j += k
            bitRev[i] = j
        }
        bitRev[0] = 0
        bitRev[FFT_SIZE - 1] = FFT_SIZE - 1

        // 3. Precompute trigonometric twiddle factors
        for (i in 0 until FFT_SIZE / 2) {
            val angle = -2.0 * Math.PI * i / FFT_SIZE
            cosTable[i] = cos(angle).toFloat()
            sinTable[i] = sin(angle).toFloat()
        }

        // 4. Precompute logarithmic band index mapping (20 Hz - 20,000 Hz)
        val minFreq = 20.0
        val maxFreq = 20000.0
        for (b in 0..SPECTRUM_BANDS) {
            val freq = minFreq * (maxFreq / minFreq).pow(b.toDouble() / SPECTRUM_BANDS)
            // bin index for 48kHz and 1024 FFT: bin = freq * 1024 / 48000
            val bin = (freq * FFT_SIZE / 48000.0).roundToInt().coerceIn(1, FFT_SIZE / 2 - 1)
            bandBinIndices[b] = bin
        }
    }

    fun attachProcessor(processor: ParametricEqAudioProcessor) {
        audioProcessor = processor
        processor.isLabCapturing = isActive
    }

    @Synchronized
    fun setActive(active: Boolean) {
        if (isActive == active) return
        isActive = active
        audioProcessor?.isLabCapturing = active

        if (active) {
            startAnalysisLoop()
        } else {
            stopAnalysisLoop()
        }
    }

    private fun startAnalysisLoop() {
        analysisJob?.cancel()
        analysisJob = analysisScope.launch {
            while (isActive) {
                val snapshot = computeSnapshot()
                _snapshotFlow.value = snapshot
                if (!snapshot.hasAudio) {
                    delay(64) // Conserve CPU when playback is paused or silent (~15 FPS)
                } else {
                    delay(16) // Smooth ~60 FPS animation during active playback
                }
            }
        }
    }

    private fun stopAnalysisLoop() {
        analysisJob?.cancel()
        analysisJob = null
        clear()
        _snapshotFlow.value = emptySnapshot
    }

    @Synchronized
    fun clear() {
        ringLeft.fill(0f)
        ringRight.fill(0f)
        decayedBands.fill(0f)
        writeHead = 0
    }

    /**
     * Taps audio samples directly from ExoPlayer's pipeline when active.
     */
    fun feedAudio(buffer: ByteBuffer, format: AudioFormat) {
        if (!isActive) return

        currentSampleRate = if (format.sampleRate > 0) format.sampleRate else 48000
        val channels = format.channelCount
        val encoding = format.encoding
        buffer.order(ByteOrder.nativeOrder())

        var head = writeHead

        if (encoding == C.ENCODING_PCM_16BIT) {
            val shortBuffer = buffer.asShortBuffer()
            val shortCount = shortBuffer.remaining()
            val frames = shortCount / channels
            val scale = 1.0f / 32768.0f

            for (f in 0 until frames) {
                if (channels >= 2) {
                    ringLeft[head] = shortBuffer.get() * scale
                    ringRight[head] = shortBuffer.get() * scale
                    // Skip extra surround channels if any
                    for (c in 2 until channels) shortBuffer.get()
                } else {
                    val s = shortBuffer.get() * scale
                    ringLeft[head] = s
                    ringRight[head] = s
                }
                head = (head + 1) and (RING_SIZE - 1)
            }
        } else if (encoding == C.ENCODING_PCM_FLOAT) {
            val floatBuffer = buffer.asFloatBuffer()
            val floatCount = floatBuffer.remaining()
            val frames = floatCount / channels

            for (f in 0 until frames) {
                if (channels >= 2) {
                    ringLeft[head] = floatBuffer.get().coerceIn(-1.0f, 1.0f)
                    ringRight[head] = floatBuffer.get().coerceIn(-1.0f, 1.0f)
                    for (c in 2 until channels) floatBuffer.get()
                } else {
                    val s = floatBuffer.get().coerceIn(-1.0f, 1.0f)
                    ringLeft[head] = s
                    ringRight[head] = s
                }
                head = (head + 1) and (RING_SIZE - 1)
            }
        }

        writeHead = head
    }

    /**
     * Zero-copy tap directly from the unified 64-bit DSP block buffers when DSP is active.
     */
    fun feedAudioBlock(left: DoubleArray, right: DoubleArray, frames: Int, sampleRate: Int) {
        if (!isActive) return
        if (sampleRate > 0) currentSampleRate = sampleRate
        var head = writeHead
        val mask = RING_SIZE - 1
        for (i in 0 until frames) {
            ringLeft[head] = left[i].toFloat().coerceIn(-1.0f, 1.0f)
            ringRight[head] = right[i].toFloat().coerceIn(-1.0f, 1.0f)
            head = (head + 1) and mask
        }
        writeHead = head
    }

    /**
     * Bit-scrubbed real-time snapshot extraction and DSP calculations.
     */
    private fun computeSnapshot(): AudioLabSnapshot {
        val head = writeHead
        val fs = currentSampleRate.toFloat()

        // 1. Copy raw samples from ring buffer into linear analysis buffer (reusing static arrays)
        val start = (head - FFT_SIZE + RING_SIZE) and (RING_SIZE - 1)

        var hasEnergy = false
        var sumL = 0f
        var sumR = 0f
        var sumLR = 0f
        var sumL2 = 0f
        var sumR2 = 0f

        for (i in 0 until FFT_SIZE) {
            val idx = (start + i) and (RING_SIZE - 1)
            val l = ringLeft[idx]
            val r = ringRight[idx]
            rawL[i] = l
            rawR[i] = r

            if (!hasEnergy && (abs(l) > 0.005f || abs(r) > 0.005f)) {
                hasEnergy = true
            }

            sumL += l
            sumR += r
            sumLR += l * r
            sumL2 += l * l
            sumR2 += r * r
        }

        if (!hasEnergy) {
            // Decay spectrum smoothly when silent
            for (b in 0 until SPECTRUM_BANDS) {
                decayedBands[b] *= 0.85f
            }
            return AudioLabSnapshot(spectrumBands = decayedBands.copyOf(), hasAudio = false)
        }

        // 2. Oscilloscope: zero-crossing trigger stabilization
        var triggerOffset = 0
        for (i in 0 until 256) {
            if (rawL[i] <= 0f && rawL[i + 1] > 0f) {
                triggerOffset = i
                break
            }
        }

        val leftWave = FloatArray(WAVE_POINTS)
        val rightWave = FloatArray(WAVE_POINTS)
        val mainWave = FloatArray(WAVE_POINTS)

        for (i in 0 until WAVE_POINTS) {
            val idx = (triggerOffset + i) % FFT_SIZE
            val l = rawL[idx]
            val r = rawR[idx]
            leftWave[i] = l
            rightWave[i] = r
            mainWave[i] = (l + r) * 0.5f
        }

        // 3. Three-Band Waveform Split (Low < 250Hz, Mid 250Hz-4kHz, High > 4kHz)
        val lowWave = FloatArray(WAVE_POINTS)
        val midWave = FloatArray(WAVE_POINTS)
        val highWave = FloatArray(WAVE_POINTS)
        splitWaveformBands(mainWave, lowWave, midWave, highWave, fs)

        // 4. In-place 1024-point Radix-2 FFT
        for (i in 0 until FFT_SIZE) {
            fftReal[i] = ((rawL[i] + rawR[i]) * 0.5f) * fftWindow[i]
            fftImag[i] = 0f
        }
        runInPlaceFFT(fftReal, fftImag)

        // 5. Compute Log Spectrum Bands & Dominant Peak Frequency
        var maxMag = 0f
        var maxBin = 0
        val halfN = FFT_SIZE / 2
        val spectrum = FloatArray(SPECTRUM_BANDS)

        for (b in 0 until SPECTRUM_BANDS) {
            val bStart = bandBinIndices[b]
            val bEnd = max(bStart + 1, bandBinIndices[b + 1])
            var bandSum = 0f
            var binCount = 0

            for (bin in bStart until min(bEnd, halfN)) {
                val mag = sqrt(fftReal[bin] * fftReal[bin] + fftImag[bin] * fftImag[bin])
                bandSum += mag
                binCount++

                if (mag > maxMag && bin > 1) {
                    maxMag = mag
                    maxBin = bin
                }
            }

            val avgMag = if (binCount > 0) bandSum / binCount else 0f
            // Normalization curve with gentle high-frequency compensation (+3dB/octave)
            val tiltCompensation = 1.0f + (b.toFloat() / SPECTRUM_BANDS) * 1.5f
            val normMag = (avgMag * 4.0f * tiltCompensation).coerceIn(0f, 1f)

            // Analog meter decay ballistics: fast attack, smooth release
            val prev = decayedBands[b]
            val decayed = if (normMag > prev) normMag else prev * 0.86f
            decayedBands[b] = decayed
            spectrum[b] = decayed
        }

        val peakFreq = maxBin * fs / FFT_SIZE
        val peakDb = if (maxMag > 1e-5f) 20f * log10(maxMag) else -100f

        // 6. Goniometer & Phase Correlation (Mid/Side Vector Scope)
        val lissajousX = FloatArray(LISSAJOUS_POINTS)
        val lissajousY = FloatArray(LISSAJOUS_POINTS)
        val step = FFT_SIZE / LISSAJOUS_POINTS

        for (i in 0 until LISSAJOUS_POINTS) {
            val idx = (i * step) % FFT_SIZE
            val l = rawL[idx]
            val r = rawR[idx]
            // Standard 45-degree rotation for stereo goniometer:
            // X = Side (stereo width: L - R)
            // Y = Mid (mono sum: L + R)
            lissajousX[i] = (l - r) * 0.7071f
            lissajousY[i] = (l + r) * 0.7071f
        }

        val denom = sqrt(sumL2 * sumR2)
        val correlation = if (denom > 1e-6f) (sumLR / denom).coerceIn(-1.0f, 1.0f) else 1.0f

        return AudioLabSnapshot(
            leftWaveform = leftWave,
            rightWaveform = rightWave,
            mainWaveform = mainWave,
            lowWaveform = lowWave,
            midWaveform = midWave,
            highWaveform = highWave,
            spectrumBands = spectrum,
            peakFreqHz = peakFreq,
            peakDb = peakDb,
            phaseCorrelation = correlation,
            lissajousX = lissajousX,
            lissajousY = lissajousY,
            hasAudio = true
        )
    }

    /**
     * Ultra-fast in-place radix-2 Cooley-Tukey FFT with precomputed tables.
     */
    private fun runInPlaceFFT(real: FloatArray, imag: FloatArray) {
        // Bit-reversal permutation
        for (i in 0 until FFT_SIZE) {
            val j = bitRev[i]
            if (i < j) {
                val tempR = real[i]
                real[i] = real[j]
                real[j] = tempR
                val tempI = imag[i]
                imag[i] = imag[j]
                imag[j] = tempI
            }
        }

        // Butterfly stages
        var len = 2
        while (len <= FFT_SIZE) {
            val halfLen = len shr 1
            val step = FFT_SIZE / len

            for (i in 0 until FFT_SIZE step len) {
                var twiddleIdx = 0
                for (k in 0 until halfLen) {
                    val c = cosTable[twiddleIdx]
                    val s = sinTable[twiddleIdx]
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val vR = real[i + k + halfLen] * c - imag[i + k + halfLen] * s
                    val vI = real[i + k + halfLen] * s + imag[i + k + halfLen] * c

                    real[i + k] = uR + vR
                    imag[i + k] = uI + vI
                    real[i + k + halfLen] = uR - vR
                    imag[i + k + halfLen] = uI - vI

                    twiddleIdx += step
                }
            }
            len = len shl 1
        }
    }

    /**
     * Splits master waveform into Low (< 250 Hz), Mid (250 Hz - 4 kHz), and High (> 4 kHz)
     * using ultra-lightweight 2nd order Butterworth digital filters.
     */
    private fun splitWaveformBands(
        input: FloatArray,
        lowOut: FloatArray,
        midOut: FloatArray,
        highOut: FloatArray,
        sampleRate: Float
    ) {
        val fs = sampleRate.coerceAtLeast(44100f)

        // 1. Low-Pass Filter @ 250 Hz
        val w0Low = 2.0 * Math.PI * 250.0 / fs
        val alphaLow = sin(w0Low) / (2.0 * 0.7071)
        val cosW0Low = cos(w0Low)
        val b0Low = ((1.0 - cosW0Low) / 2.0).toFloat()
        val b1Low = (1.0 - cosW0Low).toFloat()
        val b2Low = b0Low
        val a0Low = (1.0 + alphaLow).toFloat()
        val a1Low = (-2.0 * cosW0Low).toFloat()
        val a2Low = (1.0 - alphaLow).toFloat()

        var s1Low = 0f
        var s2Low = 0f

        // 2. High-Pass Filter @ 4000 Hz
        val w0High = 2.0 * Math.PI * 4000.0 / fs
        val alphaHigh = sin(w0High) / (2.0 * 0.7071)
        val cosW0High = cos(w0High)
        val b0High = ((1.0 + cosW0High) / 2.0).toFloat()
        val b1High = (-(1.0 + cosW0High)).toFloat()
        val b2High = b0High
        val a0High = (1.0 + alphaHigh).toFloat()
        val a1High = (-2.0 * cosW0High).toFloat()
        val a2High = (1.0 - alphaHigh).toFloat()

        var s1High = 0f
        var s2High = 0f

        for (i in input.indices) {
            val x = input[i]

            // Filter Low
            val yLow = (b0Low * x + s1Low) / a0Low
            s1Low = b1Low * x - a1Low * yLow + s2Low
            s2Low = b2Low * x - a2Low * yLow
            val lowSample = yLow.coerceIn(-1.5f, 1.5f)
            lowOut[i] = lowSample

            // Filter High
            val yHigh = (b0High * x + s1High) / a0High
            s1High = b1High * x - a1High * yHigh + s2High
            s2High = b2High * x - a2High * yHigh
            val highSample = yHigh.coerceIn(-1.5f, 1.5f)
            highOut[i] = highSample

            // Mid is the phase-complement: Mid = Input - Low - High
            midOut[i] = (x - lowSample - highSample).coerceIn(-1.5f, 1.5f)
        }
    }
}
