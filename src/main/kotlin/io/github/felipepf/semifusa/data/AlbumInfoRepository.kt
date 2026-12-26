package io.github.felipepf.semifusa.data

import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.Immutable
import io.github.felipepf.semifusa.AppContextHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale

@Immutable
data class AlbumEditorialInfo(
    val ratingValue: Float? = null,
    val ratingMax: Int = 5,
    val ratingVotes: Int = 0,
    val ratingSource: String = "",
    val description: String = "",
    val descriptionSource: String = "",
    val genres: List<String> = emptyList(),
    val wikipediaUrl: String = "",
    val fetchedAtMs: Long = 0L,
    val localeLang: String = "",
) {
    val hasContent: Boolean
        get() = ratingValue != null || description.isNotBlank() || genres.isNotEmpty()
}

object AlbumInfoRepository {
    private const val TAG = "AlbumInfoRepository"
    private const val CACHE_DIR_NAME = "album_info_cache_v2"
    private const val USER_AGENT = "Semifusa/1.0 (https://github.com/FelipePF/Semifusa-android-player)"
    private const val EMPTY_CACHE_TTL_MS = 3L * 24L * 60L * 60L * 1000L // 3 days for misses
    private const val HEX_CHARS = "0123456789abcdef"

    // Strips common edition suffixes like "(Deluxe Edition)", "(2021 Remaster)", "[Explicit]", "[24-96]"
    private val EDITION_SUFFIX_REGEX = Regex(
        """\s*[\(\[]\s*(?:[^)\]]*(?:deluxe|remaster|anniversary|expanded|edition|version|explicit|clean|bonus|disc\s*\d+|cd\s*\d+|flac|hi-?res|24-?bit|\d{4})[^)\]]*)\s*[\)\]]\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9\s]""")

    private val mbRateLock = Any()
    @Volatile
    private var lastMbRequestMs = 0L

    private val memoryCache = LruCache<String, AlbumEditorialInfo>(64)

    internal fun normalizeAlbumTitleForSearch(rawTitle: String): String {
        var current = rawTitle.trim()
        repeat(3) {
            val stripped = EDITION_SUFFIX_REGEX.replace(current, "").trim()
            if (stripped.isEmpty() || stripped == current) return current
            current = stripped
        }
        return current
    }

