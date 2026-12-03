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

private data class ScreenCoverCacheKey(
    val cover: AlbumCover,
    val width: Int,
    val height: Int,
)

private val screenCoverCacheMaxKb = ((Runtime.getRuntime().maxMemory() / 1024L) / 10L)
    .toInt()
    .coerceIn(8 * 1024, 32 * 1024)

private val screenCoverCache = object : android.util.LruCache<ScreenCoverCacheKey, ImageBitmap>(screenCoverCacheMaxKb) {
    override fun sizeOf(key: ScreenCoverCacheKey, value: ImageBitmap): Int {
        return ((value.width * value.height * 4L) / 1024L).toInt().coerceAtLeast(1)
    }
}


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
    matchScreenPixels: Boolean = false,
    alignment: Alignment = Alignment.Center,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier) {
        val targetW = if (matchScreenPixels) {
            ((constraints.maxWidth + 15) and 15.inv()).coerceAtLeast(16)
        } else {
            (((constraints.maxWidth * 2) / 128f + 1).toInt() * 128).coerceIn(2048, 3072)
        }
        val targetH = if (matchScreenPixels) {
            ((constraints.maxHeight + 15) and 15.inv()).coerceAtLeast(16)
        } else {
            (((constraints.maxHeight * 2) / 128f + 1).toInt() * 128).coerceIn(2048, 3072)
        }
        if (cover != null) {
            key(cover) {
                val cacheKey = if (matchScreenPixels && fullResolutionSource != null && constraints.maxWidth > 0 && constraints.maxHeight > 0) {
                    ScreenCoverCacheKey(cover, targetW, targetH)
                } else null
                var fullRes: ImageBitmap? by remember { mutableStateOf(cacheKey?.let { screenCoverCache.get(it) }) }
                var decodedTargetW by remember { mutableIntStateOf(if (fullRes != null) targetW else 0) }
                var decodedTargetH by remember { mutableIntStateOf(if (fullRes != null) targetH else 0) }
                LaunchedEffect(cover, fullResolutionSource, targetW, targetH, matchScreenPixels) {
                    val currentFullRes = fullRes
                    if (fullResolutionSource != null &&
                        (!matchScreenPixels || (constraints.maxWidth > 0 && constraints.maxHeight > 0)) &&
                        (currentFullRes == null || targetW > decodedTargetW || targetH > decodedTargetH)
                    ) {
                        val cached = cacheKey?.let { screenCoverCache.get(it) }
                        val fullImage = cached ?: cover.decodeFullImage(fullResolutionSource, targetW, targetH, currentFullRes)
                        if (fullImage != null) {
                            if (cacheKey != null && cached == null && fullImage !== cover.previewImage) {
                                screenCoverCache.put(cacheKey, fullImage)
                            }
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
    fullResolutionSource: Song? = null,
    matchScreenPixels: Boolean = false,
    overlay: @Composable () -> Unit = {},
) {
    AlbumContainer(modifier, shape, elevation, onClick = onClick) {
        AlbumCoverContent(
            cover = cover,
            fullResolutionSource = fullResolutionSource,
            matchScreenPixels = matchScreenPixels,
        )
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
