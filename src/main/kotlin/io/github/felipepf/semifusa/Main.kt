package io.github.felipepf.semifusa

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import io.github.felipepf.semifusa.audio.AudioOutputMonitor
import io.github.felipepf.semifusa.audio.PlayerController
import io.github.felipepf.semifusa.audio.Position
import io.github.felipepf.semifusa.audio.WaveformPreloader
import io.github.felipepf.semifusa.data.Library
import io.github.felipepf.semifusa.data.LibraryCache
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.data.SongQueue
import io.github.felipepf.semifusa.data.toLibrary
import io.github.felipepf.semifusa.ui.*
import io.github.felipepf.semifusa.utils.AppUpdateManager
import io.github.felipepf.semifusa.utils.FoldPosture
import io.github.felipepf.semifusa.utils.LocalFoldPosture
import io.github.felipepf.semifusa.utils.Preferences
import io.github.felipepf.semifusa.utils.UpdateDownloadState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import java.nio.file.Path
import java.util.Locale
import kotlin.time.Clock

val APP_EXECUTION_START = Clock.System.now()
val playerController = staticCompositionLocalOf<PlayerController> { throw IllegalStateException() }
val LocalAppearanceSettings = compositionLocalOf<AppearanceSettings> { throw IllegalStateException() }
/** False when covered by a full-screen window (AudioLab/Settings/Stats) or off-screen in HorizontalPager. */
val LocalUiActive = compositionLocalOf { true }

object AppContextHolder {
    @Volatile
    var appContext: Context? = null

    @Volatile
    var isAppInForeground: Boolean = false
}

object AppState {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val intentFiles = MutableStateFlow<List<Path>>(emptyList())
    val openAudioLab = MutableStateFlow(false)
    val openStats = MutableStateFlow(false)
    val openOnboarding = MutableStateFlow(false)

    @Volatile
    var activeActivity: ComponentActivity? = null

    val musicLibrary: StateFlow<Library?> by lazy {
        combine(
            Preferences.libraryFolder.flow,
            Preferences.extraPaths.flow,
            intentFiles,
        ) { libFolder, extra, fromIntent ->
            setOf(libFolder) + extra + fromIntent
        }
            .toLibrary()
            .stateIn(appScope, started = SharingStarted.Eagerly, initialValue = null)
    }

    val player: PlayerController by lazy {
        PlayerController(
            coroutineScope = appScope,
            quit = { activeActivity?.moveTaskToBack(true) },
            raise = {},
            musicLibrary = musicLibrary,
        )
    }

    init {
        appScope.launch {
            combine(
                musicLibrary.filterNotNull(),
                Preferences.realWaveform.flow,
            ) { lib, realEnabled ->
                lib to realEnabled
            }.collectLatest { (lib, realEnabled) ->
                if (realEnabled && lib.songs.isNotEmpty()) {
                    WaveformPreloader.start(appScope, lib.songs)
                } else {
                    WaveformPreloader.cancel()
                }
            }
        }
    }
}

fun applyLocale(context: Context, languageTag: String): Context {
    val locale = if (languageTag.isEmpty()) {
        Locale.getDefault()
    } else {
        Locale.forLanguageTag(languageTag)
    }
    Locale.setDefault(locale)
    val config = Configuration(context.resources.configuration)
    config.setLocale(locale)
    config.setLayoutDirection(locale)
    return context.createConfigurationContext(config)
}

