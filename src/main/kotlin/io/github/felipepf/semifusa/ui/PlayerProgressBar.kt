package io.github.felipepf.semifusa.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.felipepf.semifusa.LocalUiActive
import io.github.felipepf.semifusa.audio.PlayerController
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.utils.Preferences
import io.github.felipepf.semifusa.utils.ProgressBarStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * Draw-only, zero-recomposition progress bar renderer for the Player Seeker.
 * Reads [activePercent] strictly inside the Draw phase so playback produces 0 recompositions/sec.
 */
@Composable
fun StyledProgressBar(
    modifier: Modifier,
    player: PlayerController,
    song: Song,
    activePercent: Density.(Size) -> Float,
) {
    val style by Preferences.progressBarStyle.state
    val isPlaying = !player.pause
    val accentColor = MaterialTheme.colorScheme.primary
    val contentColor = LocalContentColor.current

    when (style) {
        ProgressBarStyle.WAVEFORM -> {
            WaveformUI(
                modifier = modifier,
                player = player,
                activePercent = activePercent,
            )
        }
        ProgressBarStyle.SQUIGGLY_WAVE -> {
            SquigglyWaveBar(
                modifier = modifier.height(44.dp),
                isPlaying = isPlaying,
                accentColor = accentColor,
                contentColor = contentColor,
                activePercent = activePercent,
            )
        }
        ProgressBarStyle.LED_BARS -> {
            val seed = remember(song.uniqueKey) { song.uniqueKey.hashCode() }
            LedBarsProgressBar(
                modifier = modifier.height(44.dp),
                seed = seed,
                accentColor = accentColor,
                contentColor = contentColor,
                activePercent = activePercent,
            )
        }
        ProgressBarStyle.MINIMAL_GLOW -> {
            MinimalGlowProgressBar(
                modifier = modifier.height(44.dp),
                accentColor = accentColor,
                contentColor = contentColor,
                activePercent = activePercent,
            )
        }
        ProgressBarStyle.CASSETTE_TAPE -> {
            CassetteTapeProgressBar(
                modifier = modifier.height(44.dp),
                accentColor = accentColor,
                contentColor = contentColor,
                activePercent = activePercent,
            )
        }
        ProgressBarStyle.PULSE_DOTS -> {
            PulseDotsProgressBar(
                modifier = modifier.height(44.dp),
                isPlaying = isPlaying,
                accentColor = accentColor,
                contentColor = contentColor,
                activePercent = activePercent,
            )
        }
    }
}

/**
 * Compact static/subtle preview of any [ProgressBarStyle] for Settings > Audio.
 */
@Composable
fun ProgressBarStylePreview(
    style: ProgressBarStyle,
    modifier: Modifier = Modifier,
) {
    val accentColor = MaterialTheme.colorScheme.primary
    val contentColor = MaterialTheme.colorScheme.onSurface
    val previewPercent: Density.(Size) -> Float = { 0.58f }

    when (style) {
        ProgressBarStyle.WAVEFORM -> {
            WaveformPreviewBar(
                modifier = modifier.fillMaxWidth().height(26.dp),
                accentColor = accentColor,
                contentColor = contentColor,
            )
        }
        ProgressBarStyle.SQUIGGLY_WAVE -> {
            SquigglyWaveBar(
                modifier = modifier.fillMaxWidth().height(26.dp),
                isPlaying = false,
                forceWavePreview = true,
                accentColor = accentColor,
                contentColor = contentColor,
                activePercent = previewPercent,
            )
        }
        ProgressBarStyle.LED_BARS -> {
            LedBarsProgressBar(
                modifier = modifier.fillMaxWidth().height(26.dp),
                seed = 0x5E41F05,
                accentColor = accentColor,
                contentColor = contentColor,
                activePercent = previewPercent,
            )
        }
        ProgressBarStyle.MINIMAL_GLOW -> {
            MinimalGlowProgressBar(
                modifier = modifier.fillMaxWidth().height(26.dp),
                accentColor = accentColor,
                contentColor = contentColor,
                activePercent = previewPercent,
            )
        }
        ProgressBarStyle.CASSETTE_TAPE -> {
            CassetteTapeProgressBar(
                modifier = modifier.fillMaxWidth().height(26.dp),
                accentColor = accentColor,
                contentColor = contentColor,
                activePercent = previewPercent,
            )
        }
        ProgressBarStyle.PULSE_DOTS -> {
            PulseDotsProgressBar(
                modifier = modifier.fillMaxWidth().height(26.dp),
                isPlaying = false,
                accentColor = accentColor,
                contentColor = contentColor,
                activePercent = previewPercent,
            )
        }
    }
}

