package io.github.felipepf.semifusa.data

import androidx.compose.runtime.Immutable
import io.github.felipepf.semifusa.utils.mostCommonOrNull
import io.github.felipepf.semifusa.utils.orNoop
import io.github.felipepf.semifusa.utils.pathSimilarity
import io.github.felipepf.semifusa.utils.withoutExtension
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.Deferred
import net.bjoernpetersen.m3u.model.M3uEntry
import net.bjoernpetersen.m3u.model.MediaPath
import net.bjoernpetersen.m3u.model.MediaUrl
import java.nio.file.Path
import java.text.Normalizer
import kotlin.io.path.name
import kotlin.io.path.nameWithoutExtension
import kotlin.time.Duration

private val logger = KotlinLogging.logger {}

/**
 * Fast allocation-light lowercase + diacritic stripping for search indexing and query tokens.
 * Pure ASCII strings take a fast path without invoking Unicode NFD decomposition.
 */
internal fun normalizeForSearch(input: String): String {
    if (input.isEmpty()) return ""
    var hasNonAscii = false
    var hasUpperAscii = false
    for (i in 0 until input.length) {
        val c = input[i].code
        if (c > 0x7F) {
            hasNonAscii = true
            break
        } else if (c in 0x41..0x5A) {
            hasUpperAscii = true
        }
    }
    if (!hasNonAscii) {
        if (!hasUpperAscii) return input
        val chars = CharArray(input.length)
        for (i in 0 until input.length) {
            val c = input[i].code
            chars[i] = if (c in 0x41..0x5A) (c + 32).toChar() else c.toChar()
        }
        return String(chars)
    }
    val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
    val sb = StringBuilder(decomposed.length)
    for (i in 0 until decomposed.length) {
        val ch = decomposed[i]
        val type = Character.getType(ch).toByte()
        if (type != Character.NON_SPACING_MARK && type != Character.COMBINING_SPACING_MARK) {
            sb.append(ch.lowercaseChar())
        }
    }
    return sb.toString()
}

private val IMAGES_HIGH_PRIORITY = listOf("cover", "folder", "album", "front")
private val IMAGES_LOW_PRIORITY = listOf("back", "disc", "artist")

interface Unique {
    /**
     * A key that is guaranteed to be unique within the library.
     * The key might (and likely will) be the same across different libraries.
     */
    val uniqueKey: Any
}

@Immutable
@JvmInline
value class SongKey(val file: Path)

@Immutable
@JvmInline
value class ArtistKey(private val name: String)

@Immutable
data class AlbumKey(val artist: ArtistKey, val title: String)

@Immutable
@JvmInline
value class PlaylistKey(private val file: Path)

@Immutable
data class Artist(
    val name: String,
    val stats: SongCollectionStats,
) : Unique {
    override val uniqueKey = ArtistKey(name)
}

@Immutable
data class Album(
    val title: String,
    val artist: Artist,
    val cover: AlbumCover?,
    val stats: SongCollectionStats,
) : Unique {
    override val uniqueKey = AlbumKey(artist.uniqueKey, title)
}

@Immutable
data class Playlist(
    val name: String,
    val file: Path,
    val songs: List<SongKey>,
) : Unique {
    val songSet = songs.toSet()
    override val uniqueKey = PlaylistKey(file)
}

@Immutable
data class Song(
    val file: Path,
    override val disk: Int?,
    override val track: Int?,
    val title: String,
    val album: Album,
    val cover: AlbumCover?,
    val lyrics: Lyrics?,
    override val length: Duration,
    override val date: PartialDate?,
    val formattedLength: String,
) : BaseSong, Unique {

    val artist get() = album.artist
    override val uniqueKey: SongKey = SongKey(file)

    private val cachedHashCode: Int by lazy(LazyThreadSafetyMode.PUBLICATION) { super.hashCode() }
    override fun hashCode() = cachedHashCode
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        return other is Song && cachedHashCode == other.cachedHashCode && super.equals(other)
    }

    // Lazily computed search hay-stack (only materialized when user actually searches -> 0 CPU at cold start)
    private val normalizedSearchText: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        "${normalizeForSearch(title)}\n${normalizeForSearch(album.title)}\n${normalizeForSearch(artist.name)}"
    }

    private fun matchesNormalized(normalizedToken: String): Boolean {
        return normalizedSearchText.indexOf(normalizedToken) >= 0
    }

    fun matches(artist: ArtistKey?, album: AlbumKey?, playlist: Playlist?, normalizedQueryTokens: List<String>): Boolean {
        return (artist == null || this.artist.uniqueKey == artist) &&
                (album == null || this.album.uniqueKey == album) &&
                (playlist == null || this.uniqueKey in playlist.songSet) &&
                (normalizedQueryTokens.all { matchesNormalized(it) })
    }
}

