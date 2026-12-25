package io.github.felipepf.semifusa.ui

import android.graphics.BitmapFactory
import android.media.AudioFormat
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.util.LruCache
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.felipepf.semifusa.data.Album
import io.github.felipepf.semifusa.data.AlbumKey
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.generated.resources.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import kotlin.io.path.extension

@Immutable
private data class AlbumTechnicalDetails(
    val formatLabel: String?,
    val isLossless: Boolean,
    val isHiRes: Boolean,
    val bitDepth: Int?,
    val sampleRateHz: Int?,
    val avgBitrateKbps: Int?,
    val channelCount: Int?,
    val totalSizeBytes: Long,
    val coverDimensions: String?,
    val albumArtist: String?,
    val genre: String?,
    val year: String?,
    val composer: String?,
    val author: String?,
    val folderPath: String?,
    val discCount: Int,
    val lyricsTracksCount: Int,
)

private val albumDetailsCache = LruCache<AlbumKey, AlbumTechnicalDetails>(32)
private val DIALOG_LOSSLESS_FORMATS = setOf("FLAC", "ALAC", "WAV", "AIFF", "APE", "DSF", "DFF", "WV")
private val COVER_FILE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
private val COVER_FILE_NAMES = setOf("cover", "folder", "album", "front")

private fun readFlacStreamInfo(file: File): Triple<Int?, Int?, Int?>? {
    return try {
        RandomAccessFile(file, "r").use { raf ->
            if (raf.length() < 42) return null
            val header = ByteArray(42)
            raf.readFully(header)
            if (header[0] != 'f'.code.toByte() ||
                header[1] != 'L'.code.toByte() ||
                header[2] != 'a'.code.toByte() ||
                header[3] != 'C'.code.toByte()
            ) return null
            val blockType = header[4].toInt() and 0x7F
            if (blockType != 0) return null
            // STREAMINFO starts at byte 8; sampleRate(20b) + channels-1(3b) + bps-1(5b) starts at offset 8+10 = 18
            val b18 = header[18].toInt() and 0xFF
            val b19 = header[19].toInt() and 0xFF
            val b20 = header[20].toInt() and 0xFF
            val b21 = header[21].toInt() and 0xFF
            val sampleRate = (b18 shl 12) or (b19 shl 4) or (b20 ushr 4)
            val channels = ((b20 ushr 1) and 0x07) + 1
            val bitsPerSample = (((b20 and 0x01) shl 4) or (b21 ushr 4)) + 1
            Triple(
                bitsPerSample.takeIf { it in 8..64 },
                sampleRate.takeIf { it > 0 },
                channels.takeIf { it > 0 },
            )
        }
    } catch (_: Throwable) {
        null
    }
}

private fun readWavStreamInfo(file: File): Triple<Int?, Int?, Int?>? {
    return try {
        RandomAccessFile(file, "r").use { raf ->
            if (raf.length() < 44) return null
            val hdr = ByteArray(44)
            raf.readFully(hdr)
            if (hdr[0] != 'R'.code.toByte() || hdr[1] != 'I'.code.toByte() ||
                hdr[2] != 'F'.code.toByte() || hdr[3] != 'F'.code.toByte()
            ) return null
            val channels = (hdr[22].toInt() and 0xFF) or ((hdr[23].toInt() and 0xFF) shl 8)
            val sampleRate = (hdr[24].toInt() and 0xFF) or
                ((hdr[25].toInt() and 0xFF) shl 8) or
                ((hdr[26].toInt() and 0xFF) shl 16) or
                ((hdr[27].toInt() and 0xFF) shl 24)
            val bits = (hdr[34].toInt() and 0xFF) or ((hdr[35].toInt() and 0xFF) shl 8)
            Triple(
                bits.takeIf { it in 8..64 },
                sampleRate.takeIf { it > 0 },
                channels.takeIf { it > 0 },
            )
        }
    } catch (_: Throwable) {
        null
    }
}

