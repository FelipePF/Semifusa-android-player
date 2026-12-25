package io.github.felipepf.semifusa.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.felipepf.semifusa.LocalUiActive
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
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
private val customBgLoadMutex = Mutex()
@Volatile
private var cachedCustomBgPath: String = ""
@Volatile
private var cachedCustomBgSharp: Bitmap? = null
private val customBgBlurredCache = android.util.LruCache<String, ImageBitmap>(6)

private suspend fun getOrLoadCustomBgSharp(path: String): Bitmap? {
    if (cachedCustomBgPath == path) {
        cachedCustomBgSharp?.let { return it }
    }
    return customBgLoadMutex.withLock {
        if (cachedCustomBgPath == path) {
            cachedCustomBgSharp?.let { return@withLock it }
        }
        val loaded = withContext(Dispatchers.IO) {
            loadCustomBackgroundBitmap(path)
        }
        if (loaded != null) {
            cachedCustomBgPath = path
            cachedCustomBgSharp = loaded
            customBgBlurredCache.evictAll()
        }
        loaded
    }
}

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
            val sharp = getOrLoadCustomBgSharp(path) ?: return@withContext null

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
            val sharp = getOrLoadCustomBgSharp(path) ?: return@withContext null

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
    val cached = remember(cover) { blurredBackgroundCache.get(cover) }
    if (cached != null) return cached
    val blurred by produceState<ImageBitmap?>(initialValue = cover.previewImage, key1 = cover) {
        value = withContext(Dispatchers.Default) {
            blurredBackgroundCache.get(cover) ?: try {
                val created = createBlurredBackgroundBitmap(cover.previewImage.asAndroidBitmap(), targetSize = 48, radius = 6)
                    .asImageBitmap()
                blurredBackgroundCache.put(cover, created)
                created
            } catch (_: Throwable) {
                cover.previewImage
            }
        }
    }
    return blurred
}


