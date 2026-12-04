package io.github.felipepf.semifusa.data

import io.github.felipepf.semifusa.AppContextHolder
import io.github.felipepf.semifusa.BuildConfig
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

private val logger = KotlinLogging.logger {}

data class OnlineLyricsCandidate(
    val id: Long,
    val trackName: String,
    val artistName: String,
    val albumName: String,
    val durationSec: Int,
    val syncedLyrics: String?,
    val plainLyrics: String?,
) {
    val bestRawLyrics: String? get() = syncedLyrics?.takeIf { it.isNotBlank() } ?: plainLyrics?.takeIf { it.isNotBlank() }
    val isSynced: Boolean get() = !syncedLyrics.isNullOrBlank()
}

data class ResolvedSongLyrics(
    val lyrics: Lyrics?,
    val lrclibId: Long?,
    val offsetMs: Int,
    val isFromOnlineCache: Boolean,
)

private data class CachedLyricsRecord(
    val lrclibId: Long?,
    val offsetMs: Int,
    val rawLyrics: String?,
    val isExplicitLink: Boolean,
)

object OnlineLyricsRepository {

    private const val API_BASE = "https://lrclib.net/api"
    private const val USER_AGENT = "Semifusa/${BuildConfig.VERSION_NAME} (Android Music Player)"
    private const val CONNECT_TIMEOUT_MS = 6000
    private const val READ_TIMEOUT_MS = 8000

    private val memoryCache = ConcurrentHashMap<SongKey, CachedLyricsRecord>()
    private val notFoundMemoryCache = ConcurrentHashMap<SongKey, Long>()
    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version

