package io.github.felipepf.semifusa.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.felipepf.semifusa.audio.AudioLabManager
import io.github.felipepf.semifusa.audio.AudioLabSnapshot
import io.github.felipepf.semifusa.audio.PlaybackService
import io.github.felipepf.semifusa.generated.resources.*
import io.github.felipepf.semifusa.utils.Preferences
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

private enum class AudioLabTab {
    QUAD_VIEW,
    OSCILLOSCOPE,
    SPECTROGRAM,
    WAVEFORM_SPLIT,
    GONIOMETER
}

// Retro Monochrome Terminal Studio Palette (Zero runtime overhead)
private val DarkStudioBg = Color(0xFF060709)
private val CardSurfaceBg = Color(0xFF0C0E12)
private val GridColor = Color(0xFF232832)
private val GridSubtleColor = Color(0xFF161A22)
private val TextMutedColor = Color(0xFF8C94A3)

private val ColorCyan = Color(0xFFFFFFFF)      // Crisp terminal white (primary trace / active UI)
private val ColorMagenta = Color(0xFFFFB84D)   // Warm amber (CH2 R trace)
private val ColorGreen = Color(0xFFE6EBF5)     // Soft bright white
private val ColorAmber = Color(0xFFFFB84D)     // Vintage amber
private val ColorViolet = Color(0xFF5CE1E6)    // Terminal cyan
private val ColorRed = Color(0xFFFF4D6D)       // Clipping / anti-phase alert

private fun Modifier.crtScanlines(): Modifier = this.drawWithCache {
    val stepPx = 3.dp.toPx().coerceAtLeast(3f)
    val lineColor = Color.Black.copy(alpha = 0.16f)
    onDrawWithContent {
        drawContent()
        var y = 0f
        val w = size.width
        val h = size.height
        while (y < h) {
            drawLine(
                color = lineColor,
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1f,
            )
            y += stepPx
        }
    }
}

/**
 * Full-screen native Audio Lab Window.
 * Renders directly in the Activity window hierarchy with 100% native edge-to-edge insets,
 * guaranteeing the bottom visualizers (Spectrogram and Waveform Split) never pass the screen
 * or get obscured by Android's navigation bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioLabWindow(
    close: () -> Unit
) {
    // Escovar bit: Lifecycle-aware activation.
    // If the user leaves the window, minimizes the app, locks the screen, or receives a call,
    // DSP computation, audio tap duplication, and the analysis loop are 100% PAUSED immediately.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                AudioLabManager.setActive(true)
            } else if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                AudioLabManager.setActive(false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        AudioLabManager.setActive(true)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            AudioLabManager.setActive(false)
        }
    }

    // Keep as State<AudioLabSnapshot> so reads happen only in Draw phase (Canvas) -> 0 UI recompositions at 60 FPS
    val snapshotState = AudioLabManager.snapshotFlow.collectAsState()
    val currentlyPlaying = PlaybackService.getCurrentSong()
    var selectedTab by remember { mutableStateOf(AudioLabTab.QUAD_VIEW) }

    BackHandler(enabled = true) {
        close()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = DarkStudioBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = ColorCyan.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, ColorCyan.copy(alpha = 0.55f)),
                            modifier = Modifier.size(32.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = TerminalIcons.AudioLab,
                                    contentDescription = null,
                                    tint = ColorCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Spacer(Modifier.width(10.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "> ${stringResource(Res.string.audio_lab).uppercase()}",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = ColorCyan,
                                        fontSize = 14.sp,
                                        letterSpacing = 1.sp,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Surface(
                                    shape = RoundedCornerShape(2.dp),
                                    color = ColorCyan.copy(alpha = 0.14f),
                                    border = BorderStroke(0.8.dp, ColorCyan.copy(alpha = 0.5f)),
                                ) {
                                    Text(
                                        text = "60HZ",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 8.5.sp,
                                            color = ColorCyan,
                                        ),
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                    )
                                }
                            }
                            Text(
                                text = "$ ${currentlyPlaying?.title ?: stringResource(Res.string.audio_lab_no_audio)}",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    color = TextMutedColor,
                                    fontSize = 10.5.sp
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = close) {
                        Icon(
                            imageVector = TerminalIcons.SkipPrevious,
                            contentDescription = stringResource(Res.string.action_close),
                            tint = ColorCyan,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = close) {
                        Icon(
                            imageVector = TerminalIcons.Close,
                            contentDescription = stringResource(Res.string.cancel),
                            tint = ColorCyan.copy(alpha = 0.85f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DarkStudioBg,
                    titleContentColor = ColorCyan,
                    navigationIconContentColor = ColorCyan,
                    actionIconContentColor = ColorCyan
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            // Tab Selector Chips (Horizontally scrollable with zero clipping)
            ScrollableTabChips(
                selectedTab = selectedTab,
                onTabSelected = { selectedTab = it }
            )

            Spacer(Modifier.height(6.dp))

            // Main Content View (Strictly bounds to remaining viewport with weight(1f))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (selectedTab) {
                    AudioLabTab.QUAD_VIEW -> QuadVisualizerView(
                        snapshotState = snapshotState,
                        onSelectTab = { selectedTab = it }
                    )
                    AudioLabTab.OSCILLOSCOPE -> DetailedOscilloscopeView(snapshotState = snapshotState)
                    AudioLabTab.SPECTROGRAM -> DetailedSpectrogramView(snapshotState = snapshotState)
                    AudioLabTab.WAVEFORM_SPLIT -> DetailedWaveformSplitView(snapshotState = snapshotState)
                    AudioLabTab.GONIOMETER -> DetailedGoniometerView(snapshotState = snapshotState)
                }
            }

            Spacer(Modifier.height(4.dp))
        }
    }
}

/**
 * Backward compatibility alias for AudioLabWindow.
 */