@Composable
private fun WaveformPreviewBar(
    modifier: Modifier,
    accentColor: Color,
    contentColor: Color,
) {
    val bars = remember {
        FloatArray(42) { i ->
            val t = i / 41f
            (0.22f + 0.68f * abs(sin(t * 9.2f + 0.6f)) * (0.55f + 0.45f * sin(t * PI).toFloat())).coerceIn(0.15f, 1f)
        }
    }
    Spacer(
        modifier = modifier.drawWithCache {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val midY = h * 0.5f
            val slotW = w / bars.size
            val barW = (slotW * 0.62f).coerceAtLeast(1.5f)
            val activeX = w * 0.58f
            val corner = CornerRadius(barW * 0.5f, barW * 0.5f)
            onDrawBehind {
                for (i in bars.indices) {
                    val x = i * slotW + (slotW - barW) * 0.5f
                    val barH = bars[i] * h * 0.85f
                    val col = if (x + barW * 0.5f <= activeX) accentColor else contentColor.copy(alpha = 0.25f)
                    drawRoundRect(
                        color = col,
                        topLeft = Offset(x, midY - barH * 0.5f),
                        size = Size(barW, barH),
                        cornerRadius = corner,
                    )
                }
            }
        }
    )
}

@Composable
private fun SquigglyWaveBar(
    modifier: Modifier,
    isPlaying: Boolean,
    accentColor: Color,
    contentColor: Color,
    activePercent: Density.(Size) -> Float,
    forceWavePreview: Boolean = false,
) {
    val uiActive = LocalUiActive.current
    val waveAmpState = animateFloatAsState(
        targetValue = if (isPlaying || forceWavePreview) 1f else 0f,
        animationSpec = tween(durationMillis = 360),
        label = "squigglyAmp",
    )
    val phaseState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying, uiActive) {
        if (!isPlaying || !uiActive) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (lastNs != 0L) {
                    val dt = ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    phaseState.floatValue = (phaseState.floatValue + dt * 5.2f) % (2f * PI.toFloat())
                }
                lastNs = frameNs
            }
        }
    }

    val wavePath = remember { Path() }
    Spacer(
        modifier = modifier.drawWithCache {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val midY = h * 0.5f
            val maxAmp = (h * 0.22f).coerceAtMost(7.5f * density)
            val wavelength = (24f * density).coerceAtLeast(14f)
            val strokeW = (3.0f * density).coerceAtMost(h * 0.16f)
            val waveStroke = Stroke(width = strokeW, cap = StrokeCap.Round)
            val thumbW = (4.2f * density).coerceAtMost(5.5f * density)
            val thumbH = (h * 0.48f).coerceIn(10f * density, 20f * density)
            val thumbCorner = CornerRadius(thumbW * 0.5f, thumbW * 0.5f)
            val inactiveColor = contentColor.copy(alpha = 0.24f)

            onDrawBehind {
                val pct = activePercent(size).coerceIn(0f, 1f)
                val playX = (pct * w).coerceIn(0f, w)
                val amp = maxAmp * waveAmpState.value
                val phase = phaseState.floatValue

                // Inactive straight track on the right
                if (playX < w - 1f) {
                    drawLine(
                        color = inactiveColor,
                        start = Offset(playX, midY),
                        end = Offset(w, midY),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round,
                    )
                }

                // Active sinusoidal wave on the left
                if (playX > 1f) {
                    if (amp < 0.25f) {
                        drawLine(
                            color = accentColor,
                            start = Offset(0f, midY),
                            end = Offset(playX, midY),
                            strokeWidth = strokeW,
                            cap = StrokeCap.Round,
                        )
                    } else {
                        wavePath.rewind()
                        val stepPx = (2.5f * density).coerceAtLeast(2f)
                        val k = (2f * PI.toFloat()) / wavelength
                        var x = 0f
                        val startFade = 0f
                        wavePath.moveTo(0f, midY + sin(-phase) * amp * startFade)
                        while (x <= playX) {
                            // Smooth taper near 0 and near playX so wave joins cleanly to thumb
                            val edgeStart = (x / (10f * density)).coerceIn(0f, 1f)
                            val edgeEnd = ((playX - x) / (10f * density)).coerceIn(0f, 1f)
                            val env = minOf(edgeStart, edgeEnd)
                            val y = midY + sin(x * k - phase) * amp * env
                            wavePath.lineTo(x, y)
                            x += stepPx
                        }
                        wavePath.lineTo(playX, midY)
                        drawPath(path = wavePath, color = accentColor, style = waveStroke)
                    }
                }

                // Vertical pill playhead thumb
                drawRoundRect(
                    color = contentColor,
                    topLeft = Offset((playX - thumbW * 0.5f).coerceIn(0f, w - thumbW), midY - thumbH * 0.5f),
                    size = Size(thumbW, thumbH),
                    cornerRadius = thumbCorner,
                )
            }
        }
    )
}

