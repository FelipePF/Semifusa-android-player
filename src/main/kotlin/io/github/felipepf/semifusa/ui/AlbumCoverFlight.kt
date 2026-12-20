package io.github.felipepf.semifusa.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import io.github.felipepf.semifusa.data.AlbumCover
import io.github.felipepf.semifusa.data.AlbumKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

internal enum class FlightDirection {
    TO_DETAIL,
    TO_GRID,
}

@Immutable
internal data class ActiveAlbumFlight(
    val albumKey: AlbumKey,
    val cover: AlbumCover?,
    val startRect: Rect,
    val direction: FlightDirection,
    val token: Int,
)

@Stable
internal class AlbumCoverFlightController {
    var active by mutableStateOf<ActiveAlbumFlight?>(null)
        private set

    // Live target rect updated freely during layout (e.g. while LibraryHeader tag chip animates in/out);
    // read strictly inside graphicsLayer so it causes 0 recompositions and 0 relayouts!
    var liveEndRect by mutableStateOf<Rect?>(null)
        private set

    var containerOffsetInRoot by mutableStateOf(Offset.Zero)
    private var lastGridAlbumKey: AlbumKey? = null
    private var lastGridRectInRoot: Rect? = null
    private var lastDetailAlbumKey: AlbumKey? = null
    private var lastDetailCover: AlbumCover? = null
    private var lastDetailRectInRoot: Rect? = null

    private var nextToken = 0

    fun recordGridBounds(albumKey: AlbumKey, rectInRoot: Rect) {
        if (albumKey == lastGridAlbumKey && rectInRoot.width > 1f && rectInRoot.height > 1f) {
            lastGridRectInRoot = rectInRoot
        }
    }

    fun recordDetailBounds(albumKey: AlbumKey, cover: AlbumCover?, rectInRoot: Rect) {
        if (active?.direction == FlightDirection.TO_GRID) return
        if (rectInRoot.width > 1f && rectInRoot.height > 1f) {
            lastDetailAlbumKey = albumKey
            lastDetailCover = cover
            lastDetailRectInRoot = rectInRoot
        }
    }

    fun start(albumKey: AlbumKey, cover: AlbumCover?, startRectInRoot: Rect) {
        val token = ++nextToken
        lastGridAlbumKey = albumKey
        lastGridRectInRoot = startRectInRoot
        liveEndRect = null
        active = ActiveAlbumFlight(
            albumKey = albumKey,
            cover = cover,
            startRect = startRectInRoot,
            direction = FlightDirection.TO_DETAIL,
            token = token,
        )
    }

    fun startReverse(albumKey: AlbumKey, cover: AlbumCover? = null) {
        val startRect = if (lastDetailAlbumKey == albumKey) lastDetailRectInRoot else null
        if (startRect == null) return
        val effectiveCover = cover ?: if (lastDetailAlbumKey == albumKey) lastDetailCover else null
        val token = ++nextToken
        // Pre-seed liveEndRect with the live-tracked grid cell rect so the flight starts on FRAME 0
        // simultaneously with the detail fade-out (zero wait frames, zero desync!)
        liveEndRect = if (lastGridAlbumKey == albumKey) lastGridRectInRoot else null
        active = ActiveAlbumFlight(
            albumKey = albumKey,
            cover = effectiveCover,
            startRect = startRect,
            direction = FlightDirection.TO_GRID,
            token = token,
        )
    }

    fun reportDetailTarget(albumKey: AlbumKey, endRectInRoot: Rect) {
        val current = active ?: return
        if (current.direction != FlightDirection.TO_DETAIL) return
        if (current.albumKey != albumKey) return
        if (endRectInRoot.width <= 1f || endRectInRoot.height <= 1f) return
        liveEndRect = endRectInRoot
    }

    fun reportGridTarget(albumKey: AlbumKey, endRectInRoot: Rect) {
        val current = active ?: return
        if (current.direction != FlightDirection.TO_GRID) return
        if (current.albumKey != albumKey) return
        if (endRectInRoot.width <= 1f || endRectInRoot.height <= 1f) return
        liveEndRect = endRectInRoot
    }

    fun isHiddenForFlight(albumKey: AlbumKey): Boolean {
        val current = active ?: return false
        return current.albumKey == albumKey
    }

