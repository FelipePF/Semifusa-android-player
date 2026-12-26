package io.github.felipepf.semifusa.ui

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.copy
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.felipepf.semifusa.data.Album
import io.github.felipepf.semifusa.data.Artist
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.data.SongListItem
import io.github.felipepf.semifusa.data.SongQueueController
import io.github.felipepf.semifusa.generated.resources.*
import io.github.felipepf.semifusa.playerController
import io.github.felipepf.semifusa.utils.Preferences
import org.jetbrains.compose.resources.stringResource
import kotlin.io.path.extension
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
                        val isSingleAlbumView = items.size == 1
                        AlbumRow(
                            maxTrackNumber,
                            item.album,
                            item.songs,
                            offsetProvider,
                            controller,
                            showTrackNumberPref = showTrackNumberPref,
                            showTrackDurationPref = showTrackDurationPref,
                            showEditorialInfo = isSingleAlbumView,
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumGridUI(
    albums: List<Album>,
    songsByAlbum: Map<Album, List<Song>>,
    state: LazyGridState,
    onAlbumClick: (Album) -> Unit,
    controller: SongQueueController? = null,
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
    val player = playerController.current
    val currentAlbumKey by remember {
        derivedStateOf { player.queue?.currentSong?.album?.uniqueKey }
    }
    val isPlaying by remember {
        derivedStateOf { !player.pause }
    }
    val highlightTitleEnabled by Preferences.libraryPlayingTitleHighlight.state
    val vinylDiscEnabled by Preferences.libraryPlayingVinylDisc.state
    val flightController = LocalAlbumCoverFlight.current
    val haptic = LocalHapticFeedback.current
    var inspectingAlbum by remember { mutableStateOf<Album?>(null) }

    inspectingAlbum?.let { selectedAlbum ->
        val selectedSongs = songsByAlbum[selectedAlbum].orEmpty()
        AlbumDetailsDialog(
            album = selectedAlbum,
            songs = selectedSongs,
            onDismiss = { inspectingAlbum = null },
            onPlay = if (controller != null && selectedSongs.isNotEmpty()) {
                { shuffle ->
                    controller.playSongs(
                        selectedSongs,
                        if (shuffle) null else selectedSongs.firstOrNull(),
                        shuffle = shuffle,
                    )
                }
            } else null,
        )
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        itemsIndexed(albums, key = { index, _ -> keys[index] }) { _, album ->
            val isCurrentAlbum = currentAlbumKey == album.uniqueKey
            val playingAccent = if (isCurrentAlbum && (highlightTitleEnabled || vinylDiscEnabled)) {
                rememberPlayingAccentColor(album.cover)
            } else {
                Color.Unspecified
            }
            val boundsRef = remember { MutableBoundsRef() }
            val trackGridMod = Modifier
                .onGloballyPositioned { coordinates ->
                    if (!coordinates.isAttached) return@onGloballyPositioned
                    val rect = coordinates.unclippedBoundsInRoot()
                    boundsRef.rect = rect
                    if (flightController != null) {
                        flightController.recordGridBounds(album.uniqueKey, rect)
                        flightController.reportGridTarget(album.uniqueKey, rect)
                    }
                }
                .graphicsLayer {
                    alpha = if (flightController?.isHiddenForFlight(album.uniqueKey) == true) 0f else 1f
                }

            Column(
                modifier = Modifier
                    .padding(4.dp)
                    .combinedClickable(
                        onClick = {
                            val rect = boundsRef.rect
                            if (rect != null && flightController != null) {
                                flightController.start(album.uniqueKey, album.cover, rect)
                            }
                            onAlbumClick(album)
                        },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            inspectingAlbum = album
                        },
                    )
                    .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val shadowTint = album.cover?.colorPalette?.firstOrNull() ?: Color.Unspecified
                val showVinyl = isCurrentAlbum && vinylDiscEnabled
                if (showVinyl) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        val discSize = maxWidth * 0.80f
                        VinylDiscPeekingBehind(
                            labelColor = playingAccent,
                            isPlaying = isPlaying,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .size(discSize),
                        )
                        AlbumCover(
                            album.cover,
                            Modifier
                                .size(maxWidth * 0.84f)
                                .then(trackGridMod),
                            MaterialTheme.shapes.medium,
                            elevation = 10.dp,
                            shadowColor = shadowTint,
                            physicalBorder = true,
                            fullResolutionSource = songsByAlbum[album]?.firstOrNull(),
                            matchScreenPixels = true,
                        )
                    }
                } else {
                    AlbumCover(
                        album.cover,
                        Modifier
                            .fillMaxWidth()
                            .then(trackGridMod),
                        MaterialTheme.shapes.medium,
                        elevation = 10.dp,
                        shadowColor = shadowTint,
                        physicalBorder = true,
                        fullResolutionSource = songsByAlbum[album]?.firstOrNull(),
                        matchScreenPixels = true,
                    )
                }
                val albumSongs = songsByAlbum[album].orEmpty()
                val formatLabel = remember(albumSongs) { resolveAlbumFormatLabel(albumSongs) }
                val yearText = album.stats.dateRange?.toString()?.takeIf { it.isNotBlank() }
                val metaText = if (yearText != null) "${album.artist.name} • $yearText" else album.artist.name
                val showTitleHighlight = isCurrentAlbum && highlightTitleEnabled

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showTitleHighlight) {
                        PlayingPulseBars(
                            color = playingAccent,
                            isPlaying = isPlaying,
                            modifier = Modifier.size(width = 11.dp, height = 10.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                    }
                    SingleLineText(
                        album.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = if (showTitleHighlight) FontWeight.Bold else FontWeight.SemiBold,
                        ),
                        color = if (showTitleHighlight) playingAccent else LocalContentColor.current,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                Spacer(Modifier.height(3.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SingleLineText(
                        metaText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (formatLabel != null) {
                        Spacer(Modifier.width(5.dp))
                        AudioFormatMicroBadge(formatLabel)
                    }
                }
            }
        }
    }
}

private val LOSSLESS_EXTENSIONS = setOf("FLAC", "ALAC", "WAV", "AIFF", "APE", "DSF", "DFF", "WV")

internal fun resolveAlbumFormatLabel(songs: List<Song>): String? {
    val first = songs.firstOrNull() ?: return null
    val ext = first.file.extension.trim().uppercase()
    if (ext.isEmpty()) return null
    return ext
}

@Composable
internal fun AudioFormatMicroBadge(format: String) {
    val isLossless = format in LOSSLESS_EXTENSIONS
    val isLightUi = LocalContentColor.current.luminance() < 0.5f
    val shape = RoundedCornerShape(4.dp)
    val accent = when {
        !isLossless -> MaterialTheme.colorScheme.onSurfaceVariant
        isLightUi -> Color(0xFF925400) // Deep burnished gold (~6.2:1 contrast on light surfaces)
        else -> Color(0xFFE9C46A)      // Luminous champagne gold on dark surfaces
    }
    val bgColor = when {
        !isLossless -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        isLightUi -> Color(0xFFD97706).copy(alpha = 0.16f)
        else -> accent.copy(alpha = 0.14f)
    }
    val borderColor = when {
        !isLossless -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        isLightUi -> Color(0xFFB45309).copy(alpha = 0.65f)
        else -> accent.copy(alpha = 0.50f)
    }
    val textShadow = if (isLossless) {
        Shadow(
            color = Color.Black.copy(alpha = if (isLightUi) 0.14f else 0.45f),
            offset = Offset(0f, 0.7f),
            blurRadius = 1.8f,
        )
    } else {
        null
    }
    val badgeModifier = if (isLossless && isLightUi) {
        Modifier
            .shadow(
                elevation = 1.5.dp,
                shape = shape,
                ambientColor = Color(0x40000000),
                spotColor = Color(0x55000000),
            )
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f), shape)
            .background(bgColor, shape)
            .border(0.8.dp, borderColor, shape)
            .padding(horizontal = 4.dp, vertical = 1.dp)
    } else {
        Modifier
            .background(bgColor, shape)
            .border(0.6.dp, borderColor, shape)
            .padding(horizontal = 4.dp, vertical = 1.dp)
    }
    Box(
        modifier = badgeModifier,
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = format,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 8.5.sp,
                lineHeight = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
                shadow = textShadow,
            ),
            color = accent,
            maxLines = 1,
        )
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