@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumContainer(
    modifier: Modifier,
    shape: Shape = RectangleShape,
    elevation: Dp = 0.dp,
    aspectRatio: Float? = 1f,
    shadowColor: Color = Color.Unspecified,
    physicalBorder: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val mod = if (aspectRatio != null) modifier.aspectRatio(aspectRatio) else modifier
    val clickMod = when {
        onLongClick != null -> Modifier.combinedClickable(
            onClick = { onClick?.invoke() },
            onLongClick = onLongClick,
        )
        onClick != null -> Modifier.clickable(onClick = onClick)
        else -> Modifier
    }

    if (physicalBorder && elevation > 0.dp) {
        val isCircle = shape == androidx.compose.foundation.shape.CircleShape
        val effectiveGlow = if (shadowColor != Color.Unspecified) shadowColor else Color.Black
        val borderBrush = remember(shape) {
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.30f),
                    Color.White.copy(alpha = 0.08f),
                    Color.Black.copy(alpha = 0.28f),
                )
            )
        }
        val sleeveShadowMod = mod.drawWithCache {
            val w = size.width
            val h = size.height
            val baseRadius = if (isCircle) minOf(w, h) * 0.5f else 10.dp.toPx()
            val cr = CornerRadius(baseRadius, baseRadius)

            // Pre-cached radial/layered shadows so scroll draws with 0 allocations
            val glowCenter = Offset(w * 0.5f, h * 0.62f)
            val glowRadius = (maxOf(w, h) * 0.68f).coerceAtLeast(1f)
            val coloredGlow = if (shadowColor != Color.Unspecified) {
                Brush.radialGradient(
                    colors = listOf(
                        effectiveGlow.copy(alpha = 0.42f),
                        effectiveGlow.copy(alpha = 0.16f),
                        Color.Transparent,
                    ),
                    center = glowCenter,
                    radius = glowRadius,
                )
            } else null

            val darkDropFar = Color.Black.copy(alpha = 0.22f)
            val darkDropMid = Color.Black.copy(alpha = 0.30f)
            val darkDropNear = Color.Black.copy(alpha = 0.36f)
            val sleeveEdgeColor = Color.Black.copy(alpha = 0.45f)
            val sleeveLipColor = Color.White.copy(alpha = 0.16f)

            val offYFar = 10.dp.toPx()
            val offYMid = 6.dp.toPx()
            val offYNear = 3.dp.toPx()
            val spreadFar = 4.dp.toPx()
            val spreadMid = 1.5.dp.toPx()
            val insetBack = 5.dp.toPx()
            val offsetBackY = 3.5.dp.toPx()

            onDrawBehind {
                // 1. Soft colored ambient glow (makes album float even on pure black AMOLED)
                if (coloredGlow != null) {
                    drawCircle(
                        brush = coloredGlow,
                        radius = glowRadius,
                        center = glowCenter,
                    )
                }

                // 2. Layered directional drop shadow (classic physical elevation)
                if (isCircle) {
                    val r = minOf(w, h) * 0.5f
                    drawCircle(darkDropFar, radius = r + spreadFar * 0.5f, center = Offset(w * 0.5f, h * 0.5f + offYFar))
                    drawCircle(darkDropMid, radius = r + spreadMid * 0.4f, center = Offset(w * 0.5f, h * 0.5f + offYMid))
                    drawCircle(darkDropNear, radius = r, center = Offset(w * 0.5f, h * 0.5f + offYNear))
                } else {
                    drawRoundRect(
                        color = darkDropFar,
                        topLeft = Offset(-spreadFar * 0.4f, offYFar - 2.dp.toPx()),
                        size = Size(w + spreadFar * 0.8f, h + spreadFar * 0.3f),
                        cornerRadius = CornerRadius(baseRadius + 2.dp.toPx(), baseRadius + 2.dp.toPx()),
                    )
                    drawRoundRect(
                        color = darkDropMid,
                        topLeft = Offset(-spreadMid * 0.3f, offYMid - 1.dp.toPx()),
                        size = Size(w + spreadMid * 0.6f, h + spreadMid * 0.2f),
                        cornerRadius = CornerRadius(baseRadius + 1.dp.toPx(), baseRadius + 1.dp.toPx()),
                    )
                    drawRoundRect(
                        color = darkDropNear,
                        topLeft = Offset(0f, offYNear),
                        size = Size(w, h),
                        cornerRadius = cr,
                    )
                    // 3. Subtle physical sleeve thickness / stacked backing card edge
                    drawRoundRect(
                        color = sleeveEdgeColor,
                        topLeft = Offset(insetBack, offsetBackY),
                        size = Size((w - insetBack * 2f).coerceAtLeast(1f), h),
                        cornerRadius = CornerRadius((baseRadius - 2.dp.toPx()).coerceAtLeast(2f)),
                    )
                    drawRoundRect(
                        color = sleeveLipColor,
                        topLeft = Offset(insetBack, offsetBackY),
                        size = Size((w - insetBack * 2f).coerceAtLeast(1f), h),
                        cornerRadius = CornerRadius((baseRadius - 2.dp.toPx()).coerceAtLeast(2f)),
                        style = Stroke(width = 0.6.dp.toPx()),
                    )
                }
            }
        }

        Box(modifier = sleeveShadowMod) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .then(clickMod)
                    .border(width = 1.dp, brush = borderBrush, shape = shape)
            ) {
                content()
            }
        }
        return
    }

    if (elevation <= 0.dp) {
        val clipped = if (shape != RectangleShape) mod.clip(shape) else mod
        val interactive = clipped.then(clickMod)
        Box(modifier = interactive) {
            content()
        }
    } else if (onClick != null || onLongClick != null) {
        val layered = mod
            .graphicsLayer {
                shadowElevation = elevation.toPx()
                this.shape = shape
                clip = true
                if (shadowColor != Color.Unspecified) {
                    ambientShadowColor = shadowColor.copy(alpha = 0.55f)
                    spotShadowColor = shadowColor.copy(alpha = 0.78f)
                }
            }
            .then(clickMod)
        Box(modifier = layered) {
            content()
        }
    } else {
        val layered = mod
            .graphicsLayer {
                shadowElevation = elevation.toPx()
                this.shape = shape
                clip = true
                if (shadowColor != Color.Unspecified) {
                    ambientShadowColor = shadowColor.copy(alpha = 0.55f)
                    spotShadowColor = shadowColor.copy(alpha = 0.78f)
                }
            }
        Box(modifier = layered) {
            content()
        }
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
    shadowColor: Color = Color.Unspecified,
    physicalBorder: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    fullResolutionSource: Song? = null,
    matchScreenPixels: Boolean = false,
    overlay: @Composable () -> Unit = {},
) {
    AlbumContainer(
        modifier = modifier,
        shape = shape,
        elevation = elevation,
        shadowColor = shadowColor,
        physicalBorder = physicalBorder,
        onClick = onClick,
        onLongClick = onLongClick,
    ) {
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
    if (theme == SemifusaTheme.UserPreference.CHRISTMAS) {
        ChristmasAmbientBackground(cover = cover, modifier = modifier)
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
    val uiActive = LocalUiActive.current
    val rotationState = if (uiActive) {
        val infiniteTransition = rememberInfiniteTransition(label = "bgBlurVinylSpin")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 72_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "bgBlurVinylAngle",
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    FadeIn(
        targetState = cover,
        duration = DEFAULT_BACKGROUND_FADE_IN_DURATION,
        modulateAlpha = true,
    ) { targetCover ->
        val bgColor = targetCover?.colorScheme?.auto()?.background ?: MaterialTheme.colorScheme.background
        val isDarkBackground = bgColor.luminance() < 0.5f
        val blurred = rememberBlurredCover(targetCover)
        Box(modifier.background(bgColor).clipToBounds()) {
            if (blurred != null) {
                Image(
                    blurred,
                    null,
                    alpha = if (isDarkBackground) 0.25f else 0.30f,
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            val diag = hypot(size.width, size.height)
                            val minDim = minOf(size.width, size.height).coerceAtLeast(1f)
                            val coverScale = (diag / minDim) * 1.06f
                            scaleX = coverScale
                            scaleY = coverScale
                            rotationZ = rotationState.value
                        },
                    contentScale = ContentScale.Crop,
                    // Hardware bilinear upscale of pre-blurred 48x48 texture -> 0 FBOs, 0 blur shader passes
                    filterQuality = FilterQuality.Low,
                )
            }
            if (isDarkBackground) {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(Color.Black.copy(alpha = 0.20f))
                )
            }
        }
    }
}

/**
 * Festive zero-allocation GPU ambient backdrop for the Christmas theme:
 * - Deep evergreen-to-crimson winter night gradient lightly tinted with the playing cover
 * - Warm out-of-focus fairy-light bokeh gently twinkling near the top edge
 * - Soft drifting snowflakes swaying in a gentle winter breeze (pauses completely when UI is inactive)
 */
private val cachedChristmasBackdropBitmap: ImageBitmap by lazy(LazyThreadSafetyMode.PUBLICATION) {
    val bw = 128
    val bh = 256
    val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    // Base evergreen-to-crimson vertical gradient
    paint.shader = android.graphics.LinearGradient(
        0f, 0f, 0f, bh.toFloat(),
        intArrayOf(0xD80A1F18.toInt(), 0xCC07140F.toInt(), 0xE01B0B11.toInt()),
        floatArrayOf(0f, 0.5f, 1f),
        android.graphics.Shader.TileMode.CLAMP,
    )
    canvas.drawRect(0f, 0f, bw.toFloat(), bh.toFloat(), paint)

    // 3 soft radial holiday glows pre-baked once into the 128x256 texture (eliminates 3 full-screen fragment shaders/frame)
    val glows = arrayOf(
        Triple(bw * 0.18f to bh * 0.10f, bw * 0.42f, 0x3DF4C86A),
        Triple(bw * 0.84f to bh * 0.14f, bw * 0.38f, 0x2ED93848),
        Triple(bw * 0.50f to bh * 0.04f, bw * 0.36f, 0x242AA876),
    )
    for ((center, radius, col) in glows) {
        paint.shader = android.graphics.RadialGradient(
            center.first, center.second, radius.coerceAtLeast(1f),
            col, 0x00000000,
            android.graphics.Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(center.first, center.second, radius, paint)
    }
    bmp.asImageBitmap()
}

@Composable
private fun ChristmasAmbientBackground(
    cover: AlbumCover?,
    modifier: Modifier,
) {
    val uiActive = LocalUiActive.current
    val timeSecState = remember { mutableFloatStateOf(0f) }

    // 30 FPS snowfall cadence (~33ms) cuts GPU/RenderThread load by 75% on 120Hz displays with identical smoothness
    LaunchedEffect(uiActive) {
        if (!uiActive) return@LaunchedEffect
        var lastMs = System.nanoTime()
        while (true) {
            delay(33L)
            val now = System.nanoTime()
            val dt = ((now - lastMs) / 1_000_000_000f).coerceIn(0f, 0.08f)
            lastMs = now
            timeSecState.floatValue += dt
        }
    }

    // Pre-allocated deterministic snowflake & fairy-light tables (0 allocations per frame)
    val snowData = remember {
        val count = 34
        val xs = FloatArray(count)
        val ys = FloatArray(count)
        val speeds = FloatArray(count)
        val radii = FloatArray(count)
        val phases = FloatArray(count)
        val alphas = FloatArray(count)
        var seed = 0x5E41F05AL
        fun nextFloat(): Float {
            seed = (seed * 1664525L + 1013904223L) and 0xFFFFFFFFL
            return (seed and 0xFFFFL).toFloat() / 65536f
        }
        for (i in 0 until count) {
            xs[i] = nextFloat()
            ys[i] = nextFloat()
            val depth = nextFloat() // 0 = far/small/slow, 1 = near/larger/faster
            speeds[i] = 0.016f + depth * 0.036f
            radii[i] = 1.6f + depth * 3.2f
            phases[i] = nextFloat() * 6.283185f
            alphas[i] = 0.14f + depth * 0.34f
        }
        arrayOf(xs, ys, speeds, radii, phases, alphas)
    }

    val blurred = rememberBlurredCover(cover)
    val bakedBackdrop = remember { cachedChristmasBackdropBitmap }
    Box(modifier.background(Color(0xFF07140F))) {
        if (blurred != null) {
            Image(
                blurred,
                null,
                alpha = 0.16f,
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Low,
            )
        }
        Image(
            bitmap = bakedBackdrop,
            contentDescription = null,
            modifier = Modifier.matchParentSize(),
            contentScale = ContentScale.FillBounds,
            filterQuality = FilterQuality.Low,
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawWithCache {
                    val w = size.width.coerceAtLeast(1f)
                    val h = size.height.coerceAtLeast(1f)
                    val xs = snowData[0]
                    val ys = snowData[1]
                    val speeds = snowData[2]
                    val radii = snowData[3]
                    val phases = snowData[4]
                    val alphas = snowData[5]
                    val snowColor = Color(0xFFF8F4EA)
                    val goldSparkle = Color(0xFFF4C86A)
                    val redBokeh = Color(0xFFE55B6B)
                    val mintBokeh = Color(0xFF8CE0C5)
                    val bokehX = floatArrayOf(0.10f, 0.24f, 0.38f, 0.52f, 0.66f, 0.79f, 0.91f)
                    val bokehY = floatArrayOf(0.06f, 0.11f, 0.05f, 0.09f, 0.06f, 0.12f, 0.07f)
                    val bokehR = floatArrayOf(18f, 13f, 22f, 15f, 20f, 14f, 17f)

                    onDrawBehind {
                        val t = timeSecState.floatValue

                        // Twinkling fairy-light bokeh along the top edge
                        for (i in bokehX.indices) {
                            val pulse = 0.55f + 0.45f * sin(t * (1.1f + i * 0.23f) + i * 1.3f)
                            val col = when (i % 3) {
                                0 -> goldSparkle
                                1 -> redBokeh
                                else -> mintBokeh
                            }
                            val cx = bokehX[i] * w
                            val cy = bokehY[i] * h
                            val r = bokehR[i] * density
                            drawCircle(
                                color = col.copy(alpha = 0.08f * pulse),
                                radius = r,
                                center = Offset(cx, cy),
                            )
                            drawCircle(
                                color = col.copy(alpha = 0.24f * pulse),
                                radius = r * 0.28f,
                                center = Offset(cx, cy),
                            )
                        }

                        // Gentle drifting snowflakes (zero allocations per frame)
                        for (i in xs.indices) {
                            val yNorm = (ys[i] + t * speeds[i]) % 1.0f
                            val sway = sin(t * (0.7f + speeds[i] * 8f) + phases[i]) * (10f * density)
                            val px = (xs[i] * w + sway).let {
                                when {
                                    it < -8f -> it + w + 16f
                                    it > w + 8f -> it - w - 16f
                                    else -> it
                                }
                            }
                            val py = yNorm * h
                            val r = radii[i] * density * 0.45f
                            val twinkle = 0.78f + 0.22f * cos(t * 1.4f + phases[i])
                            drawCircle(
                                color = snowColor.copy(alpha = (alphas[i] * twinkle).coerceIn(0f, 0.55f)),
                                radius = r,
                                center = Offset(px, py),
                            )
                        }
                    }
                }
        )
    }
}

/**
 * Computes a legible, vibrant accent color from the album's precomputed palette for highlighting
 * the currently playing album title and vinyl center label.
 */
@Composable
internal fun rememberPlayingAccentColor(cover: AlbumCover?): Color {
    val fallback = MaterialTheme.colorScheme.primary
    return remember(cover, fallback) {
        val raw = cover?.colorPalette?.firstOrNull() ?: return@remember fallback
        try {
            val hsl = raw.hsb()
            hsl.copy(
                saturation = hsl.saturation.coerceIn(0.45f, 0.85f),
                lightness = hsl.lightness.coerceIn(0.58f, 0.78f),
            ).color
        } catch (_: Throwable) {
            fallback
        }
    }
}

/**
 * Lightweight 3-bar equalizer pulse indicator drawn purely in DrawScope (0 recompositions/sec).
 */
@Composable
internal fun PlayingPulseBars(
    color: Color,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val uiActive = LocalUiActive.current
    val phaseState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying, uiActive) {
        if (!isPlaying || !uiActive) return@LaunchedEffect
        var lastNs = System.nanoTime()
        while (true) {
            delay(33L)
            val now = System.nanoTime()
            val dt = ((now - lastNs) / 1_000_000_000f).coerceIn(0f, 0.08f)
            lastNs = now
            phaseState.floatValue += dt * 5.2f
        }
    }

    Box(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val barW = (w / 4.4f).coerceAtLeast(1.5f)
            val gap = (w - barW * 3f) * 0.5f
            val corner = CornerRadius(barW * 0.5f, barW * 0.5f)
            onDrawBehind {
                val t = phaseState.floatValue
                for (i in 0..2) {
                    val frac = if (isPlaying) {
                        0.28f + 0.72f * (0.5f + 0.5f * sin(t + i * 1.45f))
                    } else {
                        when (i) {
                            0 -> 0.42f
                            1 -> 0.78f
                            else -> 0.54f
                        }
                    }
                    val bh = (h * frac).coerceAtLeast(barW)
                    val x = i * (barW + gap)
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(x, h - bh),
                        size = Size(barW, bh),
                        cornerRadius = corner,
                    )
                }
            }
        }
    )
}

