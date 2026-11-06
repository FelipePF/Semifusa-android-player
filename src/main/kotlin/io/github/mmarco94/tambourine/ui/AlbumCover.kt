package io.github.mmarco94.tambourine.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mmarco94.tambourine.data.AlbumCover
import io.github.mmarco94.tambourine.data.Song
import io.github.mmarco94.tambourine.utils.FadeIn
import io.github.mmarco94.tambourine.utils.Preferences
import kotlin.time.Duration.Companion.milliseconds

private val DEFAULT_BACKGROUND_FADE_IN_DURATION = 300.milliseconds
private val DEFAULT_FULL_RESOLUTION_FADE_IN_DURATION = 500.milliseconds


@Composable
fun AlbumContainer(
    modifier: Modifier,
    shape: Shape = RectangleShape,
    elevation: Dp = 0.dp,
    aspectRatio: Float? = 1f,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val mod = if (aspectRatio != null) modifier.aspectRatio(aspectRatio) else modifier
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = mod,
            shape = shape,
            tonalElevation = elevation,
            shadowElevation = elevation,
            content = content,
        )
    } else {
        Surface(
            modifier = mod,
            shape = shape,
            tonalElevation = elevation,
            shadowElevation = elevation,
            content = content,
        )
    }
}

@Composable
fun AlbumCoverContent(
    cover: AlbumCover?,
    colorFilter: ColorFilter? = null,
    /** pass this if you want a full-resolution image. Null to get just the preview */
    fullResolutionSource: Song? = null,
    alignment: Alignment = Alignment.Center,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier) {
        // 2x supersampled resolution target (minimum 2048px, capped at 3072px) to preserve full native sharpness
        // and avoid CPU+GPU double-resizing blur while keeping the exact same visual box size on screen
        val targetW = (((constraints.maxWidth * 2) / 128f + 1).toInt() * 128).coerceIn(2048, 3072)
        val targetH = (((constraints.maxHeight * 2) / 128f + 1).toInt() * 128).coerceIn(2048, 3072)
        if (cover != null) {
            key(cover) {
                var fullRes: ImageBitmap? by remember { mutableStateOf(null) }
                var decodedTargetW by remember { mutableIntStateOf(0) }
                var decodedTargetH by remember { mutableIntStateOf(0) }
                LaunchedEffect(cover, fullResolutionSource, targetW, targetH) {
                    val currentFullRes = fullRes
                    if (fullResolutionSource != null &&
                        (currentFullRes == null || targetW > decodedTargetW || targetH > decodedTargetH)
                    ) {
                        val fullImage = cover.decodeFullImage(fullResolutionSource, targetW, targetH, currentFullRes)
                        if (fullImage != null) {
                            fullRes = fullImage
                            decodedTargetW = targetW
                            decodedTargetH = targetH
                        }
                    }
                }
                FadeIn(
                    targetState = fullRes ?: cover.previewImage,
                    duration = DEFAULT_FULL_RESOLUTION_FADE_IN_DURATION,
                ) { image ->
                    Image(
                        image,
                        null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        alignment = alignment,
                        filterQuality = FilterQuality.High,
                        colorFilter = colorFilter,
                    )
                }
            }
        }
    }
}

@Composable
fun AlbumCover(
    cover: AlbumCover?,
    modifier: Modifier,
    shape: Shape = RectangleShape,
    elevation: Dp = 0.dp,
    onClick: (() -> Unit)? = null,
    overlay: @Composable () -> Unit = {},
) {
    AlbumContainer(modifier, shape, elevation, onClick = onClick) {
        AlbumCoverContent(cover)
        overlay()
    }
}

@Composable
fun AlbumCoverBackground(cover: AlbumCover?, modifier: Modifier) {
    val theme by Preferences.theme.state
    if (theme == TambourineTheme.UserPreference.AMOLED) {
        Box(modifier.background(Color.Black))
        return
    }
    FadeIn(
        targetState = cover,
        duration = DEFAULT_BACKGROUND_FADE_IN_DURATION,
    ) { cover ->
        val bgColor = cover?.colorScheme?.auto()?.background ?: MaterialTheme.colorScheme.background
        Box(modifier.background(bgColor).blur(64.dp)) {
            if (cover != null) {
                Image(
                    cover.previewImage,
                    null,
                    alpha = .3f,
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Low,
                )
            }
        }
    }
}
