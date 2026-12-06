@file:Suppress("BlockingMethodInNonBlockingContext")

package io.github.felipepf.semifusa.data

import android.os.Build
import android.provider.MediaStore
import io.github.felipepf.semifusa.AppContextHolder
import io.github.felipepf.semifusa.utils.Preferences
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.transformLatest
import net.bjoernpetersen.m3u.M3uParser
import net.bjoernpetersen.m3u.model.M3uEntry
import org.jetbrains.compose.resources.getSystemResourceEnvironment
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.readText
import kotlin.time.TimeSource

private val logger = KotlinLogging.logger {}

private val PLAYLIST_EXTENSIONS = setOf("m3u", "m3u8")
private val IMAGES_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "bmp", "gif", "tiff")
private val LYRICS_EXTENSIONS = setOf("lrc")
private val AUDIO_EXTENSIONS = setOf("mp3", "flac", "ogg", "opus", "m4a", "aac", "wav", "wma", "alac", "aiff")

class LiveLibrary(
    private val scope: CoroutineScope,
    private val roots: Set<Path>,
) {
    private val creationTime = TimeSource.Monotonic.markNow()
    private val env = scope.async { getSystemResourceEnvironment() }
    private val partialDateParserCache = PartialDateParserCache()

    suspend fun start(flowCollector: FlowCollector<Library>) {
        val cached = LibraryCache.load()
        if (cached != null) {
            logger.info {
                val diff = creationTime.elapsedNow()
                "Loaded cached library with ${cached.songs.size} songs in $diff"
            }
            flowCollector.emit(cached)
            return
        }

        val decoder = CoversDecoder(scope)
        val rawMetadatas = mutableMapOf<Path, RawMetadataSong>()
        val rawPlaylists = mutableMapOf<Path, List<M3uEntry>>()
        val rawImages = mutableMapOf<Path, Deferred<AlbumCover?>>()
        val rawLyrics = mutableMapOf<Path, Lyrics>()

        val scanWholeDevice = Preferences.scanDeviceMusic.get()

        // 1. Scan Android MediaStore: whole device if enabled, or strictly scoped to chosen roots (recursively)
        scanMediaStore(
            decoder = decoder,
            rawMetadatas = rawMetadatas,
            allowedRoots = if (scanWholeDevice) null else roots,
        )

        // 2. Scan custom folders/files in roots recursively (picks up covers, .lrc, .m3u and non-indexed audio)
        for (root in roots) {
            try {
                if (root.exists()) {
                    scanPathRecursive(root, decoder, rawMetadatas, rawPlaylists, rawImages, rawLyrics)
                }
            } catch (e: Exception) {
                logger.warn(e) { "Could not scan path $root" }
            }
        }

        val library = Library.from(rawMetadatas, rawPlaylists, rawImages, rawLyrics)
        if (library.songs.isNotEmpty()) {
            LibraryCache.save(library)
        }
        logger.info {
            val diff = creationTime.elapsedNow()
            "Processed ${rawMetadatas.size} songs, ${rawPlaylists.size} playlists, ${rawImages.size} images, ${rawLyrics.size} lyrics ($diff since beginning)"
        }
        flowCollector.emit(library)
    }

    private fun normalizePathForPrefix(pathStr: String): String {
        val cleaned = pathStr.trim().replace('\\', '/').trimEnd('/')
        return if (cleaned.startsWith("/sdcard/")) {
            "/storage/emulated/0/" + cleaned.removePrefix("/sdcard/")
        } else if (cleaned == "/sdcard") {
            "/storage/emulated/0"
        } else {
            cleaned
        }
    }

    private fun isInsideAllowedRoots(filePath: String?, normalizedRoots: List<String>): Boolean {
        if (filePath.isNullOrBlank() || normalizedRoots.isEmpty()) return false
        val normalizedFile = normalizePathForPrefix(filePath)
        for (root in normalizedRoots) {
            if (normalizedFile == root || normalizedFile.startsWith("$root/")) {
                return true
            }
        }
        return false
    }

    private suspend fun scanMediaStore(
        decoder: CoversDecoder,
        rawMetadatas: MutableMap<Path, RawMetadataSong>,
        allowedRoots: Set<Path>?,
    ) {
        val ctx = AppContextHolder.appContext ?: return
        val normalizedRoots = allowedRoots?.map {
            normalizePathForPrefix(it.toAbsolutePath().normalize().toString())
        }?.filter { it.isNotEmpty() }
        if (normalizedRoots != null && normalizedRoots.isEmpty()) return

        try {
            val baseProjection = mutableListOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DATA,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.TRACK,
                MediaStore.Audio.Media.YEAR,
                MediaStore.Audio.Media.ALBUM_ID,
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                baseProjection.add(MediaStore.Audio.Media.ALBUM_ARTIST)
            }
            val projection = baseProjection.toTypedArray()
            val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} > 1000"
            ctx.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                null
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumArtistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST)
                val durationCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val trackCol = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK)
                val yearCol = cursor.getColumnIndex(MediaStore.Audio.Media.YEAR)
                val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)

                while (cursor.moveToNext()) {
                    val filePath = if (dataCol >= 0) cursor.getString(dataCol) else null
                    if (normalizedRoots != null && !isInsideAllowedRoots(filePath, normalizedRoots)) {
                        continue
                    }
                    val id = cursor.getLong(idCol)
                    val title = if (titleCol >= 0) cursor.getString(titleCol) else null
                    val album = if (albumCol >= 0) cursor.getString(albumCol) else null
                    val artist = if (artistCol >= 0) cursor.getString(artistCol) else null
                    val albumArtist = if (albumArtistCol >= 0) cursor.getString(albumArtistCol) else null
                    val durationMs = if (durationCol >= 0) cursor.getLong(durationCol) else 0L
                    val track = if (trackCol >= 0) cursor.getInt(trackCol) else null
                    val year = if (yearCol >= 0) cursor.getInt(yearCol) else null
                    val albumId = if (albumIdCol >= 0) cursor.getLong(albumIdCol) else 0L

                    val song = RawMetadataSong.fromMediaStoreRow(
                        filePath = filePath,
                        mediaId = id,
                        albumId = albumId,
                        title = title,
                        album = album,
                        artist = artist,
                        albumArtist = albumArtist,
                        durationMs = durationMs,
                        rawTrack = track,
                        year = year,
                        decoder = decoder,
                        env = env,
                        partialDateParserCache = partialDateParserCache,
                    )
                    rawMetadatas[song.file] = song
                }
            }
        } catch (e: SecurityException) {
            logger.warn { "Permission not yet granted to query MediaStore: ${e.message}" }
        } catch (e: Exception) {
            logger.error(e) { "Error scanning MediaStore" }
        }
    }

    private suspend fun scanPathRecursive(
        fileOrFolder: Path,
        decoder: CoversDecoder,
        rawMetadatas: MutableMap<Path, RawMetadataSong>,
        rawPlaylists: MutableMap<Path, List<M3uEntry>>,
        rawImages: MutableMap<Path, Deferred<AlbumCover?>>,
        rawLyrics: MutableMap<Path, Lyrics>,
    ) {
        if (fileOrFolder.isDirectory()) {
            try {
                Files.newDirectoryStream(fileOrFolder).use { stream ->
                    for (child in stream) {
                        scanPathRecursive(child, decoder, rawMetadatas, rawPlaylists, rawImages, rawLyrics)
                    }
                }
            } catch (e: Exception) {
                logger.debug { "Cannot read directory $fileOrFolder: ${e.message}" }
            }
        } else {
            val ext = fileOrFolder.extension.lowercase()
            when {
                ext in PLAYLIST_EXTENSIONS -> {
                    try {
                        rawPlaylists[fileOrFolder] = M3uParser.parse(fileOrFolder)
                    } catch (e: Exception) {
                        logger.debug { "Cannot parse playlist $fileOrFolder: ${e.message}" }
                    }
                }
                ext in IMAGES_EXTENSIONS -> {
                    try {
                        rawImages[fileOrFolder] = decoder.decode(fileOrFolder)
                    } catch (e: Exception) {
                        logger.debug { "Cannot parse image $fileOrFolder: ${e.message}" }
                    }
                }
                ext in LYRICS_EXTENSIONS -> {
                    try {
                        Lyrics.of(fileOrFolder.readText())?.let {
                            rawLyrics[fileOrFolder] = it
                        }
                    } catch (e: Exception) {
                        logger.debug { "Cannot parse lyrics $fileOrFolder: ${e.message}" }
                    }
                }
                ext in AUDIO_EXTENSIONS -> {
                    if (fileOrFolder !in rawMetadatas) {
                        try {
                            rawMetadatas[fileOrFolder] = RawMetadataSong.fromMusicFile(
                                fileOrFolder,
                                decoder,
                                env,
                                partialDateParserCache
                            )
                        } catch (e: Exception) {
                            logger.debug { "Cannot parse song $fileOrFolder: ${e.message}" }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
fun Flow<Set<Path>>.toLibrary(): Flow<Library?> {
    return transformLatest { roots ->
        emit(null)
        withContext(Dispatchers.Default) {
            val liveLibrary = LiveLibrary(this, roots)
            liveLibrary.start(this@transformLatest)
        }
    }
}
