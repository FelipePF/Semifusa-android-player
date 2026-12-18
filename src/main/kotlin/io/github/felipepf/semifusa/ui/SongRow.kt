package io.github.felipepf.semifusa.ui

import android.widget.Toast
import io.github.felipepf.semifusa.R
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.ReadMore
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.felipepf.semifusa.data.PlaylistManager
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.data.SongListItem
import io.github.felipepf.semifusa.data.SongQueueController
import io.github.felipepf.semifusa.generated.resources.*
import io.github.felipepf.semifusa.playerController
import io.github.felipepf.semifusa.utils.Preferences
import io.github.felipepf.semifusa.utils.digits
import org.jetbrains.compose.resources.stringResource

@Composable
fun SongRow(
    modifier: Modifier,
    maxTrackNumber: Int?,
    item: SongListItem.SongListItem,
    showTrackNumber: Boolean = false,
    showAlbumInfo: Boolean = true,
    showArtistInfo: Boolean = true,
    showAlbumCover: Boolean = showAlbumInfo,
    controller: SongQueueController,
    showTrackNumberPref: Boolean? = null,
    showTrackDurationPref: Boolean? = null,
    onPlay: ((shuffle: Boolean?) -> Unit)? = null,
) {
    val player = playerController.current
    val isCurrentSong by remember(player, item.song.uniqueKey) {
        derivedStateOf { player.queue?.currentSongKey == item.song.uniqueKey }
    }
    BaseSongRow(
        modifier = modifier,
        maxTrackNumber = maxTrackNumber,
        song = item.song,
        isCurrentSong = isCurrentSong,
        showTrackNumber = showTrackNumber,
        showAlbumInfo = showAlbumInfo,
        showArtistInfo = showArtistInfo,
        showAlbumCover = showAlbumCover,
        controller = controller,
        showTrackNumberPref = showTrackNumberPref,
        showTrackDurationPref = showTrackDurationPref,
        play = onPlay ?: { shuffle ->
            controller.play(item.song, shuffle)
        },
    )
}

@Composable
fun SongRow(
    modifier: Modifier,
    maxTrackNumber: Int?,
    item: SongListItem.QueuedSongListItem,
    showTrackNumber: Boolean = false,
    showAlbumInfo: Boolean = true,
    showArtistInfo: Boolean = true,
    showAlbumCover: Boolean = showAlbumInfo,
    controller: SongQueueController,
    showTrackNumberPref: Boolean? = null,
    showTrackDurationPref: Boolean? = null,
) {
    val player = playerController.current
    val isCurrentSong by remember(player, item.indexInQueue) {
        derivedStateOf { player.queue?.position == item.indexInQueue }
    }
    BaseSongRow(
        modifier = modifier,
        maxTrackNumber = maxTrackNumber,
        song = item.song,
        isCurrentSong = isCurrentSong,
        showTrackNumber = showTrackNumber,
        showAlbumInfo = showAlbumInfo,
        showArtistInfo = showArtistInfo,
        showAlbumCover = showAlbumCover,
        controller = controller,
        showTrackNumberPref = showTrackNumberPref,
        showTrackDurationPref = showTrackDurationPref,
        play = { shuffle ->
            controller.playQueued(item.song, item.indexInQueue, shuffle)
        },
    )
}

