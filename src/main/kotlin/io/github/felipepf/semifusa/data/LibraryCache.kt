package io.github.felipepf.semifusa.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import io.github.felipepf.semifusa.AppContextHolder
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.number
import java.io.*
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private val logger = KotlinLogging.logger {}

object LibraryCache {
    private const val CACHE_FILE_NAME = "library_cache_v1.bin"
    private const val MAGIC = 0x54414D42 // "TAMB"
    private const val VERSION = 1

    private fun cacheFile(): File? {
        val ctx = AppContextHolder.appContext ?: return null
        return File(ctx.filesDir, CACHE_FILE_NAME)
    }

    @Synchronized
    fun invalidate() {
        try {
            cacheFile()?.delete()
        } catch (e: Exception) {
            logger.warn(e) { "Failed to delete library cache" }
        }
    }

    @Synchronized
    fun save(library: Library) {
        val file = cacheFile() ?: return
        val tempFile = File(file.parentFile, "$CACHE_FILE_NAME.tmp")
        try {
            DataOutputStream(BufferedOutputStream(FileOutputStream(tempFile), 64 * 1024)).use { out ->
                out.writeInt(MAGIC)
                out.writeInt(VERSION)

                // Collect unique AlbumCovers
                val covers = LinkedHashMap<AlbumCover, Int>()
                for (album in library.albums) {
                    val c = album.cover
                    if (c != null && c !in covers) {
                        covers[c] = covers.size
                    }
                }
                for (song in library.songs) {
                    val c = song.cover
                    if (c != null && c !in covers) {
                        covers[c] = covers.size
                    }
                }

                // 1. Write covers
                out.writeInt(covers.size)
                for (cover in covers.keys) {
                    writeCover(out, cover)
                }

                // 2. Write albums metadata (artistName, title, coverIndex)
                val albumIndexMap = LinkedHashMap<AlbumKey, Int>()
                out.writeInt(library.albums.size)
                for (album in library.albums) {
                    albumIndexMap[album.uniqueKey] = albumIndexMap.size
                    out.writeString(album.artist.name)
                    out.writeString(album.title)
                    out.writeInt(album.cover?.let { covers[it] } ?: -1)
                }

                // 3. Write songs
                out.writeInt(library.songs.size)
                for (song in library.songs) {
                    out.writeString(song.file.toString())
                    out.writeNullableInt(song.disk)
                    out.writeNullableInt(song.track)
                    out.writeString(song.title)
                    out.writeInt(albumIndexMap[song.album.uniqueKey] ?: 0)
                    out.writeInt(song.cover?.let { covers[it] } ?: -1)
                    writeLyrics(out, song.lyrics)
                    out.writeLong(song.length.inWholeMilliseconds)
                    writePartialDate(out, song.date)
                    out.writeString(song.formattedLength)
                }

                // 4. Write playlists
                out.writeInt(library.playlists.size)
                for (playlist in library.playlists) {
                    out.writeString(playlist.name)
                    out.writeString(playlist.file.toString())
                    out.writeInt(playlist.songs.size)
                    for (songKey in playlist.songs) {
                        out.writeString(songKey.file.toString())
                    }
                }
            }
            tempFile.renameTo(file)
            logger.info { "Saved library cache with ${library.songs.size} songs and ${library.albums.size} albums" }
        } catch (e: Exception) {
            logger.warn(e) { "Failed to save library cache" }
            tempFile.delete()
        }
    }