@Composable
fun AudioLabDialog(
    onDismissRequest: () -> Unit
) {
    AudioLabWindow(close = onDismissRequest)
}

/**
 * Compact, embedded real-time Audio Lab panel for Foldable Flex / Tabletop Mode.
 * Displays user-selectable visualizer modes (defaulting to Spectrogram) and shares
 * the same zero-recomposition Draw-only canvases and reference-counted DSP tap.
 */
@Composable
fun EmbeddedAudioLabPanel(
    modifier: Modifier = Modifier,
    active: Boolean = true,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, active) {
        if (!active) {
            AudioLabManager.releaseLab("flex_mode")
            onDispose { AudioLabManager.releaseLab("flex_mode") }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    AudioLabManager.acquireLab("flex_mode")
                } else if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                    AudioLabManager.releaseLab("flex_mode")
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                AudioLabManager.acquireLab("flex_mode")
            }
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                AudioLabManager.releaseLab("flex_mode")
            }
        }
    }

    val snapshotState = AudioLabManager.snapshotFlow.collectAsState()
    val savedMode by Preferences.flexAudioLabMode.state
    val selectedTab = remember(savedMode) {
        AudioLabTab.entries.firstOrNull { it.name == savedMode } ?: AudioLabTab.SPECTROGRAM
    }

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = CardSurfaceBg.copy(alpha = 0.90f),
        border = BorderStroke(1.dp, GridColor),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val scrollState = rememberScrollState()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(scrollState),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val tabs: List<Pair<AudioLabTab, Int>> = listOf(
                    AudioLabTab.SPECTROGRAM to Res.string.audio_lab_tab_spectrogram,
                    AudioLabTab.OSCILLOSCOPE to Res.string.audio_lab_tab_oscilloscope,
                    AudioLabTab.WAVEFORM_SPLIT to Res.string.audio_lab_tab_waveform,
                    AudioLabTab.GONIOMETER to Res.string.audio_lab_tab_goniometer,
                    AudioLabTab.QUAD_VIEW to Res.string.audio_lab_tab_all,
                )
                tabs.forEach { (tab, labelRes) ->
                    val isSelected = selectedTab == tab
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = if (isSelected) ColorCyan.copy(alpha = 0.16f) else DarkStudioBg.copy(alpha = 0.85f),
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) ColorCyan.copy(alpha = 0.80f) else GridColor
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable { Preferences.flexAudioLabMode.set(tab.name) }
                    ) {
                        Text(
                            text = if (isSelected) "> ${stringResource(labelRes).uppercase()}" else stringResource(labelRes).uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 9.5.sp
                            ),
                            color = if (isSelected) ColorCyan else TextMutedColor,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(4.dp))
                    .background(DarkStudioBg)
                    .crtScanlines()
            ) {
                when (selectedTab) {
                    AudioLabTab.SPECTROGRAM -> SpectrogramCanvas(snapshotState = snapshotState, isCompact = true)
                    AudioLabTab.OSCILLOSCOPE -> OscilloscopeCanvas(snapshotState = snapshotState, isCompact = true)
                    AudioLabTab.WAVEFORM_SPLIT -> {
                        Box(Modifier.fillMaxSize()) {
                            WaveformSplitCanvas(snapshotState = snapshotState, isCompact = true)
                            Row(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                listOf(
                                    "M" to Color.White,
                                    "L" to ColorViolet,
                                    "M" to ColorAmber,
                                    "H" to ColorCyan
                                ).forEach { (label, col) ->
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .background(DarkStudioBg.copy(alpha = 0.85f), CircleShape)
                                            .border(0.7.dp, col, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 6.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = col
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                    AudioLabTab.GONIOMETER -> GoniometerCanvas(snapshotState = snapshotState, isCompact = true)
                    AudioLabTab.QUAD_VIEW -> QuadVisualizerView(
                        snapshotState = snapshotState,
                        onSelectTab = { Preferences.flexAudioLabMode.set(it.name) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ScrollableTabChips(
    selectedTab: AudioLabTab,
    onTabSelected: (AudioLabTab) -> Unit
) {
    val scrollState = rememberScrollState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val tabs: List<Pair<AudioLabTab, Int>> = listOf(
            AudioLabTab.QUAD_VIEW to Res.string.audio_lab_tab_all,
            AudioLabTab.OSCILLOSCOPE to Res.string.audio_lab_tab_oscilloscope,
            AudioLabTab.SPECTROGRAM to Res.string.audio_lab_tab_spectrogram,
            AudioLabTab.WAVEFORM_SPLIT to Res.string.audio_lab_tab_waveform,
            AudioLabTab.GONIOMETER to Res.string.audio_lab_tab_goniometer
        )

        tabs.forEach { (tab, labelRes) ->
            val isSelected = selectedTab == tab
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = if (isSelected) ColorCyan.copy(alpha = 0.16f) else CardSurfaceBg,
                border = BorderStroke(
                    1.dp,
                    if (isSelected) ColorCyan.copy(alpha = 0.80f) else GridColor
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { onTabSelected(tab) }
            ) {
                Text(
                    text = if (isSelected) "> ${stringResource(labelRes).uppercase()}" else "[${stringResource(labelRes).uppercase()}]",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 10.5.sp,
                        letterSpacing = 0.5.sp,
                    ),
                    color = if (isSelected) ColorCyan else TextMutedColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

// -------------------------------------------------------------
// QUAD VIEW (Pixel-Perfect Non-Overflowing Multi-Monitor Dashboard)
// -------------------------------------------------------------
@Composable
private fun QuadVisualizerView(
    snapshotState: State<AudioLabSnapshot>,
    onSelectTab: (AudioLabTab) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val availableW = maxWidth
        val availableH = maxHeight
        val isWide = availableW > availableH // Landscape or foldable tablet mode

        if (isWide) {
            // Wide Landscape / Foldable mode: 4 cards side by side in a single Row!
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VisualizerCard(
                    title = stringResource(Res.string.audio_lab_tab_oscilloscope),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    onClick = { onSelectTab(AudioLabTab.OSCILLOSCOPE) }
                ) {
                    OscilloscopeCanvas(snapshotState = snapshotState, isCompact = true)
                }

                VisualizerCard(
                    title = stringResource(Res.string.audio_lab_tab_goniometer),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    onClick = { onSelectTab(AudioLabTab.GONIOMETER) }
                ) {
                    GoniometerCanvas(snapshotState = snapshotState, isCompact = true)
                }

                VisualizerCard(
                    title = stringResource(Res.string.audio_lab_tab_spectrogram),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    onClick = { onSelectTab(AudioLabTab.SPECTROGRAM) }
                ) {
                    SpectrogramCanvas(snapshotState = snapshotState, isCompact = true)
                }

                VisualizerCard(
                    title = stringResource(Res.string.audio_lab_tab_waveform),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    onClick = { onSelectTab(AudioLabTab.WAVEFORM_SPLIT) }
                ) {
                    WaveformSplitCanvas(snapshotState = snapshotState, isCompact = true)
                }
            }
        } else {
            // Portrait mode: 2 equal rows using weight(1f).
            // Divides the remaining screen space equally with ZERO overflow.
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VisualizerCard(
                        title = stringResource(Res.string.audio_lab_tab_oscilloscope),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        onClick = { onSelectTab(AudioLabTab.OSCILLOSCOPE) }
                    ) {
                        OscilloscopeCanvas(snapshotState = snapshotState, isCompact = true)
                    }

                    VisualizerCard(
                        title = stringResource(Res.string.audio_lab_tab_goniometer),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        onClick = { onSelectTab(AudioLabTab.GONIOMETER) }
                    ) {
                        GoniometerCanvas(snapshotState = snapshotState, isCompact = true)
                    }
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VisualizerCard(
                        title = stringResource(Res.string.audio_lab_tab_spectrogram),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        onClick = { onSelectTab(AudioLabTab.SPECTROGRAM) }
                    ) {
                        SpectrogramCanvas(snapshotState = snapshotState, isCompact = true)
                    }

                    VisualizerCard(
                        title = stringResource(Res.string.audio_lab_tab_waveform),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        onClick = { onSelectTab(AudioLabTab.WAVEFORM_SPLIT) }
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            WaveformSplitCanvas(snapshotState = snapshotState, isCompact = true)
                            // Compact color indicators (M, L, M, H) in the top-right
                            Row(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                listOf(
                                    "M" to Color.White,
                                    "L" to ColorViolet,
                                    "M" to ColorAmber,
                                    "H" to ColorCyan
                                ).forEach { (label, col) ->
                                    Box(
                                        modifier = Modifier
                                            .size(11.dp)
                                            .background(DarkStudioBg.copy(alpha = 0.85f), CircleShape)
                                            .border(0.6.dp, col, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 6.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = col
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VisualizerCard(
    title: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = CardSurfaceBg,
        border = BorderStroke(1.dp, GridColor),
        modifier = modifier.clickable { onClick() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(5.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = ":: ${title.uppercase()}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = ColorCyan.copy(alpha = 0.92f),
                        fontSize = 9.5.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "[+]",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = ColorCyan.copy(alpha = 0.65f),
                        fontSize = 8.5.sp
                    )
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(2.dp))
                    .background(DarkStudioBg)
                    .crtScanlines()
            ) {
                content()
            }
        }
    }
}

// -------------------------------------------------------------
// 1. OSCILLOSCOPE (Time Domain Dual-Trace with Zero-Crossing)
// -------------------------------------------------------------
@Composable
private fun DetailedOscilloscopeView(snapshotState: State<AudioLabSnapshot>) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = CardSurfaceBg,
        border = BorderStroke(1.dp, GridColor),
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = ":: ${stringResource(Res.string.audio_lab_tab_oscilloscope).uppercase()}",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = ColorCyan,
                        fontSize = 14.sp,
                    )
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TraceBadge(label = "CH1 L", color = ColorCyan)
                    TraceBadge(label = "CH2 R", color = ColorMagenta)
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(2.dp))
                    .background(DarkStudioBg)
                    .crtScanlines()
            ) {
                OscilloscopeCanvas(snapshotState = snapshotState, isCompact = false)
            }
        }
    }
}

@Composable
private fun TraceBadge(label: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(2.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .background(color, RoundedCornerShape(1.dp))
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.5.sp,
                    color = color
                )
            )
        }
    }
}

@Composable
private fun OscilloscopeCanvas(
    snapshotState: State<AudioLabSnapshot>,
    isCompact: Boolean
) {
    val pathL = remember { Path() }
    val pathR = remember { Path() }

    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width
                val h = size.height
                val midY = h * 0.5f
                val midX = w * 0.5f
                val strokeL = Stroke(width = if (isCompact) 1.5f else 2.2f)
                val strokeR = Stroke(width = if (isCompact) 1.3f else 1.8f)
                val colorR = ColorMagenta.copy(alpha = 0.85f)
                val gridCenterColor = GridColor.copy(alpha = 0.9f)
                val gridVertColor = GridColor.copy(alpha = 0.6f)
                val yScale = midY * 0.85f

                onDrawBehind {
                    // Draw Oscilloscope Reticle Grid (zero allocations)
                    drawLine(gridCenterColor, Offset(0f, midY), Offset(w, midY), strokeWidth = 1.2f)
                    drawLine(gridVertColor, Offset(midX, 0f), Offset(midX, h), strokeWidth = 1f)
                    if (!isCompact) {
                        drawLine(GridSubtleColor, Offset(0f, 0.15f * h), Offset(w, 0.15f * h), strokeWidth = 0.8f)
                        drawLine(GridSubtleColor, Offset(0f, 0.35f * h), Offset(w, 0.35f * h), strokeWidth = 0.8f)
                        drawLine(GridSubtleColor, Offset(0f, 0.65f * h), Offset(w, 0.65f * h), strokeWidth = 0.8f)
                        drawLine(GridSubtleColor, Offset(0f, 0.85f * h), Offset(w, 0.85f * h), strokeWidth = 0.8f)
                        val segW = w / 8f
                        for (s in 1 until 8) {
                            val gx = segW * s
                            drawLine(GridSubtleColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 0.8f)
                        }
                    }

                    val snapshot = snapshotState.value
                    val leftData = snapshot.leftWaveform
                    val rightData = snapshot.rightWaveform
                    val count = leftData.size
                    if (count < 2) return@onDrawBehind

                    val dx = w / (count - 1).toFloat()
                    // Pixel-aware decimation: avoids subpixel over-tessellation in compact cards
                    val stride = (count / (w * 0.5f).coerceAtLeast(32f)).toInt().coerceAtLeast(1)

                    // 1. Trace Left Channel (Cyan) - rewind() keeps native SkPath vertex buffer allocated
                    pathL.rewind()
                    var i = 0
                    while (i < count) {
                        val x = i * dx
                        val sample = leftData[i].coerceIn(-1.5f, 1.5f)
                        val y = midY - (sample * yScale)
                        if (i == 0) pathL.moveTo(x, y) else pathL.lineTo(x, y)
                        i += stride
                    }
                    if (i - stride != count - 1) {
                        val last = count - 1
                        pathL.lineTo(w, midY - (leftData[last].coerceIn(-1.5f, 1.5f) * yScale))
                    }
                    drawPath(path = pathL, color = ColorCyan, style = strokeL)

                    // 2. Trace Right Channel (Magenta)
                    pathR.rewind()
                    i = 0
                    while (i < count) {
                        val x = i * dx
                        val sample = rightData[i].coerceIn(-1.5f, 1.5f)
                        val y = midY - (sample * yScale)
                        if (i == 0) pathR.moveTo(x, y) else pathR.lineTo(x, y)
                        i += stride
                    }
                    if (i - stride != count - 1) {
                        val last = count - 1
                        pathR.lineTo(w, midY - (rightData[last].coerceIn(-1.5f, 1.5f) * yScale))
                    }
                    drawPath(path = pathR, color = colorR, style = strokeR)
                }
            }
    )
}

// -------------------------------------------------------------
// 2. SPECTROGRAM (Log FFT Spectrum with Ballistic Peak Decay)
// -------------------------------------------------------------
@Composable
private fun DetailedSpectrogramView(snapshotState: State<AudioLabSnapshot>) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = CardSurfaceBg,
        border = BorderStroke(1.dp, GridColor),
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = ":: ${stringResource(Res.string.audio_lab_tab_spectrogram).uppercase()}",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = ColorCyan,
                        fontSize = 14.sp,
                    )
                )

                SpectrogramPeakBadge(snapshotState)
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(DarkStudioBg)
            ) {
                SpectrogramCanvas(snapshotState = snapshotState, isCompact = false)
            }

            // Frequency Scale Axis Labels
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, start = 4.dp, end = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val freqs = remember { listOf("30Hz", "100Hz", "500Hz", "1kHz", "5kHz", "10kHz", "20kHz") }
                freqs.forEach { f ->
                    Text(
                        text = f,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            color = TextMutedColor
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun SpectrogramPeakBadge(snapshotState: State<AudioLabSnapshot>) {
    val snapshot = snapshotState.value
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = ColorGreen.copy(alpha = 0.15f),
        border = BorderStroke(1.dp, ColorGreen.copy(alpha = 0.4f))
    ) {
        val peakHz = snapshot.peakFreqHz.roundToInt()
        val peakDb = snapshot.peakDb
        Text(
            text = "${peakHz} Hz • ${String.format("%.1f", peakDb)} dB",
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = ColorGreen
            ),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun SpectrogramCanvas(
    snapshotState: State<AudioLabSnapshot>,
    isCompact: Boolean
) {
    // Pre-allocated peak cap line buffer (up to 128 bands * 4 floats) -> 1 batched drawLines call per frame
    val peakLineBuffer = remember { FloatArray(128 * 4) }
    val peakPaint = remember(isCompact) {
        android.graphics.Paint().apply {
            color = Color.White.copy(alpha = 0.9f).toArgb()
            strokeWidth = if (isCompact) 1.2f else 1.8f
            isAntiAlias = false
        }
    }

    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width
                val h = size.height
                val dBY1 = 0.25f * h
                val dBY2 = 0.50f * h
                val dBY3 = 0.75f * h
                // Single cached LinearGradient shader reused across all 64 bars & all frames (was 3,840 shaders/sec!)
                val cachedGradient = Brush.verticalGradient(
                    colors = listOf(ColorRed, ColorAmber, ColorGreen),
                    startY = 0f,
                    endY = h.coerceAtLeast(1f)
                )
                val barGap = if (isCompact) 1f else 2f
                val halfGap = barGap * 0.5f
                val maxBarH = (h - 4f).coerceAtLeast(0f)

                onDrawBehind {
                    drawLine(GridSubtleColor, Offset(0f, dBY1), Offset(w, dBY1), strokeWidth = 0.8f)
                    drawLine(GridSubtleColor, Offset(0f, dBY2), Offset(w, dBY2), strokeWidth = 0.8f)
                    drawLine(GridSubtleColor, Offset(0f, dBY3), Offset(w, dBY3), strokeWidth = 0.8f)

                    val bands = snapshotState.value.spectrumBands
                    val numBands = bands.size
                    if (numBands == 0) return@onDrawBehind

                    val barSlotWidth = w / numBands
                    val barWidth = (barSlotWidth - barGap).coerceAtLeast(1.5f)
                    var peakCount = 0
                    val maxPeakSlots = peakLineBuffer.size / 4

                    for (i in 0 until numBands) {
                        val magnitude = bands[i].coerceIn(0f, 1f)
                        val barHeight = magnitude * maxBarH
                        val left = i * barSlotWidth + halfGap
                        val top = h - barHeight

                        drawRect(
                            brush = cachedGradient,
                            topLeft = Offset(left, top),
                            size = Size(barWidth, barHeight)
                        )

                        if (magnitude > 0.05f && peakCount < maxPeakSlots) {
                            val idx = peakCount shl 2
                            peakLineBuffer[idx] = left
                            peakLineBuffer[idx + 1] = top
                            peakLineBuffer[idx + 2] = left + barWidth
                            peakLineBuffer[idx + 3] = top
                            peakCount++
                        }
                    }

                    // Single batched GPU draw call for all peak caps
                    if (peakCount > 0) {
                        drawContext.canvas.nativeCanvas.drawLines(peakLineBuffer, 0, peakCount shl 2, peakPaint)
                    }
                }
            }
    )
}

// -------------------------------------------------------------
// 3. WAVEFORM SPLIT (Master, Low, Mid, High Bands)
// -------------------------------------------------------------
@Composable
private fun DetailedWaveformSplitView(snapshotState: State<AudioLabSnapshot>) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = CardSurfaceBg,
        border = BorderStroke(1.dp, GridColor),
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp)
        ) {
            // Header with title and descriptive subtitle
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
            ) {
                Text(
                    text = ":: ${stringResource(Res.string.audio_lab_tab_waveform).uppercase()}",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = ColorCyan,
                        fontSize = 14.sp,
                    )
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(Res.string.audio_lab_waveform_desc),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        color = TextMutedColor,
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    )
                )
            }

            // Legend header cards displaying all 4 spectral bands
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                WaveformLegendPill(
                    name = "Master",
                    freq = "20Hz - 20kHz",
                    color = Color.White,
                    modifier = Modifier.weight(1f)
                )
                WaveformLegendPill(
                    name = "Low",
                    freq = "< 250Hz",
                    color = ColorViolet,
                    modifier = Modifier.weight(1f)
                )
                WaveformLegendPill(
                    name = "Mid",
                    freq = "250Hz - 4k",
                    color = ColorAmber,
                    modifier = Modifier.weight(1f)
                )
                WaveformLegendPill(
                    name = "High",
                    freq = "> 4kHz",
                    color = ColorCyan,
                    modifier = Modifier.weight(1f)
                )
            }

            // Canvas container with overlaid band badges on each strip
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(DarkStudioBg)
            ) {
                WaveformSplitCanvas(snapshotState = snapshotState, isCompact = false)

                // 4 Overlay studio badges anchored to each strip
                Column(modifier = Modifier.fillMaxSize()) {
                    val bandInfos = listOf(
                        Triple(stringResource(Res.string.audio_lab_main), stringResource(Res.string.audio_lab_band_master_desc), Color.White),
                        Triple(stringResource(Res.string.audio_lab_low), stringResource(Res.string.audio_lab_band_low_desc), ColorViolet),
                        Triple(stringResource(Res.string.audio_lab_mid), stringResource(Res.string.audio_lab_band_mid_desc), ColorAmber),
                        Triple(stringResource(Res.string.audio_lab_high), stringResource(Res.string.audio_lab_band_high_desc), ColorCyan),
                    )

                    for (band in bandInfos) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            contentAlignment = Alignment.TopStart
                        ) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = DarkStudioBg.copy(alpha = 0.82f),
                                border = BorderStroke(0.8.dp, band.third.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .background(band.third, CircleShape)
                                    )
                                    Text(
                                        text = band.first,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 9.sp,
                                            color = band.third
                                        )
                                    )
                                    Text(
                                        text = "• ${band.second}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 8.5.sp,
                                            color = TextMutedColor
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WaveformLegendPill(
    name: String,
    freq: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = DarkStudioBg,
        border = BorderStroke(1.dp, color.copy(alpha = 0.3f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(color, CircleShape)
            )
            Spacer(Modifier.width(4.dp))
            Column {
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp,
                        color = color
                    ),
                    maxLines = 1
                )
                Text(
                    text = freq,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 7.5.sp,
                        color = TextMutedColor
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun WaveformSplitCanvas(
    snapshotState: State<AudioLabSnapshot>,
    isCompact: Boolean
) {
    val masterPath = remember { Path() }
    val lowPath = remember { Path() }
    val midPath = remember { Path() }
    val highPath = remember { Path() }

    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width
                val h = size.height
                val stripH = h * 0.25f
                val halfStrip = stripH * 0.5f
                val yScale = halfStrip * 0.88f
                val stroke = Stroke(width = if (isCompact) 1.2f else 1.8f)

                fun DrawScope.drawStrip(
                    idx: Int,
                    waveform: FloatArray,
                    color: Color,
                    path: Path,
                ) {
                    val yOffset = idx * stripH
                    val stripMidY = yOffset + halfStrip
                    if (idx > 0) {
                        drawLine(GridColor, Offset(0f, yOffset), Offset(w, yOffset), strokeWidth = 1f)
                    }
                    drawLine(GridSubtleColor, Offset(0f, stripMidY), Offset(w, stripMidY), strokeWidth = 0.8f)

                    val count = waveform.size
                    if (count < 2) return
                    val dx = w / (count - 1).toFloat()
                    val stride = (count / (w * 0.5f).coerceAtLeast(32f)).toInt().coerceAtLeast(1)

                    path.rewind()
                    var i = 0
                    while (i < count) {
                        val x = i * dx
                        val y = stripMidY - (waveform[i].coerceIn(-1.5f, 1.5f) * yScale)
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        i += stride
                    }
                    if (i - stride != count - 1) {
                        val last = count - 1
                        path.lineTo(w, stripMidY - (waveform[last].coerceIn(-1.5f, 1.5f) * yScale))
                    }
                    drawPath(path = path, color = color, style = stroke)
                }

                onDrawBehind {
                    val snapshot = snapshotState.value
                    drawStrip(0, snapshot.mainWaveform, Color.White, masterPath)
                    drawStrip(1, snapshot.lowWaveform, ColorViolet, lowPath)
                    drawStrip(2, snapshot.midWaveform, ColorAmber, midPath)
                    drawStrip(3, snapshot.highWaveform, ColorCyan, highPath)
                }
            }
    )
}

// -------------------------------------------------------------
// 4. GONIOMETER (Mid/Side Lissajous Vector Scope & Phase Meter)
// -------------------------------------------------------------
@Composable
private fun DetailedGoniometerView(snapshotState: State<AudioLabSnapshot>) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = CardSurfaceBg,
        border = BorderStroke(1.dp, GridColor),
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = ":: ${stringResource(Res.string.audio_lab_tab_goniometer).uppercase()}",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = ColorCyan,
                        fontSize = 14.sp,
                    )
                )

                PhaseCorrelationBadge(snapshotState)
            }

            // Vector Scope Canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(DarkStudioBg)
            ) {
                GoniometerCanvas(snapshotState = snapshotState, isCompact = false)
            }

            Spacer(Modifier.height(8.dp))

            // Linear Phase Correlation Bar (reads State in Draw phase only)
            PhaseCorrelationBar(snapshotState = snapshotState)
        }
    }
}