@Composable
fun songRowEstimateHeight(showInfo: Boolean = false, showAlbum: Boolean = false): Dp {
    val minHeight = 40.dp
    val padding = 16.dp
    val albumHeight = if (showAlbum) 48.dp + padding else 0.dp
    val textHeight = with(LocalDensity.current) {
        MaterialTheme.typography.titleSmall.lineHeight.toDp()
    }
    val contentHeight = padding + if (showInfo) textHeight * 2 + 4.dp else textHeight
    return maxOf(
        minHeight,
        albumHeight,
        contentHeight,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BaseSongRow(
    modifier: Modifier,
    maxTrackNumber: Int?,
    song: Song,
    isCurrentSong: Boolean,
    showTrackNumber: Boolean,
    showAlbumInfo: Boolean,
    showArtistInfo: Boolean,
    showAlbumCover: Boolean,
    controller: SongQueueController,
    showTrackNumberPref: Boolean?,
    showTrackDurationPref: Boolean?,
    play: (shuffle: Boolean?) -> Unit,
) {
    val player = playerController.current
    val effectiveShowTrackNumber = showTrackNumberPref ?: Preferences.showTrackNumber.state.value
    val effectiveShowTrackDuration = showTrackDurationPref ?: Preferences.showTrackDuration.state.value
    val context = LocalContext.current
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var showSelectPlaylistDialog by remember { mutableStateOf(false) }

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
                    // Botão para criar nova playlist diretamente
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
                                imageVector = Icons.Default.Add,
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
                                    color = Color.Transparent,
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
                                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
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

    ContextMenuArea(items = {
        listOf(
            ContextMenuItemWithIcon(Icons.Default.Shuffle, Res.string.action_shuffle_from_here) {
                play(true)
            },
            ContextMenuItemWithIcon(Icons.AutoMirrored.Default.ReadMore, Res.string.action_play_next) {
                controller.playNext(song)
            },
            ContextMenuItemWithIcon(Icons.AutoMirrored.Default.PlaylistAdd, Res.string.action_add_to_queue) {
                controller.addToQueue(song)
            },
            ContextMenuItemWithIcon(Icons.Default.Add, Res.string.action_add_to_playlist) {
                showSelectPlaylistDialog = true
            },
            ContextMenuItemWithIcon(Icons.Default.Album, Res.string.action_play_album) {
                controller.playAlbum(song)
            },
            ContextMenuItemWithIcon(Icons.Default.Groups, Res.string.action_play_artist) {
                controller.playArtist(song)
            },
        )
    }) { openMenu ->
        val rowContent: @Composable () -> Unit = {
            Row(
                Modifier.combinedClickable(
                    onClick = { play(null) },
                    onLongClick = { openMenu() },
                ).heightIn(min = 40.dp).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showTrackNumber && effectiveShowTrackNumber) {
                    val maxDigits = maxTrackNumber?.digits() ?: 0
                    SingleLineText(
                        song.track?.toString().orEmpty().padStart(maxDigits, ' '),
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                if (showAlbumCover) {
                    AlbumCover(
                        song.cover,
                        Modifier.size(48.dp),
                        MaterialTheme.shapes.small,
                        elevation = 0.dp,
                        overlay = {
                            if (isCurrentSong) {
                                SmallFakeSpectrometers(
                                    Modifier.fillMaxSize()
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.8f))
                                        .padding(10.dp),
                                    player,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            }
                        }
                    )
                } else if (isCurrentSong) {
                    Box(Modifier.height(24.dp)) {
                        SmallFakeSpectrometers(
                            Modifier.size(24.dp),
                            player,
                            color = LocalContentColor.current,
                        )
                    }
                }
                if (showAlbumInfo || showArtistInfo) {
                    Column(Modifier.weight(1f)) {
                        Text(song.title, style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val style = MaterialTheme.typography.titleSmall
                            if (showAlbumInfo) {
                                SingleLineText(song.album.title, style = style)
                            }
                            if (showAlbumInfo && showArtistInfo) {
                                SingleLineText("•", Modifier.padding(horizontal = 8.dp), style = style)
                            }
                            if (showArtistInfo) {
                                SingleLineText(song.artist.name, style = style)
                            }
                        }
                    }
                } else {
                    Text(song.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                }
                if (effectiveShowTrackDuration) {
                    SingleLineText(
                        song.formattedLength,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }

        // Only wrap active row in Surface (rounded clip + shadow); inactive rows avoid 1 GPU clip-path per row
        if (isCurrentSong) {
            Surface(
                modifier = modifier,
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer,
                shadowElevation = 2.dp,
                content = rowContent,
            )
        } else {
            Box(modifier = modifier) {
                rowContent()
            }
        }
    }
}
