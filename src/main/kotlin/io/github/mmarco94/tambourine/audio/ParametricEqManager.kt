package io.github.mmarco94.tambourine.audio

import io.github.mmarco94.tambourine.utils.Preferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.*

enum class ParametricEqPreset(val id: Int) {
    FLAT(0),
    HARMAN_IEM(1),
    BASS_BOOST(2),
    TREBLE_BOOST(3),
    VOCAL_CLARITY(4),
    ACOUSTIC(5),
    ROCK(6),
    ELECTRONIC(7),
    CUSTOM(8);

    companion object {
        fun fromId(id: Int): ParametricEqPreset = entries.firstOrNull { it.id == id } ?: FLAT
    }
}

object ParametricEqManager {

    private val _bands = MutableStateFlow(loadBands())
    val bands: StateFlow<List<ParametricBand>> = _bands.asStateFlow()

    private val _preampDb = MutableStateFlow(Preferences.parametricEqPreamp.get())
    val preampDb: StateFlow<Float> = _preampDb.asStateFlow()

    private val _isEnabled = MutableStateFlow(Preferences.parametricEqEnabled.get())
    val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

    private val _currentPreset = MutableStateFlow(ParametricEqPreset.fromId(Preferences.parametricEqPreset.get()))
    val currentPreset: StateFlow<ParametricEqPreset> = _currentPreset.asStateFlow()

    private var audioProcessor: ParametricEqAudioProcessor? = null

    fun attachProcessor(processor: ParametricEqAudioProcessor) {
        audioProcessor = processor
        processor.isEnabled = _isEnabled.value
        processor.updatePreamp(_preampDb.value)
        processor.updateBands(_bands.value)
    }

    fun setEnabled(enabled: Boolean) {
        _isEnabled.value = enabled
        Preferences.parametricEqEnabled.set(enabled)
        audioProcessor?.isEnabled = enabled
    }

    fun setPreamp(preamp: Float) {
        val clamped = preamp.coerceIn(-15.0f, 15.0f)
        _preampDb.value = clamped
        Preferences.parametricEqPreamp.set(clamped)
        audioProcessor?.updatePreamp(clamped)
        if (_currentPreset.value != ParametricEqPreset.CUSTOM) {
            _currentPreset.value = ParametricEqPreset.CUSTOM
            Preferences.parametricEqPreset.set(ParametricEqPreset.CUSTOM.id)
        }
    }

    fun updateBand(updated: ParametricBand) {
        val current = _bands.value.toMutableList()
        val index = current.indexOfFirst { it.id == updated.id }
        if (index >= 0) {
            current[index] = updated
            _bands.value = current
            saveBands(current)
            audioProcessor?.updateBands(current)

            if (_currentPreset.value != ParametricEqPreset.CUSTOM) {
                _currentPreset.value = ParametricEqPreset.CUSTOM
                Preferences.parametricEqPreset.set(ParametricEqPreset.CUSTOM.id)
            }
        }
    }

    fun applyPreset(preset: ParametricEqPreset) {
        _currentPreset.value = preset
        Preferences.parametricEqPreset.set(preset.id)

        if (preset == ParametricEqPreset.CUSTOM) return

        val newBands = getPresetBands(preset)
        val newPreamp = getPresetPreamp(preset)

        _bands.value = newBands
        saveBands(newBands)

        _preampDb.value = newPreamp
        Preferences.parametricEqPreamp.set(newPreamp)

        audioProcessor?.updatePreamp(newPreamp)
        audioProcessor?.updateBands(newBands)
    }

    fun resetToFlat() {
        applyPreset(ParametricEqPreset.FLAT)
    }

    private fun getPresetPreamp(preset: ParametricEqPreset): Float = when (preset) {
        ParametricEqPreset.FLAT -> 0.0f
        ParametricEqPreset.HARMAN_IEM -> -2.5f
        ParametricEqPreset.BASS_BOOST -> -4.0f
        ParametricEqPreset.TREBLE_BOOST -> -3.0f
        ParametricEqPreset.VOCAL_CLARITY -> -2.5f
        ParametricEqPreset.ACOUSTIC -> -2.0f
        ParametricEqPreset.ROCK -> -3.0f
        ParametricEqPreset.ELECTRONIC -> -3.5f
        ParametricEqPreset.CUSTOM -> _preampDb.value
    }