    @Synchronized
    fun load(): Library? {
        val file = cacheFile() ?: return null
        if (!file.exists()) return null
        return try {
            DataInputStream(BufferedInputStream(FileInputStream(file), 64 * 1024)).use { inp ->
                val magic = inp.readInt()
                val version = inp.readInt()
                if (magic != MAGIC || version != VERSION) {
                    return null
                }

                val strBuf = ScratchByteBuffer()

                // 1. Read raw cover blobs sequentially from disk, then decode WebP -> ARGB_8888 in parallel across CPU cores
                val coversCount = inp.readInt()
                val rawCovers = ArrayList<RawCachedCover>(coversCount)
                repeat(coversCount) {
                    rawCovers.add(readRawCover(inp, strBuf))
                }
                val covers = decodeRawCoversParallel(rawCovers)

                // 2. Read raw album headers
                val albumsCount = inp.readInt()
                data class RawAlbumHeader(val artistName: String, val title: String, val cover: AlbumCover?)
                val rawAlbums = ArrayList<RawAlbumHeader>(albumsCount)
                repeat(albumsCount) {
                    val artistName = inp.readString(strBuf)
                    val title = inp.readString(strBuf)
                    val coverIdx = inp.readInt()
                    val cover = if (coverIdx in 0..<covers.size) covers[coverIdx] else null
                    rawAlbums.add(RawAlbumHeader(artistName, title, cover))
                }

                // 3. Read raw songs
                val dateCache = PartialDateParserCache.Cache()
                val songsCount = inp.readInt()
                class RawCachedSong(
                    val file: Path,
                    override val disk: Int?,
                    override val track: Int?,
                    val title: String,
                    val albumIdx: Int,
                    val cover: AlbumCover?,
                    val lyrics: Lyrics?,
                    override val length: Duration,
                    override val date: PartialDate?,
                    val formattedLength: String,
                ) : BaseSong

                val rawSongs = ArrayList<RawCachedSong>(songsCount)
                repeat(songsCount) {
                    val filePath = Paths.get(inp.readString(strBuf))
                    val disk = inp.readNullableInt()
                    val track = inp.readNullableInt()
                    val title = inp.readString(strBuf)
                    val albumIdx = inp.readInt()
                    val coverIdx = inp.readInt()
                    val cover = if (coverIdx in 0..<covers.size) covers[coverIdx] else null
                    val lyrics = readLyrics(inp, strBuf)
                    val length = inp.readLong().milliseconds
                    val date = readPartialDate(inp, dateCache)
                    val formattedLength = inp.readString(strBuf)
                    rawSongs.add(
                        RawCachedSong(
                            file = filePath,
                            disk = disk,
                            track = track,
                            title = title,
                            albumIdx = albumIdx,
                            cover = cover,
                            lyrics = lyrics,
                            length = length,
                            date = date,
                            formattedLength = formattedLength,
                        )
                    )
                }

                // 4. Read playlists
                val playlistsCount = inp.readInt()
                val playlists = ArrayList<Playlist>(playlistsCount)
                repeat(playlistsCount) {
                    val name = inp.readString(strBuf)
                    val pFile = Paths.get(inp.readString(strBuf))
                    val sCount = inp.readInt()
                    val sKeys = ArrayList<SongKey>(sCount)
                    repeat(sCount) {
                        sKeys.add(SongKey(Paths.get(inp.readString(strBuf))))
                    }
                    playlists.add(Playlist(name = name, file = pFile, songs = sKeys))
                }

                // Reconstruct Artists, Albums, and Songs
                val songsByAlbumIdx = rawSongs.groupBy { it.albumIdx }
                val songsByArtistName = rawSongs.groupBy { rawAlbums.getOrNull(it.albumIdx)?.artistName ?: "" }

                val artistsMap = LinkedHashMap<String, Artist>()
                for ((artistName, artistSongs) in songsByArtistName) {
                    artistsMap[artistName] = Artist(artistName, SongCollectionStats.of(artistSongs))
                }
                for (rawAlbum in rawAlbums) {
                    if (rawAlbum.artistName !in artistsMap) {
                        artistsMap[rawAlbum.artistName] = Artist(rawAlbum.artistName, SongCollectionStats.of(emptyList()))
                    }
                }

                val albums = rawAlbums.mapIndexed { idx, rawAlbum ->
                    val artist = artistsMap.getValue(rawAlbum.artistName)
                    val albumSongs = songsByAlbumIdx[idx].orEmpty()
                    Album(
                        title = rawAlbum.title,
                        artist = artist,
                        cover = rawAlbum.cover,
                        stats = SongCollectionStats.of(albumSongs),
                    )
                }

                val songs = rawSongs.mapNotNull { raw ->
                    val album = albums.getOrNull(raw.albumIdx) ?: return@mapNotNull null
                    Song(
                        file = raw.file,
                        disk = raw.disk,
                        track = raw.track,
                        title = raw.title,
                        album = album,
                        cover = raw.cover,
                        lyrics = raw.lyrics,
                        length = raw.length,
                        date = raw.date,
                        formattedLength = raw.formattedLength,
                    )
                }

                logger.info { "Loaded ${songs.size} songs from library cache" }
                Library(
                    songs = songs,
                    albums = albums,
                    artists = artistsMap.values.toList(),
                    playlists = playlists,
                )
            }
        } catch (e: Exception) {
            logger.warn(e) { "Failed to load library cache, will rescan" }
            null
        }
    }

