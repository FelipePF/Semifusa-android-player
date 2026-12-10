package io.github.felipepf.semifusa.ui

import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import io.github.felipepf.semifusa.LocalUiActive
import io.github.felipepf.semifusa.audio.PlayerController
import io.github.felipepf.semifusa.ui.SpectrometerStyle.AREA
import io.github.felipepf.semifusa.ui.SpectrometerStyle.BOXES
import io.github.felipepf.semifusa.utils.avgInRange
import io.github.felipepf.semifusa.utils.humanHearingRangeLog
import io.github.felipepf.semifusa.utils.progress
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.time.Duration.Companion.milliseconds

enum class SpectrometerStyle {
    BOXES, AREA
}

@Composable
fun Spectrometer(
    modifier: Modifier,
    frequencies: () -> DoubleArray,
    chunks: Density.(Size) -> Int,
    boost: Float = 1f,
    style: SpectrometerStyle = AREA,
    invert: Boolean = false,
    linear: Boolean = false,
    brush: Density.(Size) -> Brush,
) {
    // Pre-allocated native SkPath reused across frames via rewind() (0 JNI allocations per frame)
    val reusablePath = remember { Path() }
    Canvas(modifier) {
        val currentFrequencies = frequencies()
        val currentBrush = brush(size)
        val chunkCount = chunks(size)
        when (style) {
            BOXES -> {
                spectrometerDrawer(chunkCount, currentFrequencies, boost, linear) { s, e, a ->
                    val h = a * size.height
                    drawRect(
                        currentBrush,
                        topLeft = Offset(s, if (invert) 0f else size.height - h),
                        size = Size(e - s, h),
                    )
                }
            }

            AREA -> {
                reusablePath.rewind()
                reusablePath.moveTo(0f, if (invert) 0f else size.height)
                spectrometerDrawer(chunkCount, currentFrequencies, boost, linear) { s, e, a ->
                    val h = a * size.height
                    reusablePath.lineTo((s + e) * 0.5f, if (invert) h else size.height - h)
                }
                reusablePath.lineTo(size.width, if (invert) 0f else size.height)
                reusablePath.close()
                drawPath(reusablePath, currentBrush)
            }
        }
    }
}

/**
 * GPU-optimized progress waveform for the Player Seeker:
 * - Caches the SkPath geometry and ONLY rebuilds it when the waveform version or canvas size changes
 *   (0 Path rebuilds and 0 Skia retessellations at 20 Hz during normal playback).
 * - Uses a single pre-allocated native LinearGradient + Matrix for the active progress segment
 *   (0 Shader/Brush allocations per tick, down from 40/sec).
 */
@Composable
fun ProgressWaveform(
    modifier: Modifier,
    waveform: () -> DoubleArray,
    waveformVersion: () -> Int,
    invert: Boolean,
    activePercent: Density.(Size) -> Float,
    color: Color,
    startAlpha: Float,
    activeAlpha: Float,
    endAlpha: Float,
) {
    val cachedPath = remember { Path() }
    val androidPath = remember { cachedPath.asAndroidPath() }
    val gradientMatrix = remember { Matrix() }
    val cacheState = remember {
        object {
            var lastVersion = Int.MIN_VALUE
            var lastWidth = -1f
            var lastHeight = -1f
            var lastInvert = false
            var lastArray: DoubleArray? = null
        }
    }

    Spacer(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val startArgb = color.copy(alpha = startAlpha).toArgb()
            val activeArgb = color.copy(alpha = activeAlpha).toArgb()
            val endColor = color.copy(alpha = endAlpha)
            val activeGradient = LinearGradient(
                0f, 0f, 1f, 0f,
                startArgb, activeArgb,
                Shader.TileMode.CLAMP,
            )
            val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                shader = activeGradient
            }
            val chunkCount = ceil(w / 2.dp.toPx()).roundToInt()

            onDrawBehind {
                val arr = waveform()
                val ver = waveformVersion()
                if (ver != cacheState.lastVersion ||
                    arr !== cacheState.lastArray ||
                    w != cacheState.lastWidth ||
                    h != cacheState.lastHeight ||
                    invert != cacheState.lastInvert
                ) {
                    cachedPath.rewind()
                    cachedPath.moveTo(0f, if (invert) 0f else h)
                    spectrometerDrawer(chunkCount, arr, boost = 1f, linear = true) { s, e, a ->
                        val barH = a * h
                        cachedPath.lineTo((s + e) * 0.5f, if (invert) barH else h - barH)
                    }
                    cachedPath.lineTo(w, if (invert) 0f else h)
                    cachedPath.close()

                    cacheState.lastVersion = ver
                    cacheState.lastArray = arr
                    cacheState.lastWidth = w
                    cacheState.lastHeight = h
                    cacheState.lastInvert = invert
                }

                val p = activePercent(this, size).coerceIn(0f, 1f)
                val splitX = p * w

                if (splitX > 0.5f) {
                    gradientMatrix.setScale(splitX, 1f)
                    activeGradient.setLocalMatrix(gradientMatrix)
                    clipRect(left = 0f, top = 0f, right = splitX, bottom = h) {
                        drawContext.canvas.nativeCanvas.drawPath(androidPath, activePaint)
                    }
                }
                if (splitX < w - 0.5f) {
                    clipRect(left = splitX, top = 0f, right = w, bottom = h) {
                        drawPath(cachedPath, endColor)
                    }
                }
            }
        }
    )
}

