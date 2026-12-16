package io.github.felipepf.semifusa.audio

import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Parcelable
import androidx.core.content.ContextCompat
import io.github.felipepf.semifusa.AppContextHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import io.github.felipepf.semifusa.generated.resources.*
import org.jetbrains.compose.resources.StringResource

data class AudioOutputInfo(
    val deviceName: String = "",
    val deviceNameRes: StringResource? = null,
    val connectionType: String = "",
    val connectionTypeRes: StringResource? = null,
    val codec: String = "",
    val codecRes: StringResource? = null,
    val sampleRateHz: Int,
    val bitDepth: Int,
    val isHiRes: Boolean,
    val isBluetooth: Boolean,
    val isHeadphonesOrTws: Boolean,
)

sealed interface HeadsetConnectionEvent {
    data class Connected(val isBluetooth: Boolean, val deviceName: String) : HeadsetConnectionEvent
    data class Disconnected(val wasBluetooth: Boolean) : HeadsetConnectionEvent
}

object AudioOutputMonitor {

    private val monitorScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _currentOutput = MutableStateFlow(
        AudioOutputInfo(
            deviceNameRes = Res.string.device_builtin_speaker,
            connectionTypeRes = Res.string.connection_internal_device,
            codecRes = Res.string.codec_system_mixer,
            sampleRateHz = 48000,
            bitDepth = 16,
            isHiRes = false,
            isBluetooth = false,
            isHeadphonesOrTws = false
        )
    )
    val currentOutput: StateFlow<AudioOutputInfo> = _currentOutput.asStateFlow()

    private val _connectionEvents = MutableSharedFlow<HeadsetConnectionEvent>(extraBufferCapacity = 8)
    val connectionEvents: SharedFlow<HeadsetConnectionEvent> = _connectionEvents.asSharedFlow()

    private val transitionLock = Any()
    @Volatile
    private var hasCompletedInitialScan = false
    @Volatile
    private var lastKnownIsHeadset = false
    @Volatile
    private var lastKnownIsBluetooth = false

    fun lastKnownWasBluetooth(): Boolean = lastKnownIsBluetooth
    fun lastKnownWasHeadset(): Boolean = lastKnownIsHeadset

    private var a2dpProfile: BluetoothA2dp? = null
    private var isListening = false
    private var cachedCodecResult: CodecResult? = null