@Composable
private fun LedBarsProgressBar(
    modifier: Modifier,
    seed: Int,
    accentColor: Color,
    contentColor: Color,
    activePercent: Density.(Size) -> Float,
) {
    val heights = remember(seed) {
        val count = 48
        val out = FloatArray(count)
        var s = seed.toLong() xor 0x6A09E667L
        fun nextF(): Float {
            s = (s * 1664525L + 1013904223L) and 0xFFFFFFFFL
            return (s and 0xFFFFL).toFloat() / 65536f
        }
        var prev = 0.5f
        for (i in 0 until count) {
            val env = 0.45f + 0.55f * sin((i.toFloat() / (count - 1)) * PI).toFloat()
            val target = (0.20f + nextF() * 0.80f) * env
            prev = prev * 0.35f + target * 0.65f
            out[i] = prev.coerceIn(0.18f, 1.0f)
        }
        out
    }

    Spacer(
        modifier = modifier.drawWithCache {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val midY = h * 0.5f
            val count = heights.size
            val slotW = w / count
            val barW = (slotW * 0.56f).coerceAtLeast(1.8f)
            val corner = CornerRadius(barW * 0.5f, barW * 0.5f)
            val maxBarH = h * 0.84f
            val inactiveColor = contentColor.copy(alpha = 0.22f)
            val headW = (2.2f * density).coerceAtLeast(2f)

            onDrawBehind {
                val pct = activePercent(size).coerceIn(0f, 1f)
                val playX = pct * w

                for (i in 0 until count) {
                    val cx = (i + 0.5f) * slotW
                    val barH = heights[i] * maxBarH
                    val left = cx - barW * 0.5f
                    val top = midY - barH * 0.5f
                    val isPlayed = cx <= playX
                    val col = if (isPlayed) {
                        val distFromHead = ((playX - cx) / (slotW * 5f)).coerceIn(0f, 1f)
                        if (distFromHead < 1f) {
                            Color(
                                red = accentColor.red + (contentColor.red - accentColor.red) * (1f - distFromHead) * 0.55f,
                                green = accentColor.green + (contentColor.green - accentColor.green) * (1f - distFromHead) * 0.55f,
                                blue = accentColor.blue + (contentColor.blue - accentColor.blue) * (1f - distFromHead) * 0.55f,
                                alpha = 1f,
                            )
                        } else {
                            accentColor.copy(alpha = 0.90f)
                        }
                    } else {
                        inactiveColor
                    }
                    drawRoundRect(
                        color = col,
                        topLeft = Offset(left, top),
                        size = Size(barW, barH),
                        cornerRadius = corner,
                    )
                }

                // Crisp vertical playhead needle
                drawRoundRect(
                    color = contentColor,
                    topLeft = Offset((playX - headW * 0.5f).coerceIn(0f, w - headW), h * 0.06f),
                    size = Size(headW, h * 0.88f),
                    cornerRadius = CornerRadius(headW * 0.5f, headW * 0.5f),
                )
            }
        }
    )
}

