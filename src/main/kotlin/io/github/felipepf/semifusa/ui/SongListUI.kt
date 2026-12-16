package io.github.felipepf.semifusa.ui

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.copy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.felipepf.semifusa.data.Album
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.data.SongListItem
import io.github.felipepf.semifusa.data.SongQueueController
import io.github.felipepf.semifusa.playerController
import io.github.felipepf.semifusa.utils.Preferences
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

/** The ideal position of the focused item in the screen */
private const val TARGET_POSITION_ON_SCREEN = 0.2f

@Composable
fun SongListUI(
    maxTrackNumber: Int?,
    items: List<SongListItem>,
    state: () -> LazyListState,
    controller: SongQueueController,
    contentPadding: PaddingValues = PaddingValues(bottom = 128.dp),
) {
    val listState = state()
    val showTrackNumberPref by Preferences.showTrackNumber.state
    val showTrackDurationPref by Preferences.showTrackDuration.state
    val itemKeys = remember(items) {
        val counter = HashMap<String, Int>(items.size)
        ArrayList<String>(items.size).apply {
            for (item in items) {
                val key = when (item) {
                    is SongListItem.AlbumListItem -> "album:${item.album.artist.name}:${item.album.title}"
                    is SongListItem.ArtistListItem -> "artist:${item.artist.name}"
                    is SongListItem.QueuedSongListItem -> "queued:${item.song.file}"
                    is SongListItem.SongListItem -> "song:${item.song.file}"
                }
                val count = (counter[key] ?: 0) + 1
                counter[key] = count
                add("$key#$count")
            }
        }
    }
    Box {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        ) {
            itemsIndexed(
                items = items,
                key = { index, _ -> itemKeys[index] },
                contentType = { _, item ->
                    when (item) {
                        is SongListItem.ArtistListItem -> 0
                        is SongListItem.AlbumListItem -> 1
                        is SongListItem.SongListItem -> 2
                        is SongListItem.QueuedSongListItem -> 3
                    }
                },
            ) { index, item ->
                // Deferred lambda read ONLY during SidePanel layout/placement -> 0 recompositions per scroll pixel
                val offsetProvider = remember(listState, index) {
                    { if (index == listState.firstVisibleItemIndex) listState.firstVisibleItemScrollOffset else 0 }
                }
                when (item) {
                    is SongListItem.ArtistListItem -> {
                        ArtistRow(
                            maxTrackNumber,
                            item.artist,
                            item.songs,
                            offsetProvider,
                            controller,
                            showTrackNumberPref = showTrackNumberPref,
                            showTrackDurationPref = showTrackDurationPref,
                        )
                    }

                    is SongListItem.AlbumListItem -> {
                        AlbumRow(
                            maxTrackNumber,
                            item.album,
                            item.songs,
                            offsetProvider,
                            controller,
                            showTrackNumberPref = showTrackNumberPref,
                            showTrackDurationPref = showTrackDurationPref,
                        )
                    }

                    is SongListItem.SongListItem -> {
                        SongRow(
                            Modifier.padding(horizontal = 16.dp),
                            maxTrackNumber,
                            item,
                            showAlbumInfo = true,
                            showArtistInfo = true,
                            controller = controller,
                            showTrackNumberPref = showTrackNumberPref,
                            showTrackDurationPref = showTrackDurationPref,
                        )
                    }

                    is SongListItem.QueuedSongListItem -> {
                        SongRow(
                            Modifier.padding(horizontal = 16.dp),
                            maxTrackNumber,
                            item,
                            showAlbumInfo = true,
                            showArtistInfo = true,
                            controller = controller,
                            showTrackNumberPref = showTrackNumberPref,
                            showTrackDurationPref = showTrackDurationPref,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AlbumGridUI(
    albums: List<Album>,
    songsByAlbum: Map<Album, List<Song>>,
    state: LazyGridState,
    onAlbumClick: (Album) -> Unit,
    contentPadding: PaddingValues = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 128.dp),
) {
    val keys = remember(albums) {
        val counter = HashMap<String, Int>(albums.size)
        ArrayList<String>(albums.size).apply {
            for (album in albums) {
                val baseKey = "album:${album.artist.name}:${album.title}"
                val count = (counter[baseKey] ?: 0) + 1
                counter[baseKey] = count
                add("$baseKey#$count")
            }
        }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        itemsIndexed(albums, key = { index, _ -> keys[index] }) { _, album ->
            Surface(
                onClick = { onAlbumClick(album) },
                color = Color.Transparent,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.padding(4.dp),
            ) {
                Column(
                    modifier = Modifier.padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AlbumCover(
                        album.cover,
                        Modifier.fillMaxWidth(),
                        MaterialTheme.shapes.medium,
                        elevation = 0.dp,
                        fullResolutionSource = songsByAlbum[album]?.firstOrNull(),
                        matchScreenPixels = true,
                    )
                    Spacer(Modifier.height(8.dp))
                    SingleLineText(
                        album.title,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
fun rememberLazySongListState(
    height: Dp,
    items: List<SongListItem>,
    tryNotToScroll: Boolean,
    sortOrder: Any?,
): LazyListState {
    val ret = remember { mutableStateOf<LazyListState?>(null) }
    rememberInjectedLazySongListState(
        height = height,
        items = items,
        tryNotToScroll = tryNotToScroll,
        state = ret,
        sortOrder = sortOrder,
    )
    return checkNotNull(ret.value)
}

@Composable
fun rememberInjectedLazySongListState(
    height: Dp,
    items: List<SongListItem>,
    tryNotToScroll: Boolean,
    sortOrder: Any?,
    state: MutableState<in LazyListState>,
) {
    val density = LocalDensity.current
    val songHeight = songRowEstimateHeight()
    val songHeightWithInfo = songRowEstimateHeight(showInfo = true)
    val songHeightWithAll = songRowEstimateHeight(showInfo = true, showAlbum = true)

    val queue = playerController.current.queue
    val currentlyPlayingPosition = queue?.position
    val currentlyPlaying = queue?.currentSongKey

    val itemsBySongKey = remember(items) {
        buildMap {
            items.withIndex().forEach { indexedValue ->
                val songs = when (val item = indexedValue.value) {
                    is SongListItem.AlbumListItem -> item.songs
                    is SongListItem.ArtistListItem -> item.songs
                    is SongListItem.QueuedSongListItem -> emptyList()
                    is SongListItem.SongListItem -> listOf(item.song)
                }
                for (song in songs) {
                    this[song.uniqueKey] = indexedValue
                }
            }
        }
    }
    val itemsByPosition = remember(items) {
        buildMap {
            items.withIndex().forEach { indexedValue ->
                val item = indexedValue.value
                if (item is SongListItem.QueuedSongListItem) {
                    this[item.indexInQueue] = indexedValue
                }
            }
        }
    }

    val playingItem = itemsBySongKey[currentlyPlaying] ?: itemsByPosition[currentlyPlayingPosition]

    val pos = playingItem?.index ?: 0
    val positionInItem = when (val item = playingItem?.value) {
        is SongListItem.AlbumListItem -> {
            val indexInAlbum = item.songs.indexOfFirst { it.uniqueKey == currentlyPlaying }
            when (item.songs.size) {
                in 0..ALBUM_ROW_SHOW_ALBUM_INFO_THRESHOLD -> songHeightWithInfo * indexInAlbum
                else -> songHeight * indexInAlbum
            }
        }

        is SongListItem.ArtistListItem -> {
            val indexInArtist = item.songs.indexOfFirst { it.uniqueKey == currentlyPlaying }
            songHeightWithAll * indexInArtist
        }

        is SongListItem.QueuedSongListItem -> songHeightWithAll / 2f
        is SongListItem.SongListItem -> songHeightWithAll / 2f
        null -> 0.dp
    }

    val offset = (positionInItem - height * TARGET_POSITION_ON_SCREEN).toPxApprox().roundToInt()
    val listState = rememberLazyListState(pos, offset)
    state.value = listState
    val animationState = remember { mutableStateOf(AnimationState(0f)) }
    var pendingScroll by remember { mutableStateOf(false) }
    var sorter by remember { mutableStateOf(sortOrder) }

    LaunchedEffect(pos, positionInItem, height, sortOrder) {
        val nearPositionRange = pos - 1..pos + 1
        val isVisible = listState.layoutInfo.visibleItemsInfo.any { it.index in nearPositionRange }
        val isMovingToFirst =
            pos == 0 && listState.layoutInfo.visibleItemsInfo.any { it.index == listState.layoutInfo.totalItemsCount - 1 }
        val isMovingToLast =
            pos == listState.layoutInfo.totalItemsCount - 1 && listState.layoutInfo.visibleItemsInfo.any { it.index == 0 }
        val insideTheScreen = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == pos }?.let { itemInfo ->
            val p = with(density) { itemInfo.offset.toDp() } + positionInItem
            p in (height * TARGET_POSITION_ON_SCREEN..height * (1 - TARGET_POSITION_ON_SCREEN))
        } ?: false
        val shouldTriggerScroll =
            !(insideTheScreen && tryNotToScroll) && (isVisible || isMovingToFirst || isMovingToLast || sortOrder != sorter)
        if (pendingScroll || shouldTriggerScroll) {
            pendingScroll = true
            sorter = sortOrder
            resumableScroll(listState, pos, offset, animationState, density)
            pendingScroll = false
        }
    }
}

@Suppress("UNUSED_PARAMETER")
private suspend fun resumableScroll(
    state: LazyListState,
    targetIndex: Int,
    targetOffset: Int,
    animationState: MutableState<AnimationState<Float, AnimationVector1D>>,
    density: Density,
) {
    if (targetIndex >= 0) {
        try {
            state.animateScrollToItem(targetIndex, targetOffset)
        } catch (_: Exception) {
            state.scrollToItem(targetIndex, targetOffset)
        }
    }
}