    private fun foldForMatch(s: String): String {
        val nfd = Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        return NON_ALNUM_REGEX.replace(DIACRITICS_REGEX.replace(nfd, ""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun buildCacheKey(artist: String, album: String, lang: String): String {
        val raw = "${artist.trim().lowercase(Locale.ROOT)}|${album.trim().lowercase(Locale.ROOT)}|${lang.lowercase(Locale.ROOT)}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        val chars = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            chars[i * 2] = HEX_CHARS[v ushr 4]
            chars[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(chars)
    }

    private fun cacheFileFor(key: String): File? {
        val dir = AppContextHolder.appContext?.filesDir?.let { File(it, CACHE_DIR_NAME) } ?: return null
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "$key.json")
    }

    fun peekCached(artist: String, album: String, lang: String): AlbumEditorialInfo? {
        if (artist.isBlank() || album.isBlank()) return null
        val normalizedLang = lang.lowercase(Locale.ROOT).substringBefore('-').ifBlank { "en" }
        val key = buildCacheKey(artist, album, normalizedLang)
        return memoryCache.get(key)?.takeIf { it.hasContent }
    }

    suspend fun getAlbumInfo(
        artist: String,
        album: String,
        lang: String,
        allowNetwork: Boolean = true,
    ): AlbumEditorialInfo? = withContext(Dispatchers.IO) {
        val cleanArtist = artist.trim()
        val cleanAlbum = album.trim()
        if (cleanArtist.isEmpty() || cleanAlbum.isEmpty()) return@withContext null

        val normalizedLang = lang.lowercase(Locale.ROOT).substringBefore('-').ifBlank { "en" }
        val key = buildCacheKey(cleanArtist, cleanAlbum, normalizedLang)

        memoryCache.get(key)?.let { cached ->
            if (cached.hasContent || (System.currentTimeMillis() - cached.fetchedAtMs) < EMPTY_CACHE_TTL_MS) {
                return@withContext cached.takeIf { it.hasContent }
            }
        }

        // Check offline disk cache first
        readFromDisk(key)?.let { diskCached ->
            memoryCache.put(key, diskCached)
            if (diskCached.hasContent || (System.currentTimeMillis() - diskCached.fetchedAtMs) < EMPTY_CACHE_TTL_MS) {
                return@withContext diskCached.takeIf { it.hasContent }
            }
        }

        if (!allowNetwork) return@withContext null

        val fetched = fetchOnline(cleanArtist, cleanAlbum, normalizedLang)
        val toStore = fetched ?: AlbumEditorialInfo(
            fetchedAtMs = System.currentTimeMillis(),
            localeLang = normalizedLang,
        )
        memoryCache.put(key, toStore)
        writeToDisk(key, toStore)
        toStore.takeIf { it.hasContent }
    }

    fun buildRymSearchUrl(artist: String, album: String): String {
        val q = URLEncoder.encode("$artist $album", "UTF-8")
        return "https://rateyourmusic.com/search?searchterm=$q&searchtype=l"
    }

    private fun fetchOnline(artist: String, album: String, lang: String): AlbumEditorialInfo? {
        val searchAlbum = normalizeAlbumTitleForSearch(album)
        var ratingValue: Float? = null
        var ratingMax = 5
        var ratingVotes = 0
        var ratingSource = ""
        var description = ""
        var descriptionSource = ""
        var genres: List<String> = emptyList()
        var wikiUrl = ""
        var wikidataId: String? = null
        var directWikiTitle: Pair<String, String>? = null

        // 1. MusicBrainz (respecting 1 req/sec rate limit so detail lookup never hits HTTP 503)
        try {
            val mbResult = queryMusicBrainz(artist, searchAlbum)
            if (mbResult != null) {
                ratingValue = mbResult.ratingValue
                ratingVotes = mbResult.ratingVotes
                if (ratingValue != null) {
                    ratingMax = 5
                    ratingSource = "MusicBrainz"
                }
                genres = mbResult.genres
                wikidataId = mbResult.wikidataId
                directWikiTitle = mbResult.directWikiTitle
            }
        } catch (e: Exception) {
            Log.d(TAG, "MusicBrainz failed for $artist - $album: ${e.message}")
        }

        // 2. Wikipedia (via MusicBrainz Wikidata link -> Direct Wikidata Search -> Flexible Wikipedia Search)
        try {
            val wikiSummary = when {
                wikidataId != null -> fetchWikipediaViaWikidata(wikidataId, lang)
                directWikiTitle != null -> fetchWikipediaSummary(directWikiTitle.first, directWikiTitle.second)
                else -> null
            } ?: queryWikidataDirect(artist, searchAlbum, lang)
                ?: searchWikipediaSummary(artist, searchAlbum, lang)

            if (wikiSummary != null && wikiSummary.extract.isNotBlank()) {
                description = wikiSummary.extract
                descriptionSource = when {
                    wikiSummary.sourceOverride.isNotBlank() -> wikiSummary.sourceOverride
                    wikiSummary.lang == "pt" -> "Wikipédia"
                    else -> "Wikipedia"
                }
                wikiUrl = wikiSummary.url
            }
        } catch (e: Exception) {
            Log.d(TAG, "Wikipedia/Wikidata failed for $artist - $album: ${e.message}")
        }

        // 3. TheAudioDB fallback (rating + description)
        if (ratingValue == null || description.isBlank()) {
            try {
                val audioDb = queryTheAudioDb(artist, searchAlbum, lang)
                if (audioDb != null) {
                    if (ratingValue == null && audioDb.ratingValue != null) {
                        ratingValue = audioDb.ratingValue
                        ratingMax = 10
                        ratingVotes = audioDb.ratingVotes
                        ratingSource = "TheAudioDB"
                    }
                    if (description.isBlank() && audioDb.description.isNotBlank()) {
                        description = audioDb.description
                        descriptionSource = "TheAudioDB"
                    }
                    if (genres.isEmpty() && audioDb.genres.isNotEmpty()) {
                        genres = audioDb.genres
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "TheAudioDB failed for $artist - $album: ${e.message}")
            }
        }

        // 4. Deezer Public API (free, no key: genres, label, release date)
        var label = ""
        var releaseDate = ""
        if (genres.isEmpty() || description.isBlank()) {
            try {
                val dz = queryDeezer(artist, searchAlbum)
                if (dz != null) {
                    if (genres.isEmpty() && dz.genres.isNotEmpty()) {
                        genres = dz.genres
                    }
                    label = dz.label
                    releaseDate = dz.releaseDate
                }
            } catch (e: Exception) {
                Log.d(TAG, "Deezer failed for $artist - $album: ${e.message}")
            }
        }

        // 5. iTunes Search API (free, no key: huge global + Brazilian catalog for genre, release date & copyright/label)
        if (genres.isEmpty() || (description.isBlank() && label.isBlank())) {
            try {
                val itunes = queryItunes(artist, searchAlbum)
                if (itunes != null) {
                    if (genres.isEmpty() && itunes.genre.isNotBlank()) {
                        genres = listOf(itunes.genre)
                    }
                    if (releaseDate.isBlank() && itunes.releaseYear.isNotBlank()) {
                        releaseDate = itunes.releaseYear
                    }
                    if (label.isBlank() && itunes.copyright.isNotBlank()) {
                        label = itunes.copyright
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "iTunes failed for $artist - $album: ${e.message}")
            }
        }

        // If no long prose exists anywhere, synthesize a clean timeless caption from verified catalog metadata
        if (description.isBlank() && (releaseDate.isNotBlank() || label.isNotBlank())) {
            val year = releaseDate.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }
            val parts = mutableListOf<String>()
            if (year != null) {
                parts.add(if (lang == "pt") "Lançado em $year" else "Released in $year")
            }
            if (label.isNotBlank()) {
                parts.add(label)
            }
            if (parts.isNotEmpty()) {
                description = parts.joinToString(" • ")
                descriptionSource = if (label.isNotBlank()) "Deezer / iTunes" else "iTunes"
            }
        }

        val info = AlbumEditorialInfo(
            ratingValue = ratingValue,
            ratingMax = ratingMax,
            ratingVotes = ratingVotes,
            ratingSource = ratingSource,
            description = description.trim(),
            descriptionSource = descriptionSource,
            genres = genres.take(3),
            wikipediaUrl = wikiUrl,
            fetchedAtMs = System.currentTimeMillis(),
            localeLang = lang,
        )
        return info.takeIf { it.hasContent }
    }

    private fun awaitMusicBrainzRateLimit() {
        synchronized(mbRateLock) {
            val now = System.currentTimeMillis()
            val waitMs = 1100L - (now - lastMbRequestMs)
            if (waitMs > 0L) {
                try {
                    Thread.sleep(waitMs)
                } catch (_: InterruptedException) {
                }
            }
            lastMbRequestMs = System.currentTimeMillis()
        }
    }

    private data class MbLookupResult(
        val ratingValue: Float?,
        val ratingVotes: Int,
        val genres: List<String>,
        val wikidataId: String?,
        val directWikiTitle: Pair<String, String>?,
    )

    private fun queryMusicBrainz(artist: String, album: String): MbLookupResult? {
        val escapedAlbum = album.replace("\"", "")
        val escapedArtist = artist.replace("\"", "")

        // Try quoted query first, fall back to relaxed query if no hits
        val queries = listOf(
            "releasegroup:\"$escapedAlbum\" AND artist:\"$escapedArtist\"",
            "releasegroup:$escapedAlbum AND artist:$escapedArtist",
        )

        var mbid: String? = null
        for (rawQ in queries) {
            awaitMusicBrainzRateLimit()
            val q = URLEncoder.encode(rawQ, "UTF-8")
            val searchUrl = "https://musicbrainz.org/ws/2/release-group/?query=$q&fmt=json&limit=3"
            val raw = httpGet(searchUrl) ?: continue
            val groups = JSONObject(raw).optJSONArray("release-groups") ?: continue
            if (groups.length() == 0) continue
            val best = groups.optJSONObject(0) ?: continue
            if (best.optInt("score", 0) >= 65) {
                mbid = best.optString("id").takeIf { it.isNotBlank() }
                if (mbid != null) break
            }
        }
        if (mbid == null) return null

        awaitMusicBrainzRateLimit()
        val detailUrl = "https://musicbrainz.org/ws/2/release-group/$mbid?inc=ratings+tags+url-rels&fmt=json"
        val detailRaw = httpGet(detailUrl) ?: return null
        val detailJson = JSONObject(detailRaw)

        var ratingVal: Float? = null
        var votes = 0
        detailJson.optJSONObject("rating")?.let { rObj ->
            if (!rObj.isNull("value")) {
                val v = rObj.optDouble("value", -1.0)
                if (v in 0.1..5.0) {
                    ratingVal = v.toFloat()
                    votes = rObj.optInt("votes-count", 0)
                }
            }
        }

        val tagsList = mutableListOf<Pair<String, Int>>()
        detailJson.optJSONArray("tags")?.let { arr ->
            for (i in 0 until arr.length()) {
                val t = arr.optJSONObject(i) ?: continue
                val name = t.optString("name").trim()
                val cnt = t.optInt("count", 0)
                if (name.isNotEmpty() && cnt > 0) {
                    tagsList.add(name to cnt)
                }
            }
        }
        val topGenres = tagsList
            .sortedByDescending { it.second }
            .take(3)
            .map { (name, _) ->
                name.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
            }

        var wikidataId: String? = null
        var directWiki: Pair<String, String>? = null
        detailJson.optJSONArray("relations")?.let { rels ->
            for (i in 0 until rels.length()) {
                val rel = rels.optJSONObject(i) ?: continue
                val type = rel.optString("type")
                val resource = rel.optJSONObject("url")?.optString("resource").orEmpty()
                if (type == "wikidata" && resource.contains("/wiki/Q")) {
                    wikidataId = resource.substringAfter("/wiki/").substringBefore('?').substringBefore('#')
                } else if (type == "wikipedia" && resource.contains(".wikipedia.org/wiki/")) {
                    val wLang = resource.substringAfter("://").substringBefore(".wikipedia.org")
                    val wTitle = resource.substringAfter("/wiki/").substringBefore('#')
                    if (wLang.isNotBlank() && wTitle.isNotBlank()) {
                        directWiki = wLang to wTitle
                    }
                }
            }
        }

        return MbLookupResult(ratingVal, votes, topGenres, wikidataId, directWiki)
    }

    private data class WikiSummary(
        val extract: String,
        val url: String,
        val lang: String,
        val sourceOverride: String = "",
    )

    private fun queryWikidataDirect(artist: String, album: String, preferredLang: String): WikiSummary? {
        val searchLangs = if (preferredLang == "en") listOf("en") else listOf(preferredLang, "en")
        val foldedArtist = foldForMatch(artist)
        val artistTokens = foldedArtist.split(' ').filter { it.length >= 3 }

        for (sLang in searchLangs) {
            val q = URLEncoder.encode(album, "UTF-8")
            val url = "https://www.wikidata.org/w/api.php?action=wbsearchentities&search=$q&language=$sLang&uselang=$preferredLang&limit=6&format=json"
            val raw = httpGet(url) ?: continue
            val results = JSONObject(raw).optJSONArray("search") ?: continue
            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                val qid = item.optString("id").takeIf { it.startsWith("Q") } ?: continue
                val desc = item.optString("description").trim()
                val descFolded = foldForMatch(desc)

                val looksLikeRelease = descFolded.contains("album") ||
                    descFolded.contains("ep") ||
                    descFolded.contains("soundtrack") ||
                    descFolded.contains("trilha") ||
                    descFolded.contains("disco") ||
                    descFolded.contains("mixtape") ||
                    descFolded.contains("compilation") ||
                    descFolded.contains("coletanea")
                val mentionsArtist = artistTokens.isNotEmpty() && artistTokens.any { descFolded.contains(it) }

                if (looksLikeRelease && mentionsArtist) {
                    fetchWikipediaViaWikidata(qid, preferredLang)?.let { return it }
                    if (desc.isNotBlank()) {
                        val capitalized = desc.replaceFirstChar {
                            if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString()
                        }
                        return WikiSummary(
                            extract = capitalized,
                            url = "https://www.wikidata.org/wiki/$qid",
                            lang = preferredLang,
                            sourceOverride = "Wikidata",
                        )
                    }
                }
            }
        }
        return null
    }

    private fun fetchWikipediaViaWikidata(wikidataId: String, preferredLang: String): WikiSummary? {
        val siteFilter = if (preferredLang == "en") "enwiki" else "${preferredLang}wiki|enwiki"
        val wdUrl = "https://www.wikidata.org/w/api.php?action=wbgetentities&ids=$wikidataId&props=sitelinks&sitefilter=$siteFilter&format=json"
        val wdJson = JSONObject(httpGet(wdUrl) ?: return null)
        val sitelinks = wdJson.optJSONObject("entities")
            ?.optJSONObject(wikidataId)
            ?.optJSONObject("sitelinks") ?: return null

        val preferredTitle = sitelinks.optJSONObject("${preferredLang}wiki")?.optString("title")?.takeIf { it.isNotBlank() }
        if (preferredTitle != null) {
            fetchWikipediaSummary(preferredLang, preferredTitle)?.let { return it }
        }
        if (preferredLang != "en") {
            val enTitle = sitelinks.optJSONObject("enwiki")?.optString("title")?.takeIf { it.isNotBlank() }
            if (enTitle != null) {
                fetchWikipediaSummary("en", enTitle)?.let { return it }
            }
        }
        return null
    }

    private fun searchWikipediaSummary(artist: String, album: String, preferredLang: String): WikiSummary? {
        val langs = if (preferredLang == "en") listOf("en") else listOf(preferredLang, "en")
        val foldedAlbum = foldForMatch(album)
        val foldedArtist = foldForMatch(artist)
        val artistTokens = foldedArtist.split(' ').filter { it.length >= 3 }

        for (lang in langs) {
            val queries = listOf(
                "$album $artist ${if (lang == "pt") "álbum" else "album"}",
                "$album $artist",
            )
            for (rawQ in queries) {
                val q = URLEncoder.encode(rawQ, "UTF-8")
                val searchUrl = "https://$lang.wikipedia.org/w/api.php?action=query&list=search&srsearch=$q&srlimit=4&format=json"
                val raw = httpGet(searchUrl) ?: continue
                val results = JSONObject(raw).optJSONObject("query")?.optJSONArray("search") ?: continue
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val title = item.optString("title").trim()
                    if (title.isEmpty()) continue
                    val foldedTitle = foldForMatch(title.substringBefore(" ("))
                    if (!foldedTitle.contains(foldedAlbum) && !foldedAlbum.contains(foldedTitle)) {
                        continue
                    }
                    val summary = fetchWikipediaSummary(lang, title) ?: continue
                    val foldedExtract = foldForMatch(summary.extract)
                    val isMusicArticle = foldedExtract.contains("album") ||
                        foldedExtract.contains("ep") ||
                        foldedExtract.contains("soundtrack") ||
                        foldedExtract.contains("trilha") ||
                        foldedExtract.contains("disco") ||
                        foldedExtract.contains("mixtape") ||
                        foldedExtract.contains("gravadora") ||
                        foldedExtract.contains("record")
                    val mentionsArtist = artistTokens.isEmpty() || artistTokens.any { foldedExtract.contains(it) }
                    if (isMusicArticle && mentionsArtist) {
                        return summary
                    }
                }
            }
        }
        return null
    }

    private fun fetchWikipediaSummary(lang: String, rawTitle: String): WikiSummary? {
        val encodedTitle = URLEncoder.encode(rawTitle.replace(' ', '_'), "UTF-8").replace("+", "%20")
        val url = "https://$lang.wikipedia.org/api/rest_v1/page/summary/$encodedTitle"
        val raw = httpGet(url) ?: return null
        val json = JSONObject(raw)
        if (json.optString("type") == "disambiguation") return null
        val extract = json.optString("extract").trim()
        if (extract.isBlank()) return null
        val pageUrl = json.optJSONObject("content_urls")
            ?.optJSONObject("desktop")
            ?.optString("page")
            .orEmpty()
        return WikiSummary(extract = extract, url = pageUrl, lang = lang)
    }

    private data class AudioDbResult(
        val ratingValue: Float?,
        val ratingVotes: Int,
        val description: String,
        val genres: List<String>,
    )

    private fun queryTheAudioDb(artist: String, album: String, lang: String): AudioDbResult? {
        val s = URLEncoder.encode(artist, "UTF-8")
        val a = URLEncoder.encode(album, "UTF-8")
        val url = "https://www.theaudiodb.com/api/v1/json/2/searchalbum.php?s=$s&a=$a"
        val raw = httpGet(url) ?: return null
        val albums = JSONObject(raw).optJSONArray("album") ?: return null
        if (albums.length() == 0) return null
        val obj = albums.optJSONObject(0) ?: return null

        val scoreStr = obj.optString("intScore").trim()
        val scoreVal = scoreStr.toFloatOrNull()?.takeIf { it > 0f && it <= 10f }
        val votes = obj.optString("intScoreVotes").trim().toIntOrNull() ?: 0

        val langKey = when (lang) {
            "pt" -> "strDescriptionPT"
            "es" -> "strDescriptionES"
            "de" -> "strDescriptionDE"
            "fr" -> "strDescriptionFR"
            "it" -> "strDescriptionIT"
            "ru" -> "strDescriptionRU"
            else -> "strDescriptionEN"
        }
        val desc = obj.optString(langKey).takeIf { it.isNotBlank() && it != "null" }
            ?: obj.optString("strDescriptionEN").takeIf { it.isNotBlank() && it != "null" }
            ?: ""

        val genre = obj.optString("strGenre").takeIf { it.isNotBlank() && it != "null" }
        val style = obj.optString("strStyle").takeIf { it.isNotBlank() && it != "null" && !it.equals(genre, true) }
        val genres = listOfNotNull(genre, style)

        return AudioDbResult(scoreVal, votes, desc.trim(), genres)
    }

    private data class DeezerResult(
        val genres: List<String>,
        val label: String,
        val releaseDate: String,
    )

    private fun queryDeezer(artist: String, album: String): DeezerResult? {
        val q = URLEncoder.encode("$artist $album", "UTF-8")
        val searchUrl = "https://api.deezer.com/search/album?q=$q&limit=5"
        val raw = httpGet(searchUrl) ?: return null
        val data = JSONObject(raw).optJSONArray("data") ?: return null
        if (data.length() == 0) return null

        val foldedAlbum = foldForMatch(album)
        val foldedArtist = foldForMatch(artist)
        var bestId = -1L
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val t = foldForMatch(item.optString("title"))
            val a = foldForMatch(item.optJSONObject("artist")?.optString("name").orEmpty())
            if ((t.contains(foldedAlbum) || foldedAlbum.contains(t)) &&
                (a.contains(foldedArtist) || foldedArtist.contains(a))
            ) {
                bestId = item.optLong("id", -1L)
                break
            }
        }
        if (bestId <= 0L) return null

        val detailRaw = httpGet("https://api.deezer.com/album/$bestId") ?: return null
        val detail = JSONObject(detailRaw)
        val genres = mutableListOf<String>()
        detail.optJSONObject("genres")?.optJSONArray("data")?.let { gArr ->
            for (i in 0 until gArr.length()) {
                val gName = gArr.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                if (gName.isNotBlank()) genres.add(gName)
                if (genres.size >= 3) break
            }
        }
        val label = detail.optString("label").trim().takeIf { it != "null" }.orEmpty()
        val releaseDate = detail.optString("release_date").trim().takeIf { it != "null" }.orEmpty()
        return DeezerResult(genres, label, releaseDate)
    }

    private data class ItunesResult(
        val genre: String,
        val releaseYear: String,
        val copyright: String,
    )

    private fun queryItunes(artist: String, album: String): ItunesResult? {
        val term = URLEncoder.encode("$artist $album", "UTF-8")
        val url = "https://itunes.apple.com/search?term=$term&entity=album&limit=5"
        val raw = httpGet(url) ?: return null
        val results = JSONObject(raw).optJSONArray("results") ?: return null
        if (results.length() == 0) return null

        val foldedAlbum = foldForMatch(album)
        val foldedArtist = foldForMatch(artist)
        for (i in 0 until results.length()) {
            val item = results.optJSONObject(i) ?: continue
            val col = foldForMatch(item.optString("collectionName"))
            val art = foldForMatch(item.optString("artistName"))
            if ((col.contains(foldedAlbum) || foldedAlbum.contains(col)) &&
                (art.contains(foldedArtist) || foldedArtist.contains(art))
            ) {
                val genre = item.optString("primaryGenreName").trim()
                val relDate = item.optString("releaseDate").trim()
                val year = relDate.take(4)
                val copyright = item.optString("copyright").trim()
                    .replace(Regex("""^[℗©]\s*\d{4}\s*"""), "")
                    .trim()
                return ItunesResult(genre, year, copyright)
            }
        }
        return null
    }

    private fun httpGet(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7_000
                readTimeout = 9_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun readFromDisk(key: String): AlbumEditorialInfo? {
        val file = cacheFileFor(key) ?: return null
        if (!file.exists()) return null
        return try {
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            val genresArr = obj.optJSONArray("genres")
            val genres = if (genresArr != null) {
                List(genresArr.length()) { genresArr.optString(it) }.filter { it.isNotBlank() }
            } else emptyList()
            val rating = if (obj.has("ratingValue") && !obj.isNull("ratingValue")) {
                obj.optDouble("ratingValue").toFloat()
            } else null
            AlbumEditorialInfo(
                ratingValue = rating,
                ratingMax = obj.optInt("ratingMax", 5),
                ratingVotes = obj.optInt("ratingVotes", 0),
                ratingSource = obj.optString("ratingSource"),
                description = obj.optString("description"),
                descriptionSource = obj.optString("descriptionSource"),
                genres = genres,
                wikipediaUrl = obj.optString("wikipediaUrl"),
                fetchedAtMs = obj.optLong("fetchedAtMs", 0L),
                localeLang = obj.optString("localeLang"),
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun writeToDisk(key: String, info: AlbumEditorialInfo) {
        val file = cacheFileFor(key) ?: return
        try {
            val obj = JSONObject().apply {
                if (info.ratingValue != null) put("ratingValue", info.ratingValue.toDouble())
                put("ratingMax", info.ratingMax)
                put("ratingVotes", info.ratingVotes)
                put("ratingSource", info.ratingSource)
                put("description", info.description)
                put("descriptionSource", info.descriptionSource)
                put("wikipediaUrl", info.wikipediaUrl)
                put("fetchedAtMs", info.fetchedAtMs)
                put("localeLang", info.localeLang)
                val arr = JSONArray()
                info.genres.forEach { arr.put(it) }
                put("genres", arr)
            }
            val tmp = File(file.parentFile, "$key.tmp")
            tmp.writeText(obj.toString(), Charsets.UTF_8)
            tmp.renameTo(file)
        } catch (_: Exception) {
        }
    }
}