@Composable
private fun MinimalGlowProgressBar(
    modifier: Modifier,
    accentColor: Color,
    contentColor: Color,
    activePercent: Density.(Size) -> Float,
) {
    Spacer(
        modifier = modifier.drawWithCache {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val trackY = h * 0.44f
            val trackH = (4.5f * density).coerceAtMost(h * 0.22f)
            val trackCorner = CornerRadius(trackH * 0.5f, trackH * 0.5f)
            val thumbR = (6.2f * density).coerceAtMost(h * 0.28f)
            val haloR = thumbR * 2.15f
            val activeBrush = Brush.horizontalGradient(
                colors = listOf(accentColor.copy(alpha = 0.75f), accentColor, contentColor),
                startX = 0f,
                endX = w,
            )
            val inactiveColor = contentColor.copy(alpha = 0.20f)
            val tickColor = contentColor.copy(alpha = 0.20f)
            val majorTickColor = contentColor.copy(alpha = 0.36f)
            val tickTop = trackY + trackH + (4.5f * density).coerceAtMost(h * 0.16f)
            val tickCount = 20

            onDrawBehind {
                val pct = activePercent(size).coerceIn(0f, 1f)
                val playX = (pct * w).coerceIn(0f, w)

                // Calibrated precision ruler ticks underneath
                if (tickTop + 4f < h) {
                    val minorH = (3.5f * density).coerceAtMost(h - tickTop)
                    val majorH = (6.0f * density).coerceAtMost(h - tickTop)
                    for (i in 0..tickCount) {
                        val tx = (i.toFloat() / tickCount) * w
                        val isMajor = i % 5 == 0
                        val isPlayed = tx <= playX
                        drawLine(
                            color = when {
                                isPlayed && isMajor -> accentColor.copy(alpha = 0.72f)
                                isPlayed -> accentColor.copy(alpha = 0.36f)
                                isMajor -> majorTickColor
                                else -> tickColor
                            },
                            start = Offset(tx, tickTop),
                            end = Offset(tx, tickTop + if (isMajor) majorH else minorH),
                            strokeWidth = if (isMajor) 1.5f * density else 1.0f * density,
                            cap = StrokeCap.Round,
                        )
                    }
                }

                // Inactive background track
                drawRoundRect(
                    color = inactiveColor,
                    topLeft = Offset(0f, trackY - trackH * 0.5f),
                    size = Size(w, trackH),
                    cornerRadius = trackCorner,
                )

                // Active luminous progress track
                if (playX > 1f) {
                    drawRoundRect(
                        brush = activeBrush,
                        topLeft = Offset(0f, trackY - trackH * 0.5f),
                        size = Size(playX, trackH),
                        cornerRadius = trackCorner,
                    )
                }

                // Soft glowing halo + crisp thumb dot
                val cx = playX.coerceIn(thumbR, (w - thumbR).coerceAtLeast(thumbR))
                drawCircle(
                    color = accentColor.copy(alpha = 0.24f),
                    radius = haloR,
                    center = Offset(cx, trackY),
                )
                drawCircle(
                    color = contentColor,
                    radius = thumbR,
                    center = Offset(cx, trackY),
                )
                drawCircle(
                    color = accentColor,
                    radius = thumbR * 0.45f,
                    center = Offset(cx, trackY),
                )
            }
        }
    )
}

