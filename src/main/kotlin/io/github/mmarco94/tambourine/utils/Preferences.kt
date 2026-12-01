package io.github.mmarco94.tambourine.utils

import android.content.Context
import android.content.SharedPreferences
import android.os.Environment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import io.github.mmarco94.tambourine.AppContextHolder
import io.github.mmarco94.tambourine.data.LibraryCache
import io.github.mmarco94.tambourine.generated.resources.*
import io.github.mmarco94.tambourine.ui.TambourineTheme
import io.github.mmarco94.tambourine.widget.WidgetCoverShape
import io.github.mmarco94.tambourine.widget.WidgetTheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.StringResource
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.pathString

enum class AppFont(val nameRes: StringResource, val descRes: StringResource) {
    SYSTEM(Res.string.font_system, Res.string.font_system_desc),
    INTER(Res.string.font_inter, Res.string.font_inter_desc),
}

enum class AlbumCoverStyle {
    STANDARD,
    FULL,
}

object Preferences {

    private val sharedPrefs: SharedPreferences?
        get() = AppContextHolder.appContext?.getSharedPreferences("tambourine_prefs", Context.MODE_PRIVATE)

    private fun defaultMusicDir(): String {
        return try {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC).absolutePath
        } catch (_: Throwable) {
            "/storage/emulated/0/Music"
        }
    }

    val libraryFolder = PreferenceContainer(
        read = { Paths.get(sharedPrefs?.getString("library_folder", null) ?: defaultMusicDir()) },
        write = { value ->
            sharedPrefs?.edit()?.putString("library_folder", value.pathString)?.apply()
        }
    )

    val scanDeviceMusic = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("scan_device_music", true) ?: true },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("scan_device_music", value)?.apply()
        }
    )

    val extraPaths = PreferenceContainer<Set<Path>>(
        read = {
            sharedPrefs?.getStringSet("extra_paths", emptySet())
                ?.map { Paths.get(it) }
                ?.toSet()
                .orEmpty()
        },
        write = { value ->
            sharedPrefs?.edit()?.putStringSet("extra_paths", value.map { it.pathString }.toSet())?.apply()
        }
    )

    val useSystemDecorations = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("system_decorations", true) ?: true },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("system_decorations", value)?.apply()
        }
    )

    val fontScale = PreferenceContainer(
        read = { (sharedPrefs?.getFloat("font_scale", 1f) ?: 1f).coerceAtLeast(0.1f) },
        write = { value ->
            sharedPrefs?.edit()?.putFloat("font_scale", value)?.apply()
        }
    )

    val theme = PreferenceContainer(
        read = {
            val preference = sharedPrefs?.getString("theme", "") ?: ""
            TambourineTheme.UserPreference.entries.singleOrNull {
                it.name.equals(preference, ignoreCase = true)
            } ?: TambourineTheme.UserPreference.AUTO
        },
        write = { value ->
            sharedPrefs?.edit()?.putString("theme", value.name)?.apply()
        }
    )

    val appFont = PreferenceContainer(
        read = {
            val preference = sharedPrefs?.getString("app_font", "") ?: ""
            AppFont.entries.singleOrNull {
                it.name.equals(preference, ignoreCase = true)
            } ?: AppFont.SYSTEM
        },
        write = { value ->
            sharedPrefs?.edit()?.putString("app_font", value.name)?.apply()
        }
    )

    val showAudioSpecs = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("show_audio_specs", true) ?: true },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("show_audio_specs", value)?.apply()
        }
    )

    val realWaveform = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("real_waveform", false) ?: false },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("real_waveform", value)?.apply()
        }
    )

    val appLanguage = PreferenceContainer(
        read = { sharedPrefs?.getString("app_language", "") ?: "" },
        write = { value ->
            sharedPrefs?.edit()?.putString("app_language", value)?.apply()
        }
    )

    val albumCoverStyle = PreferenceContainer(
        read = {
            val pref = sharedPrefs?.getString("album_cover_style", "") ?: ""
            AlbumCoverStyle.entries.singleOrNull {
                it.name.equals(pref, ignoreCase = true)
            } ?: AlbumCoverStyle.STANDARD
        },
        write = { value ->
            sharedPrefs?.edit()?.putString("album_cover_style", value.name)?.apply()
        }
    )

    val monoAudio = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("mono_audio", false) ?: false },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("mono_audio", value)?.apply()
        }
    )

    val showTrackNumber = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("show_track_number", true) ?: true },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("show_track_number", value)?.apply()
        }
    )

    val showTrackDuration = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("show_track_duration", true) ?: true },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("show_track_duration", value)?.apply()
        }
    )

    val trackGapEnabled = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("track_gap_enabled", false) ?: false },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("track_gap_enabled", value)?.apply()
        }
    )

    val trackGapSeconds = PreferenceContainer(
        read = { (sharedPrefs?.getInt("track_gap_seconds", 2) ?: 2).coerceIn(1, 15) },
        write = { value ->
            sharedPrefs?.edit()?.putInt("track_gap_seconds", value.coerceIn(1, 15))?.apply()
        }
    )

    val trackTransitionEnabled = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("track_transition_enabled", false) ?: false },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("track_transition_enabled", value)?.apply()
        }
    )

    val trackTransitionSeconds = PreferenceContainer(
        read = { (sharedPrefs?.getInt("track_transition_seconds", 2) ?: 2).coerceIn(1, 5) },
        write = { value ->
            sharedPrefs?.edit()?.putInt("track_transition_seconds", value.coerceIn(1, 5))?.apply()
        }
    )

    val libraryAlbumGridMode = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("library_album_grid_mode", false) ?: false },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("library_album_grid_mode", value)?.apply()
        }
    )

    val spatialAudioEnabled = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("spatial_audio_enabled", false) ?: false },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("spatial_audio_enabled", value)?.apply()
        }
    )

    val spatialAudioMode = PreferenceContainer(
        read = { sharedPrefs?.getInt("spatial_audio_mode", 0) ?: 0 },
        write = { value ->
            sharedPrefs?.edit()?.putInt("spatial_audio_mode", value)?.apply()
        }
    )

    val spatialAudioStrength = PreferenceContainer(
        read = { sharedPrefs?.getFloat("spatial_audio_strength", 0.75f) ?: 0.75f },
        write = { value ->
            sharedPrefs?.edit()?.putFloat("spatial_audio_strength", value.coerceIn(0.1f, 1.0f))?.apply()
        }
    )

    val parametricEqEnabled = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("parametric_eq_enabled", false) ?: false },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("parametric_eq_enabled", value)?.apply()
        }
    )

    val parametricEqPreamp = PreferenceContainer(
        read = { sharedPrefs?.getFloat("parametric_eq_preamp", 0.0f) ?: 0.0f },
        write = { value ->
            sharedPrefs?.edit()?.putFloat("parametric_eq_preamp", value.coerceIn(-15.0f, 15.0f))?.apply()
        }
    )

    val parametricEqPreset = PreferenceContainer(
        read = { sharedPrefs?.getInt("parametric_eq_preset", 0) ?: 0 },
        write = { value ->
            sharedPrefs?.edit()?.putInt("parametric_eq_preset", value)?.apply()
        }
    )

    val parametricEqBands = PreferenceContainer(
        read = { sharedPrefs?.getString("parametric_eq_bands", "") ?: "" },
        write = { value ->
            sharedPrefs?.edit()?.putString("parametric_eq_bands", value)?.apply()
        }
    )

    val widgetTheme = PreferenceContainer(
        read = {
            val pref = sharedPrefs?.getString("widget_theme", "") ?: ""
            WidgetTheme.entries.firstOrNull { it.name.equals(pref, ignoreCase = true) } ?: WidgetTheme.TRANSLUCENT
        },
        write = { value ->
            sharedPrefs?.edit()?.putString("widget_theme", value.name)?.apply()
        }
    )

    val widgetShowCover = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("widget_show_cover", true) ?: true },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("widget_show_cover", value)?.apply()
        }
    )

    val widgetCoverShape = PreferenceContainer(
        read = {
            val pref = sharedPrefs?.getString("widget_cover_shape", "") ?: ""
            WidgetCoverShape.entries.firstOrNull { it.name.equals(pref, ignoreCase = true) } ?: WidgetCoverShape.ROUNDED
        },
        write = { value ->
            sharedPrefs?.edit()?.putString("widget_cover_shape", value.name)?.apply()
        }
    )

    val widgetShowFormat = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("widget_show_format", true) ?: true },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("widget_show_format", value)?.apply()
        }
    )

    val widgetShowNavButtons = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("widget_show_nav_buttons", true) ?: true },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("widget_show_nav_buttons", value)?.apply()
        }
    )

    fun requestLibraryRescan() {
        LibraryCache.invalidate()
        libraryFolder.sendSignal()
    }

    class PreferenceContainer<T>(
        val read: () -> T,
        val write: (T) -> Unit,
    ) {
        private class Box<T>(val wrapped: T)

        private val currentValueBoxed by lazy { MutableStateFlow(Box(read())) }
        private val currentValue by lazy { currentValueBoxed.map { it.wrapped } }

        val flow: Flow<T>
            get() = currentValue

        val state: State<T>
            @OptIn(ExperimentalCoroutinesApi::class)
            @Composable
            get() {
                return currentValue.collectAsState(initial = currentValueBoxed.value.wrapped)
            }

        fun reloadFromDisk() {
            val diskValue = read()
            if (diskValue != currentValueBoxed.value.wrapped) {
                currentValueBoxed.value = Box(diskValue)
            }
        }

        fun sendSignal() {
            currentValueBoxed.value = Box(currentValueBoxed.value.wrapped)
        }

        fun get(): T {
            return currentValueBoxed.value.wrapped
        }

        fun set(value: T) {
            write(value)
            currentValueBoxed.value = Box(value)
        }
    }
}

@Composable
fun Scaled(content: @Composable () -> Unit) {
    val fontScale = Preferences.fontScale.state.value
    androidx.compose.runtime.CompositionLocalProvider(
        LocalDensity provides Density(
            LocalDensity.current.density,
            LocalDensity.current.fontScale * fontScale
        )
    ) {
        content()
    }
}
