package io.github.felipepf.semifusa.data

import io.github.felipepf.semifusa.AppContextHolder
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

private val logger = KotlinLogging.logger {}

enum class StatsPeriod {
    TODAY,
    WEEKLY,
    MONTHLY,
    YEARLY,
}

enum class DayPart {
    MORNING,    // 06:00 - 11:59
    AFTERNOON,  // 12:00 - 17:59
    EVENING,    // 18:00 - 23:59
    NIGHT,      // 00:00 - 05:59
}

data class ListeningEvent(
    val timestampMs: Long,
    val durationMs: Long,
    val countedPlay: Boolean,
    val songKey: String,
    val title: String,
    val artist: String,
    val album: String,
)

data class ArtistStat(
    val artist: String,
    val playCount: Int,
    val totalDurationMs: Long,
    val sampleSongKey: String,
)

data class SongStat(
    val songKey: String,
    val title: String,
    val artist: String,
    val album: String,
    val playCount: Int,
    val totalDurationMs: Long,
)

data class AlbumStat(
    val album: String,
    val artist: String,
    val playCount: Int,
    val totalDurationMs: Long,
    val sampleSongKey: String,
)

data class ActivityBucket(
    val label: String,
    val durationMs: Long,
    val isCurrent: Boolean,
)

data class ListeningStatsSummary(
    val period: StatsPeriod,
    val totalDurationMs: Long,
    val totalPlays: Int,
    val uniqueSongs: Int,
    val uniqueArtists: Int,
    val activeDays: Int,
    val dailyAverageMs: Long,
    val currentStreakDays: Int,
    val peakHour: Int?,
    val favoriteDayPart: DayPart?,
    val activityBuckets: List<ActivityBucket>,
    val topArtists: List<ArtistStat>,
    val topSongs: List<SongStat>,
    val topAlbums: List<AlbumStat>,
)

object ListeningStatsManager {

    private const val FILE_NAME = "listening_stats.tsv"
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val lock = Any()
    private var loaded = false
    private val events = ArrayList<ListeningEvent>()

    private data class SummaryCacheKey(
        val period: StatsPeriod,
        val version: Long,
        val dayEpoch: Long,
        val localeTag: String,
    )
    private val summaryCache = java.util.concurrent.ConcurrentHashMap<SummaryCacheKey, ListeningStatsSummary>()

    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version

    private fun statsFile(): File? {
        return AppContextHolder.appContext?.filesDir?.let { File(it, FILE_NAME) }
    }

