package io.github.felipepf.semifusa.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.felipepf.semifusa.audio.PlayerController
import io.github.felipepf.semifusa.data.AlbumCover
import io.github.felipepf.semifusa.data.Library
import io.github.felipepf.semifusa.data.PlaylistManager
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.data.SongQueueController
import io.github.felipepf.semifusa.data.UserPlaylist
import io.github.felipepf.semifusa.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import java.nio.file.Path

private fun resolvePlaylistCover(
    playlist: UserPlaylist,
    pathMap: Map<String, Song>,
): AlbumCover? {
    val custom = playlist.coverSongPath?.let { pathMap[it]?.cover }
    if (custom != null) return custom
    for (p in playlist.songFilePaths) {
        val c = pathMap[p]?.cover
        if (c != null) return c
    }
    return null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistsUI(
    library: Library?,
    player: PlayerController,
    openSettings: () -> Unit,
    closeApp: () -> Unit,
    modifier: Modifier = Modifier,
    topContentPadding: Dp = 0.dp,
) {
    val userPlaylists by PlaylistManager.playlists.collectAsState()
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingPlaylist by remember { mutableStateOf<UserPlaylist?>(null) }
    var selectedPlaylistFile by remember { mutableStateOf<Path?>(null) }
    val selectedPlaylist = remember(userPlaylists, selectedPlaylistFile) {
        selectedPlaylistFile?.let { file -> userPlaylists.firstOrNull { it.file == file } }
    }
    val pathMap = remember(library) {
        library?.songs?.associateBy { it.file.toString() } ?: emptyMap()
    }
    val cs = rememberCoroutineScope()

    if (showCreateDialog) {
        var playlistNameInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text(stringResource(Res.string.create_playlist)) },
            text = {
                OutlinedTextField(
                    value = playlistNameInput,
                    onValueChange = { playlistNameInput = it },
                    label = { Text(stringResource(Res.string.playlist_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (playlistNameInput.isNotBlank()) {
                            PlaylistManager.createPlaylist(playlistNameInput.trim())
                        }
                        showCreateDialog = false
                    }
                ) {
                    Text(stringResource(Res.string.create))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text(stringResource(Res.string.cancel))
                }
            }
        )
    }

    editingPlaylist?.let { targetPlaylist ->
        val songsInPlaylist = remember(targetPlaylist, pathMap) {
            targetPlaylist.songFilePaths.mapNotNull { pathMap[it] }
        }
        EditPlaylistDialog(
            playlist = targetPlaylist,
            songs = songsInPlaylist,
            onDismiss = { editingPlaylist = null },
            onSave = { newName, coverPath ->
                val updated = PlaylistManager.updatePlaylist(
                    playlist = targetPlaylist,
                    newName = newName,
                    coverSongPath = coverPath,
                )
                if (updated != null) {
                    if (selectedPlaylistFile == targetPlaylist.file) {
                        selectedPlaylistFile = updated.file
                    }
                    editingPlaylist = null
                    true
                } else {
                    false
                }
            },
        )
    }

    Box(modifier = modifier.fillMaxSize().padding(top = topContentPadding)) {
        if (selectedPlaylist == null) {
            // Main Playlists Overview
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
            ) {
                // Top Header Row with Title and Create Button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(Res.string.main_menu_playlists),
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    FilledTonalButton(
                        onClick = { showCreateDialog = true },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(Res.string.create_playlist),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(Res.string.create),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                if (userPlaylists.isEmpty()) {
                    // Empty state
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = null,
                                modifier = Modifier.size(64.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            )
                            Text(
                                text = stringResource(Res.string.empty_playlists),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(Res.string.empty_playlists_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 128.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(userPlaylists, key = { it.file.toString() }) { playlist ->
                            val cover = remember(playlist, pathMap) {
                                resolvePlaylistCover(playlist, pathMap)
                            }
                            PlaylistCard(
                                playlist = playlist,
                                cover = cover,
                                onClick = { selectedPlaylistFile = playlist.file },
                                onEdit = { editingPlaylist = playlist },
                                onDelete = { PlaylistManager.deletePlaylist(playlist) }
                            )
                        }
                    }
                }
            }
        } else {
            // Detailed Playlist View
            val currentSelected = selectedPlaylist
            val playlistSongs = remember(currentSelected, pathMap) {
                currentSelected.songFilePaths.mapNotNull { pathMap[it] }
            }
            val playlistCover = remember(currentSelected, pathMap) {
                resolvePlaylistCover(currentSelected, pathMap)
            }

            val controller = remember(library, playlistSongs) {
                if (library != null) {
                    SongQueueController(
                        cs = cs,
                        sortedLibrary = library,
                        defaultSongQueue = playlistSongs.map { it.uniqueKey },
                        player = player
                    )
                } else null
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
            ) {
                // Detail Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { selectedPlaylistFile = null },
                        modifier = Modifier
                            .size(40.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(Res.string.action_close)
                        )
                    }

                    Spacer(Modifier.width(10.dp))

                    // Playlist Cover (tap to edit cover/name)
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { editingPlaylist = currentSelected },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (playlistCover != null) {
                            AlbumCover(
                                cover = playlistCover,
                                modifier = Modifier.fillMaxSize(),
                                shape = RoundedCornerShape(12.dp),
                                elevation = 4.dp,
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentSelected.name,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(Res.string.playlist_songs_count, playlistSongs.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(
                        onClick = { editingPlaylist = currentSelected },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = stringResource(Res.string.edit_playlist),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    if (playlistSongs.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                controller?.playSongs(playlistSongs, null, shuffle = true)
                            },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shuffle,
                                contentDescription = stringResource(Res.string.album_details_shuffle),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        IconButton(
                            onClick = {
                                controller?.playSongs(playlistSongs, playlistSongs.first(), shuffle = false)
                            },
                            modifier = Modifier
                                .size(42.dp)
                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = stringResource(Res.string.action_play),
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }

                if (playlistSongs.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(Res.string.empty_library),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 128.dp)
                    ) {
                        items(playlistSongs, key = { it.uniqueKey.toString() }) { song ->
                            if (controller != null) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { controller.playSongs(playlistSongs, song) }
                                            .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AlbumCover(
                                            song.cover,
                                            Modifier.size(44.dp),
                                            RoundedCornerShape(8.dp),
                                            elevation = 2.dp
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = song.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = song.artist.name,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                PlaylistManager.removeSongFromPlaylist(currentSelected, song)
                                            },
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = stringResource(Res.string.playlist_remove_song),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditPlaylistDialog(
    playlist: UserPlaylist,
    songs: List<Song>,
    onDismiss: () -> Unit,
    onSave: (newName: String, coverSongPath: String?) -> Boolean,
) {
    var nameInput by remember(playlist) { mutableStateOf(playlist.name) }
    var selectedCoverPath by remember(playlist) { mutableStateOf(playlist.coverSongPath) }
    var nameError by remember { mutableStateOf(false) }

    // Distinct album covers from songs inside this playlist
    val coverCandidates = remember(songs) {
        val seenAlbums = HashSet<Any>()
        songs.filter { song ->
            song.cover != null && seenAlbums.add(song.album.uniqueKey)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(Res.string.edit_playlist),
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = {
                        nameInput = it
                        nameError = false
                    },
                    label = { Text(stringResource(Res.string.playlist_name)) },
                    isError = nameError,
                    supportingText = if (nameError) {
                        { Text(stringResource(Res.string.playlist_name_exists)) }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(Res.string.playlist_choose_cover),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    if (coverCandidates.isEmpty()) {
                        Text(
                            text = stringResource(Res.string.playlist_cover_empty_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            // Automatic (default) cover tile
                            item(key = "cover_auto") {
                                val isSelected = selectedCoverPath.isNullOrBlank()
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(68.dp)
                                        .clickable { selectedCoverPath = null },
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                        },
                                        border = if (isSelected) {
                                            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                                        } else null,
                                        modifier = Modifier.size(64.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.AutoAwesome,
                                                contentDescription = null,
                                                tint = if (isSelected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.size(24.dp),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = stringResource(Res.string.playlist_cover_auto),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            items(coverCandidates, key = { it.file.toString() }) { song ->
                                val songPath = song.file.toString()
                                val isSelected = selectedCoverPath == songPath
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(68.dp)
                                        .clickable { selectedCoverPath = songPath },
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .then(
                                                if (isSelected) {
                                                    Modifier.border(
                                                        2.5.dp,
                                                        MaterialTheme.colorScheme.primary,
                                                        RoundedCornerShape(12.dp),
                                                    )
                                                } else Modifier
                                            ),
                                    ) {
                                        AlbumCover(
                                            cover = song.cover,
                                            modifier = Modifier.fillMaxSize(),
                                            shape = RoundedCornerShape(12.dp),
                                            elevation = 2.dp,
                                        )
                                        if (isSelected) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(4.dp)
                                                    .size(20.dp)
                                                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.size(13.dp),
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = song.album.title,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = nameInput.isNotBlank(),
                onClick = {
                    val ok = onSave(nameInput.trim(), selectedCoverPath)
                    if (!ok) {
                        nameError = true
                    }
                },
            ) {
                Text(stringResource(Res.string.playlist_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.cancel))
            }
        },
    )
}

@Composable
private fun PlaylistCard(
    playlist: UserPlaylist,
    cover: AlbumCover?,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (cover != null) {
                AlbumCover(
                    cover = cover,
                    modifier = Modifier.size(52.dp),
                    shape = RoundedCornerShape(12.dp),
                    elevation = 4.dp,
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(Res.string.playlist_songs_count, playlist.songFilePaths.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = stringResource(Res.string.edit_playlist),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(Res.string.delete_playlist),
                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
