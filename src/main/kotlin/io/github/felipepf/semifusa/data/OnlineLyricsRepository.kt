package io.github.felipepf.semifusa.data

import android.util.Base64
import io.github.felipepf.semifusa.AppContextHolder
import io.github.felipepf.semifusa.BuildConfig
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap
import kotlin.io.path.exists
import kotlin.math.abs

private val logger = KotlinLogging.logger {}

enum class LyricsProvider(val id: String, val displayName: String) {
    EMBEDDED("embedded", "Embedded"),
    LOCAL_LRC("local_lrc", "Local .lrc"),
    LRCLIB("lrclib", "LRCLIB"),
    SIMPMUSIC("simpmusic", "SimpMusic"),
    NETEASE("netease", "NetEase"),
    KUGOU("kugou", "KuGou"),
    LYRICS_OVH("lyrics_ovh", "Lyrics.ovh");

    companion object {
        fun fromId(raw: String?): LyricsProvider? {
            if (raw.isNullOrBlank()) return null
            return entries.firstOrNull { it.id.equals(raw.trim(), ignoreCase = true) }
        }
    }
}

data class OnlineLyricsCandidate(
    val id: Long,
    val trackName: String,
    val artistName: String,
    val albumName: String,
    val durationSec: Int,
    val syncedLyrics: String?,
    val plainLyrics: String?,
    val provider: LyricsProvider = LyricsProvider.LRCLIB,
) {
    val uniqueKey: String
        get() = "${provider.id}:$id:${trackName.hashCode()}:${artistName.hashCode()}"
    val bestRawLyrics: String?
        get() = syncedLyrics?.takeIf { it.isNotBlank() } ?: plainLyrics?.takeIf { it.isNotBlank() }
    val isSynced: Boolean
        get() = !syncedLyrics.isNullOrBlank()
}

data class ResolvedSongLyrics(
    val lyrics: Lyrics?,
    val lrclibId: Long?,
    val offsetMs: Int,
    val isFromOnlineCache: Boolean,
    val provider: LyricsProvider? = null,
)

private data class CachedLyricsRecord(
    val lrclibId: Long?,
    val offsetMs: Int,
    val rawLyrics: String?,
    val isExplicitLink: Boolean,
    val provider: LyricsProvider? = null,
)

object OnlineLyricsRepository {

    private const val LRCLIB_API_BASE = "https://lrclib.net/api"
    private const val SIMPMUSIC_API_BASE = "https://api-lyrics.simpmusic.org/v1"
    private const val NETEASE_API_BASE = "https://music.163.com/api"
    private const val KUGOU_API_BASE = "https://lyrics.kugou.com"
    private const val LYRICS_OVH_API_BASE = "https://api.lyrics.ovh/v1"

    private const val USER_AGENT = "Semifusa/${BuildConfig.VERSION_NAME} (Android Music Player)"
    private const val CONNECT_TIMEOUT_MS = 4500
    private const val READ_TIMEOUT_MS = 6000
    private const val MAX_LOCAL_LRC_BYTES = 512L * 1024L

    private val memoryCache = ConcurrentHashMap<SongKey, CachedLyricsRecord>()
    private val notFoundMemoryCache = ConcurrentHashMap<SongKey, Long>()
    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version