    private fun getPresetBands(preset: ParametricEqPreset): List<ParametricBand> = when (preset) {
        ParametricEqPreset.FLAT -> ParametricEqAudioProcessor.defaultBands()

        ParametricEqPreset.HARMAN_IEM -> listOf(
            ParametricBand(1, true, 31f, 3.5f, 1.0f, ParametricEqFilterType.LOW_SHELF),
            ParametricBand(2, true, 63f, 2.5f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(3, true, 125f, 0.5f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(4, true, 250f, -0.5f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(5, true, 1000f, 0.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(6, true, 2500f, 2.5f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(7, true, 6000f, 0.5f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(8, true, 14000f, 2.0f, 1.0f, ParametricEqFilterType.HIGH_SHELF),
        )

        ParametricEqPreset.BASS_BOOST -> listOf(
            ParametricBand(1, true, 31f, 5.5f, 1.0f, ParametricEqFilterType.LOW_SHELF),
            ParametricBand(2, true, 63f, 4.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(3, true, 125f, 1.5f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(4, true, 250f, 0.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(5, true, 1000f, 0.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(6, true, 2500f, 0.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(7, true, 6000f, 0.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(8, true, 14000f, 0.5f, 1.0f, ParametricEqFilterType.HIGH_SHELF),
        )

        ParametricEqPreset.TREBLE_BOOST -> listOf(
            ParametricBand(1, true, 31f, 0.0f, 1.0f, ParametricEqFilterType.LOW_SHELF),
            ParametricBand(2, true, 63f, 0.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(3, true, 125f, 0.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(4, true, 250f, 0.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(5, true, 1000f, 0.5f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(6, true, 2500f, 2.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(7, true, 6000f, 3.5f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(8, true, 14000f, 4.5f, 1.0f, ParametricEqFilterType.HIGH_SHELF),
        )

        ParametricEqPreset.VOCAL_CLARITY -> listOf(
            ParametricBand(1, true, 31f, -1.0f, 1.0f, ParametricEqFilterType.LOW_SHELF),
            ParametricBand(2, true, 63f, -0.5f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(3, true, 125f, -1.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(4, true, 250f, -1.5f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(5, true, 1000f, 1.5f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(6, true, 2500f, 3.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(7, true, 6000f, 1.5f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(8, true, 14000f, 1.0f, 1.0f, ParametricEqFilterType.HIGH_SHELF),
        )

        ParametricEqPreset.ACOUSTIC -> listOf(
            ParametricBand(1, true, 31f, 0.5f, 1.0f, ParametricEqFilterType.LOW_SHELF),
            ParametricBand(2, true, 63f, 1.5f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(3, true, 125f, 0.5f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(4, true, 250f, 1.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(5, true, 1000f, 0.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(6, true, 2500f, 1.5f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(7, true, 6000f, 1.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(8, true, 14000f, 2.5f, 1.0f, ParametricEqFilterType.HIGH_SHELF),
        )

        ParametricEqPreset.ROCK -> listOf(
            ParametricBand(1, true, 31f, 2.5f, 1.0f, ParametricEqFilterType.LOW_SHELF),
            ParametricBand(2, true, 63f, 3.5f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(3, true, 125f, 1.5f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(4, true, 250f, -0.5f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(5, true, 1000f, -1.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(6, true, 2500f, 2.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(7, true, 6000f, 3.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(8, true, 14000f, 2.0f, 1.0f, ParametricEqFilterType.HIGH_SHELF),
        )

        ParametricEqPreset.ELECTRONIC -> listOf(
            ParametricBand(1, true, 31f, 5.0f, 1.0f, ParametricEqFilterType.LOW_SHELF),
            ParametricBand(2, true, 63f, 4.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(3, true, 125f, 1.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(4, true, 250f, 0.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(5, true, 1000f, -0.5f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(6, true, 2500f, 1.0f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(7, true, 6000f, 2.5f, 1.41f, ParametricEqFilterType.PEAK),
            ParametricBand(8, true, 14000f, 3.5f, 1.0f, ParametricEqFilterType.HIGH_SHELF),
        )

        ParametricEqPreset.CUSTOM -> _bands.value
    }

    private fun loadBands(): List<ParametricBand> {
        val raw = Preferences.parametricEqBands.get()
        if (raw.isBlank()) return ParametricEqAudioProcessor.defaultBands()

        return try {
            raw.split(";").mapNotNull { part ->
                val tokens = part.split(",")
                if (tokens.size >= 6) {
                    ParametricBand(
                        id = tokens[0].toInt(),
                        enabled = tokens[1].toBoolean(),
                        frequencyHz = tokens[2].toFloat(),
                        gainDb = tokens[3].toFloat(),
                        q = tokens[4].toFloat(),
                        filterType = ParametricEqFilterType.fromId(tokens[5].toInt()),
                    )
                } else null
            }.takeIf { it.isNotEmpty() } ?: ParametricEqAudioProcessor.defaultBands()
        } catch (_: Exception) {
            ParametricEqAudioProcessor.defaultBands()
        }
    }

    private fun saveBands(bands: List<ParametricBand>) {
        val serialized = bands.joinToString(";") { b ->
            "${b.id},${b.enabled},${b.frequencyHz},${b.gainDb},${b.q},${b.filterType.id}"
        }
        Preferences.parametricEqBands.set(serialized)
    }

    /**
     * Calculates the complex magnitude response in dB at a given frequency.
     */
    fun calculateMagnitudeResponseDb(
        freqHz: Float,
        bands: List<ParametricBand>,
        preampDb: Float,
        fs: Float = 48000f,
    ): Float {
        var totalDb = preampDb

        for (band in bands) {
            if (!band.enabled || (band.gainDb == 0.0f && band.filterType == ParametricEqFilterType.PEAK)) {
                continue
            }

            val f0 = band.frequencyHz.coerceIn(10f, fs * 0.49f)
            val q = band.q.coerceIn(0.1f, 15.0f)
            val gainDb = band.gainDb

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

            when (band.filterType) {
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
            val nb0 = b0 * invA0
            val nb1 = b1 * invA0
            val nb2 = b2 * invA0
            val na1 = a1 * invA0
            val na2 = a2 * invA0

            val w = 2.0 * Math.PI * freqHz / fs
            val cosW = cos(w)
            val sinW = sin(w)
            val cos2W = cos(2.0 * w)
            val sin2W = sin(2.0 * w)

            val nRe = nb0 + nb1 * cosW + nb2 * cos2W
            val nIm = -nb1 * sinW - nb2 * sin2W
            val dRe = 1.0 + na1 * cosW + na2 * cos2W
            val dIm = -na1 * sinW - na2 * sin2W

            val magSq = (nRe * nRe + nIm * nIm) / (dRe * dRe + dIm * dIm).coerceAtLeast(1e-12)
            totalDb += (10.0 * log10(magSq)).toFloat()
        }

        return totalDb
    }
}
