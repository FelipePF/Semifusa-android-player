package io.github.felipepf.semifusa.audio

import io.github.felipepf.semifusa.utils.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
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

    private val _activeAutoEqProfileId = MutableStateFlow(Preferences.parametricEqActiveAutoEqId.get())
    val activeAutoEqProfileId: StateFlow<String> = _activeAutoEqProfileId.asStateFlow()

    private val _activeAutoEqProfileName = MutableStateFlow(Preferences.parametricEqActiveAutoEqName.get())
    val activeAutoEqProfileName: StateFlow<String> = _activeAutoEqProfileName.asStateFlow()

    @Volatile
    private var headsetMonitoringStarted = false

    private var audioProcessor: ParametricEqAudioProcessor? = null

    fun startHeadsetMonitoring() {
        if (headsetMonitoringStarted) return
        headsetMonitoringStarted = true
        persistScope.launch {
            AutoEqRepository.reloadSavedProfilesBlocking()
            // Wait until AudioOutputMonitor finishes its initial hardware scan
            AudioOutputMonitor.initialScanCompleted.first { it }
            handleAudioOutputChange(AudioOutputMonitor.currentOutput.value)

            AudioOutputMonitor.currentOutput
                .map { Triple(it.isHeadphonesOrTws, it.deviceKey, it.deviceName) }
                .distinctUntilChanged { a, b -> a.first == b.first && a.second == b.second }
                .drop(1)
                .collect {
                    handleAudioOutputChange(AudioOutputMonitor.currentOutput.value)
                }
        }
    }

    fun reloadFromPreferences() {
        val enabled = Preferences.parametricEqEnabled.get()
        val preamp = Preferences.parametricEqPreamp.get()
        val preset = ParametricEqPreset.fromId(Preferences.parametricEqPreset.get())
        val loadedBands = loadBands()
        val activeId = Preferences.parametricEqActiveAutoEqId.get()
        val activeName = Preferences.parametricEqActiveAutoEqName.get()

        _isEnabled.value = enabled
        _preampDb.value = preamp
        _currentPreset.value = preset
        _bands.value = loadedBands
        _activeAutoEqProfileId.value = activeId
        _activeAutoEqProfileName.value = activeName

        audioProcessor?.isEnabled = enabled
        audioProcessor?.updatePreamp(preamp)
        audioProcessor?.updateBands(loadedBands)
    }

    private fun handleAudioOutputChange(output: AudioOutputInfo) {
        val isHeadsetConnected = output.isHeadphonesOrTws && output.deviceKey.isNotEmpty()
        if (!isHeadsetConnected) {
            // Speaker / no headphones: drop headphone AutoEq profile to Flat
            if (_activeAutoEqProfileId.value.isNotEmpty()) {
                applyFlatPreservingBindings()
            }
            return
        }

        // A specific Bluetooth, USB DAC, or Wired 3.5mm headphone is connected
        if (AutoEqRepository.savedProfiles.value.isEmpty()) {
            AutoEqRepository.reloadSavedProfilesBlocking()
        }
        val boundProfileId = AutoEqRepository.getProfileIdForDevice(output.deviceKey)
        if (boundProfileId != null) {
            if (_activeAutoEqProfileId.value != boundProfileId) {
                val profile = AutoEqRepository.savedProfiles.value.firstOrNull { it.id == boundProfileId }
                if (profile != null) {
                    applyAutoEqProfile(profile, bindCurrentDevice = false)
                } else if (_activeAutoEqProfileId.value.isNotEmpty()) {
                    applyFlatPreservingBindings()
                }
            }
        } else {
            // Different headphone without a bound profile: never carry over another headphone's EQ
            if (_activeAutoEqProfileId.value.isNotEmpty()) {
                applyFlatPreservingBindings()
            }
        }
    }

    private fun applyFlatPreservingBindings() {
        _currentPreset.value = ParametricEqPreset.FLAT
        Preferences.parametricEqPreset.set(ParametricEqPreset.FLAT.id)

        _activeAutoEqProfileId.value = ""
        Preferences.parametricEqActiveAutoEqId.set("")
        _activeAutoEqProfileName.value = ""
        Preferences.parametricEqActiveAutoEqName.set("")

        val flatBands = ParametricEqAudioProcessor.defaultBands()
        _bands.value = flatBands
        saveBands(flatBands)

        _preampDb.value = 0.0f
        Preferences.parametricEqPreamp.set(0.0f)

        audioProcessor?.updatePreamp(0.0f)
        audioProcessor?.updateBands(flatBands)
    }

    private fun resolveDeviceDisplayLabel(output: AudioOutputInfo): String {
        if (output.deviceName.isNotBlank()) return output.deviceName
        return when {
            output.isUsb -> "USB DAC"
            output.isBluetooth -> "Bluetooth"
            output.isHeadphonesOrTws -> "3.5mm"
            else -> ""
        }
    }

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

    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pendingSaveJob: Job? = null

    private fun schedulePersistBands(bands: List<ParametricBand>) {
        pendingSaveJob?.cancel()
        pendingSaveJob = persistScope.launch {
            delay(250L)
            saveBands(bands)
        }
    }

    fun setPreamp(preamp: Float) {
        val clamped = preamp.coerceIn(-15.0f, 15.0f)
        _preampDb.value = clamped
        audioProcessor?.updatePreamp(clamped)
        Preferences.parametricEqPreamp.set(clamped)
        if (_currentPreset.value != ParametricEqPreset.CUSTOM) {
            _currentPreset.value = ParametricEqPreset.CUSTOM
            Preferences.parametricEqPreset.set(ParametricEqPreset.CUSTOM.id)
        }
        clearActiveAutoEq()
    }

    fun updateBand(updated: ParametricBand) {
        val current = _bands.value.toMutableList()
        val index = current.indexOfFirst { it.id == updated.id }
        if (index >= 0) {
            current[index] = updated
            _bands.value = current
            audioProcessor?.updateBands(current)
            schedulePersistBands(current)

            if (_currentPreset.value != ParametricEqPreset.CUSTOM) {
                _currentPreset.value = ParametricEqPreset.CUSTOM
                Preferences.parametricEqPreset.set(ParametricEqPreset.CUSTOM.id)
            }
            clearActiveAutoEq()
        }
    }

    fun applyPreset(preset: ParametricEqPreset) {
        _currentPreset.value = preset
        Preferences.parametricEqPreset.set(preset.id)
        clearActiveAutoEq()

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

    fun applyAutoEqProfile(profile: SavedAutoEqProfile, bindCurrentDevice: Boolean = true) {
        _currentPreset.value = ParametricEqPreset.CUSTOM
        Preferences.parametricEqPreset.set(ParametricEqPreset.CUSTOM.id)

        _activeAutoEqProfileId.value = profile.id
        Preferences.parametricEqActiveAutoEqId.set(profile.id)

        _activeAutoEqProfileName.value = profile.name
        Preferences.parametricEqActiveAutoEqName.set(profile.name)

        if (bindCurrentDevice) {
            val output = AudioOutputMonitor.currentOutput.value
            if (output.isHeadphonesOrTws && output.deviceKey.isNotEmpty()) {
                AutoEqRepository.bindDeviceToProfile(
                    deviceKey = output.deviceKey,
                    deviceLabel = resolveDeviceDisplayLabel(output),
                    profileId = profile.id,
                )
            }
        }

        _bands.value = profile.bands
        saveBands(profile.bands)

        val clampedPreamp = profile.preampDb.coerceIn(-15.0f, 15.0f)
        _preampDb.value = clampedPreamp
        Preferences.parametricEqPreamp.set(clampedPreamp)

        if (!_isEnabled.value) {
            setEnabled(true)
        }

        audioProcessor?.updatePreamp(clampedPreamp)
        audioProcessor?.updateBands(profile.bands)
    }

    fun clearActiveAutoEqIfMatches(profileId: String) {
        if (_activeAutoEqProfileId.value == profileId) {
            clearActiveAutoEq(unbindCurrentDevice = false)
        }
    }

    private fun clearActiveAutoEq(unbindCurrentDevice: Boolean = true) {
        if (_activeAutoEqProfileId.value.isNotEmpty() || _activeAutoEqProfileName.value.isNotEmpty()) {
            _activeAutoEqProfileId.value = ""
            Preferences.parametricEqActiveAutoEqId.set("")
            _activeAutoEqProfileName.value = ""
            Preferences.parametricEqActiveAutoEqName.set("")
        }
        if (unbindCurrentDevice) {
            val output = AudioOutputMonitor.currentOutput.value
            if (output.isHeadphonesOrTws && output.deviceKey.isNotEmpty()) {
                AutoEqRepository.unbindDevice(output.deviceKey)
            }
        }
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

    class PreparedBiquadTable(
        val count: Int,
        val nb0: DoubleArray,
        val nb1: DoubleArray,
        val nb2: DoubleArray,
        val na1: DoubleArray,
        val na2: DoubleArray,
    )

    /**
     * Precomputes normalized biquad coefficients once per band configuration so plotting the
     * frequency response curve across ~180 x-steps performs 0 redundant trig/pow/sqrt setups.
     */
    fun prepareMagnitudeResponse(
        bands: List<ParametricBand>,
        fs: Float = 48000f,
    ): PreparedBiquadTable {
        val maxN = bands.size
        val nb0Arr = DoubleArray(maxN)
        val nb1Arr = DoubleArray(maxN)
        val nb2Arr = DoubleArray(maxN)
        val na1Arr = DoubleArray(maxN)
        val na2Arr = DoubleArray(maxN)
        var count = 0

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

            val b0: Double
            val b1: Double
            val b2: Double
            val a0: Double
            val a1: Double
            val a2: Double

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
            nb0Arr[count] = b0 * invA0
            nb1Arr[count] = b1 * invA0
            nb2Arr[count] = b2 * invA0
            na1Arr[count] = a1 * invA0
            na2Arr[count] = a2 * invA0
            count++
        }

        return PreparedBiquadTable(count, nb0Arr, nb1Arr, nb2Arr, na1Arr, na2Arr)
    }

    /**
     * Evaluates total magnitude response (dB) at [freqHz] using precomputed biquads and
     * single trig evaluation per frequency (double-angle identity for cos(2w)/sin(2w)).
     */
    fun evaluateMagnitudeResponseDb(
        freqHz: Float,
        prepared: PreparedBiquadTable,
        preampDb: Float,
        fs: Float = 48000f,
    ): Float {
        val count = prepared.count
        if (count == 0) return preampDb

        val w = 2.0 * Math.PI * freqHz / fs
        val cosW = cos(w)
        val sinW = sin(w)
        val cos2W = 2.0 * cosW * cosW - 1.0
        val sin2W = 2.0 * sinW * cosW

        val nb0Arr = prepared.nb0
        val nb1Arr = prepared.nb1
        val nb2Arr = prepared.nb2
        val na1Arr = prepared.na1
        val na2Arr = prepared.na2

        var totalMagSq = 1.0
        for (i in 0 until count) {
            val nb1 = nb1Arr[i]
            val nb2 = nb2Arr[i]
            val na1 = na1Arr[i]
            val na2 = na2Arr[i]

            val nRe = nb0Arr[i] + nb1 * cosW + nb2 * cos2W
            val nIm = -nb1 * sinW - nb2 * sin2W
            val dRe = 1.0 + na1 * cosW + na2 * cos2W
            val dIm = -na1 * sinW - na2 * sin2W

            val denom = (dRe * dRe + dIm * dIm).coerceAtLeast(1e-12)
            totalMagSq *= (nRe * nRe + nIm * nIm) / denom
        }

        return preampDb + (10.0 * log10(totalMagSq.coerceAtLeast(1e-12))).toFloat()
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
        return evaluateMagnitudeResponseDb(freqHz, prepareMagnitudeResponse(bands, fs), preampDb, fs)
    }
}