private fun resolveAlbumTechnicalDetails(album: Album, songs: List<Song>): AlbumTechnicalDetails {
    albumDetailsCache.get(album.uniqueKey)?.let { return it }

    var totalBytes = 0L
    val distinctDiscs = HashSet<Int>()
    var lyricsCount = 0
    for (s in songs) {
        val f = s.file.toFile()
        if (f.exists()) totalBytes += f.length()
        s.disk?.takeIf { it > 0 }?.let { distinctDiscs.add(it) }
        if (s.lyrics != null) lyricsCount++
    }

    val firstSong = songs.firstOrNull()
    val firstFile = firstSong?.file?.toFile()
    val ext = firstSong?.file?.extension?.trim()?.uppercase(Locale.US)?.takeIf { it.isNotEmpty() }

    var bitDepth: Int? = null
    var sampleRateHz: Int? = null
    var channelCount: Int? = null
    var metaBitrateBps: Long? = null
    var formatLabel: String? = ext
    var coverDimensions: String? = null
    var albumArtist: String? = null
    var genre: String? = null
    var year: String? = album.stats.dateRange?.toString()?.takeIf { it.isNotBlank() }
    var composer: String? = null
    var author: String? = null

    if (firstFile != null && firstFile.exists()) {
        // Fast header parsing for FLAC / WAV
        when (ext) {
            "FLAC" -> readFlacStreamInfo(firstFile)?.let { (b, sr, ch) ->
                bitDepth = b
                sampleRateHz = sr
                channelCount = ch
            }
            "WAV" -> readWavStreamInfo(firstFile)?.let { (b, sr, ch) ->
                bitDepth = b
                sampleRateHz = sr
                channelCount = ch
            }
        }

        // MediaMetadataRetriever for rich tags + embedded cover dimensions + bitrate
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(firstFile.absolutePath)
            albumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                ?.trim()?.takeIf { it.isNotEmpty() }
            genre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
                ?.trim()?.takeIf { it.isNotEmpty() }
            val metaYear = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
                ?.trim()?.takeIf { it.isNotEmpty() && it != "0" }
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)
                    ?.trim()?.takeIf { it.isNotEmpty() }
            if (year.isNullOrBlank() && !metaYear.isNullOrBlank()) {
                year = metaYear
            }
            composer = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COMPOSER)
                ?.trim()?.takeIf { it.isNotEmpty() }
            author = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_AUTHOR)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_WRITER))
                ?.trim()?.takeIf { it.isNotEmpty() }
            metaBitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toLongOrNull()?.takeIf { it > 0L }

            val picBytes = retriever.embeddedPicture
            if (picBytes != null && picBytes.isNotEmpty()) {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(picBytes, 0, picBytes.size, opts)
                if (opts.outWidth > 0 && opts.outHeight > 0) {
                    coverDimensions = "${opts.outWidth} × ${opts.outHeight} px"
                }
            }
        } catch (_: Throwable) {
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }

        // MediaExtractor fallback for sampleRate / channels / bitDepth / MIME format
        if (sampleRateHz == null || channelCount == null || bitDepth == null || formatLabel == null) {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(firstFile.absolutePath)
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                    if (!mime.startsWith("audio/")) continue
                    if (formatLabel == null) {
                        formatLabel = when {
                            "flac" in mime -> "FLAC"
                            "alac" in mime -> "ALAC"
                            "mpeg" in mime -> "MP3"
                            "opus" in mime -> "OPUS"
                            "vorbis" in mime -> "OGG"
                            "mp4a" in mime -> "AAC"
                            "raw" in mime -> "WAV"
                            else -> mime.substringAfter("audio/").uppercase(Locale.US)
                        }
                    }
                    if (sampleRateHz == null && fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        sampleRateHz = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).takeIf { it > 0 }
                    }
                    if (channelCount == null && fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        channelCount = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).takeIf { it > 0 }
                    }
                    if (bitDepth == null && fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        bitDepth = when (fmt.getInteger(MediaFormat.KEY_PCM_ENCODING)) {
                            AudioFormat.ENCODING_PCM_8BIT -> 8
                            AudioFormat.ENCODING_PCM_16BIT -> 16
                            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
                            AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 32
                            else -> null
                        }
                    }
                    break
                }
            } catch (_: Throwable) {
            } finally {
                try {
                    extractor.release()
                } catch (_: Throwable) {
                }
            }
        }
    }

    // Fallback cover dimensions from preview if not embedded
    if (coverDimensions == null && album.cover != null) {
        val parentDir = firstFile?.parentFile
        val coverCandidate = parentDir?.listFiles()?.firstOrNull { f ->
            f.isFile && f.extension.lowercase(Locale.US) in COVER_FILE_EXTENSIONS &&
                f.nameWithoutExtension.lowercase(Locale.US) in COVER_FILE_NAMES
        }
        if (coverCandidate != null) {
            try {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(coverCandidate.absolutePath, opts)
                if (opts.outWidth > 0 && opts.outHeight > 0) {
                    coverDimensions = "${opts.outWidth} × ${opts.outHeight} px"
                }
            } catch (_: Throwable) {
            }
        }
    }

    val totalSeconds = album.stats.totalLength.inWholeSeconds
    val avgBitrateKbps = when {
        totalBytes > 0L && totalSeconds > 0L -> ((totalBytes * 8L) / totalSeconds / 1000L).toInt().takeIf { it > 0 }
        metaBitrateBps != null -> (metaBitrateBps / 1000L).toInt().takeIf { it > 0 }
        else -> null
    }

    val isLossless = formatLabel != null && formatLabel in DIALOG_LOSSLESS_FORMATS
    val isHiRes = isLossless && ((bitDepth ?: 0) >= 24 || (sampleRateHz ?: 0) >= 88200)

    val rawParent = firstSong?.file?.parent?.toString().orEmpty()
    val cleanFolder = rawParent
        .removePrefix("/storage/emulated/0/")
        .removePrefix("/storage/emulated/0")
        .trimStart('/')
        .takeIf { it.isNotEmpty() }

    val details = AlbumTechnicalDetails(
        formatLabel = formatLabel,
        isLossless = isLossless,
        isHiRes = isHiRes,
        bitDepth = bitDepth,
        sampleRateHz = sampleRateHz,
        avgBitrateKbps = avgBitrateKbps,
        channelCount = channelCount,
        totalSizeBytes = totalBytes,
        coverDimensions = coverDimensions,
        albumArtist = albumArtist,
        genre = genre,
        year = year,
        composer = composer,
        author = author,
        folderPath = cleanFolder,
        discCount = distinctDiscs.size.coerceAtLeast(1),
        lyricsTracksCount = lyricsCount,
    )
    albumDetailsCache.put(album.uniqueKey, details)
    return details
}