    private fun sanitizeField(value: String): String {
        return value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()
    }

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true
        val file = statsFile() ?: return
        if (!file.exists()) return
        try {
            file.bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
                lines.forEach { line ->
                    if (line.isBlank()) return@forEach
                    val parts = line.split('\t')
                    if (parts.size < 7) return@forEach
                    val ts = parts[0].toLongOrNull() ?: return@forEach
                    val dur = parts[1].toLongOrNull() ?: return@forEach
                    if (dur <= 0L) return@forEach
                    val counted = parts[2] == "1"
                    events.add(
                        ListeningEvent(
                            timestampMs = ts,
                            durationMs = dur,
                            countedPlay = counted,
                            songKey = parts[3],
                            title = parts[4],
                            artist = parts[5],
                            album = parts[6],
                        )
                    )
                }
            }
        } catch (e: Exception) {
            logger.warn(e) { "Failed to load listening stats" }
        }
    }

    fun recordListening(
        song: Song,
        durationMs: Long,
        countedPlay: Boolean,
        timestampMs: Long = System.currentTimeMillis(),
    ) {
        if (durationMs < 2000L && !countedPlay) return
        val safeDuration = durationMs.coerceIn(0L, 6L * 60L * 60L * 1000L)
        val event = ListeningEvent(
            timestampMs = timestampMs,
            durationMs = safeDuration,
            countedPlay = countedPlay,
            songKey = sanitizeField(song.file.toString()),
            title = sanitizeField(song.title),
            artist = sanitizeField(song.artist.name),
            album = sanitizeField(song.album.title),
        )
        ioScope.launch {
            synchronized(lock) {
                ensureLoadedLocked()
                events.add(event)
                summaryCache.clear()
                _version.value = _version.value + 1L
                val file = statsFile() ?: return@launch
                try {
                    val line = buildString(128) {
                        append(event.timestampMs).append('\t')
                        append(event.durationMs).append('\t')
                        append(if (event.countedPlay) '1' else '0').append('\t')
                        append(event.songKey).append('\t')
                        append(event.title).append('\t')
                        append(event.artist).append('\t')
                        append(event.album).append('\n')
                    }
                    file.appendText(line, StandardCharsets.UTF_8)
                } catch (e: Exception) {
                    logger.warn(e) { "Failed to persist listening event" }
                }
            }
        }
    }

    fun clearAll() {
        val fileToDelete: File?
        synchronized(lock) {
            loaded = true
            events.clear()
            summaryCache.clear()
            fileToDelete = statsFile()
            _version.value = _version.value + 1L
        }
        if (fileToDelete != null) {
            ioScope.launch {
                try {
                    if (fileToDelete.exists()) fileToDelete.delete()
                } catch (e: Exception) {
                    logger.warn(e) { "Failed to delete listening stats file" }
                }
            }
        }
    }

    fun getEventCount(): Int {
        return synchronized(lock) {
            ensureLoadedLocked()
            events.size
        }
    }

    fun getRecentSongKeys(limit: Int = 12): List<String> {
        return synchronized(lock) {
            ensureLoadedLocked()
            if (events.isEmpty()) return emptyList()
            val seen = LinkedHashSet<String>(limit)
            for (i in events.lastIndex downTo 0) {
                val key = events[i].songKey
                if (key.isNotEmpty() && seen.add(key) && seen.size >= limit) {
                    break
                }
            }
            seen.toList()
        }
    }

    /**
     * Returns the most recent playback timestamp (epoch ms) for every song key present in history.
     */
    fun getLastPlayedTimestampBySong(): Map<String, Long> {
        return synchronized(lock) {
            ensureLoadedLocked()
            if (events.isEmpty()) return emptyMap()
            val map = HashMap<String, Long>(events.size.coerceAtMost(2048))
            for (ev in events) {
                if (ev.songKey.isEmpty()) continue
                val prev = map[ev.songKey]
                if (prev == null || ev.timestampMs > prev) {
                    map[ev.songKey] = ev.timestampMs
                }
            }
            map
        }
    }

    fun exportRawTsv(): String {
        val snapshot = synchronized(lock) {
            ensureLoadedLocked()
            ArrayList(events)
        }
        if (snapshot.isEmpty()) return ""
        val sb = StringBuilder(snapshot.size * 96)
        for (ev in snapshot) {
            sb.append(ev.timestampMs).append('\t')
                .append(ev.durationMs).append('\t')
                .append(if (ev.countedPlay) '1' else '0').append('\t')
                .append(sanitizeField(ev.songKey)).append('\t')
                .append(sanitizeField(ev.title)).append('\t')
                .append(sanitizeField(ev.artist)).append('\t')
                .append(sanitizeField(ev.album)).append('\n')
        }
        return sb.toString()
    }

    private fun parseRawTsv(rawTsv: String): List<ListeningEvent> {
        if (rawTsv.isBlank()) return emptyList()
        val parsed = ArrayList<ListeningEvent>()
        rawTsv.lineSequence().forEach { line ->
            if (line.isBlank()) return@forEach
            val parts = line.split('\t')
            if (parts.size < 7) return@forEach
            val ts = parts[0].toLongOrNull() ?: return@forEach
            val dur = parts[1].toLongOrNull() ?: return@forEach
            if (dur <= 0L) return@forEach
            val counted = parts[2] == "1"
            parsed.add(
                ListeningEvent(
                    timestampMs = ts,
                    durationMs = dur,
                    countedPlay = counted,
                    songKey = sanitizeField(parts[3]),
                    title = sanitizeField(parts[4]),
                    artist = sanitizeField(parts[5]),
                    album = sanitizeField(parts[6]),
                )
            )
        }
        return parsed
    }

    fun countEventsInRawTsv(rawTsv: String): Int {
        if (rawTsv.isBlank()) return 0
        var count = 0
        rawTsv.lineSequence().forEach { line ->
            if (line.isBlank()) return@forEach
            // Fast validation without allocating split Lists or ListeningEvent objects
            val tab1 = line.indexOf('\t')
            if (tab1 <= 0) return@forEach
            val tab2 = line.indexOf('\t', tab1 + 1)
            if (tab2 <= tab1 + 1) return@forEach
            var tabs = 2
            var pos = tab2 + 1
            while (tabs < 6) {
                val next = line.indexOf('\t', pos)
                if (next < 0) return@forEach
                tabs++
                pos = next + 1
            }
            val dur = line.substring(tab1 + 1, tab2).toLongOrNull() ?: return@forEach
            if (dur > 0L) count++
        }
        return count
    }

    fun importRawTsv(rawTsv: String, merge: Boolean): Int {
        val imported = parseRawTsv(rawTsv)
        return synchronized(lock) {
            ensureLoadedLocked()
            val finalEvents: List<ListeningEvent> = if (merge) {
                val seen = HashSet<Triple<Long, Long, String>>(events.size + imported.size)
                val combined = ArrayList<ListeningEvent>(events.size + imported.size)
                for (ev in events) {
                    if (seen.add(Triple(ev.timestampMs, ev.durationMs, ev.songKey))) {
                        combined.add(ev)
                    }
                }
                for (ev in imported) {
                    if (seen.add(Triple(ev.timestampMs, ev.durationMs, ev.songKey))) {
                        combined.add(ev)
                    }
                }
                combined.sortBy { it.timestampMs }
                combined
            } else {
                imported.sortedBy { it.timestampMs }
            }

            events.clear()
            events.addAll(finalEvents)
            summaryCache.clear()

            val file = statsFile()
            if (file != null) {
                try {
                    if (finalEvents.isEmpty()) {
                        file.delete()
                    } else {
                        val sb = StringBuilder(finalEvents.size * 96)
                        for (ev in finalEvents) {
                            sb.append(ev.timestampMs).append('\t')
                                .append(ev.durationMs).append('\t')
                                .append(if (ev.countedPlay) '1' else '0').append('\t')
                                .append(ev.songKey).append('\t')
                                .append(ev.title).append('\t')
                                .append(ev.artist).append('\t')
                                .append(ev.album).append('\n')
                        }
                        val tmp = File(file.parentFile, "$FILE_NAME.tmp")
                        tmp.writeText(sb.toString(), StandardCharsets.UTF_8)
                        if (!tmp.renameTo(file)) {
                            file.writeText(sb.toString(), StandardCharsets.UTF_8)
                            tmp.delete()
                        }
                    }
                } catch (e: Exception) {
                    logger.warn(e) { "Failed to persist imported listening stats" }
                }
            }

            _version.value = _version.value + 1L
            imported.size
        }
    }

    fun computeSummary(period: StatsPeriod, locale: Locale = Locale.getDefault()): ListeningStatsSummary {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val curVersion = _version.value
        val cacheKey = SummaryCacheKey(period, curVersion, today.toEpochDay(), locale.toLanguageTag())
        summaryCache[cacheKey]?.let { return it }

        val snapshot: List<ListeningEvent> = synchronized(lock) {
            ensureLoadedLocked()
            ArrayList(events)
        }

        val startDate = when (period) {
            StatsPeriod.TODAY -> today
            StatsPeriod.WEEKLY -> today.minusDays(6)
            StatsPeriod.MONTHLY -> today.withDayOfMonth(1)
            StatsPeriod.YEARLY -> today.withDayOfYear(1)
        }
        val startEpochMs = startDate.atStartOfDay(zone).toInstant().toEpochMilli()

        val allActiveDates = HashSet<LocalDate>()

        var totalDurationMs = 0L
        var totalPlays = 0
        val uniqueSongsSet = HashSet<String>()
        val uniqueArtistsSet = HashSet<String>()
        val activeDaysSet = HashSet<LocalDate>()
        val hourTotals = LongArray(24)
        val dayPartTotals = LongArray(4)

        data class ArtistAcc(var plays: Int = 0, var dur: Long = 0L, var sampleKey: String = "")
        data class SongAcc(
            val key: String,
            var title: String,
            var artist: String,
            var album: String,
            var plays: Int = 0,
            var dur: Long = 0L,
        )
        data class AlbumAcc(
            val album: String,
            val artist: String,
            var plays: Int = 0,
            var dur: Long = 0L,
            var sampleKey: String = "",
        )

        val artistMap = HashMap<String, ArtistAcc>()
        val songMap = HashMap<String, SongAcc>()
        val albumMap = HashMap<Pair<String, String>, AlbumAcc>()

        // Period bucket accumulators
        val dateTotals = HashMap<LocalDate, Long>()
        val monthTotals = LongArray(12)

        // Single pass over all events: computes streak dates + period aggregates without intermediate copies
        for (ev in snapshot) {
            val zdt = Instant.ofEpochMilli(ev.timestampMs).atZone(zone)
            val date = zdt.toLocalDate()
            allActiveDates.add(date)

            if (ev.timestampMs < startEpochMs) continue

            totalDurationMs += ev.durationMs
            if (ev.countedPlay) totalPlays++
            uniqueSongsSet.add(ev.songKey)
            if (ev.artist.isNotEmpty()) uniqueArtistsSet.add(ev.artist)

            val hour = zdt.hour
            activeDaysSet.add(date)
            hourTotals[hour] += ev.durationMs
            val dpIdx = when (hour) {
                in 6..11 -> 0   // MORNING
                in 12..17 -> 1  // AFTERNOON
                in 18..23 -> 2  // EVENING
                else -> 3       // NIGHT
            }
            dayPartTotals[dpIdx] += ev.durationMs
            dateTotals[date] = (dateTotals[date] ?: 0L) + ev.durationMs
            monthTotals[zdt.monthValue - 1] += ev.durationMs

            if (ev.artist.isNotEmpty()) {
                val acc = artistMap.getOrPut(ev.artist) { ArtistAcc(sampleKey = ev.songKey) }
                if (ev.countedPlay) acc.plays++
                acc.dur += ev.durationMs
            }

            val sAcc = songMap.getOrPut(ev.songKey) {
                SongAcc(ev.songKey, ev.title, ev.artist, ev.album)
            }
            if (ev.countedPlay) sAcc.plays++
            sAcc.dur += ev.durationMs

            if (ev.album.isNotEmpty()) {
                val albumKey = ev.album to ev.artist
                val alAcc = albumMap.getOrPut(albumKey) {
                    AlbumAcc(ev.album, ev.artist, sampleKey = ev.songKey)
                }
                if (ev.countedPlay) alAcc.plays++
                alAcc.dur += ev.durationMs
            }
        }

        // Streak across all history (consecutive days up to today or yesterday)
        var streak = 0
        var cursor = if (today in allActiveDates) today else today.minusDays(1)
        while (cursor in allActiveDates) {
            streak++
            cursor = cursor.minusDays(1)
        }

        val activeDays = activeDaysSet.size
        val dailyAverageMs = if (activeDays > 0) totalDurationMs / activeDays else 0L

        var peakHour: Int? = null
        var peakHourDur = 0L
        for (h in 0 until 24) {
            if (hourTotals[h] > peakHourDur) {
                peakHourDur = hourTotals[h]
                peakHour = h
            }
        }

        var favDayPart: DayPart? = null
        var favDayPartDur = 0L
        val parts = arrayOf(DayPart.MORNING, DayPart.AFTERNOON, DayPart.EVENING, DayPart.NIGHT)
        for (i in parts.indices) {
            if (dayPartTotals[i] > favDayPartDur) {
                favDayPartDur = dayPartTotals[i]
                favDayPart = parts[i]
            }
        }

        val nowHour = Instant.now().atZone(zone).hour
        val activityBuckets: List<ActivityBucket> = when (period) {
            StatsPeriod.TODAY -> {
                // 8 buckets of 3 hours each (00h, 03h, 06h, 09h, 12h, 15h, 18h, 21h)
                (0 until 8).map { block ->
                    val startH = block * 3
                    val sum = hourTotals[startH] + hourTotals[startH + 1] + hourTotals[startH + 2]
                    ActivityBucket(
                        label = "${startH}h",
                        durationMs = sum,
                        isCurrent = nowHour in startH..(startH + 2),
                    )
                }
            }

            StatsPeriod.WEEKLY -> {
                (0..6).map { offset ->
                    val d = startDate.plusDays(offset.toLong())
                    val dayName = d.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
                        .replace(".", "")
                        .replaceFirstChar { it.titlecase(locale) }
                        .take(3)
                    ActivityBucket(
                        label = dayName,
                        durationMs = dateTotals[d] ?: 0L,
                        isCurrent = d == today,
                    )
                }
            }

            StatsPeriod.MONTHLY -> {
                val daysInMonth = today.lengthOfMonth()
                (1..daysInMonth).map { day ->
                    val d = today.withDayOfMonth(day)
                    ActivityBucket(
                        label = if (day == 1 || day % 5 == 0 || day == daysInMonth) "$day" else "",
                        durationMs = dateTotals[d] ?: 0L,
                        isCurrent = d == today,
                    )
                }
            }

            StatsPeriod.YEARLY -> {
                val curMonth = today.monthValue
                (1..12).map { m ->
                    val d = LocalDate.of(today.year, m, 1)
                    val mName = d.month.getDisplayName(TextStyle.SHORT, locale)
                        .replace(".", "")
                        .replaceFirstChar { it.titlecase(locale) }
                        .take(3)
                    ActivityBucket(
                        label = mName,
                        durationMs = monthTotals[m - 1],
                        isCurrent = m == curMonth,
                    )
                }
            }
        }

        val topArtists = artistMap.entries
            .map { (name, acc) ->
                ArtistStat(
                    artist = name,
                    playCount = acc.plays.coerceAtLeast(1),
                    totalDurationMs = acc.dur,
                    sampleSongKey = acc.sampleKey,
                )
            }
            .sortedWith(compareByDescending<ArtistStat> { it.totalDurationMs }.thenByDescending { it.playCount })
            .take(10)

        val topSongs = songMap.values
            .map { acc ->
                SongStat(
                    songKey = acc.key,
                    title = acc.title,
                    artist = acc.artist,
                    album = acc.album,
                    playCount = acc.plays.coerceAtLeast(if (acc.dur >= 10_000L) 1 else 0),
                    totalDurationMs = acc.dur,
                )
            }
            .filter { it.playCount > 0 || it.totalDurationMs >= 2000L }
            .sortedWith(compareByDescending<SongStat> { it.playCount }.thenByDescending { it.totalDurationMs })
            .take(15)

        val topAlbums = albumMap.values
            .map { acc ->
                AlbumStat(
                    album = acc.album,
                    artist = acc.artist,
                    playCount = acc.plays.coerceAtLeast(1),
                    totalDurationMs = acc.dur,
                    sampleSongKey = acc.sampleKey,
                )
            }
            .sortedWith(compareByDescending<AlbumStat> { it.totalDurationMs }.thenByDescending { it.playCount })
            .take(8)

        val result = ListeningStatsSummary(
            period = period,
            totalDurationMs = totalDurationMs,
            totalPlays = totalPlays.coerceAtLeast(if (totalDurationMs > 0L && topSongs.isNotEmpty()) 1 else 0),
            uniqueSongs = uniqueSongsSet.size,
            uniqueArtists = uniqueArtistsSet.size,
            activeDays = activeDays,
            dailyAverageMs = dailyAverageMs,
            currentStreakDays = streak,
            peakHour = peakHour,
            favoriteDayPart = favDayPart,
            activityBuckets = activityBuckets,
            topArtists = topArtists,
            topSongs = topSongs,
            topAlbums = topAlbums,
        )
        summaryCache[cacheKey] = result
        return result
    }
}
