package io.github.felipepf.semifusa.utils

import android.content.Context
import android.content.SharedPreferences
import android.os.Environment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import io.github.felipepf.semifusa.AppContextHolder
import io.github.felipepf.semifusa.data.LibraryCache
import io.github.felipepf.semifusa.generated.resources.*
import io.github.felipepf.semifusa.ui.SemifusaTheme
import io.github.felipepf.semifusa.widget.WidgetCoverShape
import io.github.felipepf.semifusa.widget.WidgetTheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.StringResource
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.pathString

enum class AppFont(val nameRes: StringResource, val descRes: StringResource) {
    SPACE_GROTESK(Res.string.font_space_grotesk, Res.string.font_space_grotesk_desc),
    SILKSCREEN(Res.string.font_silkscreen, Res.string.font_silkscreen_desc),
    INTER(Res.string.font_inter, Res.string.font_inter_desc),
    SYSTEM(Res.string.font_system, Res.string.font_system_desc),
}

enum class AlbumCoverStyle {
    STANDARD,
    FULL,
}

enum class LibraryViewMode(
    val labelRes: StringResource,
    val descRes: StringResource,
) {
    GROUPED_LIST(Res.string.library_view_grouped, Res.string.library_view_grouped_desc),
    FLAT_SONGS(Res.string.library_view_songs, Res.string.library_view_songs_desc),
    ALBUM_GRID(Res.string.library_view_albums, Res.string.library_view_albums_desc),
    ARTIST_GRID(Res.string.library_view_artists, Res.string.library_view_artists_desc),
    FOLDER_LIST(Res.string.library_view_folders, Res.string.library_view_folders_desc),
}

enum class ProgressBarStyle(
    val labelRes: StringResource,
    val descRes: StringResource,
) {
    WAVEFORM(Res.string.progress_style_waveform, Res.string.progress_style_waveform_desc),
    SQUIGGLY_WAVE(Res.string.progress_style_squiggly, Res.string.progress_style_squiggly_desc),
    LED_BARS(Res.string.progress_style_led_bars, Res.string.progress_style_led_bars_desc),
    MINIMAL_GLOW(Res.string.progress_style_minimal_glow, Res.string.progress_style_minimal_glow_desc),
    CASSETTE_TAPE(Res.string.progress_style_cassette, Res.string.progress_style_cassette_desc),
    PULSE_DOTS(Res.string.progress_style_pulse_dots, Res.string.progress_style_pulse_dots_desc),
}

enum class HeadsetButtonAction(val labelRes: StringResource) {
    PLAY_PAUSE(Res.string.headset_action_play_pause),
    NEXT_TRACK(Res.string.headset_action_next),
    PREVIOUS_TRACK(Res.string.headset_action_previous),
    RESTART_OR_PREVIOUS(Res.string.headset_action_restart_or_previous),
    SEEK_FORWARD_10S(Res.string.headset_action_seek_forward),
    SEEK_BACKWARD_10S(Res.string.headset_action_seek_backward),
    TOGGLE_SHUFFLE(Res.string.headset_action_toggle_shuffle),
    TOGGLE_REPEAT(Res.string.headset_action_toggle_repeat),
    MUTE_TOGGLE(Res.string.headset_action_mute_toggle),
    NONE(Res.string.headset_action_none),
}

enum class HeadsetDisconnectAction(
    val labelRes: StringResource,
    val descRes: StringResource,
) {
    PAUSE(Res.string.headset_disconnect_pause, Res.string.headset_disconnect_pause_desc),
    PAUSE_AND_REWIND(Res.string.headset_disconnect_pause_rewind, Res.string.headset_disconnect_pause_rewind_desc),
    CONTINUE(Res.string.headset_disconnect_continue, Res.string.headset_disconnect_continue_desc),
    CONTINUE_LOWER_VOLUME(Res.string.headset_disconnect_continue_lower, Res.string.headset_disconnect_continue_lower_desc),
}

enum class HeadsetConnectAction(
    val labelRes: StringResource,
    val descRes: StringResource,
) {
    DO_NOTHING(Res.string.headset_connect_do_nothing, Res.string.headset_connect_do_nothing_desc),
    RESUME_IF_PAUSED_BY_DISCONNECT(Res.string.headset_connect_resume_smart, Res.string.headset_connect_resume_smart_desc),
    ALWAYS_RESUME(Res.string.headset_connect_always_resume, Res.string.headset_connect_always_resume_desc),
}

