package io.github.mmarco94.tambourine.ui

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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.mmarco94.tambourine.audio.AudioLabManager
import io.github.mmarco94.tambourine.audio.AudioLabSnapshot
import io.github.mmarco94.tambourine.audio.PlaybackService
import io.github.mmarco94.tambourine.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

private enum class AudioLabTab {
    QUAD_VIEW,
    OSCILLOSCOPE,
    SPECTROGRAM,
    WAVEFORM_SPLIT,
    GONIOMETER
}

// Studio Color Palette (Zero runtime overhead)
private val DarkStudioBg = Color(0xFF0B0E14)
private val CardSurfaceBg = Color(0xFF131822)
private val GridColor = Color(0xFF1E2638)
private val GridSubtleColor = Color(0xFF161D2B)
private val TextMutedColor = Color(0xFF7E8B9B)

private val ColorCyan = Color(0xFF00E5FF)
private val ColorMagenta = Color(0xFFFF4081)
private val ColorGreen = Color(0xFF00E676)
private val ColorAmber = Color(0xFFFFB74D)
private val ColorViolet = Color(0xFFBB86FC)
private val ColorRed = Color(0xFFFF3366)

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

    val snapshot by AudioLabManager.snapshotFlow.collectAsState()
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
                            shape = CircleShape,
                            color = ColorCyan.copy(alpha = 0.15f),
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.GraphicEq,
                                    contentDescription = null,
                                    tint = ColorCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Spacer(Modifier.width(10.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(Res.string.audio_lab),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    fontSize = 16.sp
                                )
                            )
                            Text(
                                text = currentlyPlaying?.title ?: stringResource(Res.string.audio_lab_no_audio),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = TextMutedColor,
                                    fontSize = 11.sp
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
                            imageVector = Icons.AutoMirrored.Default.ArrowBack,
                            contentDescription = stringResource(Res.string.action_close),
                            tint = Color.White
                        )
                    }
                },
                actions = {
                    IconButton(onClick = close) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(Res.string.cancel),
                            tint = Color.White.copy(alpha = 0.8f)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DarkStudioBg,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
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
                        snapshot = snapshot,
                        onSelectTab = { selectedTab = it }
                    )
                    AudioLabTab.OSCILLOSCOPE -> DetailedOscilloscopeView(snapshot = snapshot)
                    AudioLabTab.SPECTROGRAM -> DetailedSpectrogramView(snapshot = snapshot)
                    AudioLabTab.WAVEFORM_SPLIT -> DetailedWaveformSplitView(snapshot = snapshot)
                    AudioLabTab.GONIOMETER -> DetailedGoniometerView(snapshot = snapshot)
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
                shape = RoundedCornerShape(14.dp),
                color = if (isSelected) ColorCyan.copy(alpha = 0.22f) else CardSurfaceBg,
                border = BorderStroke(
                    1.dp,
                    if (isSelected) ColorCyan.copy(alpha = 0.7f) else Color.Transparent
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onTabSelected(tab) }
            ) {
                Text(
                    text = stringResource(labelRes),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 11.sp
                    ),
                    color = if (isSelected) ColorCyan else TextMutedColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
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
    snapshot: AudioLabSnapshot,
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
                    OscilloscopeCanvas(snapshot = snapshot, isCompact = true)
                }

                VisualizerCard(
                    title = stringResource(Res.string.audio_lab_tab_goniometer),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    onClick = { onSelectTab(AudioLabTab.GONIOMETER) }
                ) {
                    GoniometerCanvas(snapshot = snapshot, isCompact = true)
                }

                VisualizerCard(
                    title = stringResource(Res.string.audio_lab_tab_spectrogram),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    onClick = { onSelectTab(AudioLabTab.SPECTROGRAM) }
                ) {
                    SpectrogramCanvas(snapshot = snapshot, isCompact = true)
                }

                VisualizerCard(
                    title = stringResource(Res.string.audio_lab_tab_waveform),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    onClick = { onSelectTab(AudioLabTab.WAVEFORM_SPLIT) }
                ) {
                    WaveformSplitCanvas(snapshot = snapshot, isCompact = true)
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
                        OscilloscopeCanvas(snapshot = snapshot, isCompact = true)
                    }

                    VisualizerCard(
                        title = stringResource(Res.string.audio_lab_tab_goniometer),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        onClick = { onSelectTab(AudioLabTab.GONIOMETER) }
                    ) {
                        GoniometerCanvas(snapshot = snapshot, isCompact = true)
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
                        SpectrogramCanvas(snapshot = snapshot, isCompact = true)
                    }

                    VisualizerCard(
                        title = stringResource(Res.string.audio_lab_tab_waveform),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        onClick = { onSelectTab(AudioLabTab.WAVEFORM_SPLIT) }
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            WaveformSplitCanvas(snapshot = snapshot, isCompact = true)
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
        shape = RoundedCornerShape(10.dp),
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
                    text = title,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 10.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "EXPAND",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = ColorCyan.copy(alpha = 0.6f),
                        fontSize = 8.sp
                    )
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(DarkStudioBg)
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
private fun DetailedOscilloscopeView(snapshot: AudioLabSnapshot) {
    Surface(
        shape = RoundedCornerShape(12.dp),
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
                    text = stringResource(Res.string.audio_lab_tab_oscilloscope),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = Color.White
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
                    .clip(RoundedCornerShape(8.dp))
                    .background(DarkStudioBg)
            ) {
                OscilloscopeCanvas(snapshot = snapshot, isCompact = false)
            }
        }
    }
}