private fun formatAlbumBytes(bytes: Long): String {
    if (bytes <= 0L) return "—"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.getDefault(), "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.getDefault(), "%.1f MB", mb)
        else -> String.format(Locale.getDefault(), "%.0f KB", kb)
    }
}

private fun formatSampleRate(hz: Int): String {
    return if (hz % 1000 == 0) {
        "${hz / 1000} kHz"
    } else {
        String.format(Locale.getDefault(), "%.1f kHz", hz / 1000.0)
    }
}

private fun formatAlbumTotalDuration(totalSeconds: Long): String {
    val s = totalSeconds.coerceAtLeast(0L)
    val h = s / 3600L
    val m = (s % 3600L) / 60L
    val sec = s % 60L
    return if (h > 0L) {
        "${h}h ${m}m"
    } else {
        "${m}m ${sec}s"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlbumDetailsDialog(
    album: Album,
    songs: List<Song>,
    onDismiss: () -> Unit,
    onPlay: ((shuffle: Boolean) -> Unit)? = null,
) {
    var details by remember(album.uniqueKey) {
        mutableStateOf(albumDetailsCache.get(album.uniqueKey))
    }
    LaunchedEffect(album.uniqueKey, songs) {
        if (details == null) {
            details = withContext(Dispatchers.IO) {
                resolveAlbumTechnicalDetails(album, songs)
            }
        }
    }

    val isLightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val coverTint = album.cover?.colorPalette?.firstOrNull() ?: MaterialTheme.colorScheme.primary
    val goldAccent = if (isLightSurface) Color(0xFF925400) else Color(0xFFFFD54F)
    val goldBg = if (isLightSurface) Color(0xFFFFF2D6) else Color(0xFFFFD54F).copy(alpha = 0.16f)
    val goldBorder = if (isLightSurface) Color(0xFFB45309).copy(alpha = 0.65f) else Color(0xFFFFD54F).copy(alpha = 0.45f)
    val blueAccent = if (isLightSurface) Color(0xFF026AA2) else Color(0xFF38BDF8)
    val blueBg = if (isLightSurface) Color(0xFFE0F2FE) else Color(0xFF38BDF8).copy(alpha = 0.16f)
    val blueBorder = if (isLightSurface) Color(0xFF0284C7).copy(alpha = 0.6f) else Color(0xFF38BDF8).copy(alpha = 0.45f)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 460.dp)
                .heightIn(max = 680.dp),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 16.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header with subtle album-tinted backdrop + close button
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    coverTint.copy(alpha = if (isLightSurface) 0.16f else 0.26f),
                                    Color.Transparent,
                                )
                            )
                        )
                        .padding(top = 14.dp, start = 18.dp, end = 12.dp, bottom = 10.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.album_details_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(Res.string.action_close),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                // Scrollable content
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Cover Hero
                    AlbumCover(
                        cover = album.cover,
                        modifier = Modifier.size(152.dp),
                        shape = RoundedCornerShape(16.dp),
                        elevation = 12.dp,
                        shadowColor = coverTint,
                        physicalBorder = true,
                        fullResolutionSource = songs.firstOrNull(),
                        matchScreenPixels = true,
                    )

                    Spacer(Modifier.height(14.dp))

                    Text(
                        text = album.title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = album.artist.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(Modifier.height(12.dp))

                    // Quick Pill Badges
                    val d = details
                    val quickFormat = d?.formatLabel ?: resolveAlbumFormatLabel(songs)
                    val quickYear = d?.year ?: album.stats.dateRange?.toString()?.takeIf { it.isNotBlank() }
                    val durationText = formatAlbumTotalDuration(album.stats.totalLength.inWholeSeconds)
                    val tracksLabel = stringResource(Res.string.album_details_tracks, songs.size)
                    val discsLabel = if ((d?.discCount ?: 1) > 1) {
                        stringResource(Res.string.album_details_discs, d!!.discCount)
                    } else null

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (quickFormat != null) {
                            val isLosslessFormat = quickFormat in DIALOG_LOSSLESS_FORMATS
                            AlbumDetailPill(
                                text = quickFormat,
                                textColor = if (isLosslessFormat) goldAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                bgColor = if (isLosslessFormat) goldBg else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                borderColor = if (isLosslessFormat) goldBorder else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            )
                        }
                        if (d != null && (d.bitDepth != null || d.sampleRateHz != null)) {
                            val resText = listOfNotNull(
                                d.bitDepth?.let { "${it}-bit" },
                                d.sampleRateHz?.let { formatSampleRate(it) },
                            ).joinToString(" • ")
                            val pillText = if (d.isHiRes) "HI-RES • $resText" else resText
                            AlbumDetailPill(
                                text = pillText,
                                textColor = when {
                                    d.isHiRes -> goldAccent
                                    d.isLossless -> blueAccent
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                bgColor = when {
                                    d.isHiRes -> goldBg
                                    d.isLossless -> blueBg
                                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                },
                                borderColor = when {
                                    d.isHiRes -> goldBorder
                                    d.isLossless -> blueBorder
                                    else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                },
                            )
                        }
                        if (quickYear != null) {
                            AlbumDetailPill(text = quickYear)
                        }
                        if (discsLabel != null) {
                            AlbumDetailPill(text = discsLabel)
                        }
                        AlbumDetailPill(text = tracksLabel)
                        AlbumDetailPill(text = durationText)
                    }

                    Spacer(Modifier.height(16.dp))

                    // Technical Audio Specifications Card
                    if (d == null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.5.dp,
                            )
                        }
                    } else {
                        val resolutionStr = listOfNotNull(
                            d.bitDepth?.let { "${it}-bit" },
                            d.sampleRateHz?.let { formatSampleRate(it) },
                        ).joinToString(" / ").takeIf { it.isNotEmpty() }

                        val channelsStr = when (d.channelCount) {
                            null -> null
                            1 -> stringResource(Res.string.album_details_mono)
                            2 -> stringResource(Res.string.album_details_stereo)
                            else -> stringResource(Res.string.album_details_multichannel, d.channelCount)
                        }

                        val audioRows = buildList {
                            d.formatLabel?.let { fmt ->
                                val tag = if (d.isLossless) "$fmt (Lossless)" else fmt
                                add(stringResource(Res.string.album_details_format) to tag)
                            }
                            resolutionStr?.let { add(stringResource(Res.string.album_details_resolution) to it) }
                            d.avgBitrateKbps?.let { add(stringResource(Res.string.album_details_bitrate) to "$it kbps") }
                            channelsStr?.let { add(stringResource(Res.string.album_details_channels) to it) }
                            if (d.totalSizeBytes > 0L) {
                                add(stringResource(Res.string.album_details_total_size) to formatAlbumBytes(d.totalSizeBytes))
                            }
                            d.coverDimensions?.let { add(stringResource(Res.string.album_details_cover_res) to it) }
                        }

                        if (audioRows.isNotEmpty()) {
                            AlbumDetailsSpecSection(
                                title = stringResource(Res.string.album_details_audio_section),
                                rows = audioRows,
                            )
                            Spacer(Modifier.height(12.dp))
                        }

                        val tagRows = buildList {
                            d.albumArtist?.let { add(stringResource(Res.string.album_details_album_artist) to it) }
                            d.genre?.let { add(stringResource(Res.string.album_details_genre) to it) }
                            d.year?.let { add(stringResource(Res.string.album_details_year) to it) }
                            d.composer?.let { add(stringResource(Res.string.album_details_composer) to it) }
                            d.author?.let { add(stringResource(Res.string.album_details_author) to it) }
                            add(
                                stringResource(Res.string.album_details_lyrics_count) to
                                    stringResource(Res.string.album_details_lyrics_ratio, d.lyricsTracksCount, songs.size)
                            )
                            d.folderPath?.let { add(stringResource(Res.string.album_details_folder) to it) }
                        }

                        if (tagRows.isNotEmpty()) {
                            AlbumDetailsSpecSection(
                                title = stringResource(Res.string.album_details_tags_section),
                                rows = tagRows,
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                }

                // Bottom action buttons (Play / Shuffle)
                if (onPlay != null && songs.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = {
                                onPlay(false)
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f),
                            shape = CircleShape,
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(Res.string.album_details_play))
                        }
                        FilledTonalButton(
                            onClick = {
                                onPlay(true)
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f),
                            shape = CircleShape,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shuffle,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(Res.string.album_details_shuffle))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlbumDetailPill(
    text: String,
    textColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    bgColor: Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .border(0.75.dp, borderColor, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.3.sp,
            ),
            color = textColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun AlbumDetailsSpecSection(
    title: String,
    rows: List<Pair<String, String>>,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(8.dp))
            rows.forEachIndexed { idx, (label, value) ->
                if (idx > 0) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 12.dp),
                    )
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.End,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
    }
}