    private val EMPTY_DISK_RECORD = CachedLyricsRecord(
        lrclibId = null,
        offsetMs = 0,
        rawLyrics = null,
        isExplicitLink = false,
        provider = null,
    )
    private val HEX_CHARS = "0123456789abcdef".toCharArray()
    private val BRACKET_NOISE_REGEX = Regex(
        """\s*[\(\[](?:official\s*(?:audio|video|music\s*video|lyric\s*video)|lyric\s*video|lyrics?|audio|hd|hq|4k|remaster(?:ed)?(?:\s*\d{4})?|explicit|clean|bonus\s*track)[\)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val LEADING_TRACK_NUM_REGEX = Regex("""^\d{1,3}\s*[-._]\s*""")
    private val FEAT_REGEX = Regex("""\s+(?:feat\.?|ft\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE)
    private val COMBINING_DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{N}]+""")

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

    private fun readLocalSidecarLrc(song: Song): String? {
        return try {
            val pathStr = song.file.toString()
            if (pathStr.startsWith("/mediastore/") || !song.file.exists()) return null
            val audioFile = song.file.toFile()
            val parent = audioFile.parentFile ?: return null
            val stem = audioFile.nameWithoutExtension
            if (stem.isBlank()) return null
            val lrcFile = File(parent, "$stem.lrc").takeIf { it.isFile }
                ?: File(parent, "$stem.LRC").takeIf { it.isFile }
                ?: return null
            if (lrcFile.length() !in 1..MAX_LOCAL_LRC_BYTES) return null
            lrcFile.readText(StandardCharsets.UTF_8).takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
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
            var provider: LyricsProvider? = null
            header.lineSequence().forEach { line ->
                when {
                    line.startsWith("LRCLIB_ID:") -> lrclibId = line.removePrefix("LRCLIB_ID:").trim().toLongOrNull()
                    line.startsWith("OFFSET_MS:") -> offsetMs = line.removePrefix("OFFSET_MS:").trim().toIntOrNull() ?: 0
                    line.startsWith("EXPLICIT:") -> explicit = line.removePrefix("EXPLICIT:").trim() == "1"
                    line.startsWith("PROVIDER:") -> provider = LyricsProvider.fromId(line.removePrefix("PROVIDER:"))
                }
            }
            val rawBody = body.takeIf { it.isNotBlank() }
            val resolvedProvider = provider ?: if (rawBody != null) LyricsProvider.LRCLIB else null
            val rec = CachedLyricsRecord(
                lrclibId = lrclibId,
                offsetMs = offsetMs,
                rawLyrics = rawBody,
                isExplicitLink = explicit,
                provider = resolvedProvider,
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
            sb.append("PROVIDER:").append(record.provider?.id.orEmpty()).append('\n')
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
        // Strictly memory-only lookup so UI composition / Main Thread never touches SHA-256 or disk I/O
        val cached = memoryCache[song.uniqueKey]
        val record = if (cached != null && cached !== EMPTY_DISK_RECORD) cached else null
        val offset = record?.offsetMs ?: 0
        val useCache = record?.rawLyrics != null && (record.isExplicitLink || song.lyrics == null)
        val effectiveBase = if (useCache) Lyrics.of(record?.rawLyrics) else song.lyrics
        val provider = when {
            useCache -> record?.provider ?: LyricsProvider.LRCLIB
            song.lyrics != null -> LyricsProvider.EMBEDDED
            else -> null
        }
        return ResolvedSongLyrics(
            lyrics = effectiveBase?.withOffset(offset),
            lrclibId = record?.lrclibId,
            offsetMs = offset,
            isFromOnlineCache = useCache,
            provider = provider,
        )
    }

    suspend fun resolveLyrics(song: Song, allowOnlineFetch: Boolean): ResolvedSongLyrics {
        return withContext(Dispatchers.IO) {
            val record = readDiskRecord(song)
            val offset = record?.offsetMs ?: 0

            // 1. Explicitly linked lyrics (user chose manually) always take precedence
            if (record?.rawLyrics != null && record.isExplicitLink) {
                return@withContext ResolvedSongLyrics(
                    lyrics = Lyrics.of(record.rawLyrics)?.withOffset(offset),
                    lrclibId = record.lrclibId,
                    offsetMs = offset,
                    isFromOnlineCache = true,
                    provider = record.provider ?: LyricsProvider.LRCLIB,
                )
            }

            // 2. Embedded synced lyrics in audio tags
            if (song.lyrics is Lyrics.Synchronized) {
                return@withContext ResolvedSongLyrics(
                    lyrics = song.lyrics.withOffset(offset),
                    lrclibId = null,
                    offsetMs = offset,
                    isFromOnlineCache = false,
                    provider = LyricsProvider.EMBEDDED,
                )
            }

            // 3. Local sidecar .lrc file next to the audio file
            val sidecarRaw = readLocalSidecarLrc(song)
            if (sidecarRaw != null) {
                val parsedSidecar = Lyrics.of(sidecarRaw)
                if (parsedSidecar != null && (parsedSidecar is Lyrics.Synchronized || song.lyrics == null)) {
                    return@withContext ResolvedSongLyrics(
                        lyrics = parsedSidecar.withOffset(offset),
                        lrclibId = null,
                        offsetMs = offset,
                        isFromOnlineCache = false,
                        provider = LyricsProvider.LOCAL_LRC,
                    )
                }
            }

            // 4. Cached online lyrics (prefer cached synced over embedded plain)
            if (record?.rawLyrics != null) {
                val cachedLyrics = Lyrics.of(record.rawLyrics)
                if (cachedLyrics != null && (cachedLyrics is Lyrics.Synchronized || song.lyrics == null)) {
                    return@withContext ResolvedSongLyrics(
                        lyrics = cachedLyrics.withOffset(offset),
                        lrclibId = record.lrclibId,
                        offsetMs = offset,
                        isFromOnlineCache = true,
                        provider = record.provider ?: LyricsProvider.LRCLIB,
                    )
                }
            }

            // 5. Embedded plain lyrics if offline or online fetch disabled
            if (song.lyrics != null && !allowOnlineFetch) {
                return@withContext ResolvedSongLyrics(
                    lyrics = song.lyrics.withOffset(offset),
                    lrclibId = null,
                    offsetMs = offset,
                    isFromOnlineCache = false,
                    provider = LyricsProvider.EMBEDDED,
                )
            }

            if (!allowOnlineFetch) {
                return@withContext ResolvedSongLyrics(null, null, offset, false, null)
            }

            // Avoid re-querying tracks already confirmed absent in this session
            val lastMiss = notFoundMemoryCache[song.uniqueKey]
            if (lastMiss != null && System.currentTimeMillis() - lastMiss < 10 * 60 * 1000L) {
                return@withContext if (song.lyrics != null) {
                    ResolvedSongLyrics(song.lyrics.withOffset(offset), null, offset, false, LyricsProvider.EMBEDDED)
                } else {
                    ResolvedSongLyrics(null, null, offset, false, null)
                }
            }

            // 6. Multi-provider automatic online fallback chain (always prefers synced lyrics)
            val fetched = fetchBestOnlineMatch(song, requireSyncedOnly = song.lyrics != null)
            val raw = fetched?.bestRawLyrics
            if (fetched != null && raw != null) {
                notFoundMemoryCache.remove(song.uniqueKey)
                val newRecord = CachedLyricsRecord(
                    lrclibId = fetched.id.takeIf { fetched.provider == LyricsProvider.LRCLIB && it > 0L },
                    offsetMs = offset,
                    rawLyrics = raw,
                    isExplicitLink = false,
                    provider = fetched.provider,
                )
                writeDiskRecord(song, newRecord)
                ResolvedSongLyrics(
                    lyrics = Lyrics.of(raw)?.withOffset(offset),
                    lrclibId = newRecord.lrclibId,
                    offsetMs = offset,
                    isFromOnlineCache = true,
                    provider = fetched.provider,
                )
            } else if (song.lyrics != null) {
                notFoundMemoryCache[song.uniqueKey] = System.currentTimeMillis()
                ResolvedSongLyrics(
                    lyrics = song.lyrics.withOffset(offset),
                    lrclibId = null,
                    offsetMs = offset,
                    isFromOnlineCache = false,
                    provider = LyricsProvider.EMBEDDED,
                )
            } else {
                notFoundMemoryCache[song.uniqueKey] = System.currentTimeMillis()
                ResolvedSongLyrics(null, null, offset, false, null)
            }
        }
    }

    suspend fun linkCandidate(song: Song, candidate: OnlineLyricsCandidate): ResolvedSongLyrics {
        return withContext(Dispatchers.IO) {
            notFoundMemoryCache.remove(song.uniqueKey)
            val raw = candidate.bestRawLyrics
            val lrcId = candidate.id.takeIf { candidate.provider == LyricsProvider.LRCLIB && it > 0L }
            val newRecord = CachedLyricsRecord(
                lrclibId = lrcId,
                offsetMs = 0,
                rawLyrics = raw,
                isExplicitLink = true,
                provider = candidate.provider,
            )
            writeDiskRecord(song, newRecord)
            bumpVersion()
            ResolvedSongLyrics(
                lyrics = Lyrics.of(raw),
                lrclibId = lrcId,
                offsetMs = 0,
                isFromOnlineCache = true,
                provider = candidate.provider,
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
                    provider = null,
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
                    fetchLrcLibById(id)?.let { return@withContext listOf(it) }
                }
            }

            // Query free/open-source providers in parallel so manual search is fast and comprehensive
            coroutineScope {
                val lrclibDeferred = async {
                    val encodedQ = URLEncoder.encode(trimmed, "UTF-8")
                    fetchLrcLibSearchList("$LRCLIB_API_BASE/search?q=$encodedQ")
                }
                val simpMusicDeferred = async {
                    searchSimpMusic(trimmed)
                }
                val netEaseDeferred = async {
                    searchNetEaseWithLyrics(trimmed, limit = 3)
                }
                val kugouDeferred = async {
                    searchKuGouWithLyrics(trimmed, durationMs = 0, limit = 3)
                }

                val combined = buildList {
                    addAll(lrclibDeferred.await())
                    addAll(simpMusicDeferred.await())
                    addAll(netEaseDeferred.await())
                    addAll(kugouDeferred.await())
                }

                val providerOrder = mapOf(
                    LyricsProvider.LRCLIB to 0,
                    LyricsProvider.SIMPMUSIC to 1,
                    LyricsProvider.NETEASE to 2,
                    LyricsProvider.KUGOU to 3,
                    LyricsProvider.LYRICS_OVH to 4,
                )

                combined
                    .distinctBy { it.uniqueKey }
                    .sortedWith(
                        compareByDescending<OnlineLyricsCandidate> { it.isSynced }
                            .thenBy { providerOrder[it.provider] ?: 99 }
                    )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Automatic multi-provider fallback chain (synced lyrics always preferred)
    // -------------------------------------------------------------------------

    private fun fetchBestOnlineMatch(song: Song, requireSyncedOnly: Boolean = false): OnlineLyricsCandidate? {
        val durationSec = song.length.inWholeSeconds.toInt().coerceAtLeast(1)
        val rawTitle = song.title.trim()
        val rawArtist = song.artist.name.trim()
        val rawAlbum = song.album.title.trim()
        val cleanedTitle = cleanTitle(rawTitle)
        val cleanedArtist = cleanArtist(rawArtist)

        var bestPlainFallback: OnlineLyricsCandidate? = null

        fun acceptOrKeepFallback(candidate: OnlineLyricsCandidate?): OnlineLyricsCandidate? {
            if (candidate == null || candidate.bestRawLyrics == null) return null
            if (candidate.isSynced) return candidate
            if (!requireSyncedOnly && bestPlainFallback == null) {
                bestPlainFallback = candidate
            }
            return null
        }

        // 1. LRCLIB (open-source primary)
        acceptOrKeepFallback(
            fetchFromLrcLib(rawArtist, rawTitle, rawAlbum, cleanedArtist, cleanedTitle, durationSec)
        )?.let { return it }

        // 2. SimpMusic Lyrics API (open-source community)
        acceptOrKeepFallback(
            fetchBestFromSimpMusic(cleanedArtist, cleanedTitle, rawAlbum, durationSec)
        )?.let { return it }

        // 3. NetEase Cloud Music (free, no API key, huge synced catalog)
        acceptOrKeepFallback(
            fetchBestFromNetEase(cleanedArtist, cleanedTitle, rawAlbum, durationSec)
        )?.let { return it }

        // 4. KuGou (free, no API key, strong synced LRC catalog)
        acceptOrKeepFallback(
            fetchBestFromKuGou(cleanedArtist, cleanedTitle, durationSec)
        )?.let { return it }

        // 5. Lyrics.ovh (open-source plain text last resort, only if no plain fallback yet)
        if (!requireSyncedOnly && bestPlainFallback == null) {
            fetchFromLyricsOvh(cleanedArtist, cleanedTitle)?.let { bestPlainFallback = it }
        }

        return if (requireSyncedOnly) null else bestPlainFallback
    }

    // -------------------------------------------------------------------------
    // Normalization & matching helpers
    // -------------------------------------------------------------------------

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

    private fun normalizeForMatch(raw: String): String {
        val decomposed = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFD)
        val noDiacritics = COMBINING_DIACRITICS_REGEX.replace(decomposed, "")
        return NON_ALNUM_REGEX.replace(noDiacritics, " ").trim()
    }

    private fun textMatchScore(candidate: String, target: String): Int {
        val c = normalizeForMatch(candidate)
        val t = normalizeForMatch(target)
        if (c.isEmpty() || t.isEmpty()) return 0
        if (c == t) return 40
        if (c.contains(t) || t.contains(c)) return 24
        val cTokens = c.split(' ').filter { it.length >= 2 }.toSet()
        val tTokens = t.split(' ').filter { it.length >= 2 }.toSet()
        if (cTokens.isEmpty() || tTokens.isEmpty()) return 0
        val overlap = cTokens.intersect(tTokens).size
        return (overlap * 20) / maxOf(cTokens.size, tTokens.size)
    }

    private fun extractUsableSyncedLrc(raw: String?): String? {
        val text = raw?.trim()?.takeIf { it.isNotBlank() && it != "null" } ?: return null
        if (text.contains("纯音乐") && text.lines().size <= 4) return null
        val parsed = Lyrics.of(text)
        return if (parsed is Lyrics.Synchronized && parsed.lines.size >= 2) text else null
    }

    private fun extractUsablePlainLyrics(raw: String?): String? {
        val text = raw?.trim()?.takeIf { it.isNotBlank() && it != "null" } ?: return null
        if (text.contains("纯音乐") && text.lines().size <= 4) return null
        return text
    }

    // -------------------------------------------------------------------------
    // Provider 1: LRCLIB (https://lrclib.net)
    // -------------------------------------------------------------------------

    private fun fetchFromLrcLib(
        rawArtist: String,
        rawTitle: String,
        rawAlbum: String,
        cleanedArtist: String,
        cleanedTitle: String,
        durationSec: Int,
    ): OnlineLyricsCandidate? {
        var bestPlain: OnlineLyricsCandidate? = null

        val exact = fetchLrcLibExact(rawArtist, rawTitle, rawAlbum, durationSec)
        if (exact?.isSynced == true) return exact
        if (exact?.bestRawLyrics != null) bestPlain = exact

        if (cleanedTitle != rawTitle || cleanedArtist != rawArtist) {
            val cleanedExact = fetchLrcLibExact(cleanedArtist, cleanedTitle, rawAlbum, durationSec)
            if (cleanedExact?.isSynced == true) return cleanedExact
            if (cleanedExact?.bestRawLyrics != null && bestPlain == null) bestPlain = cleanedExact
        }

        val encArtist = URLEncoder.encode(cleanedArtist, "UTF-8")
        val encTitle = URLEncoder.encode(cleanedTitle, "UTF-8")
        var candidates = fetchLrcLibSearchList("$LRCLIB_API_BASE/search?track_name=$encTitle&artist_name=$encArtist")
        if (candidates.isEmpty()) {
            val encQ = URLEncoder.encode("$cleanedArtist $cleanedTitle", "UTF-8")
            candidates = fetchLrcLibSearchList("$LRCLIB_API_BASE/search?q=$encQ")
        }

        val bestSearch = candidates
            .asSequence()
            .filter { it.bestRawLyrics != null }
            .mapNotNull { cand ->
                val diff = if (cand.durationSec > 0) abs(cand.durationSec - durationSec) else 10
                if (diff > 30) return@mapNotNull null
                var score = 0
                if (cand.isSynced) score += 120
                score -= diff * 3
                score += textMatchScore(cand.trackName, cleanedTitle)
                score += textMatchScore(cand.artistName, cleanedArtist)
                if (cand.albumName.equals(rawAlbum, ignoreCase = true)) score += 15
                cand to score
            }
            .maxByOrNull { it.second }
            ?.first

        return when {
            bestSearch?.isSynced == true -> bestSearch
            bestPlain != null -> bestPlain
            else -> bestSearch
        }
    }

    private fun fetchLrcLibExact(
        artist: String,
        track: String,
        album: String,
        durationSec: Int,
    ): OnlineLyricsCandidate? {
        val url = buildString {
            append(LRCLIB_API_BASE).append("/get?")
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
        return try {
            parseLrcLibCandidate(JSONObject(body))
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchLrcLibById(id: Long): OnlineLyricsCandidate? {
        val body = httpGet("$LRCLIB_API_BASE/get/$id") ?: return null
        return try {
            parseLrcLibCandidate(JSONObject(body))
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchLrcLibSearchList(url: String): List<OnlineLyricsCandidate> {
        val body = httpGet(url) ?: return emptyList()
        return try {
            val arr = JSONArray(body)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    parseLrcLibCandidate(arr.getJSONObject(i))?.let { add(it) }
                }
            }
        } catch (e: Exception) {
            logger.debug { "Failed parsing LRCLIB search response: ${e.message}" }
            emptyList()
        }
    }

    private fun parseLrcLibCandidate(obj: JSONObject): OnlineLyricsCandidate? {
        val id = obj.optLong("id", -1L)
        if (id <= 0L) return null
        if (obj.optBoolean("instrumental", false)) return null
        val synced = extractUsableSyncedLrc(obj.optString("syncedLyrics", ""))
        val plain = extractUsablePlainLyrics(obj.optString("plainLyrics", ""))
        if (synced == null && plain == null) return null
        return OnlineLyricsCandidate(
            id = id,
            trackName = obj.optString("trackName", ""),
            artistName = obj.optString("artistName", ""),
            albumName = obj.optString("albumName", ""),
            durationSec = obj.optDouble("duration", 0.0).toInt(),
            syncedLyrics = synced,
            plainLyrics = plain,
            provider = LyricsProvider.LRCLIB,
        )
    }

    // -------------------------------------------------------------------------
    // Provider 2: SimpMusic Lyrics (https://api-lyrics.simpmusic.org)
    // -------------------------------------------------------------------------

    private fun searchSimpMusic(query: String): List<OnlineLyricsCandidate> {
        val encQ = URLEncoder.encode(query, "UTF-8")
        val body = httpGet("$SIMPMUSIC_API_BASE/search?q=$encQ") ?: return emptyList()
        return try {
            val root = JSONObject(body)
            val data = root.optJSONArray("data") ?: return emptyList()
            buildList(data.length()) {
                for (i in 0 until data.length()) {
                    val item = data.optJSONObject(i) ?: continue
                    parseSimpMusicCandidate(item, i)?.let { add(it) }
                }
            }
        } catch (e: Exception) {
            logger.debug { "Failed parsing SimpMusic lyrics response: ${e.message}" }
            emptyList()
        }
    }

    private fun fetchBestFromSimpMusic(
        cleanedArtist: String,
        cleanedTitle: String,
        rawAlbum: String,
        durationSec: Int,
    ): OnlineLyricsCandidate? {
        val candidates = searchSimpMusic("$cleanedArtist $cleanedTitle")
        if (candidates.isEmpty()) return null
        return candidates
            .asSequence()
            .filter { it.bestRawLyrics != null }
            .mapNotNull { cand ->
                val diff = if (cand.durationSec > 0) abs(cand.durationSec - durationSec) else 10
                if (diff > 25) return@mapNotNull null
                val titleScore = textMatchScore(cand.trackName, cleanedTitle)
                val artistScore = textMatchScore(cand.artistName, cleanedArtist)
                if (titleScore < 15) return@mapNotNull null
                var score = titleScore + artistScore - diff * 3
                if (cand.isSynced) score += 120
                if (cand.albumName.equals(rawAlbum, ignoreCase = true)) score += 10
                cand to score
            }
            .maxByOrNull { it.second }
            ?.first
    }

    private fun parseSimpMusicCandidate(obj: JSONObject, index: Int): OnlineLyricsCandidate? {
        val rawSynced = obj.optString("syncedLyrics", "").ifBlank { obj.optString("richSyncLyrics", "") }
        val synced = extractUsableSyncedLrc(rawSynced)
        val plain = extractUsablePlainLyrics(obj.optString("plainLyrics", ""))
        if (synced == null && plain == null) return null

        val trackName = obj.optString("songTitle", "").ifBlank { obj.optString("title", "") }
        val artistName = obj.optString("artistName", "").ifBlank { obj.optString("artist", "") }
        val albumName = obj.optString("albumName", "").ifBlank { obj.optString("album", "") }
        if (trackName.isBlank()) return null

        val durationRaw = obj.optInt("durationSeconds", 0).let {
            if (it > 0) it else obj.optInt("duration", 0)
        }
        val durationSec = if (durationRaw > 10_000) durationRaw / 1000 else durationRaw
        val rawId = obj.optString("id", "").ifBlank { obj.optString("videoId", "") }
        val numericId = rawId.toLongOrNull() ?: (rawId.hashCode().toLong() and 0x7FFFFFFFL).let {
            if (it == 0L) (index + 1).toLong() else it
        }

        return OnlineLyricsCandidate(
            id = numericId,
            trackName = trackName,
            artistName = artistName,
            albumName = albumName,
            durationSec = durationSec,
            syncedLyrics = synced,
            plainLyrics = plain,
            provider = LyricsProvider.SIMPMUSIC,
        )
    }

    // -------------------------------------------------------------------------
    // Provider 3: NetEase Cloud Music (https://music.163.com)
    // -------------------------------------------------------------------------

    private data class NetEaseTrackStub(
        val id: Long,
        val trackName: String,
        val artistName: String,
        val albumName: String,
        val durationSec: Int,
    )

    private fun searchNetEaseTracks(query: String, limit: Int): List<NetEaseTrackStub> {
        val encQ = URLEncoder.encode(query, "UTF-8")
        val body = httpGet(
            "$NETEASE_API_BASE/search/get/web?s=$encQ&type=1&limit=$limit",
            extraHeaders = mapOf("Referer" to "https://music.163.com/"),
        ) ?: return emptyList()

        return try {
            val songs = JSONObject(body)
                .optJSONObject("result")
                ?.optJSONArray("songs")
                ?: return emptyList()
            buildList(songs.length()) {
                for (i in 0 until songs.length()) {
                    val s = songs.optJSONObject(i) ?: continue
                    val id = s.optLong("id", -1L)
                    if (id <= 0L) continue
                    val name = s.optString("name", "").trim()
                    if (name.isEmpty()) continue
                    val artistsArr = s.optJSONArray("artists")
                    val artist = if (artistsArr != null && artistsArr.length() > 0) {
                        artistsArr.optJSONObject(0)?.optString("name", "").orEmpty()
                    } else ""
                    val album = s.optJSONObject("album")?.optString("name", "").orEmpty()
                    val durMs = s.optLong("duration", 0L)
                    add(
                        NetEaseTrackStub(
                            id = id,
                            trackName = name,
                            artistName = artist,
                            albumName = album,
                            durationSec = (durMs / 1000L).toInt(),
                        )
                    )
                }
            }
        } catch (e: Exception) {
            logger.debug { "Failed parsing NetEase search response: ${e.message}" }
            emptyList()
        }
    }

    private fun fetchNetEaseLyricsForTrack(stub: NetEaseTrackStub): OnlineLyricsCandidate? {
        val body = httpGet(
            "$NETEASE_API_BASE/song/lyric?id=${stub.id}&lv=1&tv=-1",
            extraHeaders = mapOf("Referer" to "https://music.163.com/"),
        ) ?: return null
        return try {
            val lrcText = JSONObject(body)
                .optJSONObject("lrc")
                ?.optString("lyric", "")
                .orEmpty()
            val synced = extractUsableSyncedLrc(lrcText)
            val plain = if (synced == null) extractUsablePlainLyrics(lrcText) else null
            if (synced == null && plain == null) return null
            OnlineLyricsCandidate(
                id = stub.id,
                trackName = stub.trackName,
                artistName = stub.artistName,
                albumName = stub.albumName,
                durationSec = stub.durationSec,
                syncedLyrics = synced,
                plainLyrics = plain,
                provider = LyricsProvider.NETEASE,
            )
        } catch (e: Exception) {
            logger.debug { "Failed parsing NetEase lyric response: ${e.message}" }
            null
        }
    }

    private fun fetchBestFromNetEase(
        cleanedArtist: String,
        cleanedTitle: String,
        rawAlbum: String,
        durationSec: Int,
    ): OnlineLyricsCandidate? {
        val stubs = searchNetEaseTracks("$cleanedArtist $cleanedTitle", limit = 6)
        if (stubs.isEmpty()) return null

        val ranked = stubs
            .mapNotNull { stub ->
                val diff = if (stub.durationSec > 0) abs(stub.durationSec - durationSec) else 10
                if (diff > 25) return@mapNotNull null
                val titleScore = textMatchScore(stub.trackName, cleanedTitle)
                val artistScore = textMatchScore(stub.artistName, cleanedArtist)
                if (titleScore < 18 || artistScore < 10) return@mapNotNull null
                var score = titleScore + artistScore - diff * 3
                if (stub.albumName.equals(rawAlbum, ignoreCase = true)) score += 12
                stub to score
            }
            .sortedByDescending { it.second }
            .take(2)

        var bestPlain: OnlineLyricsCandidate? = null
        for ((stub, _) in ranked) {
            val cand = fetchNetEaseLyricsForTrack(stub) ?: continue
            if (cand.isSynced) return cand
            if (bestPlain == null) bestPlain = cand
        }
        return bestPlain
    }

    private suspend fun searchNetEaseWithLyrics(query: String, limit: Int): List<OnlineLyricsCandidate> {
        val stubs = searchNetEaseTracks(query, limit = limit)
        if (stubs.isEmpty()) return emptyList()
        return coroutineScope {
            stubs.map { stub ->
                async { fetchNetEaseLyricsForTrack(stub) }
            }.awaitAll().filterNotNull()
        }
    }

    // -------------------------------------------------------------------------
    // Provider 4: KuGou (https://lyrics.kugou.com)
    // -------------------------------------------------------------------------

    private data class KuGouStub(
        val id: String,
        val accesskey: String,
        val trackName: String,
        val artistName: String,
        val durationSec: Int,
        val score: Int,
    )

    private fun searchKuGouStubs(query: String, durationMs: Int): List<KuGouStub> {
        val encQ = URLEncoder.encode(query, "UTF-8")
        val url = buildString {
            append(KUGOU_API_BASE).append("/search?ver=1&man=yes&client=pc&keyword=").append(encQ)
            if (durationMs > 0) {
                append("&duration=").append(durationMs)
            }
        }
        val body = httpGet(url) ?: return emptyList()
        return try {
            val candidates = JSONObject(body).optJSONArray("candidates") ?: return emptyList()
            buildList(candidates.length()) {
                for (i in 0 until candidates.length()) {
                    val c = candidates.optJSONObject(i) ?: continue
                    val id = c.optString("id", "").trim()
                    val accesskey = c.optString("accesskey", "").trim()
                    if (id.isEmpty() || accesskey.isEmpty()) continue
                    val song = c.optString("song", "").trim()
                    val singer = c.optString("singer", "").trim()
                    val durMs = c.optInt("duration", 0)
                    val score = c.optInt("score", 0)
                    add(
                        KuGouStub(
                            id = id,
                            accesskey = accesskey,
                            trackName = song,
                            artistName = singer,
                            durationSec = durMs / 1000,
                            score = score,
                        )
                    )
                }
            }
        } catch (e: Exception) {
            logger.debug { "Failed parsing KuGou search response: ${e.message}" }
            emptyList()
        }
    }

    private fun downloadKuGouLyrics(stub: KuGouStub): OnlineLyricsCandidate? {
        val url = "$KUGOU_API_BASE/download?ver=1&client=pc&id=${URLEncoder.encode(stub.id, "UTF-8")}&accesskey=${URLEncoder.encode(stub.accesskey, "UTF-8")}&fmt=lrc&charset=utf8"
        val body = httpGet(url) ?: return null
        return try {
            val encoded = JSONObject(body).optString("content", "").trim()
            if (encoded.isEmpty()) return null
            val decodedBytes = Base64.decode(encoded, Base64.DEFAULT)
            val lrcText = String(decodedBytes, StandardCharsets.UTF_8)
            val synced = extractUsableSyncedLrc(lrcText)
            val plain = if (synced == null) extractUsablePlainLyrics(lrcText) else null
            if (synced == null && plain == null) return null
            val numericId = stub.id.toLongOrNull() ?: (stub.id.hashCode().toLong() and 0x7FFFFFFFL)
            OnlineLyricsCandidate(
                id = numericId,
                trackName = stub.trackName,
                artistName = stub.artistName,
                albumName = "",
                durationSec = stub.durationSec,
                syncedLyrics = synced,
                plainLyrics = plain,
                provider = LyricsProvider.KUGOU,
            )
        } catch (e: Exception) {
            logger.debug { "Failed downloading KuGou lyrics: ${e.message}" }
            null
        }
    }

    private fun fetchBestFromKuGou(
        cleanedArtist: String,
        cleanedTitle: String,
        durationSec: Int,
    ): OnlineLyricsCandidate? {
        val stubs = searchKuGouStubs("$cleanedArtist - $cleanedTitle", durationSec * 1000)
        if (stubs.isEmpty()) return null

        val ranked = stubs
            .mapNotNull { stub ->
                val diff = if (stub.durationSec > 0) abs(stub.durationSec - durationSec) else 10
                if (diff > 25) return@mapNotNull null
                val titleScore = textMatchScore(stub.trackName, cleanedTitle)
                val artistScore = textMatchScore(stub.artistName, cleanedArtist)
                if (titleScore < 15) return@mapNotNull null
                val total = titleScore + artistScore + (stub.score / 4) - diff * 3
                stub to total
            }
            .sortedByDescending { it.second }
            .take(2)

        var bestPlain: OnlineLyricsCandidate? = null
        for ((stub, _) in ranked) {
            val cand = downloadKuGouLyrics(stub) ?: continue
            if (cand.isSynced) return cand
            if (bestPlain == null) bestPlain = cand
        }
        return bestPlain
    }

    private suspend fun searchKuGouWithLyrics(
        query: String,
        durationMs: Int,
        limit: Int,
    ): List<OnlineLyricsCandidate> {
        val stubs = searchKuGouStubs(query, durationMs).take(limit)
        if (stubs.isEmpty()) return emptyList()
        return coroutineScope {
            stubs.map { stub ->
                async { downloadKuGouLyrics(stub) }
            }.awaitAll().filterNotNull()
        }
    }

    // -------------------------------------------------------------------------
    // Provider 5: Lyrics.ovh (https://api.lyrics.ovh — open-source plain fallback)
    // -------------------------------------------------------------------------

    private fun fetchFromLyricsOvh(cleanedArtist: String, cleanedTitle: String): OnlineLyricsCandidate? {
        if (cleanedArtist.isBlank() || cleanedTitle.isBlank()) return null
        val encArtist = URLEncoder.encode(cleanedArtist, "UTF-8").replace("+", "%20")
        val encTitle = URLEncoder.encode(cleanedTitle, "UTF-8").replace("+", "%20")
        val body = httpGet("$LYRICS_OVH_API_BASE/$encArtist/$encTitle") ?: return null
        return try {
            val plain = extractUsablePlainLyrics(JSONObject(body).optString("lyrics", "")) ?: return null
            OnlineLyricsCandidate(
                id = ("$cleanedArtist:$cleanedTitle".hashCode().toLong() and 0x7FFFFFFFL),
                trackName = cleanedTitle,
                artistName = cleanedArtist,
                albumName = "",
                durationSec = 0,
                syncedLyrics = null,
                plainLyrics = plain,
                provider = LyricsProvider.LYRICS_OVH,
            )
        } catch (_: Exception) {
            null
        }
    }

    // -------------------------------------------------------------------------
    // Shared HTTP helper (zero external dependencies)
    // -------------------------------------------------------------------------

    private fun httpGet(urlStr: String, extraHeaders: Map<String, String> = emptyMap()): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
                extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_OK) {
                conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            } else {
                null
            }
        } catch (e: Exception) {
            logger.debug { "Lyrics HTTP error for $urlStr: ${e.message}" }
            null
        } finally {
            conn?.disconnect()
        }
    }
}
