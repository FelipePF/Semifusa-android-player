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
                val ios = tagValue.indexOf('.')
                val startMs = if (ios >= 0) {
                    val ss = tagValue.toPositiveIntOrMinusOne(end = ios).takeIfPositive { return null }
                    val xx = tagValue.toPositiveIntOrMinusOne(start = ios + 1).takeIfPositive { 0 }
                    mm * 60 * 1000 + ss * 1000 + (xx * 10) - offsetMs
                } else {
                    val ss = tagValue.toPositiveIntOrMinusOne().takeIfPositive { return null }
                    mm * 60 * 1000 + ss * 1000 - offsetMs
                }
                Lyrics.Synchronized.Line(
                    startMs.milliseconds,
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

        private fun parseEntry(lyrics: String, start: Int, end: Int): Entry? {
            var tagStart = start
            while (tagStart < end && (lyrics[tagStart].isWhitespace() || lyrics[tagStart] == BOM)) {
                tagStart++
            }
            if (tagStart == end) return null

            if (lyrics[tagStart] != '[') {
                throw ParseException("Line '${lyrics.subSequence(start, end)}' doesn't match", 0)
            }

            val colon = lyrics.indexOf(':', tagStart + 1)
            val tagEnd = lyrics.indexOf(']', colon + 1)

            if (colon !in 0..<end || tagEnd !in 0..<end) {
                throw ParseException("Line '${lyrics.subSequence(start, end)}' doesn't match", 0)
            }

            return Entry(
                lyrics.substringTrimmed(start + 1, colon),
                lyrics.substringTrimmed(colon + 1, tagEnd),
                lyrics.substringTrimmed(tagEnd + 1, end).ifEmpty { null },
            )
        }

        fun of(lyrics: String): LrcFile {
            val entries = ArrayList<Entry>(lyrics.countAllLines())
            lyrics.forAllLines { start, end ->
                parseEntry(lyrics, start, end)?.let { entries += it }
            }
            if (entries.isEmpty()) {
                throw ParseException("Empty Lrc", 0)
            }
            return LrcFile(lyrics, entries)
        }
    }
}
