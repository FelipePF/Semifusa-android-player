package io.github.felipepf.semifusa.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.felipepf.semifusa.data.AlbumCover
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.utils.FadeIn
import io.github.felipepf.semifusa.utils.Preferences
import io.github.felipepf.semifusa.utils.createBlurredBackgroundBitmap
import io.github.felipepf.semifusa.utils.createProgressiveBlurredBitmap
import io.github.felipepf.semifusa.utils.hsb
import io.github.felipepf.semifusa.utils.loadCustomBackgroundBitmap
import io.github.felipepf.semifusa.utils.palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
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

// Tiny 48x48 pre-blurred textures (~9 KB each, 16 entries max ≈ 144 KB total VRAM)
private val blurredBackgroundCache = android.util.LruCache<AlbumCover, ImageBitmap>(16)

// Custom background image cache (sharp source bitmap + quantized blurred variant + derived wallpaper theme)
@Volatile
private var cachedCustomBgPath: String = ""
@Volatile
private var cachedCustomBgSharp: Bitmap? = null
private val customBgBlurredCache = android.util.LruCache<String, ImageBitmap>(6)

internal data class CustomWallpaperThemeData(
    val blurredTexture: ImageBitmap,
    val colorScheme: SemifusaTheme.ColorSchemeContainer,
    val surfaceTintColor: Color,
)

@Volatile
private var cachedCustomBgThemePath: String = ""
@Volatile
private var cachedCustomBgThemeData: CustomWallpaperThemeData? = null

@Composable
internal fun rememberCustomWallpaperTheme(path: String): CustomWallpaperThemeData? {
    var themeData by remember(path) {
        mutableStateOf(
            if (path.isNotBlank() && cachedCustomBgThemePath == path) cachedCustomBgThemeData else null
        )
    }

    LaunchedEffect(path) {
        if (path.isBlank()) {
            themeData = null
            return@LaunchedEffect
        }
        if (cachedCustomBgThemePath == path && cachedCustomBgThemeData != null) {
            themeData = cachedCustomBgThemeData
            return@LaunchedEffect
        }
        val computed = withContext(Dispatchers.Default) {
            val sharp = if (cachedCustomBgPath == path && cachedCustomBgSharp != null) {
                cachedCustomBgSharp
            } else {
                withContext(Dispatchers.IO) {
                    loadCustomBackgroundBitmap(path)
                }?.also { loaded ->
                    cachedCustomBgPath = path
                    cachedCustomBgSharp = loaded
                    customBgBlurredCache.evictAll()
                }
            } ?: return@withContext null

            val blurred = createBlurredBackgroundBitmap(sharp, targetSize = 48, radius = 6).asImageBitmap()
            val palette = try {
                blurred.palette(4, reduction = 1)
            } catch (_: Throwable) {
                emptyList()
            }
            val hslPalette = palette.map { it.hsb() }
            val scheme = if (hslPalette.isNotEmpty()) {
                SemifusaTheme.colorScheme(hslPalette)
            } else {
                SemifusaTheme.colorScheme(listOf(Color(0xFF8E8E93).hsb()))
            }
            val dominant = hslPalette.firstOrNull()
            val tint = if (dominant != null) {
                dominant.copy(
                    saturation = (dominant.saturation * 0.65f).coerceIn(0.08f, 0.48f),
                    lightness = (dominant.lightness * 0.28f).coerceIn(0.09f, 0.22f),
                ).color
            } else {
                Color(0xFF1C1C1E)
            }
            CustomWallpaperThemeData(
                blurredTexture = blurred,
                colorScheme = scheme,
                surfaceTintColor = tint,
            )
        }
        if (computed != null) {
            cachedCustomBgThemePath = path
            cachedCustomBgThemeData = computed
            themeData = computed
        }
    }

    return themeData
}

@Composable
internal fun CustomBackgroundImage(
    path: String,
    blurFraction: Float,
    dimFraction: Float,
    modifier: Modifier = Modifier,
) {
    // Quantize to 2% steps (0..50) for instant slider feedback & cache reuse without thrashing
    val blurBucket = (blurFraction.coerceIn(0f, 1f) * 50f).roundToInt().coerceIn(0, 50)
    val cacheKey = "$path#$blurBucket"

    var renderedBitmap by remember(path) {
        mutableStateOf(customBgBlurredCache.get(cacheKey))
    }

    LaunchedEffect(path, blurBucket) {
        if (path.isBlank()) {
            renderedBitmap = null
            return@LaunchedEffect
        }
        customBgBlurredCache.get(cacheKey)?.let {
            renderedBitmap = it
            return@LaunchedEffect
        }
        val computed = withContext(Dispatchers.Default) {
            val sharp = if (cachedCustomBgPath == path && cachedCustomBgSharp != null) {
                cachedCustomBgSharp
            } else {
                withContext(Dispatchers.IO) {
                    loadCustomBackgroundBitmap(path)
                }?.also { loaded ->
                    cachedCustomBgPath = path
                    cachedCustomBgSharp = loaded
                    customBgBlurredCache.evictAll()
                }
            } ?: return@withContext null

            val processed = if (blurBucket == 0) {
                sharp
            } else {
                createProgressiveBlurredBitmap(sharp, blurBucket / 50f)
            }
            processed.asImageBitmap()
        }
        if (computed != null) {
            customBgBlurredCache.put(cacheKey, computed)
            renderedBitmap = computed
        }
    }

    val bitmap = renderedBitmap
    if (bitmap != null) {
        val brightness = (1f - dimFraction.coerceIn(0f, 1f))
        // Fuses darkening scrim directly into the image shader -> zero extra full-screen overdraw pass!
        val dimFilter = remember(brightness) {
            if (brightness >= 0.999f) {
                null
            } else {
                ColorFilter.colorMatrix(
                    ColorMatrix(
                        floatArrayOf(
                            brightness, 0f, 0f, 0f, 0f,
                            0f, brightness, 0f, 0f, 0f,
                            0f, 0f, brightness, 0f, 0f,
                            0f, 0f, 0f, 1f, 0f,
                        )
                    )
                )
            }
        }
        Image(
            bitmap = bitmap,
            contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Crop,
            filterQuality = if (blurBucket == 0) FilterQuality.Medium else FilterQuality.Low,
            colorFilter = dimFilter,
        )
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.background))
    }
}

