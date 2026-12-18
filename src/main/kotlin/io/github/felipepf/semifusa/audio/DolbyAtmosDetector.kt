package io.github.felipepf.semifusa.audio

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.media.AudioManager
import android.media.Spatializer
import android.media.audiofx.AudioEffect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID

@Immutable
data class SystemSpatialStatus(
    val isSupported: Boolean,
    val hasDolbyHardware: Boolean,
    val hasNativeSpatializer: Boolean,
    /**
     * true  = System Dolby Atmos / Spatializer is confirmed ON
     * false = System Dolby Atmos / Spatializer is confirmed OFF
     * null  = Hardware supported, but OEM does not expose live ON/OFF state to apps
     */
    val isSystemActive: Boolean?,
)

object DolbyAtmosDetector {

    private val KNOWN_DOLBY_UUIDS: Set<UUID> = setOf(
        UUID.fromString("9d4921da-8225-4f29-aefa-39537a04bcaa"), // Dolby DAX / Atmos DS2 (Samsung, Moto, Xiaomi, OnePlus)
        UUID.fromString("46d279d9-9be7-453d-9d7c-ef937f675587"), // Dolby Atmos DAX3 / DS1
        UUID.fromString("3783c334-d3a0-4d13-874f-0032e5fb80e2"), // Dolby Mobile / Atmos legacy
        UUID.fromString("ec7178ec-e5e1-4432-a3f4-4657e6795210"), // Dolby Atmos AudioEffect type
    )

    private val SYSTEM_DOLBY_INT_KEYS = arrayOf(
        "dolby_atmos",             // Samsung One UI
        "sound_alive_dolby_atmos", // Samsung SoundAlive
        "dax_on",                  // Motorola / Lenovo / Qualcomm DAX
        "dolby_enable",            // Xiaomi / MIUI / HyperOS
        "dolby_enabled",           // Generic OEM
    )

    private val GLOBAL_DOLBY_INT_KEYS = arrayOf(
        "dolby_atmos",
        "dolby_enabled",
        "dax_on",
    )

    private val detectorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // AudioEffect hardware descriptors are static per device boot; cache once per process
    private val hasDolbyHardwareCached: Boolean by lazy(LazyThreadSafetyMode.PUBLICATION) {
        hasDolbyAudioEffect()
    }

    fun detect(context: Context): SystemSpatialStatus {
        val hasDolbyHardware = hasDolbyHardwareCached
        val (hasNativeSpatializer, nativeSpatializerActive) = queryNativeSpatializer(context)
        val oemDolbyActive = queryOemDolbyActive(context)

        val isSupported = hasDolbyHardware || hasNativeSpatializer

        val isSystemActive: Boolean? = when {
            !isSupported -> false
            oemDolbyActive == true || nativeSpatializerActive == true -> true
            oemDolbyActive == false && (nativeSpatializerActive == null || nativeSpatializerActive == false) -> false
            nativeSpatializerActive == false && oemDolbyActive == null -> false
            else -> null
        }

        return SystemSpatialStatus(
            isSupported = isSupported,
            hasDolbyHardware = hasDolbyHardware,
            hasNativeSpatializer = hasNativeSpatializer,
            isSystemActive = isSystemActive,
        )
    }

    private fun hasDolbyAudioEffect(): Boolean {
        return try {
            val effects = AudioEffect.queryEffects() ?: return false
            effects.any { descriptor ->
                descriptor.uuid in KNOWN_DOLBY_UUIDS ||
                    descriptor.type in KNOWN_DOLBY_UUIDS ||
                    descriptor.name?.contains("dolby", ignoreCase = true) == true ||
                    descriptor.name?.contains("atmos", ignoreCase = true) == true ||
                    descriptor.implementor?.contains("dolby", ignoreCase = true) == true
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun queryNativeSpatializer(context: Context): Pair<Boolean, Boolean?> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S_V2) {
            return false to null
        }
        return try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return false to null
            val spatializer = audioManager.spatializer
            val supported = spatializer.immersiveAudioLevel != Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE
            if (!supported) {
                false to null
            } else {
                val active = spatializer.isEnabled && spatializer.isAvailable
                true to active
            }
        } catch (_: Throwable) {
            false to null
        }
    }

    private fun queryOemDolbyActive(context: Context): Boolean? {
        val resolver = context.contentResolver
        var sawExplicitOff = false

        for (key in SYSTEM_DOLBY_INT_KEYS) {
            try {
                val value = Settings.System.getInt(resolver, key, -1)
                if (value > 0) return true
                if (value == 0) sawExplicitOff = true
            } catch (_: Throwable) {
            }
        }

        for (key in GLOBAL_DOLBY_INT_KEYS) {
            try {
                val value = Settings.Global.getInt(resolver, key, -1)
                if (value > 0) return true
                if (value == 0) sawExplicitOff = true
            } catch (_: Throwable) {
            }
        }

        return if (sawExplicitOff) false else null
    }

    /**
     * Observes system Dolby Atmos / Spatializer state changes in real time (including Quick Settings toggles).
     * Returns an unsubscribe callback to be invoked on dispose.
     */
    fun observeChanges(context: Context, onChanged: (SystemSpatialStatus) -> Unit): () -> Unit {
        val mainHandler = Handler(Looper.getMainLooper())
        val appCtx = context.applicationContext
        val resolver = appCtx.contentResolver
        val notifyUpdate = {
            detectorScope.launch {
                val latest = detect(appCtx)
                mainHandler.post {
                    onChanged(latest)
                }
            }
            Unit
        }

        val contentObserver = object : ContentObserver(mainHandler) {
            override fun onChange(selfChange: Boolean) {
                notifyUpdate()
            }
        }

        var registeredContentObserver = false
        try {
            for (key in SYSTEM_DOLBY_INT_KEYS) {
                resolver.registerContentObserver(Settings.System.getUriFor(key), false, contentObserver)
            }
            for (key in GLOBAL_DOLBY_INT_KEYS) {
                resolver.registerContentObserver(Settings.Global.getUriFor(key), false, contentObserver)
            }
            registeredContentObserver = true
        } catch (_: Throwable) {
        }

        var unregisterSpatializer: (() -> Unit)? = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2) {
            try {
                val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                val spatializer = audioManager?.spatializer
                if (spatializer != null) {
                    val listener = object : Spatializer.OnSpatializerStateChangedListener {
                        override fun onSpatializerEnabledChanged(spat: Spatializer, enabled: Boolean) {
                            notifyUpdate()
                        }

                        override fun onSpatializerAvailableChanged(spat: Spatializer, available: Boolean) {
                            notifyUpdate()
                        }
                    }
                    spatializer.addOnSpatializerStateChangedListener(context.mainExecutor, listener)
                    unregisterSpatializer = {
                        try {
                            spatializer.removeOnSpatializerStateChangedListener(listener)
                        } catch (_: Throwable) {
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }

        return {
            if (registeredContentObserver) {
                try {
                    resolver.unregisterContentObserver(contentObserver)
                } catch (_: Throwable) {
                }
            }
            unregisterSpatializer?.invoke()
        }
    }

    fun openSystemDolbyPanel(context: Context, audioSessionId: Int) {
        val addNewTask = context !is Activity

        val effectIntent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
            putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            if (audioSessionId > 0) {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
            }
            if (addNewTask) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        try {
            if (effectIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(effectIntent)
                return
            }
        } catch (_: Throwable) {
        }

        try {
            val soundIntent = Intent(Settings.ACTION_SOUND_SETTINGS).apply {
                if (addNewTask) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(soundIntent)
        } catch (_: Throwable) {
        }
    }
}
