package io.github.felipepf.semifusa.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.felipepf.semifusa.data.Album
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.data.SongQueueController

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
        Box(Modifier.width(128.dp), contentAlignment = Alignment.CenterEnd) {
            AlbumCover(
                album.cover,
                Modifier.size(albumSize),
                MaterialTheme.shapes.medium,
                elevation = 0.dp,
                onClick = {
                    songs.firstOrNull()?.let { firstSong ->
                        controller.play(firstSong, shuffle = false)
                    }
                }
            )
        }
        if (showAlbumInfo) {
            Spacer(Modifier.height(8.dp))
            Text(album.title, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
            Text(album.artist.name, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
        }
        if (showAlbumStats) {
            Spacer(Modifier.height(8.dp))
            SongCollectionStatsComposable(album.stats)
        } else if (showAlbumInfo) {
            SongCollectionStatsComposable(album.stats, dateOnly = true)
        }
    }
}