    fun clearIfToken(token: Int) {
        if (active?.token == token) {
            active = null
            liveEndRect = null
        }
    }
}

internal val LocalAlbumCoverFlight = compositionLocalOf<AlbumCoverFlightController?> { null }

/**
 * Pure GPU-accelerated flying album cover overlay.
 * - Uses a fresh Animatable(0f) per flight (never flashes at t=1f from a previous flight).
 * - Measures ONCE at startRect's exact dimensions (never resizes or kicks mid-flight).
 * - Tracks liveEndRect inside graphicsLayer so LibraryHeader tag-chip animations never cause jumps.
 * - Uses a critically-damped (NoBouncy) spring for a pure straight diagonal trajectory.
 */
@Composable
internal fun AlbumCoverFlightOverlay(
    controller: AlbumCoverFlightController,
    modifier: Modifier = Modifier,
) {
    val flight = controller.active ?: return
    val density = LocalDensity.current

    // Fresh Animatable per flight guarantees frame 0 always starts at exactly t = 0f
    val progress = remember(flight.token) { Animatable(0f) }

    LaunchedEffect(flight.token) {
        val targetRect = withTimeoutOrNull(420L) {
            snapshotFlow { controller.liveEndRect }
                .first { it != null }
        }
        val current = controller.active
        if (current == null || current.token != flight.token || targetRect == null) {
            controller.clearIfToken(flight.token)
            return@LaunchedEffect
        }
        try {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        } finally {
            controller.clearIfToken(flight.token)
        }
    }

    val startRect = flight.startRect
    // Constant base dimensions throughout the entire flight -> zero relayout, zero center shift!
    val baseWPx = startRect.width.coerceAtLeast(1f)
    val baseHPx = startRect.height.coerceAtLeast(1f)
    val baseWDp = remember(baseWPx, density) { with(density) { baseWPx.toDp() } }
    val baseHDp = remember(baseHPx, density) { with(density) { baseHPx.toDp() } }
    val shadowTint = remember(flight.cover) {
        flight.cover?.colorPalette?.firstOrNull() ?: Color.Unspecified
    }

    Box(
        modifier = modifier
            .zIndex(20f)
            .size(width = baseWDp, height = baseHDp)
            .graphicsLayer {
                val endRect = controller.liveEndRect ?: startRect
                val t = progress.value.coerceIn(0f, 1f)
                val origin = controller.containerOffsetInRoot
                val curW = lerp(startRect.width, endRect.width, t)
                val curH = lerp(startRect.height, endRect.height, t)
                val startCx = startRect.left + startRect.width * 0.5f
                val startCy = startRect.top + startRect.height * 0.5f
                val endCx = endRect.left + endRect.width * 0.5f
                val endCy = endRect.top + endRect.height * 0.5f
                val curCx = lerp(startCx, endCx, t)
                val curCy = lerp(startCy, endCy, t)

                transformOrigin = TransformOrigin.Center
                scaleX = (curW / baseWPx).coerceAtLeast(0.01f)
                scaleY = (curH / baseHPx).coerceAtLeast(0.01f)
                translationX = curCx - origin.x - baseWPx * 0.5f
                translationY = curCy - origin.y - baseHPx * 0.5f
            }
    ) {
        AlbumCover(
            cover = flight.cover,
            modifier = Modifier.size(width = baseWDp, height = baseHDp),
            shape = MaterialTheme.shapes.medium,
            elevation = 10.dp,
            shadowColor = shadowTint,
            physicalBorder = true,
        )
    }
}

internal class MutableBoundsRef(var rect: Rect? = null)

/**
 * Returns the true unclipped bounding rect in root coordinates (`positionInRoot()` + measured `size`).
 * Unlike `boundsInRoot()`, this never shrinks height/width when an album tile is partially scrolled
 * past the top or bottom edge of a LazyVerticalGrid / LazyColumn, preventing aspect-ratio stretching.
 */
internal fun LayoutCoordinates.unclippedBoundsInRoot(): Rect {
    val topLeft = positionInRoot()
    return Rect(
        offset = topLeft,
        size = Size(size.width.toFloat(), size.height.toFloat()),
    )
}