    private fun writeCover(out: DataOutputStream, cover: AlbumCover) {
        when (cover) {
            is AlbumCover.File -> {
                out.writeByte(1)
                out.writeString(cover.file.toString())
            }
            is AlbumCover.UriBacked -> {
                out.writeByte(2)
                out.writeString(cover.uri.toString())
            }
            is AlbumCover.SongBacked -> {
                out.writeByte(3)
            }
        }
        out.writeInt(cover.fullWidth)
        out.writeInt(cover.fullHeight)

        // Palette
        out.writeInt(cover.colorPalette.size)
        for (c in cover.colorPalette) {
            out.writeInt(c.toArgb())
        }

        // Preview image compressed as WEBP
        val bos = ByteArrayOutputStream()
        @Suppress("DEPRECATION")
        cover.previewImage.asAndroidBitmap().compress(Bitmap.CompressFormat.WEBP, 85, bos)
        val imgBytes = bos.toByteArray()
        out.writeInt(imgBytes.size)
        out.write(imgBytes)
    }

    private class ScratchByteBuffer {
        var bytes: ByteArray = ByteArray(256)
        fun ensure(size: Int): ByteArray {
            if (bytes.size < size) {
                bytes = ByteArray(maxOf(size, bytes.size * 2))
            }
            return bytes
        }
    }

    private class RawCachedCover(
        val type: Int,
        val pathOrUri: String,
        val fullWidth: Int,
        val fullHeight: Int,
        val palette: List<Color>,
        val imgBytes: ByteArray,
    )

    private fun readRawCover(inp: DataInputStream, strBuf: ScratchByteBuffer): RawCachedCover {
        val type = inp.readByte().toInt()
        val pathOrUri = when (type) {
            1, 2 -> inp.readString(strBuf)
            else -> ""
        }
        val fullWidth = inp.readInt()
        val fullHeight = inp.readInt()
        val paletteSize = inp.readInt()
        val palette = ArrayList<Color>(paletteSize)
        repeat(paletteSize) {
            palette.add(Color(inp.readInt()))
        }
        val imgBytesSize = inp.readInt()
        val imgBytes = ByteArray(imgBytesSize)
        inp.readFully(imgBytes)
        return RawCachedCover(type, pathOrUri, fullWidth, fullHeight, palette, imgBytes)
    }

    private fun decodeRawCover(raw: RawCachedCover, opts: BitmapFactory.Options): AlbumCover? {
        val bitmap = BitmapFactory.decodeByteArray(raw.imgBytes, 0, raw.imgBytes.size, opts) ?: return null
        val previewImage = bitmap.asImageBitmap()
        return when (raw.type) {
            1 -> AlbumCover.File(
                fullWidth = raw.fullWidth,
                fullHeight = raw.fullHeight,
                file = Paths.get(raw.pathOrUri),
                previewImage = previewImage,
                precomputedPalette = raw.palette.ifEmpty { null },
            )
            2 -> AlbumCover.UriBacked(
                fullWidth = raw.fullWidth,
                fullHeight = raw.fullHeight,
                uri = Uri.parse(raw.pathOrUri),
                previewImage = previewImage,
                precomputedPalette = raw.palette.ifEmpty { null },
            )
            else -> AlbumCover.SongBacked(
                fullWidth = raw.fullWidth,
                fullHeight = raw.fullHeight,
                previewImage = previewImage,
                precomputedPalette = raw.palette.ifEmpty { null },
            )
        }
    }