@Composable
internal fun rememberBlurredCover(cover: AlbumCover?): ImageBitmap? {
    if (cover == null) return null
    return remember(cover) {
        blurredBackgroundCache.get(cover) ?: try {
            val blurred = createBlurredBackgroundBitmap(cover.previewImage.asAndroidBitmap(), targetSize = 48, radius = 6)
                .asImageBitmap()
            blurredBackgroundCache.put(cover, blurred)
            blurred
        } catch (_: Throwable) {
            cover.previewImage
        }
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
    if (elevation <= 0.dp) {
        val clipped = if (shape != RectangleShape) mod.clip(shape) else mod
        val interactive = if (onClick != null) clipped.clickable(onClick = onClick) else clipped
        Box(modifier = interactive) {
            content()
        }
    } else if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = mod,
            shape = shape,
            tonalElevation = 0.dp,
            shadowElevation = elevation,
            content = content,
        )
    } else {
        Surface(
            modifier = mod,
            shape = shape,
            tonalElevation = 0.dp,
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
    // Fast-path for list/queue/mini-player thumbnails: bypass BoxWithConstraints subcomposition,
    // LaunchedEffect, FadeIn transition, and GPU mipmap generation while keeping full ARGB_8888 quality.
    if (fullResolutionSource == null) {
        if (cover != null) {
            Image(
                bitmap = cover.previewImage,
                contentDescription = null,
                modifier = modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = alignment,
                filterQuality = FilterQuality.Low,
                colorFilter = colorFilter,
            )
        } else {
            Box(modifier)
        }
        return
    }

    BoxWithConstraints(modifier) {
        val targetW = if (matchScreenPixels) {
            ((constraints.maxWidth + 31) and 31.inv()).coerceAtLeast(32)
        } else if (constraints.maxWidth > 0) {
            // 1.15x oversampling keeps 1:1 sharpness even at max ~1.12x music-reaction zoom
            // while cutting GPU VRAM from 16-36 MB (2048-3072px) down to ~4-5 MB (~1152px on 1080p)
            (((constraints.maxWidth * 1.15f).toInt() + 63) and 63.inv()).coerceIn(256, 2048)
        } else {
            1024
        }
        val targetH = if (matchScreenPixels) {
            ((constraints.maxHeight + 31) and 31.inv()).coerceAtLeast(32)
        } else if (constraints.maxHeight > 0) {
            (((constraints.maxHeight * 1.15f).toInt() + 63) and 63.inv()).coerceIn(256, 2048)
        } else {
            1024
        }
        if (cover != null) {
            key(cover) {
                val previewSufficient = targetW <= cover.previewImage.width && targetH <= cover.previewImage.height
                val cacheKey = if (matchScreenPixels && !previewSufficient && fullResolutionSource != null && constraints.maxWidth > 0 && constraints.maxHeight > 0) {
                    ScreenCoverCacheKey(cover, targetW, targetH)
                } else null
                var fullRes: ImageBitmap? by remember { mutableStateOf(cacheKey?.let { screenCoverCache.get(it) }) }
                var decodedTargetW by remember { mutableIntStateOf(if (fullRes != null) targetW else 0) }
                var decodedTargetH by remember { mutableIntStateOf(if (fullRes != null) targetH else 0) }
                LaunchedEffect(cover, fullResolutionSource, targetW, targetH, matchScreenPixels) {
                    val currentFullRes = fullRes
                    if (fullResolutionSource != null &&
                        !previewSufficient &&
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
                    modulateAlpha = true,
                ) { image ->
                    Image(
                        image,
                        null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        alignment = alignment,
                        // Medium uses hardware bilinear + mipmaps instead of 16-tap bicubic fragment shader (High)
                        filterQuality = FilterQuality.Medium,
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
    if (theme == SemifusaTheme.UserPreference.AMOLED) {
        Box(modifier.background(Color.Black))
        return
    }
    if (theme == SemifusaTheme.UserPreference.CUSTOM_IMAGE) {
        val customPath by Preferences.customBackgroundImagePath.state
        val customBlur by Preferences.customBackgroundBlur.state
        val customDim by Preferences.customBackgroundDim.state
        if (customPath.isNotBlank()) {
            CustomBackgroundImage(
                path = customPath,
                blurFraction = customBlur,
                dimFraction = customDim,
                modifier = modifier,
            )
            return
        }
        Box(modifier.background(MaterialTheme.colorScheme.background))
        return
    }
    FadeIn(
        targetState = cover,
        duration = DEFAULT_BACKGROUND_FADE_IN_DURATION,
        modulateAlpha = true,
    ) { targetCover ->
        val bgColor = targetCover?.colorScheme?.auto()?.background ?: MaterialTheme.colorScheme.background
        val blurred = rememberBlurredCover(targetCover)
        Box(modifier.background(bgColor)) {
            if (blurred != null) {
                Image(
                    blurred,
                    null,
                    alpha = .3f,
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop,
                    // Hardware bilinear upscale of pre-blurred 48x48 texture -> 0 FBOs, 0 blur shader passes
                    filterQuality = FilterQuality.Low,
                )
            }
        }
    }
}
