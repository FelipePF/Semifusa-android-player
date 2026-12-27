package io.github.felipepf.semifusa.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.ReadMore
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.felipepf.semifusa.R
import io.github.felipepf.semifusa.audio.Position
import io.github.felipepf.semifusa.data.Library
import io.github.felipepf.semifusa.data.PlaylistManager
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.data.SongKey
import io.github.felipepf.semifusa.data.SongQueueController
import io.github.felipepf.semifusa.generated.resources.*
import io.github.felipepf.semifusa.playerController
import io.github.felipepf.semifusa.utils.format
import io.github.felipepf.semifusa.utils.sumOfDuration
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private data class QueueItemEntry(
    val id: String,
    val songKey: SongKey,
)

@Composable
fun SongQueueUI(
    sortedLibrary: Library,
    showToolbar: Boolean,
    openSettings: () -> Unit,
    closeApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val player = playerController.current
    val queue = player.queue
    val cs = rememberCoroutineScope()

    if (queue == null) {
        WindowDraggableArea {
            Column(modifier.fillMaxSize()) {
                if (showToolbar) {
                    AppToolbar(openSettings = openSettings, closeApp = closeApp)
                }
                BigMessage(
                    Modifier.fillMaxSize(),
                    TerminalIcons.Queue,
                    stringResource(Res.string.empty_queue),
                    stringResource(Res.string.help_play_a_song_message),
                )
            }
        }
    } else {
        val controller = remember(cs, sortedLibrary, queue.originalSongs, player) {
            SongQueueController(cs, sortedLibrary, queue.originalSongs, player)
        }
        val totalLength = remember(queue.songs, queue.songsByKey) {
            queue.songs.sumOfDuration { queue.songsByKey[it]?.length ?: kotlin.time.Duration.ZERO }
        }.format()
        val remaining = queue.remainingSongs
        val remainingLength = remember(remaining, queue.songsByKey) {
            remaining.sumOfDuration { queue.songsByKey[it]?.length ?: kotlin.time.Duration.ZERO }
        }.format()
        val resolveSong = remember(queue.songsByKey, sortedLibrary.songsByKey) {
            { key: SongKey -> queue.songsByKey[key] ?: sortedLibrary.songsByKey[key] }
        }

        Column(modifier.fillMaxSize()) {
            WindowDraggableArea {
                Row(
                    Modifier.heightIn(min = 64.dp).padding(vertical = 8.dp).padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(Modifier.width(16.dp))
                    SmallFakeSpectrometers(
                        Modifier.size(32.dp),
                        player,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        val songsInQueueStr =
                            pluralStringResource(Res.plurals.n_songs_in_queue, queue.songs.size, queue.songs.size)
                        SingleLineText("$songsInQueueStr • $totalLength", style = MaterialTheme.typography.bodyMedium)

                        val songsRemainingStr =
                            pluralStringResource(Res.plurals.n_songs_remaining, remaining.size, remaining.size)
                        SingleLineText(
                            "$songsRemainingStr • $remainingLength", style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    RepeatIcon(cs, queue)
                    ShuffleIcon(cs, queue)
                    if (showToolbar) {
                        AppToolbar(
                            openSettings = openSettings,
                            closeApp = closeApp,
                            modifier = Modifier,
                            autoSize = false
                        )
                    }
                }
            }

            HorizontalDivider()

            Box(Modifier.fillMaxWidth().weight(1f)) {
                ReorderableQueueList(
                    queueSongs = queue.songs,
                    resolveSong = resolveSong,
                    currentSongKey = queue.currentSongKey,
                    currentQueuePosition = queue.position,
                    controller = controller,
                    onReorder = { newSongs ->
                        cs.launch {
                            player.transformQueue { q ->
                                if (q == null) null to Position.Current
                                else {
                                    val curKey = q.currentSongKey
                                    val newPos = newSongs.indexOf(curKey).takeIf { it >= 0 } ?: q.position
                                    q.copy(
                                        position = newPos,
                                        songs = newSongs,
                                        originalSongs = if (!q.isShuffled) newSongs else q.originalSongs
                                    ) to Position.Current
                                }
                            }
                        }
                    },
                    onRemoveSong = { indexToRemove ->
                        cs.launch {
                            player.transformQueue { q ->
                                if (q == null || q.songs.size <= 1) q to Position.Current
                                else {
                                    val curKey = q.currentSongKey
                                    val removedKey = q.songs[indexToRemove]
                                    val newSongs = q.songs.toMutableList().apply { removeAt(indexToRemove) }
                                    val newOriginal = q.originalSongs.toMutableList().apply { remove(removedKey) }
                                    val newPos = newSongs.indexOf(curKey).takeIf { it >= 0 } ?: q.position.coerceIn(newSongs.indices)
                                    q.copy(
                                        songs = newSongs,
                                        originalSongs = newOriginal,
                                        position = newPos
                                    ) to Position.Current
                                }
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun ReorderableQueueList(
    queueSongs: List<SongKey>,
    resolveSong: (SongKey) -> Song?,
    currentSongKey: SongKey,
    currentQueuePosition: Int,
    controller: SongQueueController,
    onReorder: (List<SongKey>) -> Unit,
    onRemoveSong: (Int) -> Unit,
) {
    val listState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current

    var draggedIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    var queueEntries by remember {
        mutableStateOf(
            run {
                val counter = mutableMapOf<SongKey, Int>()
                queueSongs.map { key ->
                    val count = counter.compute(key) { _, old -> (old ?: 0) + 1 } ?: 1
                    QueueItemEntry(id = "${key.file}#$count", songKey = key)
                }
            }
        )
    }

    LaunchedEffect(queueSongs) {
        if (draggedIndex == null) {
            val counter = mutableMapOf<SongKey, Int>()
            queueEntries = queueSongs.map { key ->
                val count = counter.compute(key) { _, old -> (old ?: 0) + 1 } ?: 1
                QueueItemEntry(id = "${key.file}#$count", songKey = key)
            }
        }
    }

    fun startDrag(index: Int) {
        draggedIndex = index
        dragOffsetY = 0f
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun onDrag(dragAmountY: Float) {
        val currentIndex = draggedIndex ?: return
        dragOffsetY += dragAmountY

        val layoutInfo = listState.layoutInfo
        val viewportHeight = layoutInfo.viewportSize.height.toFloat()
        val draggedItemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == currentIndex }

        if (draggedItemInfo != null) {
            val draggedCenter = draggedItemInfo.offset + (draggedItemInfo.size / 2f) + dragOffsetY
            val edgeThreshold = with(density) { 72.dp.toPx() }
            val scrollSpeed = with(density) { 14.dp.toPx() }

            // Auto-scroll near viewport boundaries
            if (draggedCenter < edgeThreshold) {
                coroutineScope.launch {
                    listState.scrollBy(-scrollSpeed)
                }
            } else if (draggedCenter > viewportHeight - edgeThreshold) {
                coroutineScope.launch {
                    listState.scrollBy(scrollSpeed)
                }
            }

            // Real-time neighbor collision detection
            if (dragOffsetY > 0) {
                val nextIndex = currentIndex + 1
                if (nextIndex < queueEntries.size) {
                    val nextItemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == nextIndex }
                    val threshold = if (nextItemInfo != null) {
                        nextItemInfo.offset + (nextItemInfo.size / 2f)
                    } else {
                        (draggedItemInfo.offset + draggedItemInfo.size).toFloat()
                    }
                    if (draggedCenter > threshold) {
                        val targetSize = nextItemInfo?.size ?: draggedItemInfo.size
                        queueEntries = queueEntries.toMutableList().apply {
                            val item = removeAt(currentIndex)
                            add(nextIndex, item)
                        }
                        draggedIndex = nextIndex
                        dragOffsetY -= targetSize
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }
            } else if (dragOffsetY < 0) {
                val prevIndex = currentIndex - 1
                if (prevIndex >= 0) {
                    val prevItemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == prevIndex }
                    val threshold = if (prevItemInfo != null) {
                        prevItemInfo.offset + (prevItemInfo.size / 2f)
                    } else {
                        draggedItemInfo.offset.toFloat()
                    }
                    if (draggedCenter < threshold) {
                        val targetSize = prevItemInfo?.size ?: draggedItemInfo.size
                        queueEntries = queueEntries.toMutableList().apply {
                            val item = removeAt(currentIndex)
                            add(prevIndex, item)
                        }
                        draggedIndex = prevIndex
                        dragOffsetY += targetSize
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }
            }
        }
    }

    fun finishDrag() {
        val currentIndex = draggedIndex
        draggedIndex = null
        dragOffsetY = 0f
        if (currentIndex != null) {
            onReorder(queueEntries.map { it.songKey })
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 128.dp)
    ) {
        itemsIndexed(
            items = queueEntries,
            key = { _, item -> item.id }
        ) { index, item ->
            val song = resolveSong(item.songKey)
            val isBeingDragged = index == draggedIndex
            val isCurrentSong = item.songKey == currentSongKey && index == currentQueuePosition

            if (song != null) {
                QueueSongRowItem(
                    index = index,
                    song = song,
                    itemKey = item.id,
                    isBeingDragged = isBeingDragged,
                    isCurrentSong = isCurrentSong,
                    dragOffsetYProvider = { if (isBeingDragged) dragOffsetY else 0f },
                    canRemove = queueEntries.size > 1,
                    onItemClick = {
                        if (draggedIndex == null) {
                            controller.playQueued(song, index, null)
                        }
                    },
                    onStartDrag = { startDrag(index) },
                    onDragMove = { deltaY -> onDrag(deltaY) },
                    onDragEnd = { finishDrag() },
                    controller = controller,
                    onRemove = { onRemoveSong(index) }
                )
            }
        }
    }
}

@Composable
private fun LazyItemScope.QueueSongRowItem(
    index: Int,
    song: Song,
    itemKey: String,
    isBeingDragged: Boolean,
    isCurrentSong: Boolean,
    dragOffsetYProvider: () -> Float,
    canRemove: Boolean,
    onItemClick: () -> Unit,
    onStartDrag: () -> Unit,
    onDragMove: (Float) -> Unit,
    onDragEnd: () -> Unit,
    controller: SongQueueController,
    onRemove: () -> Unit,
) {
    val context = LocalContext.current
    val player = playerController.current
    var showMenu by remember { mutableStateOf(false) }
    var showSelectPlaylistDialog by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }

    if (showSelectPlaylistDialog) {
        val userPlaylists by PlaylistManager.playlists.collectAsState()
        AlertDialog(
            onDismissRequest = { showSelectPlaylistDialog = false },
            title = { Text(stringResource(Res.string.action_add_to_playlist)) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        onClick = {
                            showSelectPlaylistDialog = false
                            showCreatePlaylistDialog = true
                        },
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = TerminalIcons.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(Res.string.playlist_new_short),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    if (userPlaylists.isEmpty()) {
                        Text(
                            text = stringResource(Res.string.empty_playlists),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 300.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            userPlaylists.forEach { pl ->
                                Surface(
                                    onClick = {
                                        PlaylistManager.addSongToPlaylist(pl, song)
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.toast_added_to_playlist, pl.name),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        showSelectPlaylistDialog = false
                                    },
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = TerminalIcons.Queue,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = pl.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showSelectPlaylistDialog = false }) {
                    Text(stringResource(Res.string.cancel))
                }
            }
        )
    }

    if (showCreatePlaylistDialog) {
        var newPlaylistName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            title = { Text(stringResource(Res.string.create_playlist)) },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = { Text(stringResource(Res.string.playlist_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newPlaylistName.isNotBlank()) {
                            val created = PlaylistManager.createPlaylistWithSong(newPlaylistName.trim(), song)
                            if (created != null) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.toast_added_to_playlist, created.name),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                        showCreatePlaylistDialog = false
                    }
                ) {
                    Text(stringResource(Res.string.create))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) {
                    Text(stringResource(Res.string.cancel))
                }
            }
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp)
            .zIndex(if (isBeingDragged) 10f else 0f)
            .graphicsLayer {
                if (isBeingDragged) {
                    translationY = dragOffsetYProvider()
                    scaleX = 1.025f
                    scaleY = 1.025f
                }
            }
            .then(
                if (!isBeingDragged) Modifier.animateItem() else Modifier
            )
            .pointerInput(itemKey) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { onStartDrag() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        onDragMove(dragAmount.y)
                    },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() }
                )
            },
        shape = RoundedCornerShape(10.dp),
        color = when {
            isBeingDragged -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.95f)
            isCurrentSong -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.60f)
            else -> Color.Transparent
        },
        shadowElevation = when {
            isBeingDragged -> 12.dp
            isCurrentSong -> 2.dp
            else -> 0.dp
        },
        tonalElevation = if (isBeingDragged) 8.dp else 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onItemClick() }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Album Cover with animated spectrometer for playing song
            Box(modifier = Modifier.size(46.dp)) {
                AlbumCover(
                    cover = song.cover,
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(6.dp),
                    elevation = 0.dp,
                    overlay = {
                        if (isCurrentSong) {
                            SmallFakeSpectrometers(
                                Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.82f))
                                    .padding(8.dp),
                                player,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                )
            }

            // Song Title and Artist / Album Details
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = if (isCurrentSong) FontWeight.Bold else FontWeight.SemiBold
                    ),
                    color = if (isCurrentSong) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SingleLineText(
                        text = song.artist.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SingleLineText(
                        text = " • ",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SingleLineText(
                        text = song.album.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Duration
            Text(
                text = song.formattedLength,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // More Options (3 dots menu)
            Box {
                IconButton(
                    onClick = { showMenu = true },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = TerminalIcons.MoreVert,
                        contentDescription = stringResource(Res.string.action_open_menu),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (showMenu) {
                    DropdownMenu(
                        expanded = true,
                        onDismissRequest = { showMenu = false }
                    ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.action_shuffle_from_here)) },
                        leadingIcon = { Icon(TerminalIcons.Shuffle, null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            showMenu = false
                            controller.playQueued(song, index, true)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.action_play_next)) },
                        leadingIcon = { Icon(TerminalIcons.ScrollTo, null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            showMenu = false
                            controller.playNext(song)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.action_add_to_playlist)) },
                        leadingIcon = { Icon(TerminalIcons.Add, null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            showMenu = false
                            showSelectPlaylistDialog = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.action_play_album)) },
                        leadingIcon = { Icon(TerminalIcons.Album, null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            showMenu = false
                            controller.playAlbum(song)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.action_play_artist)) },
                        leadingIcon = { Icon(TerminalIcons.Artists, null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            showMenu = false
                            controller.playArtist(song)
                        }
                    )
                    if (canRemove) {
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.action_remove_from_queue)) },
                            leadingIcon = { Icon(TerminalIcons.Delete, null, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                showMenu = false
                                onRemove()
                            }
                        )
                    }
                    }
                }
            }

            // Drag Handle for immediate dragging
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .pointerInput(itemKey) {
                        detectDragGestures(
                            onDragStart = { onStartDrag() },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                onDragMove(dragAmount.y)
                            },
                            onDragEnd = { onDragEnd() },
                            onDragCancel = { onDragEnd() }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = TerminalIcons.DragHandle,
                    contentDescription = "Reorder",
                    tint = if (isBeingDragged) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    },
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