@Composable
private fun TraceBadge(label: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = color.copy(alpha = 0.15f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(color, CircleShape)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    color = color
                )
            )
        }
    }
}

@Composable
private fun OscilloscopeCanvas(
    snapshot: AudioLabSnapshot,
    isCompact: Boolean
) {
    val pathL = remember { Path() }
    val pathR = remember { Path() }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val midY = h / 2f

        // Draw Oscilloscope Reticle Grid
        drawOscilloscopeGrid(w, h, isCompact)

        val leftData = snapshot.leftWaveform
        val rightData = snapshot.rightWaveform
        val count = leftData.size
        if (count < 2) return@Canvas

        val dx = w / (count - 1).toFloat()

        // 1. Trace Left Channel (Cyan)
        pathL.reset()
        for (i in 0 until count) {
            val x = i * dx
            val sample = leftData[i].coerceIn(-1.5f, 1.5f)
            val y = midY - (sample * midY * 0.85f)
            if (i == 0) pathL.moveTo(x, y) else pathL.lineTo(x, y)
        }
        drawPath(
            path = pathL,
            color = ColorCyan,
            style = Stroke(width = if (isCompact) 1.5f else 2.2f)
        )

        // 2. Trace Right Channel (Magenta)
        pathR.reset()
        for (i in 0 until count) {
            val x = i * dx
            val sample = rightData[i].coerceIn(-1.5f, 1.5f)
            val y = midY - (sample * midY * 0.85f)
            if (i == 0) pathR.moveTo(x, y) else pathR.lineTo(x, y)
        }
        drawPath(
            path = pathR,
            color = ColorMagenta.copy(alpha = 0.85f),
            style = Stroke(width = if (isCompact) 1.3f else 1.8f)
        )
    }
}

private fun DrawScope.drawOscilloscopeGrid(w: Float, h: Float, isCompact: Boolean) {
    val midY = h / 2f
    val midX = w / 2f

    // Center Zero Voltage Axis
    drawLine(
        color = GridColor.copy(alpha = 0.9f),
        start = Offset(0f, midY),
        end = Offset(w, midY),
        strokeWidth = 1.2f
    )
    drawLine(
        color = GridColor.copy(alpha = 0.6f),
        start = Offset(midX, 0f),
        end = Offset(midX, h),
        strokeWidth = 1f
    )

    if (!isCompact) {
        // Horizontal voltage divisions: +/- 0.5 and +/- 1.0
        val quarters = listOf(0.15f * h, 0.35f * h, 0.65f * h, 0.85f * h)
        for (y in quarters) {
            drawLine(
                color = GridSubtleColor,
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 0.8f
            )
        }

        // Vertical time divisions (8 segments)
        val segs = 8
        for (s in 1 until segs) {
            val x = (w / segs) * s
            drawLine(
                color = GridSubtleColor,
                start = Offset(x, 0f),
                end = Offset(x, h),
                strokeWidth = 0.8f
            )
        }
    }
}

