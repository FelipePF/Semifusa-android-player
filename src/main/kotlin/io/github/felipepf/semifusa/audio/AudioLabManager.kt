package io.github.felipepf.semifusa.audio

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
 * Instances are pooled in a triple-buffered ring to eliminate GC allocations at 60 FPS.
 */
class AudioLabSnapshot(
    val leftWaveform: FloatArray = FloatArray(512),
    val rightWaveform: FloatArray = FloatArray(512),
    val mainWaveform: FloatArray = FloatArray(512),
    val lowWaveform: FloatArray = FloatArray(512),
    val midWaveform: FloatArray = FloatArray(512),
    val highWaveform: FloatArray = FloatArray(512),
    val spectrumBands: FloatArray = FloatArray(64),
    var peakFreqHz: Float = 0f,
    var peakDb: Float = -100f,
    var phaseCorrelation: Float = 1f,
    val lissajousX: FloatArray = FloatArray(256),
    val lissajousY: FloatArray = FloatArray(256),
    var hasAudio: Boolean = false,
    var frameSeq: Long = 0L,
)

/**
 * High-performance, bit-scrubbed Audio Lab manager.
 * Completely ceases computation and detaches active loops when Audio Lab is closed.
 */
object AudioLabManager {

    private const val RING_SIZE = 4096
    private const val FFT_SIZE = 1024
    private const val WAVE_POINTS = 512
    private const val WARMUP_POINTS = 512
    private const val LISSAJOUS_POINTS = 256
    private const val SPECTRUM_BANDS = 64

    private var audioProcessor: ParametricEqAudioProcessor? = null

    @Volatile
    private var isActive: Boolean = false
    private val activeOwners = HashSet<String>()

    @Volatile
    private var isCoverReactionActive: Boolean = false

    @Volatile
    var coverBassEnergy: Float = 0f
        private set

    private var coverLpState: Float = 0f
    private var coverEnv: Float = 0f
    private var coverAvgEnergy: Float = 0.08f
    private var lastCoverLpSampleRate: Int = -1
    private var cachedCoverLpAlphaFull: Float = 0.0183f
    private var cachedCoverLpAlphaDecim: Float = 0.073f
    private var cachedCoverStride: Int = 4

    private fun ensureCoverLpParams(sampleRate: Int) {
        val sr = sampleRate.coerceAtLeast(8000)
        if (sr == lastCoverLpSampleRate) return
        lastCoverLpSampleRate = sr
        cachedCoverStride = (sr / 12000).coerceAtLeast(1)
        cachedCoverLpAlphaFull = (2.0 * Math.PI * 140.0 / sr).toFloat().coerceIn(0.004f, 0.35f)
        cachedCoverLpAlphaDecim = (2.0 * Math.PI * 140.0 * cachedCoverStride / sr).toFloat().coerceIn(0.01f, 0.45f)
    }

    private val emptySnapshot = AudioLabSnapshot()
    // Lazily allocated triple-buffered snapshot pool & FFT/ring buffers -> 0 allocations & 0 trig math at cold start
    @Volatile
    private var labInitialized = false
    private val snapshotPool by lazy(LazyThreadSafetyMode.NONE) { Array(3) { AudioLabSnapshot() } }
    private var poolIndex = 0
    private var frameCounter = 0L

    private val _snapshotFlow = MutableStateFlow(emptySnapshot)
    val snapshotFlow: StateFlow<AudioLabSnapshot> = _snapshotFlow.asStateFlow()

    // Pre-allocated circular sample buffers (lazily allocated on first Audio Lab open)
    private val ringLeft by lazy(LazyThreadSafetyMode.NONE) { FloatArray(RING_SIZE) }
    private val ringRight by lazy(LazyThreadSafetyMode.NONE) { FloatArray(RING_SIZE) }
    @Volatile
    private var writeHead = 0
    @Volatile
    private var currentSampleRate = 48000

