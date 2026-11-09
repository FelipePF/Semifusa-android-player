package io.github.mmarco94.tambourine.audio

import io.github.mmarco94.tambourine.AppContextHolder
import io.github.mmarco94.tambourine.data.Song
import io.github.oshai.kotlinlogging.KotlinLogging
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

private val logger = KotlinLogging.logger {}

object WaveformCache {
    private const val MAGIC = 0x54425746 // "TBWF"
    private const val VERSION = 1
    private val HEX_CHARS = "0123456789abcdef".toCharArray()

    private fun getCacheDir(): File? {
        val ctx = AppContextHolder.appContext ?: return null
        val dir = File(ctx.filesDir, "waveform_cache")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun computeKey(song: Song): String {
        val rawKey = try {
            val f = song.file.toFile()
            if (f.exists()) {
                "file:${f.canonicalPath}:${f.length()}:${f.lastModified()}"
            } else {
                "path:${song.file}:${song.length.inWholeMilliseconds}"
            }
        } catch (_: Exception) {
            "fallback:${song.uniqueKey}:${song.length.inWholeMilliseconds}"
        }
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(rawKey.toByteArray(Charsets.UTF_8))
        val chars = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val b = digest[i].toInt() and 0xFF
            chars[i * 2] = HEX_CHARS[b ushr 4]
            chars[i * 2 + 1] = HEX_CHARS[b and 0x0F]
        }
        return String(chars)
    }

    fun has(song: Song): Boolean {
        val dir = getCacheDir() ?: return false
        val key = computeKey(song)
        val file = File(dir, "$key.bin")
        return file.exists() && file.length() >= 16
    }

    fun get(song: Song): SongDecoder.DecodedSongData? {
        val dir = getCacheDir() ?: return null
        val key = computeKey(song)
        val file = File(dir, "$key.bin")
        if (!file.exists() || file.length() < 16) return null

        return try {
            DataInputStream(BufferedInputStream(FileInputStream(file))).use { input ->
                val magic = input.readInt()
                if (magic != MAGIC) return null
                val version = input.readInt()
                if (version != VERSION) return null
                val maxAmplitude = input.readDouble()
                val size = input.readInt()
                if (size != SongDecoder.WAVEFORM_SIZE) return null

                val left = DoubleArray(size) { input.readFloat().toDouble() }
                val right = DoubleArray(size) { input.readFloat().toDouble() }

                SongDecoder.DecodedSongData(
                    waveformsPerChannel = listOf(left, right),
                    maxAmplitude = maxAmplitude,
                    analyzedFrames = 2L,
                    done = true,
                )
            }
        } catch (e: Exception) {
            logger.warn(e) { "Failed to read cached waveform for ${song.title}" }
            null
        }
    }

    fun put(song: Song, data: SongDecoder.DecodedSongData) {
        val dir = getCacheDir() ?: return
        val key = computeKey(song)
        val file = File(dir, "$key.bin")
        val tempFile = File(dir, "$key.tmp")

        try {
            DataOutputStream(BufferedOutputStream(FileOutputStream(tempFile))).use { out ->
                out.writeInt(MAGIC)
                out.writeInt(VERSION)
                out.writeDouble(data.maxAmplitude)
                out.writeInt(SongDecoder.WAVEFORM_SIZE)

                val left = data.waveformsPerChannel.getOrNull(0) ?: DoubleArray(SongDecoder.WAVEFORM_SIZE)
                val right = data.waveformsPerChannel.getOrNull(1) ?: left

                for (i in 0 until SongDecoder.WAVEFORM_SIZE) {
                    out.writeFloat(left.getOrElse(i) { 0.0 }.toFloat())
                }
                for (i in 0 until SongDecoder.WAVEFORM_SIZE) {
                    out.writeFloat(right.getOrElse(i) { 0.0 }.toFloat())
                }
            }
            if (tempFile.exists()) {
                if (file.exists()) file.delete()
                tempFile.renameTo(file)
            }
        } catch (e: Exception) {
            logger.warn(e) { "Failed to save waveform cache for ${song.title}" }
            try { tempFile.delete() } catch (_: Exception) {}
        }
    }
}
