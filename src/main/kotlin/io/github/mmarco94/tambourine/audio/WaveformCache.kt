package io.github.mmarco94.tambourine.audio

import io.github.mmarco94.tambourine.AppContextHolder
import io.github.mmarco94.tambourine.data.Song
import io.github.mmarco94.tambourine.data.SongKey
import io.github.oshai.kotlinlogging.KotlinLogging
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

private val logger = KotlinLogging.logger {}

object WaveformCache {
    private const val MAGIC = 0x54425746 // "TBWF"
    private const val VERSION_V1_FLOAT32 = 1
    private const val VERSION_V2_UINT16 = 2
    private val HEX_CHARS = "0123456789abcdef".toCharArray()

    // Thread-local SHA-256 instance avoids JCA provider lookup & allocation per song
    private val sha256ThreadLocal = object : ThreadLocal<MessageDigest>() {
        override fun initialValue(): MessageDigest = MessageDigest.getInstance("SHA-256")
    }

    // Session memoization of SongKey -> 64-char hex key
    private val songKeyToHash = ConcurrentHashMap<SongKey, String>()

    // In-memory index of existing cached keys (eliminates O(N) File.exists() stat syscalls)
    private val cachedKeys: MutableSet<String> = ConcurrentHashMap.newKeySet()
    @Volatile
    private var cacheDirLoaded: File? = null

    private fun getCacheDir(): File? {
        val loaded = cacheDirLoaded
        if (loaded != null) return loaded
        val ctx = AppContextHolder.appContext ?: return null
        synchronized(this) {
            cacheDirLoaded?.let { return it }
            val dir = File(ctx.filesDir, "waveform_cache")
            if (!dir.exists()) {
                dir.mkdirs()
            } else {
                val files = dir.list()
                if (files != null) {
                    for (name in files) {
                        if (name.endsWith(".bin") && name.length > 4) {
                            cachedKeys.add(name.substring(0, name.length - 4))
                        }
                    }
                }
            }
            cacheDirLoaded = dir
            return dir
        }
    }

    fun computeKey(song: Song): String {
        songKeyToHash[song.uniqueKey]?.let { return it }

        val pathStr = song.file.toString()
        val rawKey = if (pathStr.startsWith("/mediastore/") || pathStr.startsWith("content://")) {
            // Fast path for MediaStore/content URIs: zero filesystem stat/realpath syscalls
            "path:$pathStr:${song.length.inWholeMilliseconds}"
        } else {
            try {
                val f = song.file.toFile()
                if (f.exists()) {
                    "file:${f.canonicalPath}:${f.length()}:${f.lastModified()}"
                } else {
                    "path:$pathStr:${song.length.inWholeMilliseconds}"
                }
            } catch (_: Exception) {
                "fallback:${song.uniqueKey}:${song.length.inWholeMilliseconds}"
            }
        }

        val md = sha256ThreadLocal.get()!!
        md.reset()
        val digest = md.digest(rawKey.toByteArray(Charsets.UTF_8))
        val chars = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val b = digest[i].toInt() and 0xFF
            chars[i * 2] = HEX_CHARS[b ushr 4]
            chars[i * 2 + 1] = HEX_CHARS[b and 0x0F]
        }
        val key = String(chars)
        songKeyToHash[song.uniqueKey] = key
        return key
    }

    fun has(song: Song): Boolean {
        getCacheDir() ?: return false
        return computeKey(song) in cachedKeys
    }

    fun get(song: Song): SongDecoder.DecodedSongData? {
        val dir = getCacheDir() ?: return null
        val key = computeKey(song)
        if (key !in cachedKeys) return null
        val file = File(dir, "$key.bin")
        if (!file.exists()) {
            cachedKeys.remove(key)
            return null
        }

        return try {
            val bytes = file.readBytes()
            if (bytes.size < 20) return null
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            val magic = buf.int
            if (magic != MAGIC) return null
            val version = buf.int
            val maxAmplitude = buf.double
            val size = buf.int
            if (size != SongDecoder.WAVEFORM_SIZE) return null

            val left: DoubleArray
            val right: DoubleArray

            when (version) {
                VERSION_V2_UINT16 -> {
                    if (buf.remaining() < size * 4) return null
                    val scale = (if (maxAmplitude > 0.0) maxAmplitude else 1.0) / 65535.0
                    left = DoubleArray(size) { (buf.short.toInt() and 0xFFFF) * scale }
                    right = DoubleArray(size) { (buf.short.toInt() and 0xFFFF) * scale }
                }
                VERSION_V1_FLOAT32 -> {
                    // Full backward compatibility with existing v1 float32 cache files
                    if (buf.remaining() < size * 8) return null
                    left = DoubleArray(size) { buf.float.toDouble() }
                    right = DoubleArray(size) { buf.float.toDouble() }
                }
                else -> return null
            }

            SongDecoder.DecodedSongData(
                waveformsPerChannel = listOf(left, right),
                maxAmplitude = maxAmplitude,
                analyzedFrames = 2L,
                done = true,
            )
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
            val size = SongDecoder.WAVEFORM_SIZE
            val maxAmp = data.maxAmplitude.coerceAtLeast(1e-6)
            val invMax = 65535.0 / maxAmp
            val left = data.waveformsPerChannel.getOrNull(0) ?: DoubleArray(size)
            val right = data.waveformsPerChannel.getOrNull(1) ?: left

            // 20-byte header + 2 * 240 * 2-byte uint16 samples = 980 bytes written in one syscall
            val buf = ByteBuffer.allocate(20 + size * 4).order(ByteOrder.BIG_ENDIAN)
            buf.putInt(MAGIC)
            buf.putInt(VERSION_V2_UINT16)
            buf.putDouble(data.maxAmplitude)
            buf.putInt(size)

            for (i in 0 until size) {
                val q = (left.getOrElse(i) { 0.0 } * invMax).roundToInt().coerceIn(0, 65535)
                buf.putShort(q.toShort())
            }
            for (i in 0 until size) {
                val q = (right.getOrElse(i) { 0.0 } * invMax).roundToInt().coerceIn(0, 65535)
                buf.putShort(q.toShort())
            }

            FileOutputStream(tempFile).use { out ->
                out.write(buf.array())
            }
            if (tempFile.exists()) {
                if (file.exists()) file.delete()
                if (tempFile.renameTo(file)) {
                    cachedKeys.add(key)
                }
            }
        } catch (e: Exception) {
            logger.warn(e) { "Failed to save waveform cache for ${song.title}" }
            try { tempFile.delete() } catch (_: Exception) {}
        }
    }
}
