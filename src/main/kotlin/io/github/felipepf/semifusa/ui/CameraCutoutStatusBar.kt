package io.github.felipepf.semifusa.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.os.Build
import android.text.format.DateFormat
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.felipepf.semifusa.LocalUiActive
import io.github.felipepf.semifusa.audio.AudioOutputMonitor
import io.github.felipepf.semifusa.audio.ParametricEqManager
import io.github.felipepf.semifusa.audio.PlayerController
import io.github.felipepf.semifusa.audio.SleepTimer
import io.github.felipepf.semifusa.data.Song
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.io.path.extension

private data class TopCutoutGeometry(
    val safeInsetTopPx: Int,
    val cutoutRect: Rect?,
)

private val LOSSLESS_EXTS = setOf("FLAC", "ALAC", "WAV", "AIFF", "APE", "DSF", "DFF", "WV")

@Composable
private fun rememberTopCutoutGeometry(): TopCutoutGeometry {
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    var trigger by remember { mutableIntStateOf(0) }

    DisposableEffect(view) {
        val listener = android.view.View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            trigger++
        }
        view.addOnLayoutChangeListener(listener)
        onDispose { view.removeOnLayoutChangeListener(listener) }
    }

    return remember(view, configuration, trigger) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            TopCutoutGeometry(0, null)
        } else {
            val cutout = view.rootWindowInsets?.displayCutout
            if (cutout == null || cutout.safeInsetTop <= 0) {
                TopCutoutGeometry(0, null)
            } else {
                val topRect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cutout.boundingRectTop.takeIf { !it.isEmpty }
                } else {
                    cutout.boundingRects.firstOrNull { !it.isEmpty && it.top <= cutout.safeInsetTop }
                }
                TopCutoutGeometry(cutout.safeInsetTop, topRect)
            }
        }
    }
}

@Composable
private fun rememberLiveClockText(uiActive: Boolean): String {
    val context = LocalContext.current
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(uiActive) {
        if (uiActive) {
            tick = System.currentTimeMillis()
        }
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                tick = System.currentTimeMillis()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        try {
            context.registerReceiver(receiver, filter)
        } catch (_: Throwable) {
        }
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Throwable) {
            }
        }
    }

    return remember(tick, context) {
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
        SimpleDateFormat(pattern, Locale.getDefault()).format(Date(tick))
    }
}

private fun formatSongBadgeForCutout(song: Song?, isHiResOutput: Boolean): String {
    if (song == null) return ""
    val ext = song.file.extension.trim().uppercase(Locale.US)
    if (ext.isEmpty()) return ""
    return when {
        ext in LOSSLESS_EXTS && isHiResOutput -> "HI-RES • $ext"
        ext in LOSSLESS_EXTS -> "LOSSLESS • $ext"
        else -> ext
    }
}

/**
 * Minimalist audiophile status bar occupying the exact top camera cutout band:
 * - Left of camera: live clock in the app's typeface
 * - Right of camera: terminal-style alternating readout (Quality Badge -> Active Codec -> Active AutoEq)
 */