@Composable
private fun CassetteTapeProgressBar(
    modifier: Modifier,
    accentColor: Color,
    contentColor: Color,
    activePercent: Density.(Size) -> Float,
) {
    Spacer(
        modifier = modifier.drawWithCache {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val padY = (h * 0.14f).coerceAtLeast(2f)
            val boxH = (h - padY * 2f).coerceAtLeast(10f)
            val corner = CornerRadius(9f * density, 9f * density)
            val innerCorner = CornerRadius(7f * density, 7f * density)
            val borderStroke = Stroke(width = 1.2f * density)
            val bgFill = contentColor.copy(alpha = 0.08f)
            val borderColor = contentColor.copy(alpha = 0.24f)
            val tapeBrush = Brush.horizontalGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.35f),
                    accentColor.copy(alpha = 0.78f),
                ),
                startX = 0f,
                endX = w,
            )
            val tickCount = 24
            val needleW = (2.4f * density).coerceAtLeast(2f)

            onDrawBehind {
                val pct = activePercent(size).coerceIn(0f, 1f)
                val playX = (pct * w).coerceIn(0f, w)

                // Visor shell
                drawRoundRect(
                    color = bgFill,
                    topLeft = Offset(0f, padY),
                    size = Size(w, boxH),
                    cornerRadius = corner,
                )

                // Advancing magnetic tape ribbon fill
                if (playX > 2f) {
                    drawRoundRect(
                        brush = tapeBrush,
                        topLeft = Offset(1.5f, padY + 1.5f),
                        size = Size((playX - 3f).coerceAtLeast(0f), (boxH - 3f).coerceAtLeast(0f)),
                        cornerRadius = innerCorner,
                    )
                }

                // Analog VU graduated scale ticks inside the visor
                val insetX = 6f * density
                val spanW = (w - insetX * 2f).coerceAtLeast(1f)
                for (i in 0..tickCount) {
                    val tx = insetX + (i.toFloat() / tickCount) * spanW
                    val isMajor = i % 6 == 0
                    val isMid = i % 3 == 0
                    val tickH = when {
                        isMajor -> boxH * 0.42f
                        isMid -> boxH * 0.28f
                        else -> boxH * 0.16f
                    }
                    drawLine(
                        color = contentColor.copy(alpha = if (isMajor) 0.45f else 0.22f),
                        start = Offset(tx, padY + 2f),
                        end = Offset(tx, padY + 2f + tickH),
                        strokeWidth = if (isMajor) 1.4f * density else 0.9f * density,
                    )
                }

                // Visor frame border
                drawRoundRect(
                    color = borderColor,
                    topLeft = Offset(0f, padY),
                    size = Size(w, boxH),
                    cornerRadius = corner,
                    style = borderStroke,
                )

                // Glowing analog needle playhead
                val nx = playX.coerceIn(needleW, (w - needleW).coerceAtLeast(needleW))
                drawLine(
                    color = accentColor.copy(alpha = 0.35f),
                    start = Offset(nx, padY - 2f),
                    end = Offset(nx, padY + boxH + 2f),
                    strokeWidth = needleW * 2.6f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = contentColor,
                    start = Offset(nx, padY - 1f),
                    end = Offset(nx, padY + boxH + 1f),
                    strokeWidth = needleW,
                    cap = StrokeCap.Round,
                )
            }
        }
    )
}

@Composable
private fun PulseDotsProgressBar(
    modifier: Modifier,
    isPlaying: Boolean,
    accentColor: Color,
    contentColor: Color,
    activePercent: Density.(Size) -> Float,
) {
    val uiActive = LocalUiActive.current
    val pulsePhase = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying, uiActive) {
        if (!isPlaying || !uiActive) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (lastNs != 0L) {
                    val dt = ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    pulsePhase.floatValue = (pulsePhase.floatValue + dt * 4.0f) % (2f * PI.toFloat())
                }
                lastNs = frameNs
            }
        }
    }

    Spacer(
        modifier = modifier.drawWithCache {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val midY = h * 0.5f
            val dotCount = 29
            val baseR = (2.3f * density).coerceAtMost(h * 0.14f)
            val peakR = (5.6f * density).coerceAtMost(h * 0.30f)
            val padX = peakR + 2f * density
            val spanW = (w - padX * 2f).coerceAtLeast(1f)
            val ringStroke = Stroke(width = 1.4f * density)
            val inactiveColor = contentColor.copy(alpha = 0.24f)

            onDrawBehind {
                val pct = activePercent(size).coerceIn(0f, 1f)
                val playX = padX + pct * spanW
                val breath = if (isPlaying) 0.85f + 0.15f * sin(pulsePhase.floatValue) else 1f
                val sigma = spanW * 0.09f

                for (i in 0 until dotCount) {
                    val cx = padX + (i.toFloat() / (dotCount - 1)) * spanW
                    val dx = (cx - playX) / sigma
                    val proximity = exp((-dx * dx * 0.5f).toDouble()).toFloat()
                    val r = baseR + (peakR - baseR) * proximity * breath
                    val isPlayed = cx <= playX + (spanW / (dotCount * 2f))

                    drawCircle(
                        color = when {
                            proximity > 0.72f -> contentColor
                            isPlayed -> accentColor.copy(alpha = (0.70f + 0.30f * proximity).coerceIn(0f, 1f))
                            else -> inactiveColor
                        },
                        radius = r,
                        center = Offset(cx, midY),
                    )
                }

                // Concentric outer halo ring around the exact playhead
                drawCircle(
                    color = accentColor.copy(alpha = 0.55f),
                    radius = peakR * 1.45f * breath,
                    center = Offset(playX, midY),
                    style = ringStroke,
                )
            }
        }
    )
}