    // FFT pre-allocated buffers and lookup tables
    private val fftWindow by lazy(LazyThreadSafetyMode.NONE) { FloatArray(FFT_SIZE) }
    private val bitRev by lazy(LazyThreadSafetyMode.NONE) { IntArray(FFT_SIZE) }
    private val cosTable by lazy(LazyThreadSafetyMode.NONE) { FloatArray(FFT_SIZE / 2) }
    private val sinTable by lazy(LazyThreadSafetyMode.NONE) { FloatArray(FFT_SIZE / 2) }
    private val fftReal by lazy(LazyThreadSafetyMode.NONE) { FloatArray(FFT_SIZE) }
    private val fftImag by lazy(LazyThreadSafetyMode.NONE) { FloatArray(FFT_SIZE) }

    // Spectrum decay buffer for smooth analog ballistics
    private val decayedBands by lazy(LazyThreadSafetyMode.NONE) { FloatArray(SPECTRUM_BANDS) }

    // Dynamic log band boundaries (recomputed whenever sampleRate changes)
    private val bandBinIndices by lazy(LazyThreadSafetyMode.NONE) { IntArray(SPECTRUM_BANDS + 1) }
    private var lastBinSampleRate = -1

    // Cached pre-normalized biquad coefficients for 3-band Waveform Split
    private var lastFilterSampleRate = -1
    private var b0Low = 0f
    private var b1Low = 0f
    private var b2Low = 0f
    private var a1Low = 0f
    private var a2Low = 0f
    private var b0High = 0f
    private var b1High = 0f
    private var b2High = 0f
    private var a1High = 0f
    private var a2High = 0f

    // Dedicated single-threaded dispatcher for analysis when active
    private val analysisScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var analysisJob: Job? = null

    // Pre-allocated scratch analysis buffers (eliminates GC churn at 60 FPS)
    private val rawL by lazy(LazyThreadSafetyMode.NONE) { FloatArray(FFT_SIZE) }
    private val rawR by lazy(LazyThreadSafetyMode.NONE) { FloatArray(FFT_SIZE) }
    private val warmupMono by lazy(LazyThreadSafetyMode.NONE) { FloatArray(WARMUP_POINTS) }

    @Synchronized
    private fun ensureLabInitialized() {
        if (labInitialized) return
        // Touch lazy arrays so audio thread never races on lazy initialization
        ringLeft
        ringRight
        snapshotPool
        decayedBands
        rawL
        rawR
        warmupMono
        fftReal
        fftImag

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

        // 4. Initialize log band index mapping & waveform split filter coeffs for default 48 kHz
        ensureBandBinIndices(currentSampleRate)
        ensureWaveformFilterCoeffs(currentSampleRate)
        labInitialized = true
    }

    private fun ensureBandBinIndices(sampleRate: Int) {
        val sr = if (sampleRate > 0) sampleRate else 48000
        if (sr == lastBinSampleRate) return
        lastBinSampleRate = sr

        val minFreq = 20.0
        val maxFreq = min(20000.0, sr * 0.49)
        val maxBin = FFT_SIZE / 2 - 1
        for (b in 0..SPECTRUM_BANDS) {
            val freq = minFreq * (maxFreq / minFreq).pow(b.toDouble() / SPECTRUM_BANDS)
            val bin = (freq * FFT_SIZE / sr.toDouble()).roundToInt().coerceIn(1, maxBin)
            bandBinIndices[b] = bin
        }
    }