class MainActivity : ComponentActivity() {

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (io.github.felipepf.semifusa.audio.CastPlaybackManager.onDispatchVolumeKeyEvent(event)) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveStatusBar()
        }
    }

    private fun applyImmersiveStatusBar() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars())
    }

    override fun attachBaseContext(newBase: Context) {
        val prefs = newBase.getSharedPreferences("semifusa_prefs", Context.MODE_PRIVATE)
        val lang = prefs.getString("app_language", "") ?: ""
        val localized = if (lang.isNotEmpty()) applyLocale(newBase, lang) else newBase
        super.attachBaseContext(localized)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppContextHolder.appContext = applicationContext
        AppState.activeActivity = this
        AppState.appScope.launch(Dispatchers.IO) {
            AudioOutputMonitor.start()
            io.github.felipepf.semifusa.audio.ParametricEqManager.startHeadsetMonitoring()
            io.github.felipepf.semifusa.data.PlaylistManager.loadPlaylists()
            AppUpdateManager.schedulePeriodicChecks(applicationContext)
            AppUpdateManager.cleanupOldUpdateApks(applicationContext)
            delay(800L)
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                io.github.felipepf.semifusa.audio.CastPlaybackManager.ensureInitialized(applicationContext)
            }
            delay(1700L)
            AppUpdateManager.checkAutomaticallyIfDue(applicationContext)
        }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        applyImmersiveStatusBar()

        handleViewIntent(intent)
        handleUpdateIntent(intent)

        setContent {
            val permissionToRequest = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Manifest.permission.READ_MEDIA_AUDIO
            } else {
                Manifest.permission.READ_EXTERNAL_STORAGE
            }

            val permissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted && AppState.musicLibrary.value?.songs.isNullOrEmpty()) {
                    Preferences.requestLibraryRescan()
                }
            }

            LaunchedEffect(Unit) {
                val hasPerm = ContextCompat.checkSelfPermission(
                    this@MainActivity,
                    permissionToRequest
                ) == PackageManager.PERMISSION_GRANTED
                if (!hasPerm) {
                    permissionLauncher.launch(permissionToRequest)
                }
            }

            val cs = rememberCoroutineScope()
            var selectedPanel by remember { mutableStateOf(Panel.HOME) }
            var libraryTab: LibraryHeaderTab? by remember { mutableStateOf(null) }
            val filesFromArgs by AppState.intentFiles.collectAsState()

            val library by remember {
                val ms = mutableStateOf<Library?>(AppState.musicLibrary.value)
                var done = false
                cs.launch(start = CoroutineStart.UNDISPATCHED) {
                    AppState.musicLibrary
                        .onEach { lib ->
                            if (lib != null && !done) {
                                done = true
                                if (filesFromArgs.isNotEmpty()) {
                                    val queue = createQueue(lib, filesFromArgs)
                                    if (queue != null) {
                                        AppState.player.transformQueue { queue to Position.Current }
                                        AppState.player.play()
                                        selectedPanel = Panel.PLAYER
                                    }
                                }
                            }
                        }
                        .collect { ms.value = it }
                }
                ms
            }

            var openSettings by remember { mutableStateOf(false) }
            val openAudioLab by AppState.openAudioLab.collectAsState()
            val openStats by AppState.openStats.collectAsState()
            val onboardingCompleted by Preferences.onboardingCompleted.state
            val openOnboardingManual by AppState.openOnboarding.collectAsState()
            val showOnboarding = !onboardingCompleted || openOnboardingManual
            val updateDialogRelease by AppUpdateManager.dialogRelease.collectAsState()
            val systemAppearance by systemAppearanceSettings()

            BackHandler(enabled = true) {
                when {
                    showOnboarding -> {
                        Preferences.onboardingCompleted.set(true)
                        AppState.openOnboarding.value = false
                    }
                    openStats -> AppState.openStats.value = false
                    openAudioLab -> AppState.openAudioLab.value = false
                    openSettings -> openSettings = false
                    libraryTab != null -> libraryTab = null
                    selectedPanel != Panel.HOME -> selectedPanel = Panel.HOME
                    else -> moveTaskToBack(true)
                }
            }

            val currentLang by Preferences.appLanguage.state
            val targetLocale = remember(currentLang) {
                if (currentLang.isEmpty()) {
                    android.content.res.Resources.getSystem().configuration.locales[0] ?: Locale.getDefault()
                } else {
                    Locale.forLanguageTag(currentLang)
                }
            }
            var appliedLang by remember { mutableStateOf(currentLang) }
            LaunchedEffect(currentLang, targetLocale) {
                if (currentLang == appliedLang) return@LaunchedEffect
                appliedLang = currentLang
                Locale.setDefault(targetLocale)
                val config = Configuration(resources.configuration)
                config.setLocale(targetLocale)
                config.setLayoutDirection(targetLocale)
                @Suppress("DEPRECATION")
                resources.updateConfiguration(config, resources.displayMetrics)
                AppContextHolder.appContext?.resources?.let { appRes ->
                    @Suppress("DEPRECATION")
                    appRes.updateConfiguration(config, appRes.displayMetrics)
                }
            }

            var windowFoldState by remember { mutableStateOf(FoldPosture()) }
            var hingeAngleHalfOpen by remember { mutableStateOf(false) }

            DisposableEffect(this@MainActivity) {
                val activity = this@MainActivity
                var windowJob: Job? = null
                val sensorManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    activity.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
                } else {
                    null
                }
                val hingeSensor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    sensorManager?.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE)
                } else {
                    null
                }
                val hingeListener = if (hingeSensor != null) {
                    object : SensorEventListener {
                        override fun onSensorChanged(event: SensorEvent?) {
                            val angle = event?.values?.firstOrNull() ?: return
                            val next = when {
                                angle in 45f..155f -> true
                                angle < 30f || angle > 165f -> false
                                else -> hingeAngleHalfOpen
                            }
                            if (next != hingeAngleHalfOpen) {
                                hingeAngleHalfOpen = next
                            }
                        }
                        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
                    }
                } else {
                    null
                }

                fun startFoldTracking() {
                    if (windowJob?.isActive != true) {
                        windowJob = cs.launch(Dispatchers.Main.immediate) {
                            try {
                                WindowInfoTracker.getOrCreate(activity)
                                    .windowLayoutInfo(activity)
                                    .collect { layoutInfo ->
                                        val foldingFeature = layoutInfo.displayFeatures
                                            .filterIsInstance<FoldingFeature>()
                                            .firstOrNull()
                                        val bounds = foldingFeature?.bounds
                                        windowFoldState = if (foldingFeature != null && bounds != null) {
                                            FoldPosture(
                                                hasFoldingFeature = true,
                                                isHalfOpened = foldingFeature.state == FoldingFeature.State.HALF_OPENED,
                                                isHorizontalFold = foldingFeature.orientation == FoldingFeature.Orientation.HORIZONTAL,
                                                hingeTopPx = bounds.top,
                                                hingeBottomPx = bounds.bottom,
                                                hingeLeftPx = bounds.left,
                                                hingeRightPx = bounds.right,
                                            )
                                        } else {
                                            FoldPosture()
                                        }
                                    }
                            } catch (_: Throwable) {
                                windowFoldState = FoldPosture()
                            }
                        }
                    }
                    if (hingeSensor != null && hingeListener != null) {
                        try {
                            sensorManager?.registerListener(hingeListener, hingeSensor, SensorManager.SENSOR_DELAY_NORMAL)
                        } catch (_: Throwable) {
                        }
                    }
                }

                fun stopFoldTracking() {
                    windowJob?.cancel()
                    windowJob = null
                    if (hingeListener != null) {
                        try {
                            sensorManager?.unregisterListener(hingeListener)
                        } catch (_: Throwable) {
                        }
                    }
                }

                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_START -> startFoldTracking()
                        Lifecycle.Event.ON_STOP -> stopFoldTracking()
                        else -> {}
                    }
                }
                activity.lifecycle.addObserver(observer)
                if (activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                    startFoldTracking()
                }
                onDispose {
                    activity.lifecycle.removeObserver(observer)
                    stopFoldTracking()
                }
            }

            val foldPosture = remember(windowFoldState, hingeAngleHalfOpen) {
                windowFoldState.copy(isHingeAngleHalfOpen = hingeAngleHalfOpen)
            }

            val baseConfig = LocalConfiguration.current
            val localizedResources = remember(baseConfig, targetLocale) {
                val cfg = Configuration(baseConfig).apply {
                    setLocale(targetLocale)
                    setLayoutDirection(targetLocale)
                }
                createConfigurationContext(cfg).resources
            }

            CompositionLocalProvider(
                LocalConfiguration provides localizedResources.configuration,
                org.jetbrains.compose.resources.LocalLocalizedResources provides localizedResources,
                playerController provides AppState.player,
                LocalAppearanceSettings provides systemAppearance,
                LocalFoldPosture provides foldPosture,
            ) {
                MaterialTheme(
                    colorScheme = SemifusaTheme.getDefaultScheme(),
                    typography = SemifusaTheme.typography,
                    shapes = SemifusaTheme.shapes,
                ) {
                    Scaled {
                        Box(Modifier.fillMaxSize()) {
                            val isMainUiActive = !openSettings && !openAudioLab && !openStats && !showOnboarding
                            CompositionLocalProvider(LocalUiActive provides isMainUiActive) {
                                LogFirstDraw("Main Window (${if (library == null) "loading" else "loaded"})")
                                App(
                                    library = library,
                                    selectedPanel = selectedPanel,
                                    selectPanel = { selectedPanel = it },
                                    openSettings = { openSettings = true },
                                    closeApp = { moveTaskToBack(true) },
                                    libraryTab = libraryTab,
                                    selectLibraryTab = { libraryTab = it },
                                )
                            }
                            if (openSettings) {
                                AppSettingsWindow { openSettings = false }
                            }
                            if (openAudioLab) {
                                AudioLabWindow { AppState.openAudioLab.value = false }
                            }
                            if (openStats) {
                                StatsWindow(
                                    library = library,
                                    player = AppState.player,
                                ) { AppState.openStats.value = false }
                            }
                            if (showOnboarding) {
                                OnboardingWindow(
                                    isReplayFromSettings = openOnboardingManual,
                                    onFinish = { AppState.openOnboarding.value = false },
                                )
                            }
                            val releaseForDialog = updateDialogRelease
                            if (releaseForDialog != null) {
                                AppUpdateDialog(
                                    release = releaseForDialog,
                                    onDismiss = { AppUpdateManager.dismissDialog() },
                                )
                            }
                            HeadsetConnectBubbleHost()
                        }
                    }
                }
            }
        }
        // Compose paints 100% of the window; clearing DecorView's default windowBackground eliminates 1 full-screen overdraw pass per frame
        window.setBackgroundDrawable(null)
    }

    override fun onResume() {
        super.onResume()
        val pending = AppUpdateManager.downloadState.value
        if (pending is UpdateDownloadState.NeedsInstallPermission &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.canRequestPackageInstalls()
        ) {
            AppUpdateManager.launchApkInstaller(this, pending.apkFile)
        }
    }

    override fun onStart() {
        super.onStart()
        AppContextHolder.isAppInForeground = true
        io.github.felipepf.semifusa.audio.PlaybackService.dismissTrackChangePopup(this)
        io.github.felipepf.semifusa.widget.DailyQuoteWidgetProvider.updateAllWidgets(this)
    }

    override fun onStop() {
        AppContextHolder.isAppInForeground = false
        AppState.player.flushListeningStatsNow()
        super.onStop()
    }

    override fun onDestroy() {
        AppState.player.flushListeningStatsNow()
        if (AppState.activeActivity === this) {
            AppState.activeActivity = null
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleViewIntent(intent)
        handleUpdateIntent(intent)
    }

    private fun handleUpdateIntent(intent: Intent?) {
        AppUpdateManager.openDialogFromIntent(intent)
    }

    private fun handleViewIntent(intent: Intent?) {
        val dataUri: Uri = intent?.data ?: return
        if (intent.action == Intent.ACTION_VIEW) {
            AppState.appScope.launch(Dispatchers.IO) {
                try {
                    val doc = DocumentFile.fromSingleUri(this@MainActivity, dataUri)
                    val fileName = doc?.name ?: "opened_${dataUri.hashCode()}.mp3"
                    val importDir = File(filesDir, "imported_music/opened")
                    importDir.mkdirs()
                    val dest = File(importDir, fileName)
                    contentResolver.openInputStream(dataUri)?.use { input ->
                        dest.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    val path = dest.toPath()
                    LibraryCache.invalidate()
                    AppState.intentFiles.value = listOf(path)
                    Preferences.extraPaths.set(Preferences.extraPaths.get() + path)
                } catch (_: Exception) {
                }
            }
        }
    }
}

private fun createQueue(library: Library, filesFromArgs: List<Path>): SongQueue? {
    val songs = filesFromArgs
        .flatMap { arg ->
            library.songs
                .filter { s -> s.file.startsWith(arg) }
                .sortedWith(compareBy<Song> { it.disk }.thenBy { it.track }.thenBy { it.file })
        }
    return if (songs.isEmpty()) {
        null
    } else {
        val songsKeys = songs.map { it.uniqueKey }
        SongQueue(
            originalSongs = songsKeys,
            songs = songsKeys,
            songsByKey = songs.associateBy { it.uniqueKey },
            position = 0,
        )
    }
}