// -------------------------------------------------------------
// 2. SPECTROGRAM (Log FFT Spectrum with Ballistic Peak Decay)
// -------------------------------------------------------------
@Composable
private fun DetailedSpectrogramView(snapshot: AudioLabSnapshot) {
    Surface(
        shape = RoundedCornerShape(12.dp),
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
                    text = stringResource(Res.string.audio_lab_tab_spectrogram),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                )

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

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(DarkStudioBg)
            ) {
                SpectrogramCanvas(snapshot = snapshot, isCompact = false)
            }

            // Frequency Scale Axis Labels
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, start = 4.dp, end = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val freqs = listOf("30Hz", "100Hz", "500Hz", "1kHz", "5kHz", "10kHz", "20kHz")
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
private fun SpectrogramCanvas(
    snapshot: AudioLabSnapshot,
    isCompact: Boolean
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val bands = snapshot.spectrumBands
        val numBands = bands.size
        if (numBands == 0) return@Canvas

        // Draw horizontal decibel reference lines
        val dBLines = listOf(0.25f * h, 0.5f * h, 0.75f * h)
        for (lineY in dBLines) {
            drawLine(
                color = GridSubtleColor,
                start = Offset(0f, lineY),
                end = Offset(w, lineY),
                strokeWidth = 0.8f
            )
        }

        val barSlotWidth = w / numBands
        val barGap = if (isCompact) 1f else 2f
        val barWidth = (barSlotWidth - barGap).coerceAtLeast(1.5f)

        for (i in 0 until numBands) {
            val magnitude = bands[i].coerceIn(0f, 1f)
            val barHeight = magnitude * (h - 4f)
            val left = i * barSlotWidth + (barGap / 2f)
            val top = h - barHeight

            // Smooth 3-stop vertical studio gradient: Green -> Yellow -> Red
            val gradient = Brush.verticalGradient(
                colors = listOf(ColorRed, ColorAmber, ColorGreen),
                startY = 0f,
                endY = h
            )

            drawRect(
                brush = gradient,
                topLeft = Offset(left, top),
                size = Size(barWidth, barHeight)
            )

            // High-precision white peak cap indicator
            if (magnitude > 0.05f) {
                drawLine(
                    color = Color.White.copy(alpha = 0.9f),
                    start = Offset(left, top),
                    end = Offset(left + barWidth, top),
                    strokeWidth = if (isCompact) 1.2f else 1.8f
                )
            }
        }
    }
}

// -------------------------------------------------------------
// 3. WAVEFORM SPLIT (Master, Low, Mid, High Bands)
// -------------------------------------------------------------
@Composable
private fun DetailedWaveformSplitView(snapshot: AudioLabSnapshot) {
    Surface(
        shape = RoundedCornerShape(12.dp),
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
                    text = stringResource(Res.string.audio_lab_tab_waveform),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(Res.string.audio_lab_waveform_desc),
                    style = MaterialTheme.typography.bodySmall.copy(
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
                WaveformSplitCanvas(snapshot = snapshot, isCompact = false)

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
    snapshot: AudioLabSnapshot,
    isCompact: Boolean
) {
    val masterPath = remember { Path() }
    val lowPath = remember { Path() }
    val midPath = remember { Path() }
    val highPath = remember { Path() }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val stripH = h / 4f

        val layers = listOf(
            Triple(snapshot.mainWaveform, Color.White, "MASTER"),
            Triple(snapshot.lowWaveform, ColorViolet, "LOW < 250Hz"),
            Triple(snapshot.midWaveform, ColorAmber, "MID 250-4k"),
            Triple(snapshot.highWaveform, ColorCyan, "HIGH > 4k")
        )

        val paths = listOf(masterPath, lowPath, midPath, highPath)

        for (idx in layers.indices) {
            val (waveform, color, _) = layers[idx]
            val path = paths[idx]
            val yOffset = idx * stripH
            val stripMidY = yOffset + (stripH / 2f)

            // Separator and centerline
            if (idx > 0) {
                drawLine(
                    color = GridColor,
                    start = Offset(0f, yOffset),
                    end = Offset(w, yOffset),
                    strokeWidth = 1f
                )
            }
            drawLine(
                color = GridSubtleColor,
                start = Offset(0f, stripMidY),
                end = Offset(w, stripMidY),
                strokeWidth = 0.8f
            )

            val count = waveform.size
            if (count >= 2) {
                val dx = w / (count - 1).toFloat()
                path.reset()

                for (i in 0 until count) {
                    val x = i * dx
                    val sample = waveform[i].coerceIn(-1.5f, 1.5f)
                    val y = stripMidY - (sample * (stripH / 2f) * 0.88f)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }

                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(width = if (isCompact) 1.2f else 1.8f)
                )
            }
        }
    }
}

