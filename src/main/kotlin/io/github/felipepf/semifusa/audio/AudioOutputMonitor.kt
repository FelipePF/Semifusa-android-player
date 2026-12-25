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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import io.github.felipepf.semifusa.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import java.util.concurrent.ConcurrentHashMap

data class AudioOutputInfo(
    val deviceName: String = "",
    val deviceNameRes: StringResource? = null,
    val deviceKey: String = "",
    val connectionType: String = "",
    val connectionTypeRes: StringResource? = null,
    val codec: String = "",
    val codecRes: StringResource? = null,
    val sampleRateHz: Int,
    val bitDepth: Int,
    val isHiRes: Boolean,
    val isBluetooth: Boolean,
    val isHeadphonesOrTws: Boolean,
    val isUsb: Boolean = false,
    val batteryLevel: Int? = null,
    val leftBattery: Int? = null,
    val rightBattery: Int? = null,
    val caseBattery: Int? = null,
) {
    val hasIndividualBattery: Boolean
        get() = leftBattery != null || rightBattery != null

    val hasAnyBattery: Boolean
        get() = batteryLevel != null || leftBattery != null || rightBattery != null || caseBattery != null
}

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

    private val _initialScanCompleted = MutableStateFlow(false)
    val initialScanCompleted: StateFlow<Boolean> = _initialScanCompleted.asStateFlow()

    private val transitionLock = Any()
    @Volatile
    private var hasCompletedInitialScan = false
    @Volatile
    private var lastKnownIsHeadset = false
    @Volatile
    private var lastKnownIsBluetooth = false
    @Volatile
    private var lastKnownDeviceSignature = ""

    fun lastKnownWasBluetooth(): Boolean = lastKnownIsBluetooth
    fun lastKnownWasHeadset(): Boolean = lastKnownIsHeadset

    private var a2dpProfile: BluetoothA2dp? = null
    private var isListening = false
    @Volatile
    private var cachedCodecResult: CodecResult? = null
    private val broadcastBatteryByAddress = ConcurrentHashMap<String, Int>()
    private val refreshLock = Any()
    private var refreshJob: Job? = null

    // Cached reflection Method references to avoid repetitive method table lookups
    @Volatile private var getActiveDeviceMethod: java.lang.reflect.Method? = null
    @Volatile private var getCodecStatusMethod: java.lang.reflect.Method? = null
    @Volatile private var getCodecConfigMethod: java.lang.reflect.Method? = null
    @Volatile private var getCodecTypeMethod: java.lang.reflect.Method? = null
    @Volatile private var getSampleRateMethod: java.lang.reflect.Method? = null
    @Volatile private var getBitsPerSampleMethod: java.lang.reflect.Method? = null
    @Volatile private var getCodecNameMethod: java.lang.reflect.Method? = null
    @Volatile private var getBatteryLevelMethod: java.lang.reflect.Method? = null
    @Volatile private var getMetadataMethod: java.lang.reflect.Method? = null

    private const val ACTION_BATTERY_LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
    private const val EXTRA_BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"
    private const val METADATA_UNTETHERED_LEFT_BATTERY = 10
    private const val METADATA_UNTETHERED_RIGHT_BATTERY = 11
    private const val METADATA_UNTETHERED_CASE_BATTERY = 12

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == "android.bluetooth.a2dp.profile.action.CODEC_CONFIG_CHANGED") {
                @Suppress("DEPRECATION")
                val codecStatus = try {
                    intent.getParcelableExtra<Parcelable>("android.bluetooth.extra.CODEC_STATUS")
                } catch (_: Throwable) {
                    null
                }
                if (codecStatus != null) {
                    monitorScope.launch {
                        try {
                            val configMethod = getCodecConfigMethod
                                ?: codecStatus.javaClass.getMethod("getCodecConfig").also { getCodecConfigMethod = it }
                            val result = parseCodecConfig(configMethod.invoke(codecStatus))
                            if (result != null) {
                                cachedCodecResult = result
                            }
                        } catch (_: Throwable) {
                        }
                        refresh()
                    }
                    return
                }
            } else if (action == ACTION_BATTERY_LEVEL_CHANGED) {
                try {
                    @Suppress("DEPRECATION")
                    val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                    val level = intent.getIntExtra(EXTRA_BATTERY_LEVEL, -1)
                    val addr = device?.address
                    if (!addr.isNullOrBlank()) {
                        if (level in 0..100) {
                            broadcastBatteryByAddress[addr] = level
                        } else {
                            broadcastBatteryByAddress.remove(addr)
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
                addAction(ACTION_BATTERY_LEVEL_CHANGED)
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

        synchronized(refreshLock) {
            refreshJob?.cancel()
            refreshJob = monitorScope.launch {
                // Coalesce burst of simultaneous BT/AudioDevice callbacks into 1 clean scan
                delay(60L)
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
                    val btAddress = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        btDevice.address?.takeIf { it.isNotBlank() }
                    } else {
                        null
                    }
                    val activeBtDevice = resolveActiveBluetoothDevice(context, rawName, btAddress)
                    val (codec, sampleRate, bitDepth, isHiRes) = detectBluetoothCodec(activeBtDevice, rawName)
                    val battery = detectBluetoothBattery(activeBtDevice, btAddress)
                    val resolvedAddr = (try { activeBtDevice?.address } catch (_: Throwable) { null } ?: btAddress)
                        ?.trim()
                        ?.uppercase()
                        ?.takeIf { it.isNotBlank() && it != "00:00:00:00:00:00" && it != "02:00:00:00:00:00" }
                    val btKey = if (resolvedAddr != null) {
                        "bt:$resolvedAddr"
                    } else {
                        "bt_name:${rawName.trim().lowercase()}"
                    }
                    AudioOutputInfo(
                        deviceName = rawName,
                        deviceKey = btKey,
                        connectionType = if (btDevice.type == AudioDeviceInfo.TYPE_BLE_HEADSET || btDevice.type == AudioDeviceInfo.TYPE_BLE_SPEAKER) {
                            "Bluetooth LE Audio / TWS"
                        } else {
                            "Bluetooth A2DP / TWS"
                        },
                        codec = codec,
                        sampleRateHz = sampleRate,
                        bitDepth = bitDepth,
                        isHiRes = isHiRes,
                        isBluetooth = true,
                        isHeadphonesOrTws = true,
                        isUsb = false,
                        batteryLevel = battery.total,
                        leftBattery = battery.left,
                        rightBattery = battery.right,
                        caseBattery = battery.case,
                    )
                }

                usbDevice != null -> {
                    cachedCodecResult = null
                    val rawName = usbDevice.productName?.toString()?.takeIf { it.isNotBlank() }
                    val usbKey = "usb:${rawName?.trim()?.lowercase() ?: "default"}"
                    AudioOutputInfo(
                        deviceName = rawName ?: "",
                        deviceNameRes = if (rawName == null) Res.string.device_usb_dac else null,
                        deviceKey = usbKey,
                        connectionTypeRes = Res.string.connection_usb_audio,
                        codecRes = Res.string.codec_pcm_direct,
                        sampleRateHz = 96000,
                        bitDepth = 24,
                        isHiRes = true,
                        isBluetooth = false,
                        isHeadphonesOrTws = true,
                        isUsb = true,
                    )
                }

                wiredDevice != null -> {
                    cachedCodecResult = null
                    val rawName = wiredDevice.productName?.toString()?.takeIf { it.isNotBlank() }
                    AudioOutputInfo(
                        deviceName = rawName ?: "",
                        deviceNameRes = if (rawName == null) Res.string.device_wired_headphones else null,
                        deviceKey = "wired:3.5mm",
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
                val prevSignature = lastKnownDeviceSignature
                val isNowHeadset = newInfo.isHeadphonesOrTws
                val isNowBt = newInfo.isBluetooth
                val newSignature = if (isNowHeadset) {
                    "${isNowBt}|${newInfo.isUsb}|${newInfo.deviceName}|${newInfo.deviceNameRes ?: 0}"
                } else {
                    ""
                }

                lastKnownIsHeadset = isNowHeadset
                lastKnownIsBluetooth = isNowBt
                lastKnownDeviceSignature = newSignature

                if (!hasCompletedInitialScan) {
                    hasCompletedInitialScan = true
                    _initialScanCompleted.value = true
                    null
                } else if ((!wasHeadset && isNowHeadset) || (wasHeadset && isNowHeadset && newSignature != prevSignature)) {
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
                if (event is HeadsetConnectionEvent.Connected && event.isBluetooth) {
                    // Follow-up refresh after A2DP codec negotiation & HFP/Fast-Pair battery sync settle
                    monitorScope.launch {
                        delay(750L)
                        refresh()
                    }
                }
            }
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
    private fun resolveActiveBluetoothDevice(
        context: Context,
        deviceName: String,
        address: String?,
    ): BluetoothDevice? {
        val proxy = a2dpProfile
        if (proxy != null) {
            val fromProxy: BluetoothDevice? = try {
                val method = getActiveDeviceMethod ?: proxy.javaClass.getMethod("getActiveDevice").also { getActiveDeviceMethod = it }
                method.invoke(proxy) as? BluetoothDevice
            } catch (_: Throwable) {
                null
            } ?: try {
                val connected = proxy.connectedDevices
                (if (!address.isNullOrBlank()) {
                    connected.firstOrNull { it.address.equals(address, ignoreCase = true) }
                } else null)
                    ?: connected.firstOrNull { device ->
                        try { device.name?.equals(deviceName, ignoreCase = true) == true } catch (_: Throwable) { false }
                    }
                    ?: connected.firstOrNull()
            } catch (_: Throwable) {
                null
            }
            if (fromProxy != null) return fromProxy
        }

        // Fallback via BluetoothAdapter (works for LE Audio / LC3 or before A2DP proxy binds)
        return try {
            val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = btManager?.adapter ?: BluetoothAdapter.getDefaultAdapter() ?: return null
            if (!address.isNullOrBlank() && BluetoothAdapter.checkBluetoothAddress(address)) {
                adapter.getRemoteDevice(address)
            } else {
                adapter.bondedDevices?.firstOrNull { device ->
                    try { device.name?.equals(deviceName, ignoreCase = true) == true } catch (_: Throwable) { false }
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun detectBluetoothCodec(activeDevice: BluetoothDevice?, deviceName: String): CodecResult {
        val proxy = a2dpProfile
        if (proxy != null && activeDevice != null) {
            try {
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
            } catch (_: Throwable) {}
        }

        // Broadcast cached result if available
        cachedCodecResult?.let { return it }

        // Neutral standard fallback: never guess aptX or LDAC based on brand names
        return CodecResult("Bluetooth A2DP", 48000, 16, false)
    }

    @SuppressLint("MissingPermission")
    private fun detectBluetoothBattery(device: BluetoothDevice?, fallbackAddress: String?): BatteryResult {
        val addr = try { device?.address } catch (_: Throwable) { null } ?: fallbackAddress
        var total: Int? = null
        var left: Int? = null
        var right: Int? = null
        var caseLevel: Int? = null

        if (device != null) {
            total = try {
                val method = getBatteryLevelMethod ?: BluetoothDevice::class.java
                    .getMethod("getBatteryLevel")
                    .also { getBatteryLevelMethod = it }
                val raw = method.invoke(device) as? Int ?: -1
                if (raw in 0..100) raw else null
            } catch (_: Throwable) {
                null
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                left = readBatteryMetadata(device, METADATA_UNTETHERED_LEFT_BATTERY)
                right = readBatteryMetadata(device, METADATA_UNTETHERED_RIGHT_BATTERY)
                caseLevel = readBatteryMetadata(device, METADATA_UNTETHERED_CASE_BATTERY)
            }
        }

        if (total == null && !addr.isNullOrBlank()) {
            total = broadcastBatteryByAddress[addr]?.takeIf { it in 0..100 }
        }
        if (total == null && left != null && right != null) {
            total = minOf(left, right)
        }

        return BatteryResult(
            total = total,
            left = left,
            right = right,
            case = caseLevel,
        )
    }

    private fun readBatteryMetadata(device: BluetoothDevice, key: Int): Int? {
        return try {
            val method = getMetadataMethod ?: BluetoothDevice::class.java
                .getMethod("getMetadata", Int::class.javaPrimitiveType)
                .also { getMetadataMethod = it }
            val bytes = method.invoke(device, key) as? ByteArray ?: return null
            val parsed = String(bytes, Charsets.UTF_8).trim().toIntOrNull()
            if (parsed != null && parsed in 0..100) parsed else null
        } catch (_: Throwable) {
            null
        }
    }

    private data class BatteryResult(
        val total: Int?,
        val left: Int?,
        val right: Int?,
        val case: Int?,
    )

    private data class CodecResult(
        val name: String,
        val sampleRate: Int,
        val bitDepth: Int,
        val isHiRes: Boolean
    )
}
