package io.github.felipepf.semifusa.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.felipepf.semifusa.R
import io.github.felipepf.semifusa.audio.AudioOutputMonitor
import io.github.felipepf.semifusa.audio.DolbyAtmosDetector
import io.github.felipepf.semifusa.audio.PlayerController
import io.github.felipepf.semifusa.audio.SpatialAudioMode
import io.github.felipepf.semifusa.audio.WaveformPreloader
import io.github.felipepf.semifusa.data.LibraryCache
import io.github.felipepf.semifusa.data.ListeningStatsManager
import io.github.felipepf.semifusa.generated.resources.*
import io.github.felipepf.semifusa.utils.AlbumCoverStyle
import io.github.felipepf.semifusa.utils.AppFont
import io.github.felipepf.semifusa.utils.AppUpdateManager
import io.github.felipepf.semifusa.utils.BackupManager
import io.github.felipepf.semifusa.utils.BackupPreview
import io.github.felipepf.semifusa.utils.HeadsetButtonAction
import io.github.felipepf.semifusa.utils.HeadsetConnectAction
import io.github.felipepf.semifusa.utils.HeadsetDisconnectAction
import io.github.felipepf.semifusa.utils.InvalidBackupException
import io.github.felipepf.semifusa.utils.Preferences
import io.github.felipepf.semifusa.utils.ProgressBarStyle
import io.github.felipepf.semifusa.utils.UpdateCheckFrequency
import io.github.felipepf.semifusa.utils.UpdateCheckState
import io.github.felipepf.semifusa.utils.importCustomBackgroundImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import java.io.File
import java.nio.file.Path
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import kotlin.math.roundToInt