@Composable
fun FlatSongListUI(
    songs: List<Song>,
    maxTrackNumber: Int?,
    state: LazyListState,
    controller: SongQueueController,
    contentPadding: PaddingValues = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 128.dp),
) {
    val showTrackDurationPref by Preferences.showTrackDuration.state
    val keys = remember(songs) {
        val counter = HashMap<String, Int>(songs.size)
        ArrayList<String>(songs.size).apply {
            for (song in songs) {
                val baseKey = "flat:${song.file}"
                val count = (counter[baseKey] ?: 0) + 1
                counter[baseKey] = count
                add("$baseKey#$count")
            }
        }
    }

    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        if (songs.isNotEmpty()) {
            item(key = "flat_songs_header", contentType = 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(Res.string.playlist_songs_count, songs.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(
                        onClick = { controller.playSongs(songs, null, shuffle = true) },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shuffle,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(Res.string.library_shuffle_all),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
        itemsIndexed(
            items = songs,
            key = { index, _ -> keys[index] },
            contentType = { _, _ -> 1 },
        ) { _, song ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
            ) {
                SongRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    maxTrackNumber = maxTrackNumber,
                    item = SongListItem.SongListItem(song),
                    showTrackNumber = false,
                    showAlbumInfo = true,
                    showArtistInfo = true,
                    showAlbumCover = true,
                    controller = controller,
                    showTrackNumberPref = false,
                    showTrackDurationPref = showTrackDurationPref,
                    onPlay = { shuffle ->
                        controller.playSongs(songs, song, shuffle = shuffle ?: false)
                    },
                )
            }
        }
    }
}

@Composable
fun ArtistGridUI(
    artists: List<Artist>,
    songsByArtist: Map<Artist, List<Song>>,
    state: LazyGridState,
    onArtistClick: (Artist) -> Unit,
    contentPadding: PaddingValues = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 128.dp),
) {
    val keys = remember(artists) {
        val counter = HashMap<String, Int>(artists.size)
        ArrayList<String>(artists.size).apply {
            for (artist in artists) {
                val baseKey = "artist:${artist.name}"
                val count = (counter[baseKey] ?: 0) + 1
                counter[baseKey] = count
                add("$baseKey#$count")
            }
        }
    }
    val albumCountByArtist = remember(artists, songsByArtist) {
        HashMap<Artist, Int>(artists.size).apply {
            for (artist in artists) {
                val artistSongs = songsByArtist[artist].orEmpty()
                val uniqueAlbums = HashSet<Any>()
                for (song in artistSongs) {
                    uniqueAlbums.add(song.album.uniqueKey)
                }
                put(artist, uniqueAlbums.size)
            }
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        itemsIndexed(artists, key = { index, _ -> keys[index] }) { _, artist ->
            val artistSongs = songsByArtist[artist].orEmpty()
            val previewSong = remember(artistSongs) {
                artistSongs.firstOrNull { it.cover != null } ?: artistSongs.firstOrNull()
            }
            val albumCount = albumCountByArtist[artist] ?: 0
            Column(
                modifier = Modifier
                    .padding(4.dp)
                    .clickable { onArtistClick(artist) }
                    .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val artistShadowTint = previewSong?.cover?.colorPalette?.firstOrNull() ?: Color.Unspecified
                AlbumCover(
                    previewSong?.cover,
                    Modifier.fillMaxWidth(),
                    CircleShape,
                    elevation = 8.dp,
                    shadowColor = artistShadowTint,
                    physicalBorder = true,
                    fullResolutionSource = previewSong,
                    matchScreenPixels = true,
                )
                Spacer(Modifier.height(12.dp))
                SingleLineText(
                    artist.name,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(2.dp))
                SingleLineText(
                    stringResource(Res.string.library_artist_stats, albumCount, artistSongs.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Immutable
private data class LibraryFolderEntry(
    val path: String,
    val name: String,
    val parentHint: String,
    val songs: List<Song>,
    val previewSong: Song?,
)

@Composable
fun FolderListUI(
    songs: List<Song>,
    maxTrackNumber: Int?,
    selectedFolderPath: String?,
    onSelectFolder: (String?) -> Unit,
    folderListState: LazyListState,
    folderSongsState: LazyListState,
    controller: SongQueueController,
    contentPadding: PaddingValues = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 128.dp),
) {
    val rootLabel = stringResource(Res.string.library_folder_root)
    val showTrackDurationPref by Preferences.showTrackDuration.state

    val folders = remember(songs, rootLabel) {
        val grouped = LinkedHashMap<String, MutableList<Song>>()
        for (song in songs) {
            val parent = song.file.parent
            val key = parent?.toString().orEmpty()
            grouped.getOrPut(key) { ArrayList() }.add(song)
        }
        grouped.entries.map { (pathStr, folderSongs) ->
            val parentPath = folderSongs.first().file.parent
            val folderName = parentPath?.fileName?.toString()?.takeIf { it.isNotBlank() } ?: rootLabel
            val rawHint = parentPath?.parent?.toString().orEmpty()
                .removePrefix("/storage/emulated/0/")
                .removePrefix("/storage/emulated/0")
                .trimStart('/')
            LibraryFolderEntry(
                path = pathStr,
                name = folderName,
                parentHint = rawHint,
                songs = folderSongs,
                previewSong = folderSongs.firstOrNull { it.cover != null } ?: folderSongs.firstOrNull(),
            )
        }.sortedBy { it.name.lowercase() }
    }

    val activeFolder = remember(folders, selectedFolderPath) {
        if (selectedFolderPath == null) null else folders.firstOrNull { it.path == selectedFolderPath }
    }

    if (activeFolder == null) {
        LazyColumn(
            state = folderListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(folders, key = { "folder:${it.path}" }) { folder ->
                Surface(
                    onClick = { onSelectFolder(folder.path) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (folder.previewSong?.cover != null) {
                            AlbumCover(
                                folder.previewSong.cover,
                                Modifier.size(48.dp),
                                RoundedCornerShape(10.dp),
                                elevation = 0.dp,
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .background(
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                        RoundedCornerShape(10.dp),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            SingleLineText(
                                text = folder.name,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            )
                            Spacer(Modifier.height(2.dp))
                            val subtitle = if (folder.parentHint.isNotEmpty()) {
                                "${stringResource(Res.string.playlist_songs_count, folder.songs.size)} • ${folder.parentHint}"
                            } else {
                                stringResource(Res.string.playlist_songs_count, folder.songs.size)
                            }
                            SingleLineText(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    } else {
        val folderSongKeys = remember(activeFolder) {
            val counter = HashMap<String, Int>(activeFolder.songs.size)
            ArrayList<String>(activeFolder.songs.size).apply {
                for (song in activeFolder.songs) {
                    val baseKey = "fsong:${song.file}"
                    val count = (counter[baseKey] ?: 0) + 1
                    counter[baseKey] = count
                    add("$baseKey#$count")
                }
            }
        }
        LazyColumn(
            state = folderSongsState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        ) {
            item(key = "folder_songs_header", contentType = 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    IconButton(
                        onClick = { onSelectFolder(null) },
                        modifier = Modifier
                            .size(38.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), CircleShape),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(Res.string.action_close),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        SingleLineText(
                            text = activeFolder.name,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        )
                        SingleLineText(
                            text = stringResource(Res.string.playlist_songs_count, activeFolder.songs.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = { controller.playSongs(activeFolder.songs, null, shuffle = true) },
                        modifier = Modifier
                            .size(38.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), CircleShape),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shuffle,
                            contentDescription = stringResource(Res.string.library_shuffle_all),
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    IconButton(
                        onClick = { controller.playSongs(activeFolder.songs, activeFolder.songs.first(), shuffle = false) },
                        modifier = Modifier
                            .size(38.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape),
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = stringResource(Res.string.action_play),
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            itemsIndexed(
                items = activeFolder.songs,
                key = { index, _ -> folderSongKeys[index] },
                contentType = { _, _ -> 1 },
            ) { _, song ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
                ) {
                    SongRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        maxTrackNumber = maxTrackNumber,
                        item = SongListItem.SongListItem(song),
                        showTrackNumber = false,
                        showAlbumInfo = true,
                        showArtistInfo = true,
                        showAlbumCover = true,
                        controller = controller,
                        showTrackNumberPref = false,
                        showTrackDurationPref = showTrackDurationPref,
                        onPlay = { shuffle ->
                            controller.playSongs(activeFolder.songs, song, shuffle = shuffle ?: false)
                        },
                    )
                }
            }
        }
    }
}