    private fun ensureWaveformFilterCoeffs(sampleRate: Int) {
        val sr = sampleRate.coerceAtLeast(8000)
        if (sr == lastFilterSampleRate) return
        lastFilterSampleRate = sr
        val fs = sr.toDouble()

        // 1. 2nd-order Butterworth Low-Pass @ 250 Hz (pre-normalized by 1/a0)
        val w0Low = 2.0 * Math.PI * 250.0 / fs
        val alphaLow = sin(w0Low) / (2.0 * 0.70710678)
        val cosW0Low = cos(w0Low)
        val invA0Low = 1.0 / (1.0 + alphaLow)
        b0Low = (((1.0 - cosW0Low) * 0.5) * invA0Low).toFloat()
        b1Low = ((1.0 - cosW0Low) * invA0Low).toFloat()
        b2Low = b0Low
        a1Low = ((-2.0 * cosW0Low) * invA0Low).toFloat()
        a2Low = ((1.0 - alphaLow) * invA0Low).toFloat()

        // 2. 2nd-order Butterworth High-Pass @ 4000 Hz (pre-normalized by 1/a0)
        val cutoffHigh = min(4000.0, fs * 0.45)
        val w0High = 2.0 * Math.PI * cutoffHigh / fs
        val alphaHigh = sin(w0High) / (2.0 * 0.70710678)
        val cosW0High = cos(w0High)
        val invA0High = 1.0 / (1.0 + alphaHigh)
        b0High = (((1.0 + cosW0High) * 0.5) * invA0High).toFloat()
        b1High = (-(1.0 + cosW0High) * invA0High).toFloat()
        b2High = b0High
        a1High = ((-2.0 * cosW0High) * invA0High).toFloat()
        a2High = ((1.0 - alphaHigh) * invA0High).toFloat()
    }

    fun attachProcessor(processor: ParametricEqAudioProcessor) {
        audioProcessor = processor
        processor.isLabCapturing = isActive || isCoverReactionActive
    }

    @Synchronized
    fun setCoverReactionActive(active: Boolean) {
        if (isCoverReactionActive == active) return
        isCoverReactionActive = active
        audioProcessor?.isLabCapturing = isActive || isCoverReactionActive
        if (!active) {
            coverBassEnergy = 0f
            coverLpState = 0f
            coverEnv = 0f
            coverAvgEnergy = 0.08f
        }
    }

    @Synchronized
    fun acquireLab(owner: String) {
        activeOwners.add(owner)
        updateActiveState()
    }

    @Synchronized
    fun releaseLab(owner: String) {
        activeOwners.remove(owner)
        updateActiveState()
    }

    @Synchronized
    fun setActive(active: Boolean) {
        if (active) acquireLab("window") else releaseLab("window")
    }