enum class SettingsSection {
    MAIN,
    APPEARANCE,
    AUDIO,
    IN_EAR_TWS,
    EQUALIZER,
    WIDGETS,
    LIBRARY,
    LANGUAGE,
    ABOUT,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSettingsWindow(close: () -> Unit) {
    var currentSection by remember { mutableStateOf(SettingsSection.MAIN) }

    val scanDeviceMusic by Preferences.scanDeviceMusic.state
    val libraryFolder by Preferences.libraryFolder.state
    val fontScale by Preferences.fontScale.state
    val theme by Preferences.theme.state
    val hideBottomNavButtons by Preferences.hideBottomNavButtons.state
    val customBgPath by Preferences.customBackgroundImagePath.state
    val customBgBlur by Preferences.customBackgroundBlur.state
    val customBgDim by Preferences.customBackgroundDim.state
    val showAudioSpecs by Preferences.showAudioSpecs.state
    val realWaveform by Preferences.realWaveform.state
    val appLanguage by Preferences.appLanguage.state
    val albumCoverStyle by Preferences.albumCoverStyle.state
    val monoAudio by Preferences.monoAudio.state
    val appFont by Preferences.appFont.state
    val showTrackNumber by Preferences.showTrackNumber.state
    val showTrackDuration by Preferences.showTrackDuration.state
    val trackGapEnabled by Preferences.trackGapEnabled.state
    val trackGapSeconds by Preferences.trackGapSeconds.state
    val trackTransitionEnabled by Preferences.trackTransitionEnabled.state
    val trackTransitionSeconds by Preferences.trackTransitionSeconds.state
    val onlineLyricsEnabled by Preferences.onlineLyricsEnabled.state
    val onlineAlbumInfoEnabled by Preferences.onlineAlbumInfoEnabled.state
    val lyricsFocusMode by Preferences.lyricsFocusMode.state
    val coverMusicReaction by Preferences.coverMusicReaction.state
    val showTotalDurationInPlayer by Preferences.showTotalDurationInPlayer.state
    val libraryPlayingTitleHighlight by Preferences.libraryPlayingTitleHighlight.state
    val libraryPlayingVinylDisc by Preferences.libraryPlayingVinylDisc.state
    val spatialAudioEnabled by Preferences.spatialAudioEnabled.state
    val spatialAudioMode by Preferences.spatialAudioMode.state
    val spatialAudioStrength by Preferences.spatialAudioStrength.state
    val headsetCustomButtonsEnabled by Preferences.headsetCustomButtonsEnabled.state
    val headsetSingleTapAction by Preferences.headsetSingleTapAction.state
    val headsetDoubleTapAction by Preferences.headsetDoubleTapAction.state
    val headsetTripleTapAction by Preferences.headsetTripleTapAction.state
    val headsetNextButtonAction by Preferences.headsetNextButtonAction.state
    val headsetPrevButtonAction by Preferences.headsetPrevButtonAction.state
    val headsetDisconnectAction by Preferences.headsetDisconnectAction.state
    val headsetConnectAction by Preferences.headsetConnectAction.state
    val headsetAutoApplyBluetooth by Preferences.headsetAutoApplyBluetooth.state
    val headsetAutoApplyWired by Preferences.headsetAutoApplyWired.state
    val headsetResumeFadeIn by Preferences.headsetResumeFadeIn.state
    val headsetSafeVolumeEnabled by Preferences.headsetSafeVolumeEnabled.state
    val headsetSafeVolumePercent by Preferences.headsetSafeVolumePercent.state
    val headsetConnectBubbleEnabled by Preferences.headsetConnectBubbleEnabled.state
    val progressBarStyle by Preferences.progressBarStyle.state
    val audioOutputInfo by AudioOutputMonitor.currentOutput.collectAsState()
    val preloadProgress by WaveformPreloader.progress.collectAsState()
    val updateCheckFrequency by Preferences.updateCheckFrequency.state
    val lastUpdateCheckMs by Preferences.lastUpdateCheckMs.state
    val updateCheckState by AppUpdateManager.state.collectAsState()

    val context = LocalContext.current
    val cs = rememberCoroutineScope()
    val installedVersion = remember(context) { AppUpdateManager.getInstalledVersionName(context) }

    var pendingManualUpdateCheck by remember { mutableStateOf(false) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        if (pendingManualUpdateCheck) {
            pendingManualUpdateCheck = false
            cs.launch { AppUpdateManager.checkForUpdates(context, isManual = true) }
        }
    }

    fun requestNotificationPermissionIfNeeded(runManualCheckAfter: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingManualUpdateCheck = runManualCheckAfter
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (runManualCheckAfter) {
            cs.launch { AppUpdateManager.checkForUpdates(context, isManual = true) }
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            cs.launch(Dispatchers.IO) {
                val resolvedPath = resolveTreeUriToPath(treeUri)
                if (resolvedPath != null) {
                    Preferences.scanDeviceMusic.set(false)
                    LibraryCache.invalidate()
                    Preferences.libraryFolder.set(resolvedPath)
                    Preferences.requestLibraryRescan()
                } else {
                    val docTree = DocumentFile.fromTreeUri(context, treeUri)
                    if (docTree != null) {
                        val importDir = File(context.filesDir, "imported_music/${docTree.name ?: "folder"}")
                        importDir.mkdirs()
                        copyDocumentTree(context, docTree, importDir)
                        Preferences.scanDeviceMusic.set(false)
                        LibraryCache.invalidate()
                        Preferences.libraryFolder.set(importDir.toPath())
                        Preferences.requestLibraryRescan()
                    }
                }
            }
        }
    }

    val audioFilesPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            cs.launch(Dispatchers.IO) {
                val importDir = File(context.filesDir, "imported_music/picked")
                importDir.mkdirs()
                val newPaths = mutableSetOf<Path>()
                for (uri in uris) {
                    val doc = DocumentFile.fromSingleUri(context, uri)
                    val fileName = doc?.name ?: "track_${uri.hashCode()}.mp3"
                    val target = File(importDir, fileName)
                    try {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            target.outputStream().use { output ->
                                input.copyTo(output)
                            }
                        }
                        newPaths.add(target.toPath())
                    } catch (_: Exception) {
                    }
                }
                if (newPaths.isNotEmpty()) {
                    LibraryCache.invalidate()
                    Preferences.extraPaths.set(Preferences.extraPaths.get() + newPaths)
                    Preferences.requestLibraryRescan()
                }
            }
        }
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        AudioOutputMonitor.refresh()
    }

    val customBgPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            cs.launch(Dispatchers.IO) {
                val savedPath = importCustomBackgroundImage(context, uri)
                if (savedPath != null) {
                    withContext(Dispatchers.Main) {
                        Preferences.customBackgroundImagePath.set(savedPath)
                        Preferences.theme.set(SemifusaTheme.UserPreference.CUSTOM_IMAGE)
                    }
                }
            }
        }
    }

    BackHandler(enabled = true) {
        if (currentSection != SettingsSection.MAIN) {
            currentSection = SettingsSection.MAIN
        } else {
            close()
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (currentSection) {
                            SettingsSection.MAIN -> stringResource(Res.string.settings)
                            SettingsSection.APPEARANCE -> stringResource(Res.string.settings_appearance)
                            SettingsSection.AUDIO -> stringResource(Res.string.settings_audio)
                            SettingsSection.IN_EAR_TWS -> stringResource(Res.string.settings_in_ear_tws)
                            SettingsSection.EQUALIZER -> stringResource(Res.string.settings_parametric_eq)
                            SettingsSection.WIDGETS -> stringResource(Res.string.settings_widgets)
                            SettingsSection.LIBRARY -> stringResource(Res.string.main_menu_library)
                            SettingsSection.LANGUAGE -> stringResource(Res.string.settings_language)
                            SettingsSection.ABOUT -> stringResource(Res.string.settings_about)
                        }
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                ),
                navigationIcon = {
                    IconButton(onClick = {
                        if (currentSection != SettingsSection.MAIN) {
                            currentSection = SettingsSection.MAIN
                        } else {
                            close()
                        }
                    }) {
                        Icon(
                            Icons.AutoMirrored.Default.ArrowBack,
                            contentDescription = stringResource(Res.string.action_close)
                        )
                    }
                }
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Surface(
            Modifier.fillMaxSize().padding(innerPadding),
            color = MaterialTheme.colorScheme.background
        ) {
            AnimatedContent(
                targetState = currentSection,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    if (targetState != SettingsSection.MAIN) {
                        (slideInHorizontally { it } + fadeIn()).togetherWith(
                            slideOutHorizontally { -it / 3 } + fadeOut()
                        )
                    } else {
                        (slideInHorizontally { -it / 3 } + fadeIn()).togetherWith(
                            slideOutHorizontally { it } + fadeOut()
                        )
                    }
                },
                label = "SettingsSectionTransition"
            ) { section ->
                when (section) {
                    SettingsSection.MAIN -> {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .padding(bottom = 32.dp)
                                .navigationBarsPadding(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SettingsCategoryItem(
                                title = stringResource(Res.string.settings_appearance),
                                description = stringResource(Res.string.settings_appearance_desc),
                                icon = TerminalIcons.Palette,
                                accent = MaterialTheme.colorScheme.primary,
                                onClick = { currentSection = SettingsSection.APPEARANCE }
                            )

                            SettingsCategoryItem(
                                title = stringResource(Res.string.settings_audio),
                                description = stringResource(Res.string.settings_audio_desc),
                                icon = TerminalIcons.AudioLab,
                                accent = MaterialTheme.colorScheme.secondary,
                                onClick = { currentSection = SettingsSection.AUDIO }
                            )

                            SettingsCategoryItem(
                                title = stringResource(Res.string.settings_in_ear_tws),
                                description = stringResource(Res.string.settings_in_ear_tws_desc),
                                icon = TerminalIcons.Headphones,
                                accent = MaterialTheme.colorScheme.tertiary,
                                onClick = { currentSection = SettingsSection.IN_EAR_TWS }
                            )

                            SettingsCategoryItem(
                                title = stringResource(Res.string.settings_parametric_eq),
                                description = stringResource(Res.string.settings_peq_tab_desc),
                                icon = TerminalIcons.Tune,
                                accent = MaterialTheme.colorScheme.primary,
                                onClick = { currentSection = SettingsSection.EQUALIZER }
                            )

                            SettingsCategoryItem(
                                title = stringResource(Res.string.settings_widgets),
                                description = stringResource(Res.string.settings_widgets_desc),
                                icon = TerminalIcons.Widgets,
                                accent = MaterialTheme.colorScheme.secondary,
                                onClick = { currentSection = SettingsSection.WIDGETS }
                            )

                            SettingsCategoryItem(
                                title = stringResource(Res.string.main_menu_library),
                                description = stringResource(Res.string.settings_library_desc),
                                icon = TerminalIcons.Library,
                                accent = MaterialTheme.colorScheme.tertiary,
                                onClick = { currentSection = SettingsSection.LIBRARY }
                            )

                            SettingsCategoryItem(
                                title = stringResource(Res.string.settings_language),
                                description = getLanguageDisplayName(appLanguage),
                                icon = TerminalIcons.Globe,
                                accent = MaterialTheme.colorScheme.primary,
                                onClick = { currentSection = SettingsSection.LANGUAGE }
                            )

                            SettingsCategoryItem(
                                title = stringResource(Res.string.settings_about),
                                description = stringResource(Res.string.settings_about_desc),
                                icon = TerminalIcons.Info,
                                accent = MaterialTheme.colorScheme.secondary,
                                onClick = { currentSection = SettingsSection.ABOUT }
                            )

                            Spacer(Modifier.height(16.dp))
                        }
                        }

                        SettingsSection.APPEARANCE -> {
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(bottom = 32.dp)
                                    .navigationBarsPadding()
                            ) {
                                SectionHeader(stringResource(Res.string.theme))

                                val themes = listOf(
                                    SemifusaTheme.UserPreference.AUTO to (Res.string.theme_auto to Res.string.theme_auto_desc),
                                    SemifusaTheme.UserPreference.LIGHT to (Res.string.theme_light to Res.string.theme_light_desc),
                                    SemifusaTheme.UserPreference.DARK to (Res.string.theme_dark to Res.string.theme_dark_desc),
                                    SemifusaTheme.UserPreference.AMOLED to (Res.string.theme_amoled to Res.string.theme_amoled_desc),
                                    SemifusaTheme.UserPreference.WINE to (Res.string.theme_wine to Res.string.theme_wine_desc),
                                    SemifusaTheme.UserPreference.CHRISTMAS to (Res.string.theme_christmas to Res.string.theme_christmas_desc),
                                    SemifusaTheme.UserPreference.CUSTOM_IMAGE to (Res.string.theme_custom_image to Res.string.theme_custom_image_desc),
                                )
                                var themeExpanded by remember { mutableStateOf(false) }
                                val currentThemeNameRes = themes.firstOrNull { it.first == theme }?.second?.first ?: Res.string.theme_auto

                                ExpandableSettingsCard(
                                    title = stringResource(Res.string.theme),
                                    currentValue = stringResource(currentThemeNameRes),
                                    icon = Icons.Default.Palette,
                                    expanded = themeExpanded,
                                    onToggle = { themeExpanded = !themeExpanded },
                                ) {
                                    for ((pref, labels) in themes) {
                                        val (nameRes, descRes) = labels
                                        val isSelected = theme == pref
                                        val onSelectTheme: () -> Unit = {
                                            Preferences.theme.set(pref)
                                            if (pref == SemifusaTheme.UserPreference.CUSTOM_IMAGE && customBgPath.isBlank()) {
                                                customBgPickerLauncher.launch("image/*")
                                            }
                                            themeExpanded = false
                                        }
                                        Surface(
                                            onClick = onSelectTheme,
                                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.30f) else Color.Transparent,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    ) {
                                                        Text(
                                                            text = stringResource(nameRes),
                                                            style = MaterialTheme.typography.titleSmall.copy(
                                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                            ),
                                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                        )
                                                        if (pref == SemifusaTheme.UserPreference.CHRISTMAS) {
                                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                                Box(Modifier.size(9.dp).background(Color(0xFF1E5C45), CircleShape))
                                                                Box(Modifier.size(9.dp).background(Color(0xFFD93848), CircleShape))
                                                                Box(Modifier.size(9.dp).background(Color(0xFFF4C86A), CircleShape))
                                                            }
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.height(2.dp))
                                                    Text(
                                                        text = stringResource(descRes),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                RadioButton(
                                                    selected = isSelected,
                                                    onClick = onSelectTheme
                                                )
                                            }
                                        }
                                    }
                                }

                                AnimatedVisibility(
                                    visible = theme == SemifusaTheme.UserPreference.CUSTOM_IMAGE,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut(),
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(132.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(MaterialTheme.colorScheme.surface)
                                                    .clickable { customBgPickerLauncher.launch("image/*") },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (customBgPath.isNotBlank()) {
                                                    CustomBackgroundImage(
                                                        path = customBgPath,
                                                        blurFraction = customBgBlur,
                                                        dimFraction = customBgDim,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                    Column(
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.Center,
                                                    ) {
                                                        Text(
                                                            text = stringResource(Res.string.app_name),
                                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                                            color = Color.White,
                                                        )
                                                        Text(
                                                            text = "${stringResource(Res.string.custom_bg_blur)} ${(customBgBlur * 100f).roundToInt()}% • ${stringResource(Res.string.custom_bg_darken)} ${(customBgDim * 100f).roundToInt()}%",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = Color.White.copy(alpha = 0.85f),
                                                        )
                                                    }
                                                } else {
                                                    Column(
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Image,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(30.dp),
                                                        )
                                                        Text(
                                                            text = stringResource(Res.string.custom_bg_no_image),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    }
                                                }
                                            }

                                            FilledTonalButton(
                                                onClick = { customBgPickerLauncher.launch("image/*") },
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.PhotoLibrary,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    text = stringResource(
                                                        if (customBgPath.isBlank()) Res.string.custom_bg_choose_image
                                                        else Res.string.custom_bg_change_image
                                                    )
                                                )
                                            }

                                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.BlurOn,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                        Text(
                                                            text = stringResource(Res.string.custom_bg_blur),
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                        )
                                                    }
                                                    Text(
                                                        text = "${(customBgBlur * 100f).roundToInt()}%",
                                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                        color = MaterialTheme.colorScheme.primary,
                                                    )
                                                }
                                                Slider(
                                                    value = customBgBlur,
                                                    onValueChange = { Preferences.customBackgroundBlur.set(it) },
                                                    valueRange = 0f..1f,
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                            }

                                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Brightness6,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                        Text(
                                                            text = stringResource(Res.string.custom_bg_darken),
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                        )
                                                    }
                                                    Text(
                                                        text = "${(customBgDim * 100f).roundToInt()}%",
                                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                        color = MaterialTheme.colorScheme.primary,
                                                    )
                                                }
                                                Slider(
                                                    value = customBgDim,
                                                    onValueChange = { Preferences.customBackgroundDim.set(it) },
                                                    valueRange = 0f..1f,
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                                SectionHeader(stringResource(Res.string.album_cover_style))

                                val coverStyles = listOf(
                                    AlbumCoverStyle.STANDARD to (Res.string.album_cover_standard to Res.string.album_cover_standard_desc),
                                    AlbumCoverStyle.FULL to (Res.string.album_cover_full to Res.string.album_cover_full_desc),
                                )

                                for ((style, labels) in coverStyles) {
                                    val (nameRes, descRes) = labels
                                    val isSelected = albumCoverStyle == style
                                    Surface(
                                        onClick = { Preferences.albumCoverStyle.set(style) },
                                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f) else Color.Transparent,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = stringResource(nameRes),
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = stringResource(descRes),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            RadioButton(
                                                selected = isSelected,
                                                onClick = { Preferences.albumCoverStyle.set(style) }
                                            )
                                        }
                                    }
                                }

                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                                SectionHeader(stringResource(Res.string.font_size))

                                PreferenceItem(
                                    title = stringResource(Res.string.font_size),
                                    value = NumberFormat.getPercentInstance().format(fontScale),
                                    leadingContent = { Icon(Icons.Default.ZoomIn, contentDescription = null) },
                                ) {
                                    Slider(
                                        value = fontScale,
                                        onValueChange = {
                                            val rounded = (it * 10).roundToInt() / 10f
                                            Preferences.fontScale.set(rounded)
                                        },
                                        steps = 14,
                                        valueRange = 0.5f..2f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = LocalContentColor.current,
                                            activeTrackColor = LocalContentColor.current,
                                            inactiveTickColor = LocalContentColor.current,
                                        ),
                                    )
                                }

                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                                var fontExpanded by remember { mutableStateOf(false) }
                                ExpandableSettingsCard(
                                    title = stringResource(Res.string.settings_font_family),
                                    currentValue = stringResource(appFont.nameRes),
                                    icon = Icons.Default.TextFields,
                                    expanded = fontExpanded,
                                    onToggle = { fontExpanded = !fontExpanded },
                                    currentValueFontFamily = appFont.toFontFamily(),
                                ) {
                                    for (fontOption in AppFont.entries) {
                                        val isSelected = appFont == fontOption
                                        Surface(
                                            onClick = {
                                                Preferences.appFont.set(fontOption)
                                                fontExpanded = false
                                            },
                                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.30f) else Color.Transparent,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = stringResource(fontOption.nameRes),
                                                        style = MaterialTheme.typography.titleSmall.copy(
                                                            fontFamily = fontOption.toFontFamily(),
                                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                        ),
                                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Spacer(modifier = Modifier.height(2.dp))
                                                    Text(
                                                        text = stringResource(fontOption.descRes),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                RadioButton(
                                                    selected = isSelected,
                                                    onClick = {
                                                        Preferences.appFont.set(fontOption)
                                                        fontExpanded = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                                PreferenceItem(
                                    title = stringResource(Res.string.settings_lyrics_focus),
                                    value = stringResource(if (lyricsFocusMode) Res.string.yes else Res.string.no),
                                    description = stringResource(Res.string.settings_lyrics_focus_desc),
                                    modifier = Modifier.clickable { Preferences.lyricsFocusMode.set(!lyricsFocusMode) },
                                    leadingContent = { Icon(Icons.Default.Lyrics, contentDescription = null) },
                                    tailingContent = {
                                        Switch(
                                            checked = lyricsFocusMode,
                                            onCheckedChange = { Preferences.lyricsFocusMode.set(it) }
                                        )
                                    }
                                )

                                PreferenceItem(
                                    title = stringResource(Res.string.settings_cover_music_reaction),
                                    value = stringResource(if (coverMusicReaction) Res.string.yes else Res.string.no),
                                    description = stringResource(Res.string.settings_cover_music_reaction_desc),
                                    modifier = Modifier.clickable { Preferences.coverMusicReaction.set(!coverMusicReaction) },
                                    leadingContent = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
                                    tailingContent = {
                                        Switch(
                                            checked = coverMusicReaction,
                                            onCheckedChange = { Preferences.coverMusicReaction.set(it) }
                                        )
                                    }
                                )

                                PreferenceItem(
                                    title = stringResource(Res.string.settings_player_show_total_time),
                                    value = stringResource(if (showTotalDurationInPlayer) Res.string.yes else Res.string.no),
                                    description = stringResource(Res.string.settings_player_show_total_time_desc),
                                    modifier = Modifier.clickable { Preferences.showTotalDurationInPlayer.set(!showTotalDurationInPlayer) },
                                    leadingContent = { Icon(Icons.Default.Schedule, contentDescription = null) },
                                    tailingContent = {
                                        Switch(
                                            checked = showTotalDurationInPlayer,
                                            onCheckedChange = { Preferences.showTotalDurationInPlayer.set(it) }
                                        )
                                    }
                                )

                                PreferenceItem(
                                    title = stringResource(Res.string.settings_library_playing_title_highlight),
                                    value = stringResource(if (libraryPlayingTitleHighlight) Res.string.yes else Res.string.no),
                                    description = stringResource(Res.string.settings_library_playing_title_highlight_desc),
                                    modifier = Modifier.clickable { Preferences.libraryPlayingTitleHighlight.set(!libraryPlayingTitleHighlight) },
                                    leadingContent = { Icon(Icons.Default.GraphicEq, contentDescription = null) },
                                    tailingContent = {
                                        Switch(
                                            checked = libraryPlayingTitleHighlight,
                                            onCheckedChange = { Preferences.libraryPlayingTitleHighlight.set(it) }
                                        )
                                    }
                                )

                                PreferenceItem(
                                    title = stringResource(Res.string.settings_library_playing_vinyl_disc),
                                    value = stringResource(if (libraryPlayingVinylDisc) Res.string.yes else Res.string.no),
                                    description = stringResource(Res.string.settings_library_playing_vinyl_disc_desc),
                                    modifier = Modifier.clickable { Preferences.libraryPlayingVinylDisc.set(!libraryPlayingVinylDisc) },
                                    leadingContent = { Icon(Icons.Default.Album, contentDescription = null) },
                                    tailingContent = {
                                        Switch(
                                            checked = libraryPlayingVinylDisc,
                                            onCheckedChange = { Preferences.libraryPlayingVinylDisc.set(it) }
                                        )
                                    }
                                )

                                PreferenceItem(
                                    title = stringResource(Res.string.settings_hide_bottom_nav_buttons),
                                    value = stringResource(if (hideBottomNavButtons) Res.string.yes else Res.string.no),
                                    description = stringResource(Res.string.settings_hide_bottom_nav_buttons_desc),
                                    modifier = Modifier.clickable { Preferences.hideBottomNavButtons.set(!hideBottomNavButtons) },
                                    leadingContent = { Icon(Icons.Default.Swipe, contentDescription = null) },
                                    tailingContent = {
                                        Switch(
                                            checked = hideBottomNavButtons,
                                            onCheckedChange = { Preferences.hideBottomNavButtons.set(it) }
                                        )
                                    }
                                )

                                Spacer(Modifier.height(80.dp))
                            }
                        }

                        SettingsSection.AUDIO -> {
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(bottom = 32.dp)
                                    .navigationBarsPadding()
                            ) {
                                SectionHeader(stringResource(Res.string.settings_audio))

                                Surface(
                                    onClick = { Preferences.showAudioSpecs.set(!showAudioSpecs) },
                                    color = Color.Transparent,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .background(
                                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                                    shape = CircleShape
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Tune,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(Res.string.settings_audio_specs),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(Res.string.settings_audio_specs_desc),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Switch(
                                            checked = showAudioSpecs,
                                            onCheckedChange = { Preferences.showAudioSpecs.set(it) }
                                        )
                                    }
                                }

                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                                SectionHeader(stringResource(Res.string.settings_audio_channels))

                                Surface(
                                    onClick = { Preferences.monoAudio.set(!monoAudio) },
                                    color = Color.Transparent,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .background(
                                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                                    shape = CircleShape
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Hearing,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(Res.string.settings_mono_audio),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(Res.string.settings_mono_audio_desc),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Switch(
                                            checked = monoAudio,
                                            onCheckedChange = { Preferences.monoAudio.set(it) }
                                        )
                                    }
                                }

                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                                var progressStyleExpanded by remember { mutableStateOf(false) }
                                ExpandableSettingsCard(
                                    title = stringResource(Res.string.settings_progress_bar_style),
                                    currentValue = stringResource(progressBarStyle.labelRes),
                                    icon = Icons.Default.LinearScale,
                                    expanded = progressStyleExpanded,
                                    onToggle = { progressStyleExpanded = !progressStyleExpanded },
                                ) {
                                    ProgressBarStyle.entries.forEach { styleOption ->
                                        val isSelected = progressBarStyle == styleOption
                                        Surface(
                                            onClick = {
                                                Preferences.progressBarStyle.set(styleOption)
                                                progressStyleExpanded = false
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.30f)
                                            } else {
                                                MaterialTheme.colorScheme.surface.copy(alpha = 0.45f)
                                            },
                                            border = BorderStroke(
                                                1.dp,
                                                if (isSelected) {
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                                                } else {
                                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)
                                                },
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 3.dp),
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                ) {
                                                    RadioButton(
                                                        selected = isSelected,
                                                        onClick = null,
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = stringResource(styleOption.labelRes),
                                                            style = MaterialTheme.typography.titleSmall.copy(
                                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                            ),
                                                            color = if (isSelected) {
                                                                MaterialTheme.colorScheme.primary
                                                            } else {
                                                                MaterialTheme.colorScheme.onSurface
                                                            },
                                                        )
                                                        Text(
                                                            text = stringResource(styleOption.descRes),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    }
                                                }
                                                ProgressBarStylePreview(
                                                    style = styleOption,
                                                    modifier = Modifier.padding(horizontal = 4.dp),
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(8.dp))

                                SectionHeader(stringResource(Res.string.settings_waveform))

                                Surface(
                                    onClick = { Preferences.realWaveform.set(!realWaveform) },
                                    color = Color.Transparent,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .background(
                                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                                    shape = CircleShape
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Default.GraphicEq,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(Res.string.settings_real_waveform),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(Res.string.settings_real_waveform_desc),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Switch(
                                            checked = realWaveform,
                                            onCheckedChange = { Preferences.realWaveform.set(it) }
                                        )
                                    }
                                }

                                if (realWaveform && preloadProgress.isRunning && preloadProgress.total > 0) {
                                    Spacer(Modifier.height(12.dp))
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp)
                                    ) {
                                        val frac = if (preloadProgress.total > 0) {
                                            (preloadProgress.processed.toFloat() / preloadProgress.total.toFloat()).coerceIn(0f, 1f)
                                        } else 0f
                                        LinearProgressIndicator(
                                            progress = { frac },
                                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            text = "${stringResource(Res.string.settings_preload_progress)}: ${preloadProgress.processed}/${preloadProgress.total}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }

                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                                SectionHeader(stringResource(Res.string.settings_track_gap))

                                Surface(
                                    onClick = { Preferences.trackGapEnabled.set(!trackGapEnabled) },
                                    color = Color.Transparent,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .background(
                                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                                    shape = CircleShape
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Timer,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(Res.string.settings_track_gap),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(Res.string.settings_track_gap_desc),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Switch(
                                            checked = trackGapEnabled,
                                            onCheckedChange = { Preferences.trackGapEnabled.set(it) }
                                        )
                                    }
                                }

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 72.dp, end = 24.dp, top = 2.dp, bottom = 12.dp)
                                        .alpha(if (trackGapEnabled) 1f else 0.45f)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stringResource(Res.string.settings_track_gap_duration),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${trackGapSeconds}s",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (trackGapEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Slider(
                                        value = trackGapSeconds.toFloat(),
                                        onValueChange = {
                                            Preferences.trackGapSeconds.set(it.roundToInt().coerceIn(1, 15))
                                        },
                                        valueRange = 1f..15f,
                                        steps = 13,
                                        enabled = trackGapEnabled,
                                        colors = SliderDefaults.colors(
                                            thumbColor = if (trackGapEnabled) Color.Gray else Color.Gray.copy(alpha = 0.5f),
                                            activeTrackColor = Color.Gray,
                                            inactiveTrackColor = Color.Gray.copy(alpha = 0.3f),
                                            disabledThumbColor = Color.Gray.copy(alpha = 0.4f),
                                            disabledActiveTrackColor = Color.Gray.copy(alpha = 0.25f),
                                            disabledInactiveTrackColor = Color.Gray.copy(alpha = 0.15f),
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                Surface(
                                    onClick = { Preferences.trackTransitionEnabled.set(!trackTransitionEnabled) },
                                    color = Color.Transparent,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .background(
                                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                                    shape = CircleShape
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.GraphicEq,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(Res.string.settings_track_transition),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(Res.string.settings_track_transition_desc),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Switch(
                                            checked = trackTransitionEnabled,
                                            onCheckedChange = { Preferences.trackTransitionEnabled.set(it) }
                                        )
                                    }
                                }

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 72.dp, end = 24.dp, top = 2.dp, bottom = 12.dp)
                                        .alpha(if (trackTransitionEnabled) 1f else 0.45f)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stringResource(Res.string.settings_track_transition_duration),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${trackTransitionSeconds}s",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (trackTransitionEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Slider(
                                        value = trackTransitionSeconds.toFloat(),
                                        onValueChange = {
                                            Preferences.trackTransitionSeconds.set(it.roundToInt().coerceIn(1, 5))
                                        },
                                        valueRange = 1f..5f,
                                        steps = 3,
                                        enabled = trackTransitionEnabled,
                                        colors = SliderDefaults.colors(
                                            thumbColor = if (trackTransitionEnabled) Color.Gray else Color.Gray.copy(alpha = 0.5f),
                                            activeTrackColor = Color.Gray,
                                            inactiveTrackColor = Color.Gray.copy(alpha = 0.3f),
                                            disabledThumbColor = Color.Gray.copy(alpha = 0.4f),
                                            disabledActiveTrackColor = Color.Gray.copy(alpha = 0.25f),
                                            disabledInactiveTrackColor = Color.Gray.copy(alpha = 0.15f),
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                Spacer(Modifier.height(80.dp))
                            }
                        }

                        SettingsSection.IN_EAR_TWS -> {
                            val hasBtConnectPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
                            } else {
                                true
                            }

                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(bottom = 32.dp)
                                    .navigationBarsPadding()
                            ) {
                                SectionHeader(stringResource(Res.string.settings_in_ear_device_title))

                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !hasBtConnectPermission) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f),
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 6.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Bluetooth,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.tertiary,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                                Text(
                                                    text = stringResource(Res.string.settings_in_ear_bt_permission_needed),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            Button(
                                                onClick = { btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = MaterialTheme.colorScheme.tertiary,
                                                    contentColor = MaterialTheme.colorScheme.onTertiary
                                                ),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.align(Alignment.End),
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                            ) {
                                                Text(
                                                    text = stringResource(Res.string.settings_in_ear_bt_permission_grant),
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                                                )
                                            }
                                        }
                                    }
                                }

                                // Device Info Card
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .background(
                                                        color = MaterialTheme.colorScheme.primaryContainer,
                                                        shape = CircleShape
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = if (audioOutputInfo.isHeadphonesOrTws) Icons.Default.Headphones else Icons.AutoMirrored.Filled.VolumeUp,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(26.dp)
                                                )
                                            }

                                            Column(modifier = Modifier.weight(1f)) {
                                                val nameRes = audioOutputInfo.deviceNameRes
                                                val connRes = audioOutputInfo.connectionTypeRes

                                                val displayName = if (audioOutputInfo.deviceName.isNotBlank()) {
                                                    audioOutputInfo.deviceName
                                                } else if (nameRes != null) {
                                                    stringResource(nameRes)
                                                } else {
                                                    stringResource(Res.string.device_builtin_speaker)
                                                }

                                                val displayConn = if (connRes != null) {
                                                    stringResource(connRes)
                                                } else {
                                                    audioOutputInfo.connectionType
                                                }

                                                Text(
                                                    text = displayName,
                                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    text = displayConn,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }

                                            if (audioOutputInfo.isHiRes) {
                                                val isLightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
                                                val hiResBg = if (isLightSurface) Color(0xFFFFF2D6) else Color(0xFFD4AF37).copy(alpha = 0.18f)
                                                val hiResBorder = if (isLightSurface) Color(0xFFB45309).copy(alpha = 0.65f) else Color(0xFFD4AF37).copy(alpha = 0.6f)
                                                val hiResText = if (isLightSurface) Color(0xFF925400) else Color(0xFFFFD700)
                                                Surface(
                                                    color = hiResBg,
                                                    shape = RoundedCornerShape(8.dp),
                                                    border = BorderStroke(1.dp, hiResBorder),
                                                    shadowElevation = if (isLightSurface) 1.dp else 0.dp,
                                                ) {
                                                    Text(
                                                        text = "HI-RES",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black),
                                                        color = hiResText,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }

                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                                        // Specs details row
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                val codecRes = audioOutputInfo.codecRes
                                                val displayCodec = if (codecRes != null) {
                                                    stringResource(codecRes)
                                                } else {
                                                    audioOutputInfo.codec
                                                }

                                                Text(
                                                    text = stringResource(Res.string.settings_in_ear_active_codec),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = displayCodec,
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }

                                            Column(horizontalAlignment = Alignment.End) {
                                                Text(
                                                    text = stringResource(Res.string.settings_in_ear_specs),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = stringResource(
                                                        Res.string.audio_specs_format,
                                                        "${audioOutputInfo.sampleRateHz / 1000.0}",
                                                        audioOutputInfo.bitDepth
                                                    ),
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }

                                        if (audioOutputInfo.isBluetooth && audioOutputInfo.hasAnyBattery) {
                                            HeadsetBatteryBadgesRow(
                                                info = audioOutputInfo,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }

                                        if (audioOutputInfo.isBluetooth) {
                                            Button(
                                                onClick = {
                                                    try {
                                                        val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                                                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                                        }
                                                        context.startActivity(intent)
                                                    } catch (_: Exception) {}
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                                    contentColor = MaterialTheme.colorScheme.primary
                                                ),
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Settings,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    text = stringResource(Res.string.settings_open_bluetooth),
                                                    style = MaterialTheme.typography.labelMedium
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(16.dp))

                                SectionHeader(stringResource(Res.string.settings_in_ear_spatial_title))

                                val lifecycleOwner = LocalLifecycleOwner.current
                                var dolbyStatus by remember(context) {
                                    mutableStateOf(
                                        io.github.felipepf.semifusa.audio.SystemSpatialStatus(
                                            isSupported = false,
                                            hasDolbyHardware = false,
                                            hasNativeSpatializer = false,
                                            isSystemActive = null,
                                        )
                                    )
                                }
                                var dolbyLoaded by remember(context) { mutableStateOf(false) }
                                val refreshDolbyStatusAsync = remember(context, cs) {
                                    {
                                        cs.launch(Dispatchers.IO) {
                                            val latest = DolbyAtmosDetector.detect(context)
                                            withContext(Dispatchers.Main) {
                                                dolbyStatus = latest
                                                dolbyLoaded = true
                                            }
                                        }
                                        Unit
                                    }
                                }
                                val refreshDolbyStatus = remember(context) {
                                    {
                                        DolbyAtmosDetector.detect(context).also { latest ->
                                            dolbyStatus = latest
                                            dolbyLoaded = true
                                        }
                                    }
                                }
                                LaunchedEffect(context) {
                                    refreshDolbyStatusAsync()
                                }
                                DisposableEffect(lifecycleOwner, context) {
                                    val observer = LifecycleEventObserver { _, event ->
                                        if (event == Lifecycle.Event.ON_RESUME) {
                                            refreshDolbyStatusAsync()
                                        }
                                    }
                                    lifecycleOwner.lifecycle.addObserver(observer)
                                    val stopObservingDolby = DolbyAtmosDetector.observeChanges(context) { latest ->
                                        dolbyStatus = latest
                                        dolbyLoaded = true
                                    }
                                    onDispose {
                                        lifecycleOwner.lifecycle.removeObserver(observer)
                                        stopObservingDolby()
                                    }
                                }
                                val isDolbySystemActive = dolbyStatus.isSupported && dolbyStatus.isSystemActive == true
                                LaunchedEffect(dolbyLoaded, dolbyStatus.isSupported, isDolbySystemActive, spatialAudioMode, spatialAudioEnabled) {
                                    if (!dolbyLoaded) return@LaunchedEffect
                                    if (!dolbyStatus.isSupported && spatialAudioMode == SpatialAudioMode.DOLBY_ATMOS.id) {
                                        Preferences.spatialAudioMode.set(SpatialAudioMode.STEAM_AUDIO_HRTF.id)
                                    } else if (isDolbySystemActive) {
                                        if (spatialAudioMode != SpatialAudioMode.DOLBY_ATMOS.id) {
                                            Preferences.spatialAudioMode.set(SpatialAudioMode.DOLBY_ATMOS.id)
                                        }
                                        if (!spatialAudioEnabled) {
                                            Preferences.spatialAudioEnabled.set(true)
                                        }
                                    }
                                }

                                // Spatial Audio Toggle
                                val effectiveSpatialEnabled = spatialAudioEnabled || isDolbySystemActive
                                Surface(
                                    color = Color.Transparent,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val latest = refreshDolbyStatus()
                                            val latestDolbyOn = latest.isSupported && latest.isSystemActive == true
                                            if (latestDolbyOn) {
                                                Preferences.spatialAudioMode.set(SpatialAudioMode.DOLBY_ATMOS.id)
                                                if (!spatialAudioEnabled) {
                                                    Preferences.spatialAudioEnabled.set(true)
                                                }
                                            } else {
                                                Preferences.spatialAudioEnabled.set(!spatialAudioEnabled)
                                            }
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .background(
                                                    color = if (effectiveSpatialEnabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                                    shape = CircleShape
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.SpatialAudio,
                                                contentDescription = null,
                                                tint = if (effectiveSpatialEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }

                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(Res.string.settings_in_ear_spatial_enable),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(
                                                    if (isDolbySystemActive) Res.string.settings_spatial_dolby_toggle_locked
                                                    else Res.string.settings_in_ear_spatial_desc
                                                ),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = if (isDolbySystemActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        Switch(
                                            checked = effectiveSpatialEnabled,
                                            enabled = !isDolbySystemActive,
                                            onCheckedChange = { enabled ->
                                                val latest = refreshDolbyStatus()
                                                val latestDolbyOn = latest.isSupported && latest.isSystemActive == true
                                                if (latestDolbyOn) {
                                                    Preferences.spatialAudioMode.set(SpatialAudioMode.DOLBY_ATMOS.id)
                                                    Preferences.spatialAudioEnabled.set(true)
                                                } else {
                                                    Preferences.spatialAudioEnabled.set(enabled)
                                                }
                                            }
                                        )
                                    }
                                }

                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = stringResource(Res.string.settings_in_ear_spatial_info),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }

                                AnimatedVisibility(visible = effectiveSpatialEnabled) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 10.dp)
                                    ) {
                                        SectionHeader(stringResource(Res.string.settings_spatial_mode))

                                        // Modes
                                        val modes = listOf(
                                            Triple(0, Res.string.settings_spatial_mode_steam, Res.string.settings_spatial_mode_steam_desc),
                                            Triple(1, Res.string.settings_spatial_mode_wide, Res.string.settings_spatial_mode_wide_desc),
                                            Triple(2, Res.string.settings_spatial_mode_studio, Res.string.settings_spatial_mode_studio_desc),
                                        )

                                        modes.forEach { (id, titleRes, descRes) ->
                                            val modeEnabled = !isDolbySystemActive
                                            val isSelected = spatialAudioMode == id && modeEnabled
                                            val onSelectInternalMode = {
                                                val latest = refreshDolbyStatus()
                                                if (latest.isSupported && latest.isSystemActive == true) {
                                                    Preferences.spatialAudioMode.set(SpatialAudioMode.DOLBY_ATMOS.id)
                                                } else {
                                                    Preferences.spatialAudioMode.set(id)
                                                }
                                            }
                                            Surface(
                                                onClick = onSelectInternalMode,
                                                enabled = modeEnabled,
                                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else Color.Transparent,
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                                                    .alpha(if (modeEnabled) 1f else 0.45f),
                                                border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) else null
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                                ) {
                                                    RadioButton(
                                                        selected = isSelected,
                                                        enabled = modeEnabled,
                                                        onClick = onSelectInternalMode
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = stringResource(titleRes),
                                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium),
                                                            color = when {
                                                                !modeEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
                                                                isSelected -> MaterialTheme.colorScheme.primary
                                                                else -> MaterialTheme.colorScheme.onSurface
                                                            }
                                                        )
                                                        Spacer(Modifier.height(2.dp))
                                                        Text(
                                                            text = stringResource(descRes),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        // 4th Mode: Dolby Atmos / System Spatial Audio
                                        val isDolbySelected = (spatialAudioMode == SpatialAudioMode.DOLBY_ATMOS.id || isDolbySystemActive) && dolbyStatus.isSupported
                                        val onSelectDolby = {
                                            val latest = refreshDolbyStatus()
                                            if (latest.isSupported) {
                                                Preferences.spatialAudioMode.set(SpatialAudioMode.DOLBY_ATMOS.id)
                                            }
                                        }
                                        Surface(
                                            onClick = onSelectDolby,
                                            enabled = dolbyStatus.isSupported,
                                            color = if (isDolbySelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else Color.Transparent,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                                .alpha(if (dolbyStatus.isSupported) 1f else 0.45f),
                                            border = if (isDolbySelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) else null
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                                            ) {
                                                RadioButton(
                                                    selected = isDolbySelected,
                                                    enabled = dolbyStatus.isSupported,
                                                    onClick = onSelectDolby
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Text(
                                                            text = stringResource(Res.string.settings_spatial_mode_dolby),
                                                            style = MaterialTheme.typography.titleSmall.copy(
                                                                fontWeight = if (isDolbySelected) FontWeight.Bold else FontWeight.Medium
                                                            ),
                                                            color = when {
                                                                !dolbyStatus.isSupported -> MaterialTheme.colorScheme.onSurfaceVariant
                                                                isDolbySelected -> MaterialTheme.colorScheme.primary
                                                                else -> MaterialTheme.colorScheme.onSurface
                                                            }
                                                        )
                                                        if (dolbyStatus.isSupported) {
                                                            val (badgeLabelRes, badgeBg, badgeFg) = when (dolbyStatus.isSystemActive) {
                                                                true -> Triple(
                                                                    Res.string.settings_spatial_dolby_status_on,
                                                                    Color(0xFF2E7D32).copy(alpha = 0.2f),
                                                                    Color(0xFF4CAF50)
                                                                )
                                                                false -> Triple(
                                                                    Res.string.settings_spatial_dolby_status_off,
                                                                    MaterialTheme.colorScheme.surfaceVariant,
                                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                                )
                                                                null -> Triple(
                                                                    Res.string.settings_spatial_dolby_status_ready,
                                                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                                                                    MaterialTheme.colorScheme.primary
                                                                )
                                                            }
                                                            Surface(
                                                                color = badgeBg,
                                                                shape = RoundedCornerShape(6.dp)
                                                            ) {
                                                                Text(
                                                                    text = stringResource(badgeLabelRes),
                                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                                    color = badgeFg,
                                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                    Spacer(Modifier.height(2.dp))
                                                    Text(
                                                        text = stringResource(
                                                            if (dolbyStatus.isSupported) Res.string.settings_spatial_mode_dolby_desc
                                                            else Res.string.settings_spatial_mode_dolby_incompatible
                                                        ),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }

                                        // Collision Warning when internal HRTF is active alongside System Dolby Atmos
                                        if (spatialAudioMode != SpatialAudioMode.DOLBY_ATMOS.id && dolbyStatus.isSystemActive == true) {
                                            Surface(
                                                color = Color(0xFFFFA000).copy(alpha = 0.14f),
                                                shape = RoundedCornerShape(12.dp),
                                                border = BorderStroke(1.dp, Color(0xFFFFA000).copy(alpha = 0.45f)),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                            ) {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(14.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Warning,
                                                            contentDescription = null,
                                                            tint = Color(0xFFFFB300),
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                        Text(
                                                            text = stringResource(Res.string.settings_spatial_dolby_collision_title),
                                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                            color = MaterialTheme.colorScheme.onSurface
                                                        )
                                                    }
                                                    Text(
                                                        text = stringResource(Res.string.settings_spatial_dolby_collision_desc),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    Row(
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        FilledTonalButton(
                                                            onClick = {
                                                                Preferences.spatialAudioMode.set(SpatialAudioMode.DOLBY_ATMOS.id)
                                                            },
                                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                                        ) {
                                                            Text(
                                                                text = stringResource(Res.string.settings_spatial_dolby_switch_action),
                                                                style = MaterialTheme.typography.labelMedium
                                                            )
                                                        }
                                                        OutlinedButton(
                                                            onClick = {
                                                                DolbyAtmosDetector.openSystemDolbyPanel(
                                                                    context = context,
                                                                    audioSessionId = PlayerController.activeAudioSessionId,
                                                                )
                                                            },
                                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                                        ) {
                                                            Text(
                                                                text = stringResource(Res.string.settings_spatial_dolby_open_panel),
                                                                style = MaterialTheme.typography.labelMedium
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        Spacer(Modifier.height(14.dp))

                                        if (isDolbySelected) {
                                            // Dolby Atmos status note & quick panel launcher (internal HRTF slider not applicable)
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                                verticalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                val noteRes = when (dolbyStatus.isSystemActive) {
                                                    true -> Res.string.settings_spatial_dolby_active_note
                                                    false -> Res.string.settings_spatial_dolby_off_note
                                                    null -> Res.string.settings_spatial_mode_dolby_desc
                                                }
                                                Surface(
                                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Text(
                                                        text = stringResource(noteRes),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(14.dp)
                                                    )
                                                }
                                                OutlinedButton(
                                                    onClick = {
                                                        refreshDolbyStatus()
                                                        DolbyAtmosDetector.openSystemDolbyPanel(
                                                            context = context,
                                                            audioSessionId = PlayerController.activeAudioSessionId,
                                                        )
                                                    },
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(
                                                        text = stringResource(Res.string.settings_spatial_dolby_open_panel),
                                                        style = MaterialTheme.typography.labelMedium
                                                    )
                                                }
                                            }
                                        } else {
                                            // Strength Slider (for internal Steam Audio / Wide / Studio modes)
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 24.dp, vertical = 6.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = stringResource(Res.string.settings_spatial_strength),
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    val intensityLabel = when {
                                                        spatialAudioStrength <= 0.45f -> stringResource(Res.string.settings_spatial_subtle)
                                                        spatialAudioStrength <= 0.78f -> stringResource(Res.string.settings_spatial_balanced)
                                                        else -> stringResource(Res.string.settings_spatial_immersive)
                                                    }
                                                    Text(
                                                        text = "$intensityLabel (${(spatialAudioStrength * 100).roundToInt()}%)",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }

                                                Spacer(Modifier.height(6.dp))

                                                var localStrength by remember(spatialAudioStrength) {
                                                    mutableFloatStateOf(spatialAudioStrength)
                                                }
                                                Slider(
                                                    value = localStrength,
                                                    onValueChange = { next ->
                                                        localStrength = next
                                                        if (isDolbySystemActive) {
                                                            Preferences.spatialAudioMode.set(SpatialAudioMode.DOLBY_ATMOS.id)
                                                        } else {
                                                            Preferences.spatialAudioStrength.set(next)
                                                        }
                                                    },
                                                    onValueChangeFinished = {
                                                        refreshDolbyStatusAsync()
                                                    },
                                                    valueRange = 0.2f..1.0f,
                                                    colors = SliderDefaults.colors(
                                                        thumbColor = MaterialTheme.colorScheme.primary,
                                                        activeTrackColor = MaterialTheme.colorScheme.primary
                                                    ),
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                                SectionHeader(stringResource(Res.string.settings_headset_buttons_title))

                                var editingGesture by remember {
                                    mutableStateOf<Triple<StringResource, HeadsetButtonAction, (HeadsetButtonAction) -> Unit>?>(null)
                                }

                                editingGesture?.let { (gestureTitleRes, currentAction, onSelect) ->
                                    AlertDialog(
                                        onDismissRequest = { editingGesture = null },
                                        title = { Text(stringResource(gestureTitleRes)) },
                                        text = {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .verticalScroll(rememberScrollState()),
                                            ) {
                                                HeadsetButtonAction.entries.forEach { action ->
                                                    val isSelected = action == currentAction
                                                    Surface(
                                                        onClick = {
                                                            onSelect(action)
                                                            editingGesture = null
                                                        },
                                                        shape = RoundedCornerShape(10.dp),
                                                        color = if (isSelected) {
                                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                                                        } else {
                                                            Color.Transparent
                                                        },
                                                        modifier = Modifier.fillMaxWidth(),
                                                    ) {
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                        ) {
                                                            RadioButton(
                                                                selected = isSelected,
                                                                onClick = null,
                                                            )
                                                            Text(
                                                                text = stringResource(action.labelRes),
                                                                style = MaterialTheme.typography.bodyLarge,
                                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                        confirmButton = {
                                            TextButton(onClick = { editingGesture = null }) {
                                                Text(stringResource(Res.string.action_close))
                                            }
                                        },
                                    )
                                }

                                Surface(
                                    onClick = { Preferences.headsetCustomButtonsEnabled.set(!headsetCustomButtonsEnabled) },
                                    color = Color.Transparent,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .background(
                                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                                    shape = CircleShape
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.TouchApp,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(Res.string.settings_headset_buttons_enable),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(Res.string.settings_headset_buttons_desc),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Switch(
                                            checked = headsetCustomButtonsEnabled,
                                            onCheckedChange = { Preferences.headsetCustomButtonsEnabled.set(it) }
                                        )
                                    }
                                }

                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                ) {
                                    Text(
                                        text = stringResource(Res.string.settings_headset_buttons_info),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                }

                                AnimatedVisibility(
                                    visible = headsetCustomButtonsEnabled,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut(),
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                    ) {
                                        val gestureItems = listOf(
                                            Triple(
                                                Res.string.headset_gesture_single_tap,
                                                headsetSingleTapAction,
                                                { a: HeadsetButtonAction -> Preferences.headsetSingleTapAction.set(a) }
                                            ),
                                            Triple(
                                                Res.string.headset_gesture_double_tap,
                                                headsetDoubleTapAction,
                                                { a: HeadsetButtonAction -> Preferences.headsetDoubleTapAction.set(a) }
                                            ),
                                            Triple(
                                                Res.string.headset_gesture_triple_tap,
                                                headsetTripleTapAction,
                                                { a: HeadsetButtonAction -> Preferences.headsetTripleTapAction.set(a) }
                                            ),
                                            Triple(
                                                Res.string.headset_gesture_next_button,
                                                headsetNextButtonAction,
                                                { a: HeadsetButtonAction -> Preferences.headsetNextButtonAction.set(a) }
                                            ),
                                            Triple(
                                                Res.string.headset_gesture_prev_button,
                                                headsetPrevButtonAction,
                                                { a: HeadsetButtonAction -> Preferences.headsetPrevButtonAction.set(a) }
                                            ),
                                        )

                                        gestureItems.forEach { entry ->
                                            val (labelRes, currentAction, _) = entry
                                            Surface(
                                                onClick = { editingGesture = entry },
                                                color = Color.Transparent,
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 20.dp, vertical = 12.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = stringResource(labelRes),
                                                            style = MaterialTheme.typography.titleSmall,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                        )
                                                        Spacer(Modifier.height(2.dp))
                                                        Text(
                                                            text = stringResource(currentAction.labelRes),
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            color = MaterialTheme.colorScheme.primary,
                                                        )
                                                    }
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                                SectionHeader(stringResource(Res.string.settings_headset_connection_title))

                                var showDisconnectActionDialog by remember { mutableStateOf(false) }
                                var showConnectActionDialog by remember { mutableStateOf(false) }

                                if (showDisconnectActionDialog) {
                                    AlertDialog(
                                        onDismissRequest = { showDisconnectActionDialog = false },
                                        title = { Text(stringResource(Res.string.settings_headset_on_disconnect)) },
                                        text = {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .verticalScroll(rememberScrollState()),
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                HeadsetDisconnectAction.entries.forEach { action ->
                                                    val isSelected = action == headsetDisconnectAction
                                                    Surface(
                                                        onClick = {
                                                            Preferences.headsetDisconnectAction.set(action)
                                                            showDisconnectActionDialog = false
                                                        },
                                                        shape = RoundedCornerShape(10.dp),
                                                        color = if (isSelected) {
                                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                                                        } else {
                                                            Color.Transparent
                                                        },
                                                        modifier = Modifier.fillMaxWidth(),
                                                    ) {
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                        ) {
                                                            RadioButton(selected = isSelected, onClick = null)
                                                            Column(modifier = Modifier.weight(1f)) {
                                                                Text(
                                                                    text = stringResource(action.labelRes),
                                                                    style = MaterialTheme.typography.bodyLarge.copy(
                                                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                                                    ),
                                                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                                )
                                                                Spacer(Modifier.height(2.dp))
                                                                Text(
                                                                    text = stringResource(action.descRes),
                                                                    style = MaterialTheme.typography.bodySmall,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                        confirmButton = {
                                            TextButton(onClick = { showDisconnectActionDialog = false }) {
                                                Text(stringResource(Res.string.action_close))
                                            }
                                        },
                                    )
                                }

                                if (showConnectActionDialog) {
                                    AlertDialog(
                                        onDismissRequest = { showConnectActionDialog = false },
                                        title = { Text(stringResource(Res.string.settings_headset_on_connect)) },
                                        text = {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .verticalScroll(rememberScrollState()),
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                HeadsetConnectAction.entries.forEach { action ->
                                                    val isSelected = action == headsetConnectAction
                                                    Surface(
                                                        onClick = {
                                                            Preferences.headsetConnectAction.set(action)
                                                            showConnectActionDialog = false
                                                        },
                                                        shape = RoundedCornerShape(10.dp),
                                                        color = if (isSelected) {
                                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                                                        } else {
                                                            Color.Transparent
                                                        },
                                                        modifier = Modifier.fillMaxWidth(),
                                                    ) {
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                        ) {
                                                            RadioButton(selected = isSelected, onClick = null)
                                                            Column(modifier = Modifier.weight(1f)) {
                                                                Text(
                                                                    text = stringResource(action.labelRes),
                                                                    style = MaterialTheme.typography.bodyLarge.copy(
                                                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                                                    ),
                                                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                                )
                                                                Spacer(Modifier.height(2.dp))
                                                                Text(
                                                                    text = stringResource(action.descRes),
                                                                    style = MaterialTheme.typography.bodySmall,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                        confirmButton = {
                                            TextButton(onClick = { showConnectActionDialog = false }) {
                                                Text(stringResource(Res.string.action_close))
                                            }
                                        },
                                    )
                                }

                                // Connection bubble toggle
                                PreferenceItem(
                                    title = stringResource(Res.string.settings_headset_bubble_enable),
                                    value = stringResource(if (headsetConnectBubbleEnabled) Res.string.yes else Res.string.no),
                                    description = stringResource(Res.string.settings_headset_bubble_desc),
                                    modifier = Modifier.clickable {
                                        Preferences.headsetConnectBubbleEnabled.set(!headsetConnectBubbleEnabled)
                                    },
                                    leadingContent = { Icon(Icons.Default.NotificationsActive, contentDescription = null) },
                                    tailingContent = {
                                        Switch(
                                            checked = headsetConnectBubbleEnabled,
                                            onCheckedChange = { Preferences.headsetConnectBubbleEnabled.set(it) },
                                        )
                                    },
                                )

                                // On Disconnect selector
                                Surface(
                                    onClick = { showDisconnectActionDialog = true },
                                    color = Color.Transparent,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .background(
                                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                                    shape = CircleShape,
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.HeadsetOff,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(Res.string.settings_headset_on_disconnect),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(headsetDisconnectAction.labelRes),
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                            Text(
                                                text = stringResource(headsetDisconnectAction.descRes),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                // On Connect selector
                                Surface(
                                    onClick = { showConnectActionDialog = true },
                                    color = Color.Transparent,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .background(
                                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                                    shape = CircleShape,
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Headphones,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(Res.string.settings_headset_on_connect),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(headsetConnectAction.labelRes),
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                            Text(
                                                text = stringResource(headsetConnectAction.descRes),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                // Monitored device scope chips
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = stringResource(Res.string.settings_headset_scope_title),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        FilterChip(
                                            selected = headsetAutoApplyBluetooth,
                                            onClick = { Preferences.headsetAutoApplyBluetooth.set(!headsetAutoApplyBluetooth) },
                                            label = { Text(stringResource(Res.string.settings_headset_scope_bluetooth)) },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = if (headsetAutoApplyBluetooth) Icons.Default.Check else Icons.Default.Bluetooth,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                        FilterChip(
                                            selected = headsetAutoApplyWired,
                                            onClick = { Preferences.headsetAutoApplyWired.set(!headsetAutoApplyWired) },
                                            label = { Text(stringResource(Res.string.settings_headset_scope_wired)) },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = if (headsetAutoApplyWired) Icons.Default.Check else Icons.Default.Usb,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }

                                // Smooth fade-in on auto-resume
                                AnimatedVisibility(
                                    visible = headsetConnectAction != HeadsetConnectAction.DO_NOTHING,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut(),
                                ) {
                                    PreferenceItem(
                                        title = stringResource(Res.string.settings_headset_resume_fade),
                                        value = stringResource(if (headsetResumeFadeIn) Res.string.yes else Res.string.no),
                                        description = stringResource(Res.string.settings_headset_resume_fade_desc),
                                        modifier = Modifier.clickable { Preferences.headsetResumeFadeIn.set(!headsetResumeFadeIn) },
                                        leadingContent = { Icon(Icons.Default.GraphicEq, contentDescription = null) },
                                        tailingContent = {
                                            Switch(
                                                checked = headsetResumeFadeIn,
                                                onCheckedChange = { Preferences.headsetResumeFadeIn.set(it) },
                                            )
                                        },
                                    )
                                }

                                // Safe volume cap on connect
                                PreferenceItem(
                                    title = stringResource(Res.string.settings_headset_safe_volume),
                                    value = stringResource(if (headsetSafeVolumeEnabled) Res.string.yes else Res.string.no),
                                    description = stringResource(Res.string.settings_headset_safe_volume_desc),
                                    modifier = Modifier.clickable { Preferences.headsetSafeVolumeEnabled.set(!headsetSafeVolumeEnabled) },
                                    leadingContent = { Icon(Icons.Default.Hearing, contentDescription = null) },
                                    tailingContent = {
                                        Switch(
                                            checked = headsetSafeVolumeEnabled,
                                            onCheckedChange = { Preferences.headsetSafeVolumeEnabled.set(it) },
                                        )
                                    },
                                )

                                AnimatedVisibility(
                                    visible = headsetSafeVolumeEnabled,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut(),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp, vertical = 6.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = stringResource(Res.string.settings_headset_safe_volume_level),
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Text(
                                                text = "${headsetSafeVolumePercent}%",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Slider(
                                            value = headsetSafeVolumePercent.toFloat(),
                                            onValueChange = { raw ->
                                                val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(20, 100)
                                                Preferences.headsetSafeVolumePercent.set(snapped)
                                            },
                                            valueRange = 20f..100f,
                                            steps = 15,
                                            colors = SliderDefaults.colors(
                                                thumbColor = MaterialTheme.colorScheme.primary,
                                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                            ),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }

                                Spacer(Modifier.height(80.dp))
                            }
                        }

                        SettingsSection.EQUALIZER -> {
                            ParametricEqUI(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .navigationBarsPadding()
                            )
                        }

                        SettingsSection.WIDGETS -> {
                            WidgetSettingsUI(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .navigationBarsPadding()
                            )
                        }

                        SettingsSection.LIBRARY -> {
                            val statsVersion by ListeningStatsManager.version.collectAsState()
                            var currentStatsCount by remember { mutableIntStateOf(0) }
                            LaunchedEffect(statsVersion) {
                                currentStatsCount = withContext(Dispatchers.IO) {
                                    ListeningStatsManager.getEventCount()
                                }
                            }

                            var backupBusy by remember { mutableStateOf(false) }
                            var backupStatusMessage by remember { mutableStateOf<String?>(null) }
                            var backupStatusIsError by remember { mutableStateOf(false) }
                            var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
                            var pendingImportPreview by remember { mutableStateOf<BackupPreview?>(null) }
                            var mergeStatsOnImport by remember { mutableStateOf(false) }

                            val exportLauncher = rememberLauncherForActivityResult(
                                contract = ActivityResultContracts.CreateDocument("application/json")
                            ) { uri: Uri? ->
                                if (uri != null) {
                                    backupBusy = true
                                    backupStatusMessage = null
                                    cs.launch {
                                        val res = BackupManager.exportBackupToUri(context, uri)
                                        backupBusy = false
                                        res.onSuccess { preview ->
                                            backupStatusIsError = false
                                            backupStatusMessage = context.getString(
                                                R.string.backup_export_success,
                                                preview.settingsCount,
                                                preview.statsEventCount,
                                            )
                                        }.onFailure {
                                            backupStatusIsError = true
                                            backupStatusMessage = context.getString(R.string.backup_error_io)
                                        }
                                    }
                                }
                            }

                            val importLauncher = rememberLauncherForActivityResult(
                                contract = ActivityResultContracts.OpenDocument()
                            ) { uri: Uri? ->
                                if (uri != null) {
                                    backupBusy = true
                                    backupStatusMessage = null
                                    cs.launch {
                                        val res = BackupManager.inspectBackupUri(context, uri)
                                        backupBusy = false
                                        res.onSuccess { preview ->
                                            pendingImportUri = uri
                                            pendingImportPreview = preview
                                            mergeStatsOnImport = currentStatsCount > 0
                                        }.onFailure { err ->
                                            backupStatusIsError = true
                                            backupStatusMessage = context.getString(
                                                if (err is InvalidBackupException) R.string.backup_error_invalid
                                                else R.string.backup_error_io
                                            )
                                        }
                                    }
                                }
                            }

                            val previewToConfirm = pendingImportPreview
                            val uriToConfirm = pendingImportUri
                            if (previewToConfirm != null && uriToConfirm != null) {
                                val formattedDate = remember(previewToConfirm.exportedAtMs) {
                                    if (previewToConfirm.exportedAtMs > 0L) {
                                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                            .format(Date(previewToConfirm.exportedAtMs))
                                    } else {
                                        "—"
                                    }
                                }
                                AlertDialog(
                                    onDismissRequest = {
                                        pendingImportUri = null
                                        pendingImportPreview = null
                                    },
                                    title = { Text(stringResource(Res.string.backup_confirm_title)) },
                                    text = {
                                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            Text(
                                                text = stringResource(
                                                    Res.string.backup_confirm_message,
                                                    formattedDate,
                                                    previewToConfirm.settingsCount,
                                                    previewToConfirm.statsEventCount,
                                                ),
                                                style = MaterialTheme.typography.bodyMedium,
                                            )
                                            if (currentStatsCount > 0 && previewToConfirm.statsEventCount > 0) {
                                                Surface(
                                                    onClick = { mergeStatsOnImport = !mergeStatsOnImport },
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = stringResource(Res.string.backup_merge_stats),
                                                                style = MaterialTheme.typography.titleSmall,
                                                                color = MaterialTheme.colorScheme.onSurface,
                                                            )
                                                            Text(
                                                                text = stringResource(Res.string.backup_merge_stats_desc),
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            )
                                                        }
                                                        Switch(
                                                            checked = mergeStatsOnImport,
                                                            onCheckedChange = { mergeStatsOnImport = it },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    confirmButton = {
                                        Button(
                                            onClick = {
                                                val targetUri = uriToConfirm
                                                val shouldMerge = mergeStatsOnImport && currentStatsCount > 0
                                                pendingImportUri = null
                                                pendingImportPreview = null
                                                backupBusy = true
                                                backupStatusMessage = null
                                                cs.launch {
                                                    val res = BackupManager.importBackupFromUri(
                                                        context = context,
                                                        uri = targetUri,
                                                        mergeStats = shouldMerge,
                                                    )
                                                    backupBusy = false
                                                    res.onSuccess { restored ->
                                                        backupStatusIsError = false
                                                        backupStatusMessage = context.getString(
                                                            R.string.backup_import_success,
                                                            restored.settingsCount,
                                                            restored.statsEventCount,
                                                        )
                                                    }.onFailure { err ->
                                                        backupStatusIsError = true
                                                        backupStatusMessage = context.getString(
                                                            if (err is InvalidBackupException) R.string.backup_error_invalid
                                                            else R.string.backup_error_io
                                                        )
                                                    }
                                                }
                                            }
                                        ) {
                                            Text(stringResource(Res.string.backup_restore_button))
                                        }
                                    },
                                    dismissButton = {
                                        TextButton(
                                            onClick = {
                                                pendingImportUri = null
                                                pendingImportPreview = null
                                            }
                                        ) {
                                            Text(stringResource(Res.string.cancel))
                                        }
                                    },
                                )
                            }

                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(bottom = 32.dp)
                                    .navigationBarsPadding()
                            ) {
                                SectionHeader(stringResource(Res.string.settings_track_display))

                                PreferenceItem(
                                    title = stringResource(Res.string.settings_show_track_number),
                                    value = stringResource(if (showTrackNumber) Res.string.yes else Res.string.no),
                                    description = stringResource(Res.string.settings_show_track_number_desc),
                                    modifier = Modifier.clickable { Preferences.showTrackNumber.set(!showTrackNumber) },
                                    leadingContent = { Icon(Icons.Default.FormatListNumbered, contentDescription = null) },
                                    tailingContent = {
                                        Switch(
                                            checked = showTrackNumber,
                                            onCheckedChange = { Preferences.showTrackNumber.set(it) }
                                        )
                                    }
                                )

                                PreferenceItem(
                                    title = stringResource(Res.string.settings_show_track_duration),
                                    value = stringResource(if (showTrackDuration) Res.string.yes else Res.string.no),
                                    description = stringResource(Res.string.settings_show_track_duration_desc),
                                    modifier = Modifier.clickable { Preferences.showTrackDuration.set(!showTrackDuration) },
                                    leadingContent = { Icon(Icons.Default.Timer, contentDescription = null) },
                                    tailingContent = {
                                        Switch(
                                            checked = showTrackDuration,
                                            onCheckedChange = { Preferences.showTrackDuration.set(it) }
                                        )
                                    }
                                )

                                PreferenceItem(
                                    title = stringResource(Res.string.settings_online_lyrics),
                                    value = stringResource(if (onlineLyricsEnabled) Res.string.yes else Res.string.no),
                                    description = stringResource(Res.string.settings_online_lyrics_desc),
                                    modifier = Modifier.clickable { Preferences.onlineLyricsEnabled.set(!onlineLyricsEnabled) },
                                    leadingContent = { Icon(Icons.Default.Lyrics, contentDescription = null) },
                                    tailingContent = {
                                        Switch(
                                            checked = onlineLyricsEnabled,
                                            onCheckedChange = { Preferences.onlineLyricsEnabled.set(it) }
                                        )
                                    }
                                )

                                PreferenceItem(
                                    title = stringResource(Res.string.settings_online_album_info),
                                    value = stringResource(if (onlineAlbumInfoEnabled) Res.string.yes else Res.string.no),
                                    description = stringResource(Res.string.settings_online_album_info_desc),
                                    modifier = Modifier.clickable { Preferences.onlineAlbumInfoEnabled.set(!onlineAlbumInfoEnabled) },
                                    leadingContent = { Icon(Icons.Default.AutoStories, contentDescription = null) },
                                    tailingContent = {
                                        Switch(
                                            checked = onlineAlbumInfoEnabled,
                                            onCheckedChange = { Preferences.onlineAlbumInfoEnabled.set(it) }
                                        )
                                    }
                                )

                                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                                SectionHeader(stringResource(Res.string.settings_library_storage))

                                PreferenceItem(
                                    title = stringResource(Res.string.scan_device_music),
                                    value = stringResource(if (scanDeviceMusic) Res.string.yes else Res.string.no),
                                    modifier = Modifier.clickable {
                                        Preferences.scanDeviceMusic.set(!scanDeviceMusic)
                                        Preferences.requestLibraryRescan()
                                    },
                                    leadingContent = { Icon(Icons.Default.LibraryMusic, contentDescription = null) },
                                    tailingContent = {
                                        Switch(
                                            checked = scanDeviceMusic,
                                            onCheckedChange = {
                                                Preferences.scanDeviceMusic.set(it)
                                                Preferences.requestLibraryRescan()
                                            }
                                        )
                                    }
                                )

                                PreferenceItem(
                                    title = stringResource(Res.string.music_library_folder),
                                    value = libraryFolder.toString(),
                                    modifier = Modifier.clickable { folderPickerLauncher.launch(null) },
                                    leadingContent = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                                )

                                PreferenceItem(
                                    title = stringResource(Res.string.open_audio_files),
                                    value = stringResource(Res.string.action_choose_library),
                                    modifier = Modifier.clickable { audioFilesPickerLauncher.launch(arrayOf("audio/*")) },
                                    leadingContent = { Icon(Icons.Default.AudioFile, contentDescription = null) },
                                )

                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                                SectionHeader(stringResource(Res.string.settings_backup))

                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = stringResource(Res.string.backup_info_desc),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = stringResource(Res.string.backup_current_stats, currentStatsCount),
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }

                                backupStatusMessage?.let { msg ->
                                    Surface(
                                        color = if (backupStatusIsError) {
                                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                                        } else {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                        },
                                        border = BorderStroke(
                                            1.dp,
                                            if (backupStatusIsError) {
                                                MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                                            } else {
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                            },
                                        ),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 6.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (backupStatusIsError) Icons.Default.ErrorOutline else Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = if (backupStatusIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(22.dp),
                                            )
                                            Text(
                                                text = msg,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                }

                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                                // Export Card
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(42.dp)
                                                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.UploadFile,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = stringResource(Res.string.backup_export_title),
                                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                )
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    text = stringResource(Res.string.backup_export_desc),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        Button(
                                            onClick = { exportLauncher.launch(BackupManager.defaultBackupFileName()) },
                                            enabled = !backupBusy,
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp),
                                        ) {
                                            if (backupBusy) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(18.dp),
                                                    strokeWidth = 2.dp,
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Default.UploadFile,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text(stringResource(Res.string.backup_export_action))
                                            }
                                        }
                                    }
                                }

                                // Import Card
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(42.dp)
                                                    .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Restore,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.secondary,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = stringResource(Res.string.backup_import_title),
                                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                )
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    text = stringResource(Res.string.backup_import_desc),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        FilledTonalButton(
                                            onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                                            enabled = !backupBusy,
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Restore,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(stringResource(Res.string.backup_import_action))
                                        }
                                    }
                                }

                                Spacer(Modifier.height(80.dp))
                            }
                        }

                        SettingsSection.LANGUAGE -> {
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(bottom = 32.dp)
                                    .navigationBarsPadding()
                            ) {
                                SectionHeader(stringResource(Res.string.settings_language))

                                val availableLanguages = listOf(
                                    "" to Res.string.language_system_default,
                                    "pt-BR" to null,
                                    "es" to null,
                                    "en" to null,
                                    "de" to null,
                                    "fr" to null,
                                    "it" to null,
                                    "ru" to null,
                                    "hr" to null,
                                )

                                for ((tag, res) in availableLanguages) {
                                    val isSelected = appLanguage == tag
                                    val displayName = if (res != null) stringResource(res) else getLanguageDisplayName(tag)
                                    Surface(
                                        onClick = { Preferences.appLanguage.set(tag) },
                                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f) else Color.Transparent,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                                        ) {
                                            Text(
                                                text = displayName,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f)
                                            )
                                            RadioButton(
                                                selected = isSelected,
                                                onClick = { Preferences.appLanguage.set(tag) }
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(80.dp))
                            }
                        }

                        SettingsSection.ABOUT -> {
                            val uriHandler = LocalUriHandler.current
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(bottom = 32.dp)
                                    .navigationBarsPadding()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 24.dp, bottom = 16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Image(
                                            painter = painterResource(R.drawable.ic_app_logo),
                                            contentDescription = stringResource(Res.string.app_name),
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(84.dp)
                                                .clip(RoundedCornerShape(20.dp))
                                        )
                                        Text(
                                            text = stringResource(Res.string.app_name),
                                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onBackground
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                        ) {
                                            Text(
                                                text = "Android • v$installedVersion",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }

                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                                SectionHeader(stringResource(Res.string.about_updates_title))

                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        when (val state = updateCheckState) {
                                            UpdateCheckState.Idle -> {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.SystemUpdate,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(22.dp)
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = stringResource(Res.string.update_current_version, installedVersion),
                                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                            color = MaterialTheme.colorScheme.onSurface
                                                        )
                                                        if (lastUpdateCheckMs > 0L) {
                                                            val formattedDate = remember(lastUpdateCheckMs) {
                                                                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                                                    .format(Date(lastUpdateCheckMs))
                                                            }
                                                            Text(
                                                                text = stringResource(Res.string.update_last_checked, formattedDate),
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            UpdateCheckState.Checking -> {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(20.dp),
                                                        strokeWidth = 2.5.dp
                                                    )
                                                    Text(
                                                        text = stringResource(Res.string.update_checking),
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                }
                                            }
                                            is UpdateCheckState.UpdateAvailable -> {
                                                val release = state.release
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.NewReleases,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(24.dp)
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = stringResource(Res.string.update_notif_available_title),
                                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                        Text(
                                                            text = stringResource(
                                                                Res.string.update_version_transition,
                                                                release.currentVersion,
                                                                release.latestVersion
                                                            ),
                                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                            color = MaterialTheme.colorScheme.onSurface
                                                        )
                                                    }
                                                }
                                                if (release.releaseNotes.isNotBlank()) {
                                                    Surface(
                                                        shape = RoundedCornerShape(12.dp),
                                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .heightIn(max = 240.dp)
                                                    ) {
                                                        MarkdownReleaseNotes(
                                                            markdown = release.releaseNotes,
                                                            compact = true,
                                                            modifier = Modifier
                                                                .verticalScroll(rememberScrollState())
                                                                .padding(12.dp)
                                                        )
                                                    }
                                                }
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    OutlinedButton(
                                                        onClick = { AppUpdateManager.openDialog(release) },
                                                        modifier = Modifier.weight(1f)
                                                    ) {
                                                        Text(stringResource(Res.string.update_action_view_notes))
                                                    }
                                                    Button(
                                                        onClick = {
                                                            AppUpdateManager.openDialog(release)
                                                            cs.launch {
                                                                AppUpdateManager.downloadAndInstallUpdate(context, release)
                                                            }
                                                        },
                                                        modifier = Modifier.weight(1f)
                                                    ) {
                                                        Text(
                                                            stringResource(
                                                                if (release.apkDownloadUrl != null) Res.string.update_action_install_now
                                                                else Res.string.update_action_download
                                                            )
                                                        )
                                                    }
                                                }
                                            }
                                            is UpdateCheckState.UpToDate -> {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.CheckCircle,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(22.dp)
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = stringResource(Res.string.update_notif_up_to_date_title),
                                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                            color = MaterialTheme.colorScheme.onSurface
                                                        )
                                                        Text(
                                                            text = stringResource(Res.string.update_notif_up_to_date_text, state.currentVersion),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                                val currentNotes = state.releaseNotes
                                                if (!currentNotes.isNullOrBlank()) {
                                                    Text(
                                                        text = stringResource(Res.string.update_whats_new_current),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.primary,
                                                    )
                                                    Surface(
                                                        shape = RoundedCornerShape(12.dp),
                                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .heightIn(max = 240.dp)
                                                    ) {
                                                        MarkdownReleaseNotes(
                                                            markdown = currentNotes,
                                                            compact = true,
                                                            modifier = Modifier
                                                                .verticalScroll(rememberScrollState())
                                                                .padding(12.dp)
                                                        )
                                                    }
                                                }
                                                state.release?.let { currentRelease ->
                                                    OutlinedButton(
                                                        onClick = { AppUpdateManager.openDialog(currentRelease) },
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Text(stringResource(Res.string.update_action_view_notes))
                                                    }
                                                }
                                            }
                                            is UpdateCheckState.Error -> {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.ErrorOutline,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.error,
                                                        modifier = Modifier.size(22.dp)
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = stringResource(Res.string.update_check_error_title),
                                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                            color = MaterialTheme.colorScheme.error
                                                        )
                                                        Text(
                                                            text = state.message,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        FilledTonalButton(
                                            onClick = { requestNotificationPermissionIfNeeded(runManualCheckAfter = true) },
                                            enabled = updateCheckState !is UpdateCheckState.Checking,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(stringResource(Res.string.update_check_now))
                                        }
                                    }
                                }

                                Spacer(Modifier.height(10.dp))
                                var updateFreqExpanded by remember { mutableStateOf(false) }
                                ExpandableSettingsCard(
                                    title = stringResource(Res.string.update_auto_check_title),
                                    currentValue = stringResource(updateCheckFrequency.titleRes),
                                    icon = Icons.Default.Schedule,
                                    expanded = updateFreqExpanded,
                                    onToggle = { updateFreqExpanded = !updateFreqExpanded },
                                ) {
                                    UpdateCheckFrequency.entries.forEach { freq ->
                                        val selected = updateCheckFrequency == freq
                                        Surface(
                                            onClick = {
                                                Preferences.updateCheckFrequency.set(freq)
                                                AppUpdateManager.schedulePeriodicChecks(context)
                                                if (freq != UpdateCheckFrequency.MANUAL) {
                                                    requestNotificationPermissionIfNeeded(runManualCheckAfter = false)
                                                }
                                                updateFreqExpanded = false
                                            },
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.30f)
                                            } else {
                                                Color.Transparent
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 2.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                RadioButton(
                                                    selected = selected,
                                                    onClick = null
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = stringResource(freq.titleRes),
                                                        style = MaterialTheme.typography.titleSmall.copy(
                                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                                        ),
                                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = stringResource(freq.descRes),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                                SectionHeader(stringResource(Res.string.about_android_port_title))

                                Surface(
                                    onClick = {
                                        try {
                                            uriHandler.openUri("https://github.com/FelipePF")
                                        } catch (_: Exception) {}
                                    },
                                    color = Color.Transparent,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Image(
                                            painter = painterResource(R.drawable.avatar_felipepf),
                                            contentDescription = "FelipePF",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "FelipePF",
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(Res.string.about_port_profile_desc),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }

                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = stringResource(Res.string.about_port_features_desc),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }

                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                                SectionHeader(stringResource(Res.string.about_original_creator_title))

                                Surface(
                                    onClick = {
                                        try {
                                            uriHandler.openUri("https://github.com/MMarco94")
                                        } catch (_: Exception) {}
                                    },
                                    color = Color.Transparent,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Image(
                                            painter = painterResource(R.drawable.avatar_mmarco94),
                                            contentDescription = "MMarco94",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "MMarco94",
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(Res.string.about_original_creator_desc),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }

                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                                SectionHeader(stringResource(Res.string.about_font_inter_title))

                                Surface(
                                    color = Color.Transparent,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .background(
                                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                                                    shape = CircleShape
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.TextFields,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.tertiary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Inter (Rasmus Andersson)",
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(Res.string.about_font_inter_desc),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }

                                Surface(
                                    color = Color.Transparent,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .background(
                                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                                                    shape = CircleShape
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.TextFields,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.tertiary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Space Grotesk (Florian Karsten)",
                                                style = MaterialTheme.typography.titleMedium.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontFamily = SpaceGroteskFontFamily,
                                                ),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(Res.string.about_font_space_grotesk_desc),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }

                                Surface(
                                    color = Color.Transparent,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .background(
                                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                                                    shape = CircleShape
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.TextFields,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.tertiary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Silkscreen (Jason Kottke)",
                                                style = MaterialTheme.typography.titleMedium.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontFamily = SilkscreenFontFamily,
                                                ),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(Res.string.about_font_silkscreen_desc),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }

                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                                SectionHeader(stringResource(Res.string.about_support_title))

                                Surface(
                                    onClick = {
                                        try {
                                            uriHandler.openUri("https://ko-fi.com/felipelodbrock")
                                        } catch (_: Exception) {}
                                    },
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .background(
                                                        color = MaterialTheme.colorScheme.primaryContainer,
                                                        shape = CircleShape
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.LocalCafe,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = stringResource(Res.string.about_kofi_title),
                                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = "ko-fi.com/felipelodbrock",
                                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }

                                        Text(
                                            text = stringResource(Res.string.about_kofi_desc),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )

                                        Button(
                                            onClick = {
                                                try {
                                                    uriHandler.openUri("https://ko-fi.com/felipelodbrock")
                                                } catch (_: Exception) {}
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Favorite,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(stringResource(Res.string.about_kofi_button))
                                            Spacer(Modifier.width(6.dp))
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }

                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                                SectionHeader(stringResource(Res.string.about_tour_section))

                                Surface(
                                    onClick = { io.github.felipepf.semifusa.AppState.openOnboarding.value = true },
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(42.dp)
                                                .background(
                                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                                    shape = CircleShape,
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Explore,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(Res.string.about_tour_title),
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(Res.string.about_tour_desc),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }

                                Spacer(Modifier.height(80.dp))
                            }
                        }
                    }
                }
            }
        }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)
    )
}

@Composable
private fun ExpandableSettingsCard(
    title: String,
    currentValue: String,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    currentValueFontFamily: androidx.compose.ui.text.font.FontFamily? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(220),
        label = "expandableSettingsChevron",
    )
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f),
        border = BorderStroke(
            width = 1.dp,
            color = if (expanded) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.34f)
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(12.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = currentValue,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Medium,
                            fontFamily = currentValueFontFamily ?: MaterialTheme.typography.bodySmall.fontFamily,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    modifier = Modifier.size(30.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer { rotationZ = chevronRotation },
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                ) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                    content()
                }
            }
        }
    }
}

@Composable
private fun SettingsCategoryItem(
    title: String,
    description: String,
    icon: ImageVector,
    accent: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.40f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.34f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(
                        color = accent.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(13.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Default.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

private fun resolveTreeUriToPath(treeUri: Uri): Path? {
    return try {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val split = docId.split(":")
        if (split.size >= 2) {
            val type = split[0]
            val relPath = split[1]
            if ("primary".equals(type, ignoreCase = true)) {
                val base = Environment.getExternalStorageDirectory()
                File(base, relPath).toPath()
            } else {
                File("/storage/$type/$relPath").takeIf { it.exists() }?.toPath()
            }
        } else null
    } catch (_: Exception) {
        null
    }
}

private fun copyDocumentTree(context: android.content.Context, dir: DocumentFile, targetDir: File) {
    targetDir.mkdirs()
    for (file in dir.listFiles()) {
        if (file.isDirectory) {
            copyDocumentTree(context, file, File(targetDir, file.name ?: "dir"))
        } else {
            val name = file.name ?: continue
            val dest = File(targetDir, name)
            try {
                context.contentResolver.openInputStream(file.uri)?.use { input ->
                    dest.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            } catch (_: Exception) {
            }
        }
    }
}

@Composable
private fun PreferenceItem(
    title: String,
    value: String = "",
    description: String? = null,
    modifier: Modifier = Modifier,
    leadingContent: @Composable () -> Unit = {},
    tailingContent: @Composable () -> Unit = {},
    content: @Composable () -> Unit = {},
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            leadingContent()
            Column(
                modifier = Modifier.weight(1f, fill = true),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.fillMaxWidth(),
                    softWrap = true,
                )
                if (description != null && description.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                        softWrap = true,
                    )
                } else if (value.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                        softWrap = true,
                    )
                }
            }
            tailingContent()
        }
        content()
    }
}

@Composable
private fun getLanguageDisplayName(tag: String): String {
    return when (tag) {
        "pt-BR" -> "Português (Brasil)"
        "es" -> "Español"
        "en" -> "English"
        "de" -> "Deutsch"
        "fr" -> "Français"
        "it" -> "Italiano"
        "ru" -> "Русский"
        "hr" -> "Hrvatski"
        else -> stringResource(Res.string.language_system_default)
    }
}