@Composable
private fun PhaseCorrelationBadge(snapshotState: State<AudioLabSnapshot>) {
    val corr = snapshotState.value.phaseCorrelation
    val corrColor = when {
        corr < 0f -> ColorRed
        corr < 0.4f -> ColorAmber
        else -> ColorGreen
    }

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = corrColor.copy(alpha = 0.15f),
        border = BorderStroke(1.dp, corrColor.copy(alpha = 0.5f))
    ) {
        Text(
            text = "r = ${String.format("%+.2f", corr)}",
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = corrColor
            ),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun PhaseCorrelationBar(snapshotState: State<AudioLabSnapshot>) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(Res.string.audio_lab_phase_antiphase),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    color = ColorRed
                )
            )
            Text(
                text = stringResource(Res.string.audio_lab_phase_stereo),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    color = ColorAmber
                )
            )
            Text(
                text = stringResource(Res.string.audio_lab_phase_mono),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    color = ColorGreen
                )
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF0F141D))
        ) {
            val correlation = snapshotState.value.phaseCorrelation
            val w = size.width
            val h = size.height
            val midX = w * 0.5f

            // Zero line
            drawLine(
                color = Color.White.copy(alpha = 0.3f),
                start = Offset(midX, 0f),
                end = Offset(midX, h),
                strokeWidth = 1.5f
            )

            // Normalized pointer X: -1.0 -> 0px, 0.0 -> midX, +1.0 -> w
            val pointerX = ((correlation.coerceIn(-1f, 1f) + 1f) * 0.5f) * w

            val pointerColor = when {
                correlation < 0f -> ColorRed
                correlation < 0.4f -> ColorAmber
                else -> ColorGreen
            }

            // Draw filled bar from center (0) to pointer
            if (pointerX < midX) {
                drawRect(
                    color = pointerColor.copy(alpha = 0.5f),
                    topLeft = Offset(pointerX, 2f),
                    size = Size(midX - pointerX, h - 4f)
                )
            } else {
                drawRect(
                    color = pointerColor.copy(alpha = 0.5f),
                    topLeft = Offset(midX, 2f),
                    size = Size(pointerX - midX, h - 4f)
                )
            }

            // Pointer line
            drawLine(
                color = pointerColor,
                start = Offset(pointerX, 0f),
                end = Offset(pointerX, h),
                strokeWidth = 3f
            )
        }
    }
}