    // Cached reflection Method references to avoid repetitive method table lookups
    private var getActiveDeviceMethod: java.lang.reflect.Method? = null
    private var getCodecStatusMethod: java.lang.reflect.Method? = null
    private var getCodecConfigMethod: java.lang.reflect.Method? = null
    private var getCodecTypeMethod: java.lang.reflect.Method? = null
    private var getSampleRateMethod: java.lang.reflect.Method? = null
    private var getBitsPerSampleMethod: java.lang.reflect.Method? = null
    private var getCodecNameMethod: java.lang.reflect.Method? = null

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == "android.bluetooth.a2dp.profile.action.CODEC_CONFIG_CHANGED") {
                try {
                    @Suppress("DEPRECATION")
                    val codecStatus = intent.getParcelableExtra<Parcelable>("android.bluetooth.extra.CODEC_STATUS")
                    if (codecStatus != null) {
                        val configMethod = getCodecConfigMethod ?: codecStatus.javaClass.getMethod("getCodecConfig").also { getCodecConfigMethod = it }
                        val result = parseCodecConfig(configMethod.invoke(codecStatus))
                        if (result != null) {
                            cachedCodecResult = result
                        }
                    }
                } catch (_: Throwable) {}
            }
            refresh()
        }
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile == BluetoothProfile.A2DP) {
                a2dpProfile = proxy as? BluetoothA2dp
                refresh()
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile == BluetoothProfile.A2DP) {
                a2dpProfile = null
                cachedCodecResult = null
                refresh()
            }
        }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refresh()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refresh()
        }
    }

    fun start() {
        if (isListening) return
        val context = AppContextHolder.appContext ?: return
        isListening = true

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        audioManager?.registerAudioDeviceCallback(audioDeviceCallback, null)

        try {
            val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = btManager?.adapter ?: BluetoothAdapter.getDefaultAdapter()
            adapter?.getProfileProxy(context, profileListener, BluetoothProfile.A2DP)
        } catch (_: Throwable) {}

        try {
            val filter = IntentFilter().apply {
                addAction("android.bluetooth.a2dp.profile.action.CODEC_CONFIG_CHANGED")
                addAction("android.bluetooth.a2dp.profile.action.ACTIVE_DEVICE_CHANGED")
                addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
                addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            }
            ContextCompat.registerReceiver(
                context,
                bluetoothReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
        } catch (_: Throwable) {}

        refresh()
    }

    @SuppressLint("MissingPermission")
    fun refresh() {
        val context = AppContextHolder.appContext ?: return
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return

        monitorScope.launch {
            val devices = try {
                audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            } catch (_: Throwable) {
                emptyArray()
            }

            // Priority: Bluetooth A2DP/LE > USB-C DAC/Headset > Wired 3.5mm Headset > Speaker
            val btDevice = devices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
            }

            val usbDevice = devices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE
            }

            val wiredDevice = devices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
            }

            val newInfo = when {
                btDevice != null -> {
                    val rawName = btDevice.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Fone Bluetooth"
                    val (codec, sampleRate, bitDepth, isHiRes) = detectBluetoothCodec(rawName)
                    AudioOutputInfo(
                        deviceName = rawName,
                        connectionType = "Bluetooth A2DP / TWS",
                        codec = codec,
                        sampleRateHz = sampleRate,
                        bitDepth = bitDepth,
                        isHiRes = isHiRes,
                        isBluetooth = true,
                        isHeadphonesOrTws = true
                    )
                }

                usbDevice != null -> {
                    cachedCodecResult = null
                    val rawName = usbDevice.productName?.toString()?.takeIf { it.isNotBlank() }
                    AudioOutputInfo(
                        deviceName = rawName ?: "",
                        deviceNameRes = if (rawName == null) Res.string.device_usb_dac else null,
                        connectionTypeRes = Res.string.connection_usb_audio,
                        codecRes = Res.string.codec_pcm_direct,
                        sampleRateHz = 96000,
                        bitDepth = 24,
                        isHiRes = true,
                        isBluetooth = false,
                        isHeadphonesOrTws = true
                    )
                }

                wiredDevice != null -> {
                    cachedCodecResult = null
                    val rawName = wiredDevice.productName?.toString()?.takeIf { it.isNotBlank() }
                    AudioOutputInfo(
                        deviceName = rawName ?: "",
                        deviceNameRes = if (rawName == null) Res.string.device_wired_headphones else null,
                        connectionTypeRes = Res.string.connection_analog_35mm,
                        codecRes = Res.string.codec_analog_uncompressed,
                        sampleRateHz = 48000,
                        bitDepth = 24,
                        isHiRes = true,
                        isBluetooth = false,
                        isHeadphonesOrTws = true
                    )
                }

                else -> {
                    cachedCodecResult = null
                    val speaker = devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    val speakerName = speaker?.productName?.toString()?.takeIf { it.isNotBlank() }
                    AudioOutputInfo(
                        deviceName = speakerName ?: "",
                        deviceNameRes = if (speakerName == null) Res.string.device_builtin_speaker else null,
                        connectionTypeRes = Res.string.connection_internal_device,
                        codecRes = Res.string.codec_system_mixer,
                        sampleRateHz = 48000,
                        bitDepth = 16,
                        isHiRes = false,
                        isBluetooth = false,
                        isHeadphonesOrTws = false
                    )
                }
            }

            _currentOutput.value = newInfo

            val event: HeadsetConnectionEvent? = synchronized(transitionLock) {
                val wasHeadset = lastKnownIsHeadset
                val wasBt = lastKnownIsBluetooth
                val isNowHeadset = newInfo.isHeadphonesOrTws
                val isNowBt = newInfo.isBluetooth

                lastKnownIsHeadset = isNowHeadset
                lastKnownIsBluetooth = isNowBt

                if (!hasCompletedInitialScan) {
                    hasCompletedInitialScan = true
                    null
                } else if (!wasHeadset && isNowHeadset) {
                    HeadsetConnectionEvent.Connected(
                        isBluetooth = isNowBt,
                        deviceName = newInfo.deviceName,
                    )
                } else if (wasHeadset && !isNowHeadset) {
                    HeadsetConnectionEvent.Disconnected(wasBluetooth = wasBt)
                } else {
                    null
                }
            }
            if (event != null) {
                _connectionEvents.tryEmit(event)
            }
        }
    }

    private fun parseCodecConfig(config: Any?): CodecResult? {
        if (config == null) return null
        return try {
            val typeMethod = getCodecTypeMethod ?: config.javaClass.getMethod("getCodecType").also { getCodecTypeMethod = it }
            val rateMethod = getSampleRateMethod ?: config.javaClass.getMethod("getSampleRate").also { getSampleRateMethod = it }
            val bitsMethod = getBitsPerSampleMethod ?: config.javaClass.getMethod("getBitsPerSample").also { getBitsPerSampleMethod = it }

            val type = typeMethod.invoke(config) as? Int ?: 0
            val rateRaw = rateMethod.invoke(config) as? Int ?: 0
            val bitsRaw = bitsMethod.invoke(config) as? Int ?: 0
            val nameRaw = try {
                val nameMethod = getCodecNameMethod ?: config.javaClass.getMethod("getCodecName").also { getCodecNameMethod = it }
                nameMethod.invoke(config) as? String
            } catch (_: Throwable) {
                null
            }

            val codecName = when (type) {
                0 -> "SBC"
                1 -> "AAC"
                2 -> "aptX"
                3 -> "aptX HD"
                4 -> "LDAC"
                5 -> "LC3 (LE Audio)"
                6 -> "Opus"
                else -> nameRaw?.takeIf { it.isNotBlank() } ?: "Bluetooth A2DP"
            }

            val sampleRate = when {
                rateRaw >= 1000 -> rateRaw
                (rateRaw and 32) != 0 -> 192000
                (rateRaw and 16) != 0 -> 176400
                (rateRaw and 8) != 0 -> 96000
                (rateRaw and 4) != 0 -> 88200
                (rateRaw and 2) != 0 -> 48000
                (rateRaw and 1) != 0 -> 44100
                else -> 48000
            }

            val bitDepth = when {
                bitsRaw in 8..32 -> bitsRaw
                (bitsRaw and 4) != 0 -> 32
                (bitsRaw and 2) != 0 -> 24
                (bitsRaw and 1) != 0 -> 16
                else -> 16
            }

            // Real Hi-Res audio is LDAC, aptX HD, or >= 96kHz, or >= 48kHz with 24-bit PCM (excluding standard lossy SBC/AAC)
            val isHiRes = (type == 3 || type == 4) || (sampleRate >= 96000) || (sampleRate >= 48000 && bitDepth >= 24 && type != 0 && type != 1)
            CodecResult(codecName, sampleRate, bitDepth, isHiRes)
        } catch (_: Throwable) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun detectBluetoothCodec(deviceName: String): CodecResult {
        val proxy = a2dpProfile
        if (proxy != null) {
            try {
                val activeDevice: BluetoothDevice? = try {
                    val method = getActiveDeviceMethod ?: proxy.javaClass.getMethod("getActiveDevice").also { getActiveDeviceMethod = it }
                    method.invoke(proxy) as? BluetoothDevice
                } catch (_: Throwable) {
                    null
                } ?: try {
                    proxy.connectedDevices.firstOrNull { device ->
                        try { device.name?.equals(deviceName, ignoreCase = true) == true } catch (_: Throwable) { false }
                    } ?: proxy.connectedDevices.firstOrNull()
                } catch (_: Throwable) {
                    null
                }

                if (activeDevice != null) {
                    val codecStatus = try {
                        val method = getCodecStatusMethod ?: proxy.javaClass.getMethod("getCodecStatus", BluetoothDevice::class.java).also { getCodecStatusMethod = it }
                        method.invoke(proxy, activeDevice)
                    } catch (_: Throwable) {
                        null
                    }

                    if (codecStatus != null) {
                        val configMethod = getCodecConfigMethod ?: codecStatus.javaClass.getMethod("getCodecConfig").also { getCodecConfigMethod = it }
                        val result = parseCodecConfig(configMethod.invoke(codecStatus))
                        if (result != null) {
                            cachedCodecResult = result
                            return result
                        }
                    }
                }
            } catch (_: Throwable) {}
        }

        // Broadcast cached result if available
        cachedCodecResult?.let { return it }

        // Neutral standard fallback: never guess aptX or LDAC based on brand names
        return CodecResult("Bluetooth A2DP", 48000, 16, false)
    }

    private data class CodecResult(
        val name: String,
        val sampleRate: Int,
        val bitDepth: Int,
        val isHiRes: Boolean
    )
}