    private fun decodeRawCoversParallel(rawCovers: List<RawCachedCover>): List<AlbumCover?> {
        val count = rawCovers.size
        if (count == 0) return emptyList()
        if (count <= 2) {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            return rawCovers.map { decodeRawCover(it, opts) }
        }

        val decoded = arrayOfNulls<AlbumCover>(count)
        val nextIndex = AtomicInteger(0)
        val workerCount = Runtime.getRuntime().availableProcessors().coerceIn(2, 8).coerceAtMost(count)
        runBlocking(Dispatchers.Default) {
            val workers = ArrayList<kotlinx.coroutines.Deferred<Unit>>(workerCount)
            repeat(workerCount) {
                workers.add(async(Dispatchers.Default) {
                    val opts = BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    while (true) {
                        val idx = nextIndex.getAndIncrement()
                        if (idx >= count) break
                        decoded[idx] = decodeRawCover(rawCovers[idx], opts)
                    }
                })
            }
            workers.awaitAll()
        }
        return decoded.asList()
    }

    private fun writeLyrics(out: DataOutputStream, lyrics: Lyrics?) {
        when (lyrics) {
            null -> out.writeByte(0)
            is Lyrics.Plain -> {
                out.writeByte(1)
                out.writeString(lyrics.lyrics)
            }
            is Lyrics.Synchronized -> {
                out.writeByte(2)
                out.writeInt(lyrics.lines.size)
                for (line in lyrics.lines) {
                    out.writeLong(line.start.inWholeMilliseconds)
                    out.writeString(line.content)
                }
            }
        }
    }

    private fun readLyrics(inp: DataInputStream, strBuf: ScratchByteBuffer): Lyrics? {
        return when (inp.readByte().toInt()) {
            1 -> Lyrics.Plain(inp.readString(strBuf))
            2 -> {
                val count = inp.readInt()
                val lines = ArrayList<Lyrics.Synchronized.Line>(count)
                repeat(count) {
                    val startMs = inp.readLong().milliseconds
                    val content = inp.readString(strBuf)
                    lines.add(Lyrics.Synchronized.Line(startMs, content))
                }
                Lyrics.Synchronized(lines)
            }
            else -> null
        }
    }

    private fun writePartialDate(out: DataOutputStream, date: PartialDate?) {
        when (date) {
            null -> out.writeByte(0)
            is PartialDate.Year -> {
                out.writeByte(1)
                out.writeInt(date.yearInt)
            }
            is PartialDate.Month -> {
                out.writeByte(2)
                out.writeInt(date.yearInt)
                out.writeInt(date.yearMonth.month.number)
            }
            is PartialDate.Date -> {
                out.writeByte(3)
                out.writeInt(date.yearInt)
                out.writeInt(date.yearMonth.month.number)
                out.writeInt(date.date.day)
            }
        }
    }

    private fun readPartialDate(inp: DataInputStream, cache: PartialDateParserCache.Cache): PartialDate? {
        return when (inp.readByte().toInt()) {
            1 -> cache.year(inp.readInt())
            2 -> cache.month(inp.readInt(), inp.readInt())
            3 -> cache.date(inp.readInt(), inp.readInt(), inp.readInt())
            else -> null
        }
    }

    private fun DataOutputStream.writeString(s: String) {
        val bytes = s.encodeToByteArray()
        writeInt(bytes.size)
        write(bytes)
    }

    private fun DataInputStream.readString(scratch: ScratchByteBuffer): String {
        val size = readInt()
        if (size == 0) return ""
        val buf = scratch.ensure(size)
        readFully(buf, 0, size)
        return buf.decodeToString(0, size)
    }

    private fun DataOutputStream.writeNullableInt(v: Int?) {
        if (v == null) {
            writeBoolean(false)
        } else {
            writeBoolean(true)
            writeInt(v)
        }
    }

    private fun DataInputStream.readNullableInt(): Int? {
        return if (readBoolean()) readInt() else null
    }
}