@Immutable
data class Library(
    val songs: List<Song>,
    val albums: List<Album>,
    val artists: List<Artist>,
    val playlists: List<Playlist>,
    val songsByAlbum: Map<Album, List<Song>> = songs.groupBy { it.album },
    val songsByArtist: Map<Artist, List<Song>> = songs.groupBy { it.artist },
    val stats: SongCollectionStats = SongCollectionStats.of(songs),
    val songsByKey: Map<SongKey, Song> = songs.associateBy { it.uniqueKey },
) {
    private val cachedHashCode: Int by lazy(LazyThreadSafetyMode.PUBLICATION) { super.hashCode() }

    override fun hashCode(): Int {
        return cachedHashCode
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        return other is Library && other.cachedHashCode == cachedHashCode && super.equals(other)
    }

    fun filter(artist: ArtistKey?, album: AlbumKey?, playlist: PlaylistKey?, query: String): Library {
        if (artist == null && album == null && playlist == null && query.isEmpty()) {
            return this
        }
        val targetPlaylist = if (playlist != null) playlists.singleOrNull { it.uniqueKey == playlist } else null
        val queryFilter = if (query.isEmpty()) {
            emptyList()
        } else {
            query.split(queryStringDelimiters).mapNotNull { token ->
                normalizeForSearch(token).takeIf { it.isNotEmpty() }
            }
        }
        val songs = songs.filter { it.matches(artist, album, targetPlaylist, queryFilter) }
        val songsByAlbum = songs.groupBy { it.album }
        val songsByArtist = songs.groupBy { it.artist }
        return Library(
            songs = songs,
            albums = albums.filter { it in songsByAlbum },
            artists = artists.filter { it in songsByArtist },
            // Note: I'm not filtering playlists so their elements remain consistent even when filtered.
            // As of 2026-04-09, this has no real implication and could be changed if necessary
            playlists = playlists,
            songsByAlbum = songsByAlbum,
            songsByArtist = songsByArtist,
        )
    }

    fun sort(
        artist: Comparator<Artist>?,
        album: Comparator<Album>?,
        song: Comparator<Song>?,
    ): Library {
        val newArtists = artists.sortedWith(artist.orNoop())
        val artistIndices = newArtists.withIndex().associate { it.value to it.index }

        val newAlbums = albums.sortedWith(
            compareBy<Album> { if (artist != null) artistIndices.getValue(it.artist) else 0 }
                .then(album.orNoop())
        )
        val albumIndices = newAlbums.withIndex().associate { it.value to it.index }

        val newSongs = songs.sortedWith(
            compareBy<Song> { if (artist != null) artistIndices.getValue(it.artist) else 0 }
                .thenBy { if (album != null) albumIndices.getValue(it.album) else 0 }
                .then(song.orNoop())
        )

        return Library(
            songs = newSongs,
            albums = newAlbums,
            artists = newArtists,
            playlists = playlists,
            stats = stats,
            songsByKey = songsByKey,
        )
    }

    companion object {
        private val queryStringDelimiters = "\\s+".toRegex()

        private fun buildArtists(metadata: Collection<RawMetadataSong>): Map<String, Artist> {
            return metadata
                .groupBy { it.nnAlbumArtist }
                .mapValues { (artist, songs) ->
                    Artist(artist, SongCollectionStats.of(songs))
                }
        }

        private fun buildAlbums(
            metadata: Collection<RawMetadataSong>,
            artists: Map<String, Artist>,
            coverForSong: Map<Path, AlbumCover?>,
        ): Map<Pair<Artist, String>, Album> {
            return metadata
                .groupBy { artists.getValue(it.nnAlbumArtist) to it.nnAlbum }
                .mapValues { (album, songs) ->
                    val cover = songs.mapNotNull { coverForSong.getValue(it.file) }.mostCommonOrNull()
                    Album(album.second, album.first, cover, SongCollectionStats.of(songs))
                }
        }

        suspend fun from(
            metadata: Map<Path, RawMetadataSong>,
            rawPlaylists: Map<Path, List<M3uEntry>>,
            images: Map<Path, Deferred<AlbumCover?>>,
            lyrics: Map<Path, Lyrics>,
        ): Library {
            val songSet = metadata.values
            val imagesByPath = images.entries.groupBy { it.key.parent }
            val coverForSong = metadata.mapValues { (_, song) ->
                findCover(song, imagesByPath)
            }

            val lyricsByPath = lyrics.entries.groupBy { it.key.withoutExtension.lowercase() }

            val artists = buildArtists(songSet)
            val albums = buildAlbums(songSet, artists, coverForSong)


            val songs = songSet.map { song ->
                val albumArtist = artists.getValue(song.nnAlbumArtist)
                val album = albums.getValue(albumArtist to song.nnAlbum)
                val lyrics = song.lyrics
                    ?: lyricsByPath[song.file.withoutExtension.lowercase()]?.firstOrNull()?.value
                Song(
                    file = song.file,
                    disk = song.disk,
                    track = song.track,
                    title = song.nnTitle,
                    album = album,
                    cover = coverForSong.getValue(song.file),
                    length = song.length,
                    formattedLength = song.formattedLength,
                    date = song.date,
                    lyrics = lyrics,
                )
            }
            val playlists = if (rawPlaylists.isNotEmpty()) {
                val songsByName = songs.groupBy { it.file.name }
                rawPlaylists.map { (file, entries) ->
                    Playlist(
                        name = file.nameWithoutExtension,
                        file = file,
                        songs = entries.mapNotNull { entry ->
                            findBestMatch(entry, songsByName)?.uniqueKey
                        },
                    )
                }.sortedBy { it.name }
            } else emptyList()
            return Library(
                songs = songs,
                albums = albums.values.toList(),
                artists = artists.values.toList(),
                playlists = playlists,
            )
        }

        fun findBestMatch(
            entry: M3uEntry,
            songsByName: Map<String, List<Song>>,
        ): Song? {
            val location = when (val loc = entry.location) {
                is MediaPath -> loc.path
                is MediaUrl -> {
                    logger.debug { "Playlist entry ${entry.location} ignored: only local files are supported, URL given" }
                    return null
                }
            }
            val candidates = songsByName[location.name]
            return if (candidates == null) {
                logger.debug { "Playlist entry ${entry.location} ignored: no songs found that match the name '${location.name}'" }
                null
            } else if (candidates.size == 1) {
                candidates.single()
            } else {
                logger.debug { "Multiple possible matches for playlist entry ${entry.location}: finding best possible song based on path similarity" }
                candidates.maxBy { song ->
                    pathSimilarity(location, song.file)
                }
            }
        }

        suspend fun findCover(
            song: RawMetadataSong,
            imagesByPath: Map<Path, List<Map.Entry<Path, Deferred<AlbumCover?>>>>
        ): AlbumCover? {
            val songCover = song.cover.await()
            if (songCover != null) return songCover

            val candidateImages = imagesByPath[song.file.parent] ?: return null
            val awaited = candidateImages.mapNotNull { (path, cover) ->
                cover.await()?.let { path to it }
            }
            return awaited.maxByOrNull { (path, _) ->
                val highPriorityIdx = IMAGES_HIGH_PRIORITY.indexOf(path.nameWithoutExtension.lowercase())
                if (highPriorityIdx >= 0) {
                    return@maxByOrNull IMAGES_HIGH_PRIORITY.size - highPriorityIdx
                }
                val lowPriorityIdx = IMAGES_LOW_PRIORITY.indexOf(path.nameWithoutExtension.lowercase())
                if (lowPriorityIdx >= 0) {
                    return@maxByOrNull -lowPriorityIdx
                }
                0
            }?.second
        }
    }
}