@Composable
fun CameraCutoutStatusBar(
    player: PlayerController,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val geometry = rememberTopCutoutGeometry()
    if (geometry.safeInsetTopPx <= 0) return

    val uiActive = LocalUiActive.current
    val density = LocalDensity.current
    val barHeightDp = with(density) { geometry.safeInsetTopPx.toDp() }
    var barWidthPx by remember { mutableIntStateOf(0) }

    val currentSong = player.queue?.currentSong
    val clockText = rememberLiveClockText(uiActive)
    val sleepTimerState by SleepTimer.state.collectAsState()
    val audioOutputInfo by AudioOutputMonitor.currentOutput.collectAsState()
    val peqEnabled by ParametricEqManager.isEnabled.collectAsState()
    val activeAutoEqName by ParametricEqManager.activeAutoEqProfileName.collectAsState()

    val codecText = audioOutputInfo.codecRes?.let { stringResource(it) } ?: audioOutputInfo.codec
    val badgeText = remember(currentSong?.uniqueKey, audioOutputInfo.isHiRes) {
        formatSongBadgeForCutout(currentSong, audioOutputInfo.isHiRes)
    }

    val terminalItems = remember(badgeText, codecText, peqEnabled, activeAutoEqName) {
        buildList {
            if (badgeText.isNotBlank()) add(badgeText)
            if (codecText.isNotBlank()) add(codecText)
            if (peqEnabled && activeAutoEqName.isNotBlank()) add(activeAutoEqName)
        }
    }

    val contentColor = LocalContentColor.current
    val isLightText = contentColor.luminance() >= 0.5f
    val textShadow = remember(isLightText) {
        Shadow(
            color = if (isLightText) Color.Black.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.35f),
            offset = Offset(0f, 1f),
            blurRadius = 3f,
        )
    }

    val cutoutRect = geometry.cutoutRect
    val widthPx = barWidthPx.coerceAtLeast(1)
    val cutoutCenterFrac = if (cutoutRect != null && barWidthPx > 0) {
        cutoutRect.exactCenterX() / widthPx.toFloat()
    } else 0.5f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeightDp)
            .onSizeChanged { barWidthPx = it.width },
    ) {
        if (cutoutRect != null && barWidthPx > 0) {
            when {
                // Centered camera punch-hole (most modern phones)
                cutoutCenterFrac in 0.30f..0.70f -> {
                    val leftEarWidth = with(density) { (cutoutRect.left - 8.dp.toPx()).coerceAtLeast(0f).toDp() }
                    val rightEarStart = with(density) { (cutoutRect.right + 8.dp.toPx()).coerceAtLeast(0f).toDp() }
                    val rightEarWidth = with(density) { (barWidthPx - cutoutRect.right - 8.dp.toPx()).coerceAtLeast(0f).toDp() }

                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(leftEarWidth)
                            .fillMaxHeight()
                            .padding(start = 16.dp, end = 4.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        ClockWithSleepTimer(
                            clockText = clockText,
                            sleepRemaining = if (sleepTimerState.isRunning) sleepTimerState.formattedRemaining else null,
                            uiActive = uiActive,
                            textColor = contentColor.copy(alpha = 0.90f),
                            accentColor = accentColor,
                            shadow = textShadow,
                        )
                    }

                    if (terminalItems.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .offset(x = rightEarStart)
                                .width(rightEarWidth)
                                .fillMaxHeight()
                                .padding(start = 4.dp, end = 16.dp),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            TerminalCutoutTicker(
                                items = terminalItems,
                                uiActive = uiActive,
                                textColor = contentColor.copy(alpha = 0.88f),
                                cursorColor = accentColor,
                                shadow = textShadow,
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                }

                // Left-corner camera punch-hole: place clock + terminal readout on the right side
                cutoutCenterFrac < 0.30f -> {
                    val safeStart = with(density) { (cutoutRect.right + 10.dp.toPx()).coerceAtLeast(0f).toDp() }
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = safeStart, end = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        ClockWithSleepTimer(
                            clockText = clockText,
                            sleepRemaining = if (sleepTimerState.isRunning) sleepTimerState.formattedRemaining else null,
                            uiActive = uiActive,
                            textColor = contentColor.copy(alpha = 0.90f),
                            accentColor = accentColor,
                            shadow = textShadow,
                        )
                        if (terminalItems.isNotEmpty()) {
                            Spacer(Modifier.width(10.dp))
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                                TerminalCutoutTicker(
                                    items = terminalItems,
                                    uiActive = uiActive,
                                    textColor = contentColor.copy(alpha = 0.88f),
                                    cursorColor = accentColor,
                                    shadow = textShadow,
                                    textAlign = TextAlign.End,
                                )
                            }
                        }
                    }
                }

                // Right-corner camera punch-hole: place clock + terminal readout on the left side
                else -> {
                    val safeEnd = with(density) { (barWidthPx - cutoutRect.left + 10.dp.toPx()).coerceAtLeast(0f).toDp() }
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 16.dp, end = safeEnd),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        ClockWithSleepTimer(
                            clockText = clockText,
                            sleepRemaining = if (sleepTimerState.isRunning) sleepTimerState.formattedRemaining else null,
                            uiActive = uiActive,
                            textColor = contentColor.copy(alpha = 0.90f),
                            accentColor = accentColor,
                            shadow = textShadow,
                        )
                        if (terminalItems.isNotEmpty()) {
                            Spacer(Modifier.width(10.dp))
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                                TerminalCutoutTicker(
                                    items = terminalItems,
                                    uiActive = uiActive,
                                    textColor = contentColor.copy(alpha = 0.88f),
                                    cursorColor = accentColor,
                                    shadow = textShadow,
                                    textAlign = TextAlign.End,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClockWithSleepTimer(
    clockText: String,
    sleepRemaining: String?,
    uiActive: Boolean,
    textColor: Color,
    accentColor: Color,
    shadow: Shadow,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TerminalClockText(
            clockText = clockText,
            uiActive = uiActive,
            textColor = textColor,
            cursorColor = accentColor,
            shadow = shadow,
        )
        if (!sleepRemaining.isNullOrBlank()) {
            val timerNumberColor =
                if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) Color.Black else Color.White
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icon(
                    imageVector = TerminalIcons.Hourglass,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(11.dp),
                )
                Text(
                    text = sleepRemaining,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        shadow = shadow,
                    ),
                    color = timerNumberColor,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
            }
        }
    }
}

@Composable
private fun TerminalCutoutTicker(
    items: List<String>,
    uiActive: Boolean,
    textColor: Color,
    cursorColor: Color,
    shadow: Shadow,
    textAlign: TextAlign,
) {
    var displayedText by remember(items) { mutableStateOf(items.firstOrNull().orEmpty()) }
    var cursorVisible by remember { mutableStateOf(true) }

    LaunchedEffect(uiActive) {
        if (!uiActive) {
            cursorVisible = false
            return@LaunchedEffect
        }
        while (true) {
            delay(530L)
            cursorVisible = !cursorVisible
        }
    }

    LaunchedEffect(items, uiActive) {
        if (!uiActive || items.isEmpty()) {
            displayedText = items.firstOrNull().orEmpty()
            return@LaunchedEffect
        }
        var idx = 0
        while (true) {
            val target = items[idx]
            for (i in 1..target.length) {
                displayedText = target.substring(0, i)
                delay(55L)
            }
            delay(2800L)
            if (items.size > 1) {
                for (i in target.length - 1 downTo 0) {
                    displayedText = target.substring(0, i)
                    delay(35L)
                }
                delay(240L)
                idx = (idx + 1) % items.size
            } else {
                // Single item: keep steady with blinking cursor
                delay(4000L)
            }
        }
    }

    val annotated = buildAnnotatedString {
        withStyle(SpanStyle(color = textColor, shadow = shadow)) {
            append(displayedText)
        }
        withStyle(
            SpanStyle(
                color = if (cursorVisible) cursorColor else Color.Transparent,
                fontWeight = FontWeight.Bold,
                shadow = shadow,
            )
        ) {
            append("_")
        }
    }

    Text(
        text = annotated,
        style = MaterialTheme.typography.labelSmall.copy(
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign,
    )
}

/**
 * Terminal-style clock that stays 100% idle between minute ticks (0% CPU) and only
 * erases & retypes with a cursor when the displayed time actually changes.
 */
@Composable
private fun TerminalClockText(
    clockText: String,
    uiActive: Boolean,
    textColor: Color,
    cursorColor: Color,
    shadow: Shadow,
) {
    var displayedText by remember { mutableStateOf(clockText) }
    var lastSettledText by remember { mutableStateOf(clockText) }
    var showCursor by remember { mutableStateOf(false) }

    LaunchedEffect(clockText, uiActive) {
        if (clockText == lastSettledText) {
            displayedText = clockText
            showCursor = false
            return@LaunchedEffect
        }
        if (!uiActive) {
            displayedText = clockText
            lastSettledText = clockText
            showCursor = false
            return@LaunchedEffect
        }

        // Erase old time character by character, then type new time
        showCursor = true
        val oldText = displayedText
        for (i in oldText.length - 1 downTo 0) {
            displayedText = oldText.substring(0, i)
            delay(38L)
        }
        delay(100L)
        for (i in 1..clockText.length) {
            displayedText = clockText.substring(0, i)
            delay(65L)
        }
        lastSettledText = clockText
        delay(450L)
        showCursor = false
    }

    val annotated = buildAnnotatedString {
        withStyle(SpanStyle(color = textColor, shadow = shadow)) {
            append(displayedText)
        }
        if (showCursor) {
            withStyle(
                SpanStyle(
                    color = cursorColor,
                    fontWeight = FontWeight.Bold,
                    shadow = shadow,
                )
            ) {
                append("_")
            }
        }
    }

    Text(
        text = annotated,
        style = MaterialTheme.typography.labelSmall.copy(
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
        ),
        maxLines = 1,
        overflow = TextOverflow.Clip,
    )
}