    private fun updateActiveState() {
        val shouldBeActive = activeOwners.isNotEmpty()
        if (isActive == shouldBeActive) return
        if (shouldBeActive) {
            ensureLabInitialized()
        }
        isActive = shouldBeActive
        audioProcessor?.isLabCapturing = isActive || isCoverReactionActive

        if (shouldBeActive) {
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
        if (labInitialized) {
            ringLeft.fill(0f)
            ringRight.fill(0f)
            decayedBands.fill(0f)
        }
        writeHead = 0
        coverBassEnergy = 0f
        coverLpState = 0f
        coverEnv = 0f
    }

    private fun updateCoverEnergyFromRms(bassRms: Float) {
        // Adaptive moving baseline so both quiet acoustic and loud electronic tracks pulse naturally
        coverAvgEnergy = coverAvgEnergy * 0.965f + bassRms.coerceAtLeast(0.02f) * 0.035f
        val ratio = (bassRms / (coverAvgEnergy + 0.02f)).coerceIn(0f, 2.5f)
        val rawPulse = ((ratio - 0.55f) / 1.35f).coerceIn(0f, 1f)
        val combined = (rawPulse * 0.72f + (bassRms * 2.2f).coerceIn(0f, 1f) * 0.28f).coerceIn(0f, 1f)
        coverEnv = if (combined > coverEnv) {
            coverEnv + (combined - coverEnv) * 0.55f
        } else {
            coverEnv * 0.84f
        }
        coverBassEnergy = coverEnv.coerceIn(0f, 1f)
    }

    /**
     * Taps audio samples directly from ExoPlayer's pipeline when DSP is in bypass.
     */
    fun feedAudio(buffer: ByteBuffer, format: AudioFormat) {
        val lab = isActive
        val cover = isCoverReactionActive
        if (!lab && !cover) return

        val sr = if (format.sampleRate > 0) format.sampleRate else 48000
        currentSampleRate = sr
        val channels = format.channelCount
        val encoding = format.encoding
        buffer.order(ByteOrder.nativeOrder())

        var head = writeHead
        val mask = RING_SIZE - 1
        var lp = coverLpState
        var bassSqSum = 0f
        var bassCount = 0

        if (cover) ensureCoverLpParams(sr)

        if (encoding == C.ENCODING_PCM_16BIT) {
            val shortBuffer = buffer.asShortBuffer()
            val shortCount = shortBuffer.remaining()
            val frames = shortCount / channels
            val scale = 1.0f / 32768.0f

            if (!lab && cover) {
                // Fast decimated path (~12 kHz effective) for 140 Hz bass detector: 4x-16x less CPU
                val stride = cachedCoverStride
                val lpAlpha = cachedCoverLpAlphaDecim
                val basePos = shortBuffer.position()
                var f = 0
                while (f < frames) {
                    val idx = basePos + f * channels
                    val mono = if (channels >= 2) {
                        (shortBuffer.get(idx) + shortBuffer.get(idx + 1)) * (0.5f * scale)
                    } else {
                        shortBuffer.get(idx) * scale
                    }
                    lp += lpAlpha * (mono - lp)
                    bassSqSum += lp * lp
                    bassCount++
                    f += stride
                }
            } else {
                val lpAlpha = cachedCoverLpAlphaFull
                val rL = ringLeft
                val rR = ringRight
                for (f in 0 until frames) {
                    val l: Float
                    val r: Float
                    if (channels >= 2) {
                        l = shortBuffer.get() * scale
                        r = shortBuffer.get() * scale
                        for (c in 2 until channels) shortBuffer.get()
                    } else {
                        l = shortBuffer.get() * scale
                        r = l
                    }
                    rL[head] = l
                    rR[head] = r
                    head = (head + 1) and mask
                    if (cover) {
                        val mono = (l + r) * 0.5f
                        lp += lpAlpha * (mono - lp)
                        bassSqSum += lp * lp
                        bassCount++
                    }
                }
            }
        } else if (encoding == C.ENCODING_PCM_FLOAT) {
            val floatBuffer = buffer.asFloatBuffer()
            val floatCount = floatBuffer.remaining()
            val frames = floatCount / channels

            if (!lab && cover) {
                val stride = cachedCoverStride
                val lpAlpha = cachedCoverLpAlphaDecim
                val basePos = floatBuffer.position()
                var f = 0
                while (f < frames) {
                    val idx = basePos + f * channels
                    val mono = if (channels >= 2) {
                        (floatBuffer.get(idx).coerceIn(-1.0f, 1.0f) + floatBuffer.get(idx + 1).coerceIn(-1.0f, 1.0f)) * 0.5f
                    } else {
                        floatBuffer.get(idx).coerceIn(-1.0f, 1.0f)
                    }
                    lp += lpAlpha * (mono - lp)
                    bassSqSum += lp * lp
                    bassCount++
                    f += stride
                }
            } else {
                val lpAlpha = cachedCoverLpAlphaFull
                val rL = ringLeft
                val rR = ringRight
                for (f in 0 until frames) {
                    val l: Float
                    val r: Float
                    if (channels >= 2) {
                        l = floatBuffer.get().coerceIn(-1.0f, 1.0f)
                        r = floatBuffer.get().coerceIn(-1.0f, 1.0f)
                        for (c in 2 until channels) floatBuffer.get()
                    } else {
                        l = floatBuffer.get().coerceIn(-1.0f, 1.0f)
                        r = l
                    }
                    rL[head] = l
                    rR[head] = r
                    head = (head + 1) and mask
                    if (cover) {
                        val mono = (l + r) * 0.5f
                        lp += lpAlpha * (mono - lp)
                        bassSqSum += lp * lp
                        bassCount++
                    }
                }
            }
        }

        if (lab) {
            writeHead = head
        }
        if (cover && bassCount > 0) {
            coverLpState = lp
            updateCoverEnergyFromRms(sqrt(bassSqSum / bassCount))
        }
    }

    /**
     * Zero-copy tap directly from the unified 64-bit DSP block buffers when DSP is active.
     */
    fun feedAudioBlock(left: DoubleArray, right: DoubleArray, frames: Int, sampleRate: Int) {
        val lab = isActive
        val cover = isCoverReactionActive
        if (!lab && !cover) return
        val sr = if (sampleRate > 0) sampleRate else currentSampleRate
        currentSampleRate = sr
        var head = writeHead
        val mask = RING_SIZE - 1
        var lp = coverLpState
        var bassSqSum = 0f
        var bassCount = 0

        if (cover) ensureCoverLpParams(sr)

        if (!lab && cover) {
            val stride = cachedCoverStride
            val lpAlpha = cachedCoverLpAlphaDecim
            var i = 0
            while (i < frames) {
                val mono = ((left[i] + right[i]) * 0.5).toFloat().coerceIn(-1.0f, 1.0f)
                lp += lpAlpha * (mono - lp)
                bassSqSum += lp * lp
                bassCount++
                i += stride
            }
        } else {
            val lpAlpha = cachedCoverLpAlphaFull
            val rL = ringLeft
            val rR = ringRight
            for (i in 0 until frames) {
                val l = left[i].toFloat().coerceIn(-1.0f, 1.0f)
                val r = right[i].toFloat().coerceIn(-1.0f, 1.0f)
                rL[head] = l
                rR[head] = r
                head = (head + 1) and mask
                if (cover) {
                    val mono = (l + r) * 0.5f
                    lp += lpAlpha * (mono - lp)
                    bassSqSum += lp * lp
                    bassCount++
                }
            }
        }
        if (lab) {
            writeHead = head
        }
        if (cover && bassCount > 0) {
            coverLpState = lp
            updateCoverEnergyFromRms(sqrt(bassSqSum / bassCount))
        }
    }

    /**
     * Zero-allocation real-time snapshot extraction and DSP calculations.
     */
    private fun computeSnapshot(): AudioLabSnapshot {
        val head = writeHead
        val sr = currentSampleRate
        val fs = sr.toFloat()

        ensureBandBinIndices(sr)
        ensureWaveformFilterCoeffs(sr)

        // Acquire next pre-allocated snapshot from triple-buffered pool (0 heap allocations)
        poolIndex = (poolIndex + 1) % snapshotPool.size
        val target = snapshotPool[poolIndex]
        target.frameSeq = ++frameCounter

        // Hoist lazy backing arrays to local refs once per frame (eliminates ~1.5M/s Lazy.getValue() calls)
        val rL = ringLeft
        val rR = ringRight
        val wMono = warmupMono
        val localRawL = rawL
        val localRawR = rawR
        val localDecayed = decayedBands
        val localFftReal = fftReal
        val localFftImag = fftImag
        val localFftWindow = fftWindow
        val localBandBins = bandBinIndices

        // 1. Copy raw samples from ring buffer into linear analysis buffer + 512-sample filter warmup prefix
        val ringMask = RING_SIZE - 1
        val warmupStart = (head - FFT_SIZE - WARMUP_POINTS + RING_SIZE) and ringMask
        for (i in 0 until WARMUP_POINTS) {
            val idx = (warmupStart + i) and ringMask
            wMono[i] = (rL[idx] + rR[idx]) * 0.5f
        }

        val start = (head - FFT_SIZE + RING_SIZE) and ringMask
        var hasEnergy = false
        var sumLR = 0f
        var sumL2 = 0f
        var sumR2 = 0f

        for (i in 0 until FFT_SIZE) {
            val idx = (start + i) and ringMask
            val l = rL[idx]
            val r = rR[idx]
            localRawL[i] = l
            localRawR[i] = r

            if (!hasEnergy && (abs(l) > 0.005f || abs(r) > 0.005f)) {
                hasEnergy = true
            }

            sumLR += l * r
            sumL2 += l * l
            sumR2 += r * r
        }

        val spectrum = target.spectrumBands
        if (!hasEnergy) {
            for (b in 0 until SPECTRUM_BANDS) {
                val d = localDecayed[b] * 0.85f
                localDecayed[b] = d
                spectrum[b] = d
            }
            target.leftWaveform.fill(0f)
            target.rightWaveform.fill(0f)
            target.mainWaveform.fill(0f)
            target.lowWaveform.fill(0f)
            target.midWaveform.fill(0f)
            target.highWaveform.fill(0f)
            target.lissajousX.fill(0f)
            target.lissajousY.fill(0f)
            target.peakFreqHz = 0f
            target.peakDb = -100f
            target.phaseCorrelation = 1f
            target.hasAudio = false
            return target
        }

        // 2. Oscilloscope: zero-crossing trigger stabilization within [0, 256)
        var triggerOffset = 0
        for (i in 0 until 256) {
            if (localRawL[i] <= 0f && localRawL[i + 1] > 0f) {
                triggerOffset = i
                break
            }
        }

        val leftWave = target.leftWaveform
        val rightWave = target.rightWaveform
        val mainWave = target.mainWaveform
        val fftMask = FFT_SIZE - 1

        for (i in 0 until WAVE_POINTS) {
            val idx = (triggerOffset + i) and fftMask
            val l = localRawL[idx]
            val r = localRawR[idx]
            leftWave[i] = l
            rightWave[i] = r
            mainWave[i] = (l + r) * 0.5f
        }

        // 3. Three-Band Waveform Split with 512+ sample warmup (eliminates left-edge filter startup transient)
        splitWaveformBandsWithWarmup(
            triggerOffset = triggerOffset,
            mainWave = mainWave,
            lowOut = target.lowWaveform,
            midOut = target.midWaveform,
            highOut = target.highWaveform,
        )

        // 4. In-place 1024-point Radix-2 FFT
        for (i in 0 until FFT_SIZE) {
            localFftReal[i] = ((localRawL[i] + localRawR[i]) * 0.5f) * localFftWindow[i]
            localFftImag[i] = 0f
        }
        runInPlaceFFT(localFftReal, localFftImag)

        // 5. Compute Log Spectrum Bands & Dominant Peak Frequency
        var maxMagSq = 0f
        var maxBin = 0
        val halfN = FFT_SIZE shr 1

        for (b in 0 until SPECTRUM_BANDS) {
            val bStart = localBandBins[b]
            val bEnd = max(bStart + 1, localBandBins[b + 1])
            var bandSum = 0f
            var binCount = 0

            val limit = min(bEnd, halfN)
            for (bin in bStart until limit) {
                val re = localFftReal[bin]
                val im = fftImag[bin]
                val magSq = re * re + im * im
                val mag = sqrt(magSq)
                bandSum += mag
                binCount++

                if (magSq > maxMagSq && bin > 1) {
                    maxMagSq = magSq
                    maxBin = bin
                }
            }

            val avgMag = if (binCount > 0) bandSum / binCount else 0f
            val tiltCompensation = 1.0f + (b.toFloat() / SPECTRUM_BANDS) * 1.5f
            val normMag = (avgMag * 4.0f * tiltCompensation).coerceIn(0f, 1f)

            val prev = decayedBands[b]
            val decayed = if (normMag > prev) normMag else prev * 0.86f
            decayedBands[b] = decayed
            spectrum[b] = decayed
        }

        val maxMag = sqrt(maxMagSq)
        target.peakFreqHz = maxBin * fs / FFT_SIZE
        target.peakDb = if (maxMag > 1e-5f) 20f * log10(maxMag) else -100f

        // 6. Goniometer & Phase Correlation (Mid/Side Vector Scope)
        val lissajousX = target.lissajousX
        val lissajousY = target.lissajousY
        val step = FFT_SIZE / LISSAJOUS_POINTS

        for (i in 0 until LISSAJOUS_POINTS) {
            val idx = (i * step) and fftMask
            val l = rawL[idx]
            val r = rawR[idx]
            lissajousX[i] = (l - r) * 0.7071f
            lissajousY[i] = (l + r) * 0.7071f
        }

        val denom = sqrt(sumL2 * sumR2)
        target.phaseCorrelation = if (denom > 1e-6f) (sumLR / denom).coerceIn(-1.0f, 1.0f) else 1.0f
        target.hasAudio = true

        return target
    }

    /**
     * Ultra-fast in-place radix-2 Cooley-Tukey FFT with precomputed tables.
     */
    private fun runInPlaceFFT(real: FloatArray, imag: FloatArray) {
        val localBitRev = bitRev
        val localCos = cosTable
        val localSin = sinTable

        for (i in 0 until FFT_SIZE) {
            val j = localBitRev[i]
            if (i < j) {
                val tempR = real[i]
                real[i] = real[j]
                real[j] = tempR
                val tempI = imag[i]
                imag[i] = imag[j]
                imag[j] = tempI
            }
        }

        var len = 2
        while (len <= FFT_SIZE) {
            val halfLen = len shr 1
            val step = FFT_SIZE / len

            for (i in 0 until FFT_SIZE step len) {
                var twiddleIdx = 0
                for (k in 0 until halfLen) {
                    val c = localCos[twiddleIdx]
                    val s = localSin[twiddleIdx]
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val idx2 = i + k + halfLen
                    val r2 = real[idx2]
                    val i2 = imag[idx2]
                    val vR = r2 * c - i2 * s
                    val vI = r2 * s + i2 * c

                    real[i + k] = uR + vR
                    imag[i + k] = uI + vI
                    real[idx2] = uR - vR
                    imag[idx2] = uI - vI

                    twiddleIdx += step
                }
            }
            len = len shl 1
        }
    }

    /**
     * Warms up the 250 Hz Low-Pass and 4 kHz High-Pass biquads over the 512+ samples preceding
     * [triggerOffset] so the filter states are 100% settled, then outputs the 512 triggered points
     * using cached pre-normalized coefficients (0 divisions in the sample loop).
     */
    private fun splitWaveformBandsWithWarmup(
        triggerOffset: Int,
        mainWave: FloatArray,
        lowOut: FloatArray,
        midOut: FloatArray,
        highOut: FloatArray,
    ) {
        val lb0 = b0Low; val lb1 = b1Low; val lb2 = b2Low; val la1 = a1Low; val la2 = a2Low
        val hb0 = b0High; val hb1 = b1High; val hb2 = b2High; val ha1 = a1High; val ha2 = a2High

        var s1Low = 0f
        var s2Low = 0f
        var s1High = 0f
        var s2High = 0f

        // Phase 1: Warm up filter states across the 512 historical samples before rawL[0]
        val wMono = warmupMono
        for (i in 0 until WARMUP_POINTS) {
            val x = wMono[i]
            val yLow = lb0 * x + s1Low
            s1Low = lb1 * x - la1 * yLow + s2Low
            s2Low = lb2 * x - la2 * yLow

            val yHigh = hb0 * x + s1High
            s1High = hb1 * x - ha1 * yHigh + s2High
            s2High = hb2 * x - ha2 * yHigh
        }

        // Phase 2: Continue warming up from rawL[0] up to triggerOffset
        for (i in 0 until triggerOffset) {
            val x = (rawL[i] + rawR[i]) * 0.5f
            val yLow = lb0 * x + s1Low
            s1Low = lb1 * x - la1 * yLow + s2Low
            s2Low = lb2 * x - la2 * yLow

            val yHigh = hb0 * x + s1High
            s1High = hb1 * x - ha1 * yHigh + s2High
            s2High = hb2 * x - ha2 * yHigh
        }

        // Phase 3: Filter the 512 triggered display points with fully settled filter states
        for (i in 0 until WAVE_POINTS) {
            val x = mainWave[i]

            val yLow = lb0 * x + s1Low
            s1Low = lb1 * x - la1 * yLow + s2Low
            s2Low = lb2 * x - la2 * yLow
            val lowSample = yLow.coerceIn(-1.5f, 1.5f)
            lowOut[i] = lowSample

            val yHigh = hb0 * x + s1High
            s1High = hb1 * x - ha1 * yHigh + s2High
            s2High = hb2 * x - ha2 * yHigh
            val highSample = yHigh.coerceIn(-1.5f, 1.5f)
            highOut[i] = highSample

            midOut[i] = (x - lowSample - highSample).coerceIn(-1.5f, 1.5f)
        }
    }
}