private inline fun DrawScope.spectrometerDrawer(
    chunks: Int,
    frequencies: DoubleArray,
    boost: Float,
    linear: Boolean = false,
    drawer: (start: Float, end: Float, amplitude: Float) -> Unit,
) {
    if (chunks <= 0) return
    val invChunks = 1f / chunks
    val width = size.width
    val freqSize = frequencies.size.toDouble()
    repeat(chunks) { chunk ->
        val start = chunk * invChunks
        val end = (chunk + 1) * invChunks
        val amplitude = if (linear) {
            frequencies.avgInRange(start.toDouble() * freqSize, end.toDouble() * freqSize)
        } else {
            val frequencyStart = 2.0.pow(humanHearingRangeLog.progress(start))
            val frequencyEnd = 2.0.pow(humanHearingRangeLog.progress(end))
            frequencies.avgInRange(frequencyStart, frequencyEnd)
        }
        val rawAmp = (amplitude * boost).toFloat()
        val heightPercentage = if (rawAmp.isFinite()) rawAmp.coerceIn(0f, 1f) else 0f

        drawer(start * width, end * width, heightPercentage)
    }
}

@Composable
fun SmallFakeSpectrometers(
    modifier: Modifier,
    player: PlayerController,
    color: Color = Color.White,
) {
    val uiActive = LocalUiActive.current
    // Keep State objects and read .value only inside Canvas (Draw phase) -> 0 recompositions at 20 Hz
    val positionState = player.Position(enabled = uiActive)
    val decodedSongDataState = player.DecodedSongData()
    val playPauseAmplitudeState = animateFloatAsState(
        if (player.pause) 0f else 1f
    )
    val padding = 2.dp
    Canvas(modifier.padding(padding)) {
        val position = positionState.value
        val songLength = player.queue?.currentSong?.length
        val decodedSongData = decodedSongDataState.value
        val songAmplitude = if (songLength != null && songLength.isPositive() && decodedSongData != null && decodedSongData.maxAmplitude > 0.0) {
            val percent = (position / songLength).coerceIn(0.0, 1.0)
            var realAmpl = 0.0
            val channels = decodedSongData.waveformsPerChannel
            for (c in channels.indices) {
                val wf = channels[c]
                if (wf.isNotEmpty()) {
                    val index = (wf.size * percent).roundToInt().coerceIn(0, wf.size - 1)
                    val v = wf[index]
                    if (v > realAmpl) realAmpl = v
                }
            }
            0.1f + sqrt((realAmpl / decodedSongData.maxAmplitude).toFloat().coerceAtLeast(0f)) * 0.9f
        } else {
            0.2f
        }
        val ampl = playPauseAmplitudeState.value * songAmplitude
        val paddingPx = padding.toPx()
        val minBarHeight = 1.dp.toPx()
        val barWidth = (size.width / 3f) - 2f * paddingPx
        val step = size.width / 3f

        val h0 = (getFakePosition(position / 400.milliseconds) * ampl * size.height).coerceAtLeast(minBarHeight)
        drawRect(color, topLeft = Offset(paddingPx, size.height - h0 - paddingPx), size = Size(barWidth, h0))

        val h1 = (getFakePosition(position / 200.milliseconds) * ampl * size.height).coerceAtLeast(minBarHeight)
        drawRect(color, topLeft = Offset(step + paddingPx, size.height - h1 - paddingPx), size = Size(barWidth, h1))

        val h2 = (getFakePosition(position / 100.milliseconds) * ampl * size.height).coerceAtLeast(minBarHeight)
        drawRect(color, topLeft = Offset(step * 2f + paddingPx, size.height - h2 - paddingPx), size = Size(barWidth, h2))
    }
}

private fun fastHashFloat(seed: Int): Float {
    var x = seed * -1640531527
    x = (x xor (x ushr 16)) * 0x45d9f3b
    x = (x xor (x ushr 16)) * 0x45d9f3b
    x = x xor (x ushr 16)
    return (x ushr 8) * (1f / 16777216f)
}

private fun getFakePosition(seed: Double): Float {
    val prev = seed.toInt()
    val prevPos = fastHashFloat(prev)
    val nextPos = fastHashFloat(prev + 1)
    return lerp(prevPos, nextPos, seed.toFloat().mod(1f))
}
