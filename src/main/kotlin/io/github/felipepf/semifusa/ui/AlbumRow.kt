package io.github.felipepf.semifusa.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.felipepf.semifusa.data.Album
import io.github.felipepf.semifusa.data.AlbumEditorialInfo
import io.github.felipepf.semifusa.data.AlbumInfoRepository
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.data.SongQueueController
import io.github.felipepf.semifusa.generated.resources.*
import io.github.felipepf.semifusa.playerController
import io.github.felipepf.semifusa.utils.Preferences
import org.jetbrains.compose.resources.stringResource
import java.util.Locale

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
    showEditorialInfo: Boolean = false,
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
        val onlineAlbumInfoEnabled by Preferences.onlineAlbumInfoEnabled.state
        if (showEditorialInfo && onlineAlbumInfoEnabled) {
            Spacer(Modifier.height(10.dp))
            AlbumEditorialSideCard(album = album)
        }
    }
}

@Composable
private fun AlbumEditorialSideCard(album: Album) {
    val appLanguage by Preferences.appLanguage.state
    val lang = remember(appLanguage) {
        if (appLanguage.isNotBlank()) appLanguage.substringBefore('-').lowercase(Locale.ROOT)
        else Locale.getDefault().language.lowercase(Locale.ROOT).ifBlank { "en" }
    }
    var editorialInfo by remember(album.uniqueKey, lang) {
        mutableStateOf(AlbumInfoRepository.peekCached(album.artist.name, album.title, lang))
    }
    var isLoading by remember(album.uniqueKey, lang) {
        mutableStateOf(editorialInfo == null)
    }
    var showFullDialog by remember { mutableStateOf(false) }

    LaunchedEffect(album.uniqueKey, lang) {
        if (editorialInfo == null) {
            isLoading = true
            editorialInfo = AlbumInfoRepository.getAlbumInfo(
                artist = album.artist.name,
                album = album.title,
                lang = lang,
                allowNetwork = true,
            )
            isLoading = false
        }
    }

    val info = editorialInfo
    if (isLoading) {
        Box(
            modifier = Modifier
                .width(128.dp)
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 1.8.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
            )
        }
        return
    }
    if (info == null || !info.hasContent) return

    if (showFullDialog) {
        AlbumEditorialDialog(
            album = album,
            info = info,
            onDismiss = { showFullDialog = false },
        )
    }

    Surface(
        onClick = { showFullDialog = true },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)),
        modifier = Modifier.width(128.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (info.ratingValue != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = Color(0xFFFFC107),
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f/%d", info.ratingValue, info.ratingMax),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
                if (info.ratingSource.isNotBlank()) {
                    Text(
                        text = if (info.ratingVotes > 0) "${info.ratingSource} (${info.ratingVotes})" else info.ratingSource,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (info.genres.isNotEmpty()) {
                Text(
                    text = info.genres.take(2).joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (info.description.isNotBlank()) {
                Text(
                    text = info.description,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 10.sp,
                        lineHeight = 13.5.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 10,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(Res.string.album_info_read_more),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun AlbumEditorialDialog(
    album: Album,
    info: AlbumEditorialInfo,
    onDismiss: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val rymUrl = remember(album.uniqueKey) {
        AlbumInfoRepository.buildRymSearchUrl(album.artist.name, album.title)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = album.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = album.artist.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (info.ratingValue != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = Color(0xFFFFC107),
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f / %d", info.ratingValue, info.ratingMax),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            )
                            val meta = buildString {
                                if (info.ratingSource.isNotBlank()) append("• ${info.ratingSource}")
                                if (info.ratingVotes > 0) append(" (${info.ratingVotes})")
                            }
                            if (meta.isNotBlank()) {
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (info.genres.isNotEmpty()) {
                    Text(
                        text = info.genres.joinToString(" • "),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                if (info.description.isNotBlank()) {
                    Text(
                        text = info.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (info.descriptionSource.isNotBlank()) {
                        Text(
                            text = "${stringResource(Res.string.album_info_source)}: ${info.descriptionSource}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (info.wikipediaUrl.isNotBlank()) {
                        OutlinedButton(
                            onClick = { runCatching { uriHandler.openUri(info.wikipediaUrl) } },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = info.descriptionSource.ifBlank { "Wikipedia" },
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { runCatching { uriHandler.openUri(rymUrl) } },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Rate Your Music",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.action_close))
            }
        },
    )
}
