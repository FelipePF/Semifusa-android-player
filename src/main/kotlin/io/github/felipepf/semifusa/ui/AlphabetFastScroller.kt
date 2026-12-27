package io.github.felipepf.semifusa.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Normalizes accented characters (e.g., Á -> A, Ç -> C) and maps a title/name
 * into an index bucket ('A'..'Z' or '#').
 */
fun alphabetBucket(raw: String): Char {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return '#'
    val normalized = Normalizer.normalize(trimmed, Normalizer.Form.NFD)
    for (ch in normalized) {
        val up = ch.uppercaseChar()
        if (up in 'A'..'Z') return up
        if (ch.isDigit()) return '#'
    }
    return '#'
}

/**
 * Niagara Launcher-inspired vertical alphabet fast scroller.
 * - 100% GPU-composited wave animation via graphicsLayer (zero layout reflow while dragging).
 * - Shows a floating terminal-style letter preview bubble beside the user's finger.
 */
@Composable
fun AlphabetFastScroller(
    letterToIndex: Map<Char, Int>,
    onScrollToIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val letters = remember(letterToIndex) {
        letterToIndex.keys.sortedWith(compareBy<Char> { it == '#' }.thenBy { it })
    }
    if (letters.size < 4) return

    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    var railHeightPx by remember { mutableFloatStateOf(1f) }
    var activeFloatIndex by remember { mutableStateOf<Float?>(null) }
    var lastEmittedLetter by remember { mutableStateOf<Char?>(null) }

    val isDragging = activeFloatIndex != null
    val waveStrength by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
        label = "alphabetWaveStrength",
    )
    // Remember last active index while wave fades back smoothly after finger lifts
    var lastActiveFloat by remember { mutableFloatStateOf(0f) }
    if (activeFloatIndex != null) {
        lastActiveFloat = activeFloatIndex!!
    }

    val activeIndexInt = lastActiveFloat.roundToInt().coerceIn(0, letters.lastIndex)
    val activeLetter = if (isDragging) letters[activeIndexInt] else null
    val maxPopPx = with(density) { 28.dp.toPx() }
    val primaryColor = MaterialTheme.colorScheme.primary
    val mutedColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
    val maxRailHeight = (letters.size * 25).dp

    Box(
        modifier = modifier
            .padding(end = 2.dp)
            .width(32.dp)
            .fillMaxHeight()
            .heightIn(max = maxRailHeight),
        contentAlignment = Alignment.CenterEnd,
    ) {
        // Floating terminal preview badge while dragging
        if (activeLetter != null && railHeightPx > 1f) {
            val fraction = if (letters.size > 1) lastActiveFloat / (letters.size - 1).toFloat() else 0.5f
            val badgeSizePx = with(density) { 46.dp.toPx() }
            val yPx = (fraction * railHeightPx - badgeSizePx * 0.5f)
                .coerceIn(0f, (railHeightPx - badgeSizePx).coerceAtLeast(0f))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, primaryColor.copy(alpha = 0.8f)),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset {
                        IntOffset(
                            x = -(with(density) { 54.dp.roundToPx() }),
                            y = yPx.roundToInt(),
                        )
                    }
                    .size(46.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = activeLetter.toString(),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                }
            }
        }

        // Interactive vertical alphabet rail
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    color = if (isDragging) {
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.34f)
                    } else {
                        Color.Transparent
                    },
                    shape = RoundedCornerShape(12.dp),
                )
                .padding(vertical = 8.dp)
                .onSizeChanged { size ->
                    if (size.height > 0) railHeightPx = size.height.toFloat()
                }
                .pointerInput(letters, letterToIndex) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        fun handleY(y: Float) {
                            val h = railHeightPx.coerceAtLeast(1f)
                            val clamped = (y / h).coerceIn(0f, 1f)
                            val fIdx = clamped * (letters.size - 1).coerceAtLeast(0)
                            activeFloatIndex = fIdx
                            val idx = fIdx.roundToInt().coerceIn(0, letters.lastIndex)
                            val ch = letters[idx]
                            if (ch != lastEmittedLetter) {
                                lastEmittedLetter = ch
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                letterToIndex[ch]?.let(onScrollToIndex)
                            }
                        }
                        handleY(down.position.y)
                        down.consume()
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) {
                                activeFloatIndex = null
                                lastEmittedLetter = null
                                break
                            }
                            handleY(change.position.y)
                            change.consume()
                        }
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly,
        ) {
            letters.forEachIndexed { idx, ch ->
                val dist = abs(idx - lastActiveFloat)
                val influence = if (waveStrength > 0.005f) {
                    exp(-(dist * dist) / 3.4f) * waveStrength
                } else {
                    0f
                }
                val isCurrent = isDragging && idx == activeIndexInt
                Text(
                    text = ch.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        lineHeight = 13.sp,
                        fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.SemiBold,
                    ),
                    color = if (isCurrent) primaryColor else mutedColor,
                    modifier = Modifier.graphicsLayer {
                        translationX = -influence * maxPopPx
                        val s = 1f + influence * 0.68f
                        scaleX = s
                        scaleY = s
                    },
                )
            }
        }
    }
}