/**
 * Displays a realistic dark vinyl disc peeking out behind the right edge of the playing album cover.
 * Only composed for the single active album in the library so idle cards pay zero cost.
 */
@Composable
internal fun VinylDiscPeekingBehind(
    labelColor: Color,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val uiActive = LocalUiActive.current
    val rotationState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying, uiActive) {
        if (!isPlaying || !uiActive) return@LaunchedEffect
        var lastNs = System.nanoTime()
        while (true) {
            delay(33L)
            val now = System.nanoTime()
            val dt = ((now - lastNs) / 1_000_000_000f).coerceIn(0f, 0.08f)
            lastNs = now
            // Smooth 33 RPM-inspired visual rotation (~40 deg/sec)
            rotationState.floatValue = (rotationState.floatValue + dt * 40f) % 360f
        }
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                rotationZ = rotationState.floatValue
            }
            .drawWithCache {
                val r = (minOf(size.width, size.height) * 0.5f).coerceAtLeast(1f)
                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                val vinylBrush = Brush.radialGradient(
                    colors = listOf(Color(0xFF1A1A1D), Color(0xFF0C0C0E), Color(0xFF18181C)),
                    center = center,
                    radius = r,
                )
                val sheenBrush = Brush.sweepGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.14f),
                        Color.Transparent,
                        Color.Transparent,
                        Color.White.copy(alpha = 0.10f),
                        Color.Transparent,
                    ),
                    center = center,
                )
                val grooveColor = Color.White.copy(alpha = 0.06f)
                val grooveStroke = Stroke(width = 0.7.dp.toPx())
                val rimStroke = Stroke(width = 1.dp.toPx())
                val rimColor = Color.White.copy(alpha = 0.14f)
                val labelRadius = r * 0.36f
                val holeRadius = r * 0.08f

                onDrawBehind {
                    drawCircle(brush = vinylBrush, radius = r, center = center)
                    drawCircle(brush = sheenBrush, radius = r * 0.96f, center = center)
                    drawCircle(color = grooveColor, radius = r * 0.86f, center = center, style = grooveStroke)
                    drawCircle(color = grooveColor, radius = r * 0.74f, center = center, style = grooveStroke)
                    drawCircle(color = grooveColor, radius = r * 0.62f, center = center, style = grooveStroke)
                    drawCircle(color = grooveColor, radius = r * 0.50f, center = center, style = grooveStroke)
                    drawCircle(color = rimColor, radius = r - 0.5.dp.toPx(), center = center, style = rimStroke)
                    // Center record label tinted with the album's color
                    drawCircle(color = labelColor, radius = labelRadius, center = center)
                    drawCircle(color = Color.Black.copy(alpha = 0.25f), radius = labelRadius * 0.72f, center = center, style = grooveStroke)
                    // Spindle hole
                    drawCircle(color = Color(0xFF0A0A0C), radius = holeRadius, center = center)
                }
            }
    )
}