// -------------------------------------------------------------
// 4. GONIOMETER (Mid/Side Lissajous Vector Scope & Phase Meter)
// -------------------------------------------------------------
@Composable
private fun DetailedGoniometerView(snapshot: AudioLabSnapshot) {
    Surface(
        shape = RoundedCornerShape(12.dp),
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
                    text = stringResource(Res.string.audio_lab_tab_goniometer),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                )

                val corr = snapshot.phaseCorrelation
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

            // Vector Scope Canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(DarkStudioBg)
            ) {
                GoniometerCanvas(snapshot = snapshot, isCompact = false)
            }

            Spacer(Modifier.height(8.dp))

            // Linear Phase Correlation Bar
            PhaseCorrelationBar(correlation = snapshot.phaseCorrelation)
        }
    }
}

@Composable
private fun PhaseCorrelationBar(correlation: Float) {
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
            val w = size.width
            val h = size.height
            val midX = w / 2f

            // Zero line
            drawLine(
                color = Color.White.copy(alpha = 0.3f),
                start = Offset(midX, 0f),
                end = Offset(midX, h),
                strokeWidth = 1.5f
            )

            // Normalized pointer X: -1.0 -> 0px, 0.0 -> midX, +1.0 -> w
            val pointerX = ((correlation.coerceIn(-1f, 1f) + 1f) / 2f) * w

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
    snapshot: AudioLabSnapshot,
    isCompact: Boolean
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        val radius = (minOf(w, h) / 2f) * 0.85f

        // 1. Draw Polar Scope Reticle
        drawCircle(
            color = GridSubtleColor,
            radius = radius * 0.5f,
            center = Offset(cx, cy),
            style = Stroke(width = 0.8f)
        )
        drawCircle(
            color = GridColor,
            radius = radius,
            center = Offset(cx, cy),
            style = Stroke(width = 1f)
        )

        // Mid/Side Axes (Vertical = M, Horizontal = S)
        drawLine(
            color = GridColor.copy(alpha = 0.7f),
            start = Offset(cx, cy - radius),
            end = Offset(cx, cy + radius),
            strokeWidth = 1f
        )
        drawLine(
            color = GridColor.copy(alpha = 0.7f),
            start = Offset(cx - radius, cy),
            end = Offset(cx + radius, cy),
            strokeWidth = 1f
        )

        // 45-degree Diagonal Stereo Axes (Left and Right)
        val diag = (radius * 0.7071f)
        drawLine(
            color = GridSubtleColor,
            start = Offset(cx - diag, cy + diag),
            end = Offset(cx + diag, cy - diag),
            strokeWidth = 0.8f
        )
        drawLine(
            color = GridSubtleColor,
            start = Offset(cx - diag, cy - diag),
            end = Offset(cx + diag, cy + diag),
            strokeWidth = 0.8f
        )

        // 2. Draw Lissajous Mid/Side Points
        val lx = snapshot.lissajousX
        val ly = snapshot.lissajousY
        val ptsCount = lx.size
        if (ptsCount == 0) return@Canvas

        val pointColor = ColorCyan.copy(alpha = if (isCompact) 0.65f else 0.85f)
        val pointRadius = if (isCompact) 1.5f else 2.0f

        for (i in 0 until ptsCount) {
            val px = cx + (lx[i] * radius)
            val py = cy - (ly[i] * radius) // invert Y for screen coords
            drawCircle(
                color = pointColor,
                radius = pointRadius,
                center = Offset(px, py)
            )
        }
    }
}