    private val EMPTY_DISK_RECORD = CachedLyricsRecord(
        lrclibId = null,
        offsetMs = 0,
        rawLyrics = null,
        isExplicitLink = false,
    )
    private val HEX_CHARS = "0123456789abcdef".toCharArray()
    private val BRACKET_NOISE_REGEX = Regex("""\s*[\(\[](?:official\s*(?:audio|video|music\s*video|lyric\s*video)|lyric\s*video|lyrics?|audio|hd|hq|4k|remaster(?:ed)?(?:\s*\d{4})?|explicit|clean|bonus\s*track)[\)\]]""", RegexOption.IGNORE_CASE)
    private val LEADING_TRACK_NUM_REGEX = Regex("""^\d{1,3}\s*[-._]\s*""")
    private val FEAT_REGEX = Regex("""\s+(?:feat\.?|ft\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE)

    private fun bumpVersion() {
        _version.value = _version.value + 1L
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        val chars = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            chars[i * 2] = HEX_CHARS[v ushr 4]
            chars[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(chars)
    }

    private fun cacheFileFor(song: Song): File? {
        val dir = AppContextHolder.appContext?.filesDir?.let { File(it, "lyrics_cache") } ?: return null
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return File(dir, "${sha256Hex(song.file.toString())}.lrcmeta")
    }

    private fun readDiskRecord(song: Song): CachedLyricsRecord? {
        memoryCache[song.uniqueKey]?.let { cached ->
            return if (cached === EMPTY_DISK_RECORD) null else cached
        }
        val file = cacheFileFor(song) ?: return null
        if (!file.exists()) {
            memoryCache[song.uniqueKey] = EMPTY_DISK_RECORD
            return null
        }
        return try {
            val content = file.readText(StandardCharsets.UTF_8)
            val sep = content.indexOf("\n---\n")
            if (sep < 0) return null
            val header = content.substring(0, sep)
            val body = content.substring(sep + 5)
            var lrclibId: Long? = null
            var offsetMs = 0
            var explicit = false
            header.lineSequence().forEach { line ->
                when {
                    line.startsWith("LRCLIB_ID:") -> lrclibId = line.removePrefix("LRCLIB_ID:").trim().toLongOrNull()
                    line.startsWith("OFFSET_MS:") -> offsetMs = line.removePrefix("OFFSET_MS:").trim().toIntOrNull() ?: 0
                    line.startsWith("EXPLICIT:") -> explicit = line.removePrefix("EXPLICIT:").trim() == "1"
                }
            }
            val rec = CachedLyricsRecord(
                lrclibId = lrclibId,
                offsetMs = offsetMs,
                rawLyrics = body.takeIf { it.isNotBlank() },
                isExplicitLink = explicit,
            )
            memoryCache[song.uniqueKey] = rec
            rec
        } catch (e: Exception) {
            logger.warn(e) { "Failed to read cached lyrics for ${song.title}" }
            null
        }
    }

    private fun writeDiskRecord(song: Song, record: CachedLyricsRecord) {
        memoryCache[song.uniqueKey] = record
        val file = cacheFileFor(song) ?: return
        try {
            val sb = StringBuilder()
            sb.append("LRCLIB_ID:").append(record.lrclibId?.toString().orEmpty()).append('\n')
            sb.append("OFFSET_MS:").append(record.offsetMs).append('\n')
            sb.append("EXPLICIT:").append(if (record.isExplicitLink) '1' else '0').append('\n')
            sb.append("---\n")
            if (record.rawLyrics != null) {
                sb.append(record.rawLyrics)
            }
            file.writeText(sb.toString(), StandardCharsets.UTF_8)
        } catch (e: Exception) {
            logger.warn(e) { "Failed to write cached lyrics for ${song.title}" }
        }
    }

    fun peekCached(song: Song): ResolvedSongLyrics {
        val record = readDiskRecord(song)
        val offset = record?.offsetMs ?: 0
        val effectiveBase = when {
            record?.rawLyrics != null && (record.isExplicitLink || song.lyrics == null) -> Lyrics.of(record.rawLyrics)
            else -> song.lyrics
        }
        return ResolvedSongLyrics(
            lyrics = effectiveBase?.withOffset(offset),
            lrclibId = record?.lrclibId,
            offsetMs = offset,
            isFromOnlineCache = record?.rawLyrics != null && (record.isExplicitLink || song.lyrics == null),
        )
    }

    suspend fun resolveLyrics(song: Song, allowOnlineFetch: Boolean): ResolvedSongLyrics {
        return withContext(Dispatchers.IO) {
            val record = readDiskRecord(song)
            val offset = record?.offsetMs ?: 0

            if (record?.rawLyrics != null && (record.isExplicitLink || song.lyrics == null)) {
                return@withContext ResolvedSongLyrics(
                    lyrics = Lyrics.of(record.rawLyrics)?.withOffset(offset),
                    lrclibId = record.lrclibId,
                    offsetMs = offset,
                    isFromOnlineCache = true,
                )
            }

            if (song.lyrics != null) {
                return@withContext ResolvedSongLyrics(
                    lyrics = song.lyrics.withOffset(offset),
                    lrclibId = null,
                    offsetMs = offset,
                    isFromOnlineCache = false,
                )
            }

            if (!allowOnlineFetch) {
                return@withContext ResolvedSongLyrics(null, null, offset, false)
            }

            // Avoid re-querying tracks already confirmed absent in this session
            val lastMiss = notFoundMemoryCache[song.uniqueKey]
            if (lastMiss != null && System.currentTimeMillis() - lastMiss < 10 * 60 * 1000L) {
                return@withContext ResolvedSongLyrics(null, null, offset, false)
            }

            val fetched = fetchBestOnlineMatch(song)
            val raw = fetched?.bestRawLyrics
            if (fetched != null && raw != null) {
                notFoundMemoryCache.remove(song.uniqueKey)
                val newRecord = CachedLyricsRecord(
                    lrclibId = fetched.id,
                    offsetMs = offset,
                    rawLyrics = raw,
                    isExplicitLink = false,
                )
                writeDiskRecord(song, newRecord)
                ResolvedSongLyrics(
                    lyrics = Lyrics.of(raw)?.withOffset(offset),
                    lrclibId = fetched.id,
                    offsetMs = offset,
                    isFromOnlineCache = true,
                )
            } else {
                notFoundMemoryCache[song.uniqueKey] = System.currentTimeMillis()
                ResolvedSongLyrics(null, null, offset, false)
            }
        }
    }

    suspend fun linkCandidate(song: Song, candidate: OnlineLyricsCandidate): ResolvedSongLyrics {
        return withContext(Dispatchers.IO) {
            notFoundMemoryCache.remove(song.uniqueKey)
            val raw = candidate.bestRawLyrics
            val newRecord = CachedLyricsRecord(
                lrclibId = candidate.id,
                offsetMs = 0,
                rawLyrics = raw,
                isExplicitLink = true,
            )
            writeDiskRecord(song, newRecord)
            bumpVersion()
            ResolvedSongLyrics(
                lyrics = Lyrics.of(raw),
                lrclibId = candidate.id,
                offsetMs = 0,
                isFromOnlineCache = true,
            )
        }
    }

    suspend fun updateOffset(song: Song, newOffsetMs: Int) {
        withContext(Dispatchers.IO) {
            val existing = readDiskRecord(song)
            val updated = if (existing != null) {
                existing.copy(offsetMs = newOffsetMs)
            } else {
                CachedLyricsRecord(
                    lrclibId = null,
                    offsetMs = newOffsetMs,
                    rawLyrics = null,
                    isExplicitLink = false,
                )
            }
            writeDiskRecord(song, updated)
            bumpVersion()
        }
    }

    suspend fun clearLink(song: Song) {
        withContext(Dispatchers.IO) {
            memoryCache.remove(song.uniqueKey)
            notFoundMemoryCache.remove(song.uniqueKey)
            cacheFileFor(song)?.delete()
            bumpVersion()
        }
    }

    suspend fun searchOnline(queryOrId: String): List<OnlineLyricsCandidate> {
        return withContext(Dispatchers.IO) {
            val trimmed = queryOrId.trim()
            if (trimmed.isEmpty()) return@withContext emptyList()

            if (trimmed.all { it.isDigit() }) {
                val id = trimmed.toLongOrNull()
                if (id != null) {
                    fetchById(id)?.let { return@withContext listOf(it) }
                }
            }

            val encodedQ = URLEncoder.encode(trimmed, "UTF-8")
            fetchSearchList("$API_BASE/search?q=$encodedQ")
        }
    }

    private fun cleanTitle(raw: String): String {
        var s = raw.trim()
        s = LEADING_TRACK_NUM_REGEX.replace(s, "")
        s = BRACKET_NOISE_REGEX.replace(s, "")
        s = FEAT_REGEX.replace(s, "")
        return s.trim().ifEmpty { raw.trim() }
    }

    private fun cleanArtist(raw: String): String {
        val primary = raw.split(',', ';', '&').firstOrNull()?.trim().orEmpty()
        return FEAT_REGEX.replace(primary, "").trim().ifEmpty { raw.trim() }
    }

    private fun fetchBestOnlineMatch(song: Song): OnlineLyricsCandidate? {
        val durationSec = song.length.inWholeSeconds.toInt().coerceAtLeast(1)
        val rawTitle = song.title.trim()
        val rawArtist = song.artist.name.trim()
        val rawAlbum = song.album.title.trim()

        // 1. Exact metadata + duration match via /api/get
        val exact = fetchExact(rawArtist, rawTitle, rawAlbum, durationSec)
        if (exact?.bestRawLyrics != null) {
            return exact
        }

        // 2. Cleaned metadata + duration match via /api/get
        val cleanedTitle = cleanTitle(rawTitle)
        val cleanedArtist = cleanArtist(rawArtist)
        if (cleanedTitle != rawTitle || cleanedArtist != rawArtist) {
            val cleanedExact = fetchExact(cleanedArtist, cleanedTitle, rawAlbum, durationSec)
            if (cleanedExact?.bestRawLyrics != null) {
                return cleanedExact
            }
        }

        // 3. Fallback search via /api/search scored by duration proximity and synced preference
        val encArtist = URLEncoder.encode(cleanedArtist, "UTF-8")
        val encTitle = URLEncoder.encode(cleanedTitle, "UTF-8")
        var candidates = fetchSearchList("$API_BASE/search?track_name=$encTitle&artist_name=$encArtist")
        if (candidates.isEmpty()) {
            val encQ = URLEncoder.encode("$cleanedArtist $cleanedTitle", "UTF-8")
            candidates = fetchSearchList("$API_BASE/search?q=$encQ")
        }

        return candidates
            .asSequence()
            .filter { it.bestRawLyrics != null }
            .mapNotNull { cand ->
                val diff = if (cand.durationSec > 0) abs(cand.durationSec - durationSec) else 10
                if (diff > 30) return@mapNotNull null
                var score = 0
                if (cand.isSynced) score += 100
                score -= diff * 3
                if (cand.albumName.equals(rawAlbum, ignoreCase = true)) score += 15
                if (cand.artistName.equals(cleanedArtist, ignoreCase = true)) score += 10
                cand to score
            }
            .maxByOrNull { it.second }
            ?.first
    }

    private fun fetchExact(
        artist: String,
        track: String,
        album: String,
        durationSec: Int,
    ): OnlineLyricsCandidate? {
        val url = buildString {
            append(API_BASE).append("/get?")
            append("artist_name=").append(URLEncoder.encode(artist, "UTF-8"))
            append("&track_name=").append(URLEncoder.encode(track, "UTF-8"))
            if (album.isNotBlank()) {
                append("&album_name=").append(URLEncoder.encode(album, "UTF-8"))
            }
            if (durationSec > 0) {
                append("&duration=").append(durationSec)
            }
        }
        val body = httpGet(url) ?: return null
        return parseCandidate(JSONObject(body))
    }

    private fun fetchById(id: Long): OnlineLyricsCandidate? {
        val body = httpGet("$API_BASE/get/$id") ?: return null
        return parseCandidate(JSONObject(body))
    }

    private fun fetchSearchList(url: String): List<OnlineLyricsCandidate> {
        val body = httpGet(url) ?: return emptyList()
        return try {
            val arr = JSONArray(body)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    parseCandidate(arr.getJSONObject(i))?.let { add(it) }
                }
            }
        } catch (e: Exception) {
            logger.debug { "Failed parsing LRCLIB search response: ${e.message}" }
            emptyList()
        }
    }

    private fun parseCandidate(obj: JSONObject): OnlineLyricsCandidate? {
        val id = obj.optLong("id", -1L)
        if (id <= 0L) return null
        if (obj.optBoolean("instrumental", false)) return null
        val synced = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
        val plain = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }
        if (synced == null && plain == null) return null
        return OnlineLyricsCandidate(
            id = id,
            trackName = obj.optString("trackName", ""),
            artistName = obj.optString("artistName", ""),
            albumName = obj.optString("albumName", ""),
            durationSec = obj.optDouble("duration", 0.0).toInt(),
            syncedLyrics = synced,
            plainLyrics = plain,
        )
    }

    private fun httpGet(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_OK) {
                conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            } else {
                null
            }
        } catch (e: Exception) {
            logger.debug { "LRCLIB HTTP error for $urlStr: ${e.message}" }
            null
        } finally {
            conn?.disconnect()
        }
    }
}
