package io.github.felipepf.semifusa.data

import androidx.compose.runtime.Immutable
import io.github.felipepf.semifusa.utils.*
import io.github.oshai.kotlinlogging.KotlinLogging
import java.text.ParseException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private val logger = KotlinLogging.logger {}

@Immutable
sealed interface Lyrics {
    val rawString: String

    @Immutable
    data class Plain(val lyrics: String) : Lyrics {
        override val rawString: String get() = lyrics

        override fun toString(): String {
            return lyrics
        }
    }

    @Immutable
    data class Synchronized(val lines: List<Line>) : Lyrics {
        override val rawString: String get() = toString()
        override fun toString(): String {
            return lines.joinToString(separator = "\n")
        }

        @Immutable
        data class Line(
            val start: Duration,
            val content: String,
        ) {
            override fun toString(): String {
                val mm = start.inWholeMinutes.toString().padStart(2, '0')
                val ss = (start.inWholeSeconds - start.inWholeMinutes * 60).toString().padStart(2, '0')
                val xx = ((start.inWholeMilliseconds - start.inWholeSeconds * 1000) / 10).toString().padStart(2, '0')
                return "[$mm:$ss:$xx]$content"
            }
        }
    }

    companion object {
        fun of(lyrics: String?): Lyrics? {
            if (lyrics == null) return null

            try {
                return LrcFile.of(lyrics).toSynchronized()
            } catch (e: ParseException) {
                logger.trace { "Cannot parse Lrc: ${e.message}" }
            }

            val trimmed = lyrics.trimToNull() ?: return null
            return Plain(trimmed)
        }
    }
}

fun Lyrics.withOffset(offsetMs: Int): Lyrics {
    if (offsetMs == 0 || this !is Lyrics.Synchronized) return this
    return copy(
        lines = lines.map { line ->
            line.copy(start = (line.start + offsetMs.milliseconds).coerceAtLeast(Duration.ZERO))
        }
    )
}

data class LrcFile(
    val rawString: String,
    val entries: List<Entry>,
) {
    data class Entry(
        val tagKey: String,
        val tagValue: String,
        val content: String?,
    ) {
        fun toSynchronizedLine(offsetMs: Int): Lyrics.Synchronized.Line? {
            val mm = if (tagKey.isEmpty()) 0 else tagKey.toPositiveIntOrMinusOne()
            return if (mm < 0 || content == null) {
                null
            } else {
                val sep = tagValue.indexOf('.').let { if (it >= 0) it else tagValue.indexOf(',') }
                val startMs = if (sep >= 0) {
                    val ss = tagValue.toPositiveIntOrMinusOne(end = sep).takeIfPositive { return null }
                    val fracStr = tagValue.substring(sep + 1).trim().takeWhile { it.isDigit() }
                    val fracMs = when (fracStr.length) {
                        0 -> 0
                        1 -> (fracStr.toIntOrNull() ?: 0) * 100
                        2 -> (fracStr.toIntOrNull() ?: 0) * 10
                        else -> fracStr.substring(0, 3).toIntOrNull() ?: 0
                    }
                    mm * 60 * 1000 + ss * 1000 + fracMs - offsetMs
                } else {
                    val ss = tagValue.toPositiveIntOrMinusOne().takeIfPositive { return null }
                    mm * 60 * 1000 + ss * 1000 - offsetMs
                }
                Lyrics.Synchronized.Line(
                    startMs.coerceAtLeast(0).milliseconds,
                    content,
                )
            }
        }
    }

    fun toSynchronized(): Lyrics.Synchronized {
        val offsetMs = entries
            .filter { it.tagKey.equals("offset", ignoreCase = true) }
            .mapNotNull { it.tagValue.toIntOrNull() }
            .sum()
        val lines = entries.mapNotNull { it.toSynchronizedLine(offsetMs) }
        if (lines.isEmpty()) {
            throw ParseException("Empty lines in Lrc", 0)
        }
        var isSorted = true
        for (i in 1 until lines.size) {
            if (lines[i].start < lines[i - 1].start) {
                isSorted = false
                break
            }
        }
        return Lyrics.Synchronized(if (isSorted) lines else lines.sortedBy { it.start })
    }

    companion object {

        private const val BOM = '\uFEFF'

        private fun parseLineEntries(lyrics: String, start: Int, end: Int, out: MutableList<Entry>) {
            var pos = start
            while (pos < end && (lyrics[pos].isWhitespace() || lyrics[pos] == BOM)) {
                pos++
            }
            if (pos >= end) return

            // Skip JSON credit/metadata lines occasionally included by providers like NetEase
            if (lyrics[pos] == '{') return

            if (lyrics[pos] != '[') return

            val tags = ArrayList<Pair<String, String>>(2)
            while (pos < end && lyrics[pos] == '[') {
                val tagEnd = lyrics.indexOf(']', pos + 1)
                if (tagEnd < 0 || tagEnd >= end) break
                val colon = lyrics.indexOf(':', pos + 1)
                if (colon > pos && colon < tagEnd) {
                    val key = lyrics.substringTrimmed(pos + 1, colon)
                    val value = lyrics.substringTrimmed(colon + 1, tagEnd)
                    tags.add(key to value)
                }
                pos = tagEnd + 1
            }

            if (tags.isEmpty()) return

            val content = lyrics.substringTrimmed(pos, end).ifEmpty { null }
            for ((key, value) in tags) {
                out += Entry(key, value, content)
            }
        }

        fun of(lyrics: String): LrcFile {
            val entries = ArrayList<Entry>(lyrics.countAllLines())
            lyrics.forAllLines { start, end ->
                parseLineEntries(lyrics, start, end, entries)
            }
            if (entries.isEmpty()) {
                throw ParseException("Empty Lrc", 0)
            }
            return LrcFile(lyrics, entries)
        }
    }
}
