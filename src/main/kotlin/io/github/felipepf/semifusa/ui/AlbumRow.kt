package io.github.felipepf.semifusa.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.felipepf.semifusa.data.Album
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.data.SongQueueController
import io.github.felipepf.semifusa.playerController
import io.github.felipepf.semifusa.utils.Preferences

/**
 * When there are more than these songs, will show the info under the album
 */
const val ALBUM_ROW_SHOW_ALBUM_INFO_THRESHOLD = 3

@Composable
fun AlbumRow(
    maxTrackNumber: Int?,
    album: Album, songs: List<Song>,
    sideOffset: () -> Int,
    controller: SongQueueController,
    showTrackNumberPref: Boolean? = null,
    showTrackDurationPref: Boolean? = null,
) {
    val showAlbumInfo = songs.size > ALBUM_ROW_SHOW_ALBUM_INFO_THRESHOLD
    val showAlbumStats = songs.size > 6
    val estimatedHeightWithInfo = songRowEstimateHeight(showInfo = true) * songs.size
    val albumSize = when (songs.size) {
        1 -> 48.dp
        2 -> 96.dp
        else -> 128.dp
    }
    val padding = if (showAlbumInfo) {
        16.dp
    } else {
        (estimatedHeightWithInfo - albumSize) / 2
    }
    BigSongRow(
        maxTrackNumber,
        songs = songs,
        sideOffset = sideOffset,
        controller = controller,
        showTrackNumber = true,
        showAlbumInfo = !showAlbumInfo,
        showArtistInfo = !showAlbumInfo,
        sidePanelPadding = padding,
        showAlbumCover = false,
        showTrackNumberPref = showTrackNumberPref,
        showTrackDurationPref = showTrackDurationPref,
    ) {
        val player = playerController.current
        val isCurrentAlbum by remember(album.uniqueKey) {
            derivedStateOf { player.queue?.currentSong?.album?.uniqueKey == album.uniqueKey }
        }
        val isPlaying by remember { derivedStateOf { !player.pause } }
        val highlightTitleEnabled by Preferences.libraryPlayingTitleHighlight.state
        val vinylDiscEnabled by Preferences.libraryPlayingVinylDisc.state
        val playingAccent = if (isCurrentAlbum && (highlightTitleEnabled || vinylDiscEnabled)) {
            rememberPlayingAccentColor(album.cover)
        } else {
            Color.Unspecified
        }
        val showVinyl = isCurrentAlbum && vinylDiscEnabled
        val showTitleHighlight = isCurrentAlbum && highlightTitleEnabled
        val flightController = LocalAlbumCoverFlight.current
        val targetTrackMod = if (flightController != null) {
            Modifier
                .onGloballyPositioned { coordinates ->
                    if (!coordinates.isAttached) return@onGloballyPositioned
                    val rect = coordinates.unclippedBoundsInRoot()
                    flightController.recordDetailBounds(album.uniqueKey, album.cover, rect)
                    flightController.reportDetailTarget(album.uniqueKey, rect)
                }
                .graphicsLayer {
                    alpha = if (flightController.isHiddenForFlight(album.uniqueKey)) 0f else 1f
                }
        } else {
            Modifier
        }

        val haptic = LocalHapticFeedback.current
        var showAlbumDetails by remember { mutableStateOf(false) }
        if (showAlbumDetails) {
            AlbumDetailsDialog(
                album = album,
                songs = songs,
                onDismiss = { showAlbumDetails = false },
                onPlay = { shuffle ->
                    songs.firstOrNull()?.let { firstSong ->
                        controller.playSongs(songs, if (shuffle) null else firstSong, shuffle = shuffle)
                    }
                },
            )
        }

        Box(Modifier.width(128.dp), contentAlignment = Alignment.CenterEnd) {
            val shadowTint = album.cover?.colorPalette?.firstOrNull() ?: Color.Unspecified
            val onCoverLongClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                showAlbumDetails = true
            }
            if (showVinyl) {
                Box(
                    modifier = Modifier.size(albumSize),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    VinylDiscPeekingBehind(
                        labelColor = playingAccent,
                        isPlaying = isPlaying,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .size(albumSize * 0.78f),
                    )
                    AlbumCover(
                        album.cover,
                        Modifier
                            .size(albumSize * 0.84f)
                            .then(targetTrackMod),
                        MaterialTheme.shapes.medium,
                        elevation = 10.dp,
                        shadowColor = shadowTint,
                        physicalBorder = true,
                        onClick = {
                            songs.firstOrNull()?.let { firstSong ->
                                controller.play(firstSong, shuffle = false)
                            }
                        },
                        onLongClick = onCoverLongClick,
                    )
                }
            } else {
                AlbumCover(
                    album.cover,
                    Modifier
                        .size(albumSize)
                        .then(targetTrackMod),
                    MaterialTheme.shapes.medium,
                    elevation = 10.dp,
                    shadowColor = shadowTint,
                    physicalBorder = true,
                    onClick = {
                        songs.firstOrNull()?.let { firstSong ->
                            controller.play(firstSong, shuffle = false)
                        }
                    },
                    onLongClick = onCoverLongClick,
                )
            }
        }
        if (showAlbumInfo) {
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showTitleHighlight) {
                    PlayingPulseBars(
                        color = playingAccent,
                        isPlaying = isPlaying,
                        modifier = Modifier.size(width = 10.dp, height = 9.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    album.title,
                    textAlign = TextAlign.Center,
                    color = if (showTitleHighlight) playingAccent else LocalContentColor.current,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = if (showTitleHighlight) FontWeight.Bold else MaterialTheme.typography.titleMedium.fontWeight,
                    ),
                )
            }
            Text(album.artist.name, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
        }
        if (showAlbumStats) {
            Spacer(Modifier.height(8.dp))
            SongCollectionStatsComposable(album.stats)
        } else if (showAlbumInfo) {
            SongCollectionStatsComposable(album.stats, dateOnly = true)
        }
        val formatLabel = remember(songs) { resolveAlbumFormatLabel(songs) }
        if (formatLabel != null && (showAlbumInfo || showAlbumStats)) {
            Spacer(Modifier.height(5.dp))
            AudioFormatMicroBadge(formatLabel)
        }
    }
}
