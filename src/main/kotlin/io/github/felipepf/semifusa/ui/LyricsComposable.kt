package io.github.felipepf.semifusa.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.felipepf.semifusa.data.Lyrics
import kotlin.math.roundToInt
import kotlin.time.Duration

private val verticalPadding = 24.dp

@Composable
fun LyricsComposable(
    lyrics: Lyrics,
    getPosition: @Composable ((Duration) -> Int) -> Int,
    setPosition: (Duration) -> Unit,
    focusMode: Boolean = false,
) {
    when (lyrics) {
        is Lyrics.Plain -> PlainLyricsComposable(lyrics, focusMode)
        is Lyrics.Synchronized -> SynchronizedLyricsComposable(lyrics, getPosition, setPosition, focusMode)
    }
}

@Composable
fun PlainLyricsComposable(
    lyrics: Lyrics.Plain,
    focusMode: Boolean = false,
) {
    LyricsContainer {
        item {
            Text(
                lyrics.lyrics,
                style = if (focusMode) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun SynchronizedLyricsComposable(
    lyrics: Lyrics.Synchronized,
    getPosition: @Composable ((Duration) -> Int) -> Int,
    setPosition: (Duration) -> Unit,
    focusMode: Boolean = false,
) {
    BoxWithConstraints {
        val lyricsStyle = (if (focusMode) {
            MaterialTheme.typography.headlineSmall
        } else {
            MaterialTheme.typography.bodyLarge
        }).copy(fontWeight = FontWeight.Bold)
        val height = maxHeight.toPxApprox()
        val offset = (verticalPadding + with(LocalDensity.current) { lyricsStyle.lineHeight.toDp() }).toPxApprox()
        val targetOffset = (offset - height / 2).roundToInt().coerceAtMost(0)

        val activeIndex = getPosition { position ->
            findActiveLyricIndex(lyrics.lines, position)
        }
        val ss = rememberLazyListState(
            initialFirstVisibleItemIndex = activeIndex.coerceAtLeast(0),
            initialFirstVisibleItemScrollOffset = targetOffset,
        )
        if (activeIndex >= 0) {
            LaunchedEffect(activeIndex, targetOffset) {
                ss.animateScrollToItem(activeIndex, targetOffset)
            }
        }
        LyricsContainer(ss) {
            itemsIndexed(lyrics.lines) { index, line ->
                val isActive = index == activeIndex
                val alphaState = animateFloatAsState(if (isActive) 1f else .3f)
                Surface(shape = MaterialTheme.shapes.small, color = Color.Transparent) {
                    Text(
                        line.content,
                        style = lyricsStyle,
                        modifier = Modifier
                            .graphicsLayer {
                                alpha = alphaState.value
                                compositingStrategy = CompositingStrategy.ModulateAlpha
                            }
                            .clickable { setPosition(line.start) }
                            .padding(8.dp),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}


private fun findActiveLyricIndex(
    lines: List<Lyrics.Synchronized.Line>,
    position: Duration,
): Int {
    var lo = 0
    var hi = lines.size - 1
    var ans = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (lines[mid].start <= position) {
            ans = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return ans
}

@Composable
private fun LyricsContainer(
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        state = state,
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = verticalPadding)
    ) {
        content()
    }
}