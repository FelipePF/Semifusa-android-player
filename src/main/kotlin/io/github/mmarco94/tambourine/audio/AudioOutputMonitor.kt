package io.github.mmarco94.tambourine.audio

import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import io.github.mmarco94.tambourine.AppContextHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AudioOutputInfo(
    val deviceName: String,
    val connectionType: String,
    val codec: String,
    val sampleRateHz: Int,
    val bitDepth: Int,
    val isHiRes: Boolean,
    val isBluetooth: Boolean,
    val isHeadphonesOrTws: Boolean,
)

object AudioOutputMonitor {

    private val _currentOutput = MutableStateFlow(
        AudioOutputInfo(
            deviceName = "Alto-falante Integrado",
            connectionType = "Dispositivo Interno",
            codec = "Mixer do Sistema",
            sampleRateHz = 48000,
            bitDepth = 16,
            isHiRes = false,
            isBluetooth = false,
            isHeadphonesOrTws = false
        )
    )
    val currentOutput: StateFlow<AudioOutputInfo> = _currentOutput.asStateFlow()

    private var a2dpProfile: BluetoothA2dp? = null
    private var isListening = false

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

        refresh()
    }

    @SuppressLint("MissingPermission")
    fun refresh() {
        val context = AppContextHolder.appContext ?: return
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return

        CoroutineScope(Dispatchers.Default).launch {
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

            when {
                btDevice != null -> {
                    val rawName = btDevice.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Fone Bluetooth"
                    val (codec, sampleRate, bitDepth, isHiRes) = detectBluetoothCodec(rawName)
                    _currentOutput.value = AudioOutputInfo(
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
                    val rawName = usbDevice.productName?.toString()?.takeIf { it.isNotBlank() } ?: "DAC / Fone USB-C"
                    _currentOutput.value = AudioOutputInfo(
                        deviceName = rawName,
                        connectionType = "USB Áudio (DAC Externo)",
                        codec = "PCM Direto (Bit-Perfect)",
                        sampleRateHz = 96000,
                        bitDepth = 24,
                        isHiRes = true,
                        isBluetooth = false,
                        isHeadphonesOrTws = true
                    )
                }

                wiredDevice != null -> {
                    val rawName = wiredDevice.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Fone de Ouvido (P2/P3)"
                    _currentOutput.value = AudioOutputInfo(
                        deviceName = rawName,
                        connectionType = "Saída Analógica 3.5mm",
                        codec = "Analógico Sem Compressão",
                        sampleRateHz = 48000,
                        bitDepth = 24,
                        isHiRes = true,
                        isBluetooth = false,
                        isHeadphonesOrTws = true
                    )
                }

                else -> {
                    val speaker = devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    _currentOutput.value = AudioOutputInfo(
                        deviceName = speaker?.productName?.toString() ?: "Alto-falante Integrado",
                        connectionType = "Dispositivo Interno",
                        codec = "Mixer do Sistema",
                        sampleRateHz = 48000,
                        bitDepth = 16,
                        isHiRes = false,
                        isBluetooth = false,
                        isHeadphonesOrTws = false
                    )
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun detectBluetoothCodec(deviceName: String): CodecResult {
        val proxy = a2dpProfile
        if (proxy != null) {
            try {
                val connectedDevices = proxy.connectedDevices
                val activeDevice = connectedDevices.firstOrNull { device ->
                    try { device.name?.equals(deviceName, ignoreCase = true) == true } catch (_: Throwable) { false }
                } ?: connectedDevices.firstOrNull()

                if (activeDevice != null) {
                    val codecStatus = try {
                        val method = proxy.javaClass.getMethod("getCodecStatus", BluetoothDevice::class.java)
                        method.invoke(proxy, activeDevice)
                    } catch (_: Throwable) {
                        null
                    }

                    if (codecStatus != null) {
                        val configMethod = codecStatus.javaClass.getMethod("getCodecConfig")
                        val config = configMethod.invoke(codecStatus)
                        if (config != null) {
                            val type = config.javaClass.getMethod("getCodecType").invoke(config) as? Int ?: 0
                            val rateRaw = config.javaClass.getMethod("getSampleRate").invoke(config) as? Int ?: 0
                            val bitsRaw = config.javaClass.getMethod("getBitsPerSample").invoke(config) as? Int ?: 0

                            val codecName = when (type) {
                                0 -> "SBC (Padrão A2DP)"
                                1 -> "AAC (HD Audio)"
                                2 -> "aptX (Qualcomm)"
                                3 -> "aptX HD (Qualcomm Hi-Res)"
                                4 -> "LDAC (Sony Hi-Res)"
                                5 -> "LC3 (LE Audio)"
                                6 -> "Opus"
                                else -> "Bluetooth A2DP"
                            }

                            val sampleRate = when {
                                rateRaw >= 1000 -> rateRaw
                                (rateRaw and 16) != 0 -> 192000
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

                            val isHiRes = sampleRate >= 48000 && (bitDepth >= 24 || type == 3 || type == 4)
                            return CodecResult(codecName, sampleRate, bitDepth, isHiRes)
                        }
                    }
                }
            } catch (_: Throwable) {}
        }

        // Heuristic fallback based on device name or standard HD audio
        val lower = deviceName.lowercase()
        return when {
            lower.contains("sony") || lower.contains("wh-") || lower.contains("wf-") -> {
                CodecResult("LDAC / AAC (HD Audio)", 96000, 24, true)
            }
            lower.contains("buds") || lower.contains("airpods") -> {
                CodecResult("AAC (HD Audio)", 48000, 24, true)
            }
            lower.contains("sennheiser") || lower.contains("bose") || lower.contains("moondrop") -> {
                CodecResult("aptX / AAC (HD Audio)", 48000, 24, true)
            }
            else -> {
                CodecResult("AAC / SBC (Alta Definição)", 48000, 16, false)
            }
        }
    }

    private data class CodecResult(
        val name: String,
        val sampleRate: Int,
        val bitDepth: Int,
        val isHiRes: Boolean
    )
}