@Composable
private fun GoniometerCanvas(
    snapshotState: State<AudioLabSnapshot>,
    isCompact: Boolean
) {
    // Pre-allocated point coordinates buffer (256 points * 2 floats) -> 1 single GPU drawPoints batch per frame
    val pointsBuffer = remember { FloatArray(512) }
    val pointPaint = remember(isCompact) {
        android.graphics.Paint().apply {
            color = ColorCyan.copy(alpha = if (isCompact) 0.65f else 0.85f).toArgb()
            strokeWidth = if (isCompact) 3.0f else 4.0f
            strokeCap = android.graphics.Paint.Cap.ROUND
            isAntiAlias = true
        }
    }

    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width
                val h = size.height
                val cx = w * 0.5f
                val cy = h * 0.5f
                val center = Offset(cx, cy)
                val radius = (minOf(w, h) * 0.5f) * 0.85f
                val halfRadius = radius * 0.5f
                val diag = radius * 0.7071f
                val innerStroke = Stroke(width = 0.8f)
                val outerStroke = Stroke(width = 1f)
                val axisColor = GridColor.copy(alpha = 0.7f)

                onDrawBehind {
                    // 1. Draw Polar Scope Reticle (zero per-frame Stroke/Offset allocations)
                    drawCircle(GridSubtleColor, radius = halfRadius, center = center, style = innerStroke)
                    drawCircle(GridColor, radius = radius, center = center, style = outerStroke)
                    drawLine(axisColor, Offset(cx, cy - radius), Offset(cx, cy + radius), strokeWidth = 1f)
                    drawLine(axisColor, Offset(cx - radius, cy), Offset(cx + radius, cy), strokeWidth = 1f)
                    drawLine(GridSubtleColor, Offset(cx - diag, cy + diag), Offset(cx + diag, cy - diag), strokeWidth = 0.8f)
                    drawLine(GridSubtleColor, Offset(cx - diag, cy - diag), Offset(cx + diag, cy + diag), strokeWidth = 0.8f)

                    // 2. Draw all 256 Lissajous points in 1 single batched GPU draw call (was 256 drawCircle calls/frame!)
                    val snapshot = snapshotState.value
                    val lx = snapshot.lissajousX
                    val ly = snapshot.lissajousY
                    val ptsCount = minOf(lx.size, ly.size, pointsBuffer.size ushr 1)
                    if (ptsCount <= 0) return@onDrawBehind

                    for (i in 0 until ptsCount) {
                        val idx = i shl 1
                        pointsBuffer[idx] = cx + (lx[i] * radius)
                        pointsBuffer[idx + 1] = cy - (ly[i] * radius)
                    }
                    drawContext.canvas.nativeCanvas.drawPoints(pointsBuffer, 0, ptsCount shl 1, pointPaint)
                }
            }
    )
}
