package io.github.mmarco94.tambourine.data

import android.content.ContentUris
import android.media.MediaMetadataRetriever
import android.net.Uri
import io.github.mmarco94.tambourine.AppContextHolder
import io.github.mmarco94.tambourine.utils.formatSuspend
import io.github.mmarco94.tambourine.utils.trimToNull
import io.github.mmarco94.tambourine.utils.withoutExtension
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jetbrains.compose.resources.ResourceEnvironment
import java.io.File
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readText
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

data class RawMetadataSong(
    val file: Path,
    override val disk: Int?,
    override val track: Int?,
    override val length: Duration,
    val formattedLength: String,
    val title: String?,
    val album: String?,
    val artist: String?,
    val albumArtist: String?,
    override val date: PartialDate?,
    val cover: Deferred<AlbumCover?>,
    val lyrics: Lyrics?,
) : BaseSong {
    val nnTitle get() = title ?: file.nameWithoutExtension
    val nnAlbum get() = album ?: "Unknown"
    val nnArtist get() = artist ?: "Unknown"
    val nnAlbumArtist get() = albumArtist ?: nnArtist

    companion object {
        private val ALBUM_ART_URI = Uri.parse("content://media/external/audio/albumart")

        suspend fun fromMusicFile(
            file: Path,
            decoder: CoversDecoder,
            env: Deferred<ResourceEnvironment>,
            partialDateParserCache: PartialDateParserCache,
        ): RawMetadataSong {
            return try {
                val f = AudioFileIO.read(file.toFile())
                val tag = f.tag
                val header = f.audioHeader

                val dateStr = tag?.getFirst(FieldKey.YEAR).orEmpty()
                val date = PartialDate.parse(dateStr, partialDateParserCache)?.let { d ->
                    if (d is PartialDate.Date && d.date.dayOfYear == 1) {
                        d.year
                    } else {
                        d
                    }
                }

                val length = header.preciseTrackLength.seconds
                val cover = tag?.firstArtwork?.binaryData?.let { decoder.decode(it) }
                    ?: CompletableDeferred(value = null)
                val formattedLength = length.formatSuspend(env.await())
                RawMetadataSong(
                    file = file,
                    disk = tag?.getFirst(FieldKey.DISC_NO)?.toIntOrNull(),
                    track = tag?.getFirst(FieldKey.TRACK)?.toIntOrNull(),
                    length = length,
                    formattedLength = formattedLength,
                    title = tag?.getFirst(FieldKey.TITLE)?.trimToNull(),
                    album = tag?.getFirst(FieldKey.ALBUM)?.trimToNull(),
                    artist = tag?.getFirst(FieldKey.ARTIST)?.trimToNull(),
                    albumArtist = tag?.getFirst(FieldKey.ALBUM_ARTIST)?.trimToNull(),
                    date = date,
                    cover = cover,
                    lyrics = Lyrics.of(tag?.getFirst(FieldKey.LYRICS)),
                )
            } catch (_: Exception) {
                fromMediaMetadataRetriever(file, null, decoder, env, partialDateParserCache)
            }
        }

        suspend fun fromMediaMetadataRetriever(
            file: Path,
            uri: Uri?,
            decoder: CoversDecoder,
            env: Deferred<ResourceEnvironment>,
            partialDateParserCache: PartialDateParserCache,
        ): RawMetadataSong {
            val retriever = MediaMetadataRetriever()
            try {
                val ctx = AppContextHolder.appContext
                if (uri != null && ctx != null) {
                    retriever.setDataSource(ctx, uri)
                } else {
                    retriever.setDataSource(file.toFile().absolutePath)
                }
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                val length = durationMs.milliseconds
                val dateStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR).orEmpty()
                val date = if (dateStr.isNotEmpty()) {
                    PartialDate.parse(dateStr, partialDateParserCache)
                } else null
                val trackStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                val track = trackStr?.substringBefore('/')?.trim()?.toIntOrNull()
                val diskStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)
                val disk = diskStr?.substringBefore('/')?.trim()?.toIntOrNull()
                val cover = retriever.embeddedPicture?.let { decoder.decode(it) }
                    ?: CompletableDeferred(value = null)
                val formattedLength = length.formatSuspend(env.await())
                return RawMetadataSong(
                    file = file,
                    disk = disk,
                    track = track,
                    length = length,
                    formattedLength = formattedLength,
                    title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trimToNull(),
                    album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trimToNull(),
                    artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trimToNull(),
                    albumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.trimToNull(),
                    date = date,
                    cover = cover,
                    lyrics = null,
                )
            } finally {
                retriever.release()
            }
        }

        suspend fun fromMediaStoreRow(
            filePath: String?,
            mediaId: Long,
            albumId: Long,
            title: String?,
            album: String?,
            artist: String?,
            albumArtist: String?,
            durationMs: Long,
            rawTrack: Int?,
            year: Int?,
            decoder: CoversDecoder,
            env: Deferred<ResourceEnvironment>,
            partialDateParserCache: PartialDateParserCache,
        ): RawMetadataSong {
            val path = if (!filePath.isNullOrBlank()) {
                Path.of(filePath)
            } else {
                Path.of("/mediastore/$mediaId/${title ?: mediaId}")
            }
            val disk = if (rawTrack != null && rawTrack >= 1000) rawTrack / 1000 else null
            val track = if (rawTrack != null) {
                val t = rawTrack % 1000
                if (t > 0) t else null
            } else null

            val date = if (year != null && year > 0) {
                PartialDate.parse(year.toString(), partialDateParserCache)
            } else null

            val length = durationMs.coerceAtLeast(0L).milliseconds
            val formattedLength = length.formatSuspend(env.await())

            val cover: Deferred<AlbumCover?> = if (albumId > 0) {
                val artUri = ContentUris.withAppendedId(ALBUM_ART_URI, albumId)
                decoder.decodeUri(artUri)
            } else {
                CompletableDeferred(null)
            }

            // Try to find external .lrc file or embedded lyrics if local file exists
            val lyrics: Lyrics? = try {
                val lrcFile = File("${path.withoutExtension}.lrc")
                if (lrcFile.exists() && lrcFile.canRead()) {
                    Lyrics.of(lrcFile.readText())
                } else if (path.exists() && path.toFile().canRead()) {
                    val f = AudioFileIO.read(path.toFile())
                    Lyrics.of(f.tag?.getFirst(FieldKey.LYRICS))
                } else null
            } catch (_: Exception) {
                null
            }

            return RawMetadataSong(
                file = path,
                disk = disk,
                track = track,
                length = length,
                formattedLength = formattedLength,
                title = title?.trimToNull()?.takeIf { it != "<unknown>" },
                album = album?.trimToNull()?.takeIf { it != "<unknown>" },
                artist = artist?.trimToNull()?.takeIf { it != "<unknown>" },
                albumArtist = albumArtist?.trimToNull()?.takeIf { it != "<unknown>" },
                date = date,
                cover = cover,
                lyrics = lyrics,
            )
        }
    }
}