enum class UpdateCheckFrequency(
    val intervalMs: Long,
    val titleRes: StringResource,
    val descRes: StringResource,
) {
    MANUAL(0L, Res.string.update_freq_manual, Res.string.update_freq_manual_desc),
    WEEKLY(7L * 24L * 60L * 60L * 1000L, Res.string.update_freq_weekly, Res.string.update_freq_weekly_desc),
    MONTHLY(30L * 24L * 60L * 60L * 1000L, Res.string.update_freq_monthly, Res.string.update_freq_monthly_desc),
}

object Preferences {

    private val allContainers = ArrayList<PreferenceContainer<*>>(48)

    private val sharedPrefs: SharedPreferences?
        get() = AppContextHolder.appContext?.getSharedPreferences("semifusa_prefs", Context.MODE_PRIVATE)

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
            SemifusaTheme.UserPreference.entries.singleOrNull {
                it.name.equals(preference, ignoreCase = true)
            } ?: SemifusaTheme.UserPreference.AUTO
        },
        write = { value ->
            sharedPrefs?.edit()?.putString("theme", value.name)?.apply()
        }
    )

    val customBackgroundImagePath = PreferenceContainer(
        read = { sharedPrefs?.getString("custom_bg_image_path", "") ?: "" },
        write = { value ->
            sharedPrefs?.edit()?.putString("custom_bg_image_path", value)?.apply()
        }
    )

    val customBackgroundBlur = PreferenceContainer(
        read = { (sharedPrefs?.getFloat("custom_bg_blur", 0.25f) ?: 0.25f).coerceIn(0f, 1f) },
        write = { value ->
            sharedPrefs?.edit()?.putFloat("custom_bg_blur", value.coerceIn(0f, 1f))?.apply()
        }
    )

    val customBackgroundDim = PreferenceContainer(
        read = { (sharedPrefs?.getFloat("custom_bg_dim", 0.45f) ?: 0.45f).coerceIn(0f, 1f) },
        write = { value ->
            sharedPrefs?.edit()?.putFloat("custom_bg_dim", value.coerceIn(0f, 1f))?.apply()
        }
    )

    val appFont = PreferenceContainer(
        read = {
            val preference = sharedPrefs?.getString("app_font", "") ?: ""
            AppFont.entries.singleOrNull {
                it.name.equals(preference, ignoreCase = true)
            } ?: AppFont.SPACE_GROTESK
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

    val onlineLyricsEnabled = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("online_lyrics_enabled", true) ?: true },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("online_lyrics_enabled", value)?.apply()
        }
    )

    val onlineAlbumInfoEnabled = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("online_album_info_enabled", true) ?: true },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("online_album_info_enabled", value)?.apply()
        }
    )

    val lyricsFocusMode = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("lyrics_focus_mode", false) ?: false },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("lyrics_focus_mode", value)?.apply()
        }
    )

    val coverMusicReaction = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("cover_music_reaction", false) ?: false },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("cover_music_reaction", value)?.apply()
        }
    )

    val hideBottomNavButtons = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("hide_bottom_nav_buttons", false) ?: false },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("hide_bottom_nav_buttons", value)?.apply()
        }
    )

    val libraryArtistSorter = PreferenceContainer(
        read = {
            val saved = sharedPrefs?.getString("library_artist_sorter", null)
            io.github.felipepf.semifusa.data.ArtistSorter.entries.firstOrNull { it.name == saved }
                ?: io.github.felipepf.semifusa.data.ArtistSorter.ALPHABETICAL
        },
        write = { value ->
            sharedPrefs?.edit()?.putString("library_artist_sorter", value.name)?.apply()
        }
    )

    val libraryAlbumSorter = PreferenceContainer(
        read = {
            val saved = sharedPrefs?.getString("library_album_sorter", null)
            io.github.felipepf.semifusa.data.AlbumSorter.entries.firstOrNull { it.name == saved }
                ?: io.github.felipepf.semifusa.data.AlbumSorter.DATE
        },
        write = { value ->
            sharedPrefs?.edit()?.putString("library_album_sorter", value.name)?.apply()
        }
    )

    val librarySongSorter = PreferenceContainer(
        read = {
            val saved = sharedPrefs?.getString("library_song_sorter", null)
            io.github.felipepf.semifusa.data.SongSorter.entries.firstOrNull { it.name == saved }
                ?: io.github.felipepf.semifusa.data.SongSorter.ALPHABETICAL
        },
        write = { value ->
            sharedPrefs?.edit()?.putString("library_song_sorter", value.name)?.apply()
        }
    )

    val librarySongSorterInAlbum = PreferenceContainer(
        read = {
            val saved = sharedPrefs?.getString("library_song_sorter_in_album", null)
            io.github.felipepf.semifusa.data.SongSorter.entries.firstOrNull { it.name == saved }
                ?: io.github.felipepf.semifusa.data.SongSorter.TRACK
        },
        write = { value ->
            sharedPrefs?.edit()?.putString("library_song_sorter_in_album", value.name)?.apply()
        }
    )

    val showTotalDurationInPlayer = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("show_total_duration_in_player", false) ?: false },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("show_total_duration_in_player", value)?.apply()
        }
    )

    val libraryAlbumGridMode = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("library_album_grid_mode", false) ?: false },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("library_album_grid_mode", value)?.apply()
        }
    )

    val libraryViewMode = PreferenceContainer(
        read = {
            val saved = sharedPrefs?.getString("library_view_mode", null)
            if (saved != null) {
                LibraryViewMode.entries.firstOrNull { it.name.equals(saved, ignoreCase = true) }
                    ?: LibraryViewMode.GROUPED_LIST
            } else if (sharedPrefs?.getBoolean("library_album_grid_mode", false) == true) {
                LibraryViewMode.ALBUM_GRID
            } else {
                LibraryViewMode.GROUPED_LIST
            }
        },
        write = { value ->
            sharedPrefs?.edit()
                ?.putString("library_view_mode", value.name)
                ?.putBoolean("library_album_grid_mode", value == LibraryViewMode.ALBUM_GRID)
                ?.apply()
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

    private fun readHeadsetAction(key: String, default: HeadsetButtonAction): HeadsetButtonAction {
        val raw = sharedPrefs?.getString(key, null) ?: return default
        return HeadsetButtonAction.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: default
    }

    val headsetCustomButtonsEnabled = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("headset_custom_buttons_enabled", false) ?: false },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("headset_custom_buttons_enabled", value)?.apply()
        }
    )

    val headsetSingleTapAction = PreferenceContainer(
        read = { readHeadsetAction("headset_single_tap_action", HeadsetButtonAction.PLAY_PAUSE) },
        write = { value ->
            sharedPrefs?.edit()?.putString("headset_single_tap_action", value.name)?.apply()
        }
    )

    val headsetDoubleTapAction = PreferenceContainer(
        read = { readHeadsetAction("headset_double_tap_action", HeadsetButtonAction.NEXT_TRACK) },
        write = { value ->
            sharedPrefs?.edit()?.putString("headset_double_tap_action", value.name)?.apply()
        }
    )

    val headsetTripleTapAction = PreferenceContainer(
        read = { readHeadsetAction("headset_triple_tap_action", HeadsetButtonAction.RESTART_OR_PREVIOUS) },
        write = { value ->
            sharedPrefs?.edit()?.putString("headset_triple_tap_action", value.name)?.apply()
        }
    )

    val headsetNextButtonAction = PreferenceContainer(
        read = { readHeadsetAction("headset_next_button_action", HeadsetButtonAction.NEXT_TRACK) },
        write = { value ->
            sharedPrefs?.edit()?.putString("headset_next_button_action", value.name)?.apply()
        }
    )

    val headsetPrevButtonAction = PreferenceContainer(
        read = { readHeadsetAction("headset_prev_button_action", HeadsetButtonAction.RESTART_OR_PREVIOUS) },
        write = { value ->
            sharedPrefs?.edit()?.putString("headset_prev_button_action", value.name)?.apply()
        }
    )

    val headsetDisconnectAction = PreferenceContainer(
        read = {
            val raw = sharedPrefs?.getString("headset_disconnect_action", null)
            HeadsetDisconnectAction.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                ?: HeadsetDisconnectAction.PAUSE
        },
        write = { value ->
            sharedPrefs?.edit()?.putString("headset_disconnect_action", value.name)?.apply()
        }
    )

    val headsetConnectAction = PreferenceContainer(
        read = {
            val raw = sharedPrefs?.getString("headset_connect_action", null)
            HeadsetConnectAction.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                ?: HeadsetConnectAction.DO_NOTHING
        },
        write = { value ->
            sharedPrefs?.edit()?.putString("headset_connect_action", value.name)?.apply()
        }
    )

    val headsetAutoApplyBluetooth = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("headset_auto_apply_bluetooth", true) ?: true },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("headset_auto_apply_bluetooth", value)?.apply()
        }
    )

    val headsetAutoApplyWired = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("headset_auto_apply_wired", true) ?: true },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("headset_auto_apply_wired", value)?.apply()
        }
    )

    val headsetResumeFadeIn = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("headset_resume_fade_in", true) ?: true },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("headset_resume_fade_in", value)?.apply()
        }
    )

    val headsetSafeVolumeEnabled = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("headset_safe_volume_enabled", false) ?: false },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("headset_safe_volume_enabled", value)?.apply()
        }
    )

    val headsetSafeVolumePercent = PreferenceContainer(
        read = { (sharedPrefs?.getInt("headset_safe_volume_percent", 60) ?: 60).coerceIn(20, 100) },
        write = { value ->
            sharedPrefs?.edit()?.putInt("headset_safe_volume_percent", value.coerceIn(20, 100))?.apply()
        }
    )

    val headsetConnectBubbleEnabled = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("headset_connect_bubble_enabled", true) ?: true },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("headset_connect_bubble_enabled", value)?.apply()
        }
    )

    val progressBarStyle = PreferenceContainer(
        read = {
            val raw = sharedPrefs?.getString("progress_bar_style", null)
            ProgressBarStyle.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                ?: ProgressBarStyle.WAVEFORM
        },
        write = { value ->
            sharedPrefs?.edit()?.putString("progress_bar_style", value.name)?.apply()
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

    val parametricEqActiveAutoEqId = PreferenceContainer(
        read = { sharedPrefs?.getString("parametric_eq_active_autoeq_id", "") ?: "" },
        write = { value ->
            sharedPrefs?.edit()?.putString("parametric_eq_active_autoeq_id", value)?.apply()
        }
    )

    val parametricEqActiveAutoEqName = PreferenceContainer(
        read = { sharedPrefs?.getString("parametric_eq_active_autoeq_name", "") ?: "" },
        write = { value ->
            sharedPrefs?.edit()?.putString("parametric_eq_active_autoeq_name", value)?.apply()
        }
    )

    val parametricEqLastHeadphoneAutoEqId = PreferenceContainer(
        read = { sharedPrefs?.getString("parametric_eq_last_headphone_autoeq_id", "") ?: "" },
        write = { value ->
            sharedPrefs?.edit()?.putString("parametric_eq_last_headphone_autoeq_id", value)?.apply()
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

    val backgroundTrackChangePopup = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("background_track_change_popup", true) ?: true },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("background_track_change_popup", value)?.apply()
        }
    )

    val popupOpacity = PreferenceContainer(
        read = { (sharedPrefs?.getFloat("popup_opacity", 0.92f) ?: 0.92f).coerceIn(0.40f, 1.0f) },
        write = { value ->
            sharedPrefs?.edit()?.putFloat("popup_opacity", value.coerceIn(0.40f, 1.0f))?.apply()
        }
    )

    val popupDurationSec = PreferenceContainer(
        read = { (sharedPrefs?.getInt("popup_duration_sec", 4) ?: 4).coerceIn(2, 10) },
        write = { value ->
            sharedPrefs?.edit()?.putInt("popup_duration_sec", value.coerceIn(2, 10))?.apply()
        }
    )

    val popupTintFromCover = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("popup_tint_from_cover", true) ?: true },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("popup_tint_from_cover", value)?.apply()
        }
    )

    val popupShowCover = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("popup_show_cover", true) ?: true },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("popup_show_cover", value)?.apply()
        }
    )

    val popupShowAlbum = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("popup_show_album", true) ?: true },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("popup_show_album", value)?.apply()
        }
    )

    val popupCornerRadiusDp = PreferenceContainer(
        read = { (sharedPrefs?.getInt("popup_corner_radius_dp", 20) ?: 20).coerceIn(8, 28) },
        write = { value ->
            sharedPrefs?.edit()?.putInt("popup_corner_radius_dp", value.coerceIn(8, 28))?.apply()
        }
    )

    /** 0 = Top, 1 = Bottom */
    val popupPosition = PreferenceContainer(
        read = { (sharedPrefs?.getInt("popup_position", 0) ?: 0).coerceIn(0, 1) },
        write = { value ->
            sharedPrefs?.edit()?.putInt("popup_position", value.coerceIn(0, 1))?.apply()
        }
    )

    val updateCheckFrequency = PreferenceContainer(
        read = {
            val pref = sharedPrefs?.getString("update_check_frequency", "") ?: ""
            UpdateCheckFrequency.entries.firstOrNull { it.name.equals(pref, ignoreCase = true) }
                ?: UpdateCheckFrequency.WEEKLY
        },
        write = { value ->
            sharedPrefs?.edit()?.putString("update_check_frequency", value.name)?.apply()
        }
    )

    val lastUpdateCheckMs = PreferenceContainer(
        read = { sharedPrefs?.getLong("last_update_check_ms", 0L) ?: 0L },
        write = { value ->
            sharedPrefs?.edit()?.putLong("last_update_check_ms", value)?.apply()
        }
    )

    val flexAudioLabMode = PreferenceContainer(
        read = { sharedPrefs?.getString("flex_audio_lab_mode", "SPECTROGRAM") ?: "SPECTROGRAM" },
        write = { value ->
            sharedPrefs?.edit()?.putString("flex_audio_lab_mode", value)?.apply()
        }
    )

    val libraryPlayingTitleHighlight = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("library_playing_title_highlight", true) ?: true },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("library_playing_title_highlight", value)?.apply()
        }
    )

    val libraryPlayingVinylDisc = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("library_playing_vinyl_disc", true) ?: true },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("library_playing_vinyl_disc", value)?.apply()
        }
    )

    val onboardingCompleted = PreferenceContainer(
        read = { sharedPrefs?.getBoolean("onboarding_completed", false) ?: false },
        write = { value ->
            sharedPrefs?.edit()?.putBoolean("onboarding_completed", value)?.apply()
        }
    )

    val userName = PreferenceContainer(
        read = { sharedPrefs?.getString("user_name", "") ?: "" },
        write = { value ->
            sharedPrefs?.edit()?.putString("user_name", value.trim())?.apply()
        }
    )

    fun requestLibraryRescan() {
        LibraryCache.invalidate()
        libraryFolder.sendSignal()
    }

    fun reloadAllFromDisk() {
        for (container in allContainers) {
            container.reloadFromDisk()
        }
    }

    class PreferenceContainer<T>(
        val read: () -> T,
        val write: (T) -> Unit,
    ) {
        init {
            allContainers.add(this)
        }
        private class Box<T>(val wrapped: T)

        private val composeState by lazy(LazyThreadSafetyMode.PUBLICATION) { mutableStateOf(read()) }
        private val currentValueBoxed by lazy(LazyThreadSafetyMode.PUBLICATION) { MutableStateFlow(Box(composeState.value)) }
        private val currentValue by lazy(LazyThreadSafetyMode.PUBLICATION) { currentValueBoxed.map { it.wrapped } }

        val flow: Flow<T>
            get() = currentValue

        val state: State<T>
            @Composable
            get() = composeState

        fun reloadFromDisk() {
            val diskValue = read()
            if (diskValue != composeState.value) {
                composeState.value = diskValue
                currentValueBoxed.value = Box(diskValue)
            }
        }

        fun sendSignal() {
            currentValueBoxed.value = Box(composeState.value)
        }

        fun get(): T {
            return composeState.value
        }

        fun set(value: T) {
            if (value == composeState.value) return
            write(value)
            composeState.value = value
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
