package io.github.felipepf.semifusa.audio

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.ui.graphics.asAndroidBitmap
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.data.loadHighResBytes
import io.github.felipepf.semifusa.utils.createBlurredBackgroundBitmap
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.io.path.extension

/**
 * Minimal, zero-dependency local HTTP media server for streaming local audio files,
 * full-resolution album artwork, and lightweight pre-blurred ambient backdrops
 * to Chromecast / Google Home / Google TV devices over the home Wi-Fi LAN.
 *
 * - Runs ONLY while a Cast session is active (0% idle CPU/sockets when disconnected).
 * - Supports HTTP 206 Partial Content (Range), HEAD probes, and CORS OPTIONS preflight.
 * - Keeps the last 4 tracks keyed by trackId so quick skips never corrupt in-flight transfers.
 * - Protected by a per-session random URL token.
 */
object LocalCastMediaServer {
    private const val TAG = "LocalCastMediaServer"
    private const val MAX_COVER_PX = 1080
    private const val BACKDROP_BLUR_PX = 96
    private const val MAX_CACHED_TRACKS = 4

    private data class HostedTrack(
        val audioFile: File,
        val mimeType: String,
        val coverJpeg: ByteArray?,
        val backdropJpeg: ByteArray?,
        val lyricsVtt: ByteArray?,
    )

    @Volatile
    private var serverSocket: ServerSocket? = null
    @Volatile
    private var acceptThread: Thread? = null
    @Volatile
    private var workerPool: ExecutorService? = null
    @Volatile
    private var sessionToken: String = ""

    private val hostedTracks: MutableMap<String, HostedTrack> = Collections.synchronizedMap(
        object : LinkedHashMap<String, HostedTrack>(MAX_CACHED_TRACKS + 1, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, HostedTrack>?): Boolean {
                return size > MAX_CACHED_TRACKS
            }
        }
    )

    val isRunning: Boolean
        get() = serverSocket?.isClosed == false

    @Synchronized
    fun ensureStarted(): Int {
        serverSocket?.takeIf { !it.isClosed }?.let { return it.localPort }

        sessionToken = UUID.randomUUID().toString().replace("-", "").take(16)
        val socket = ServerSocket(0)
        socket.reuseAddress = true
        serverSocket = socket
        val pool = Executors.newCachedThreadPool()
        workerPool = pool

        val thread = Thread({
            while (!socket.isClosed) {
                try {
                    val client = socket.accept()
                    pool.execute { handleClient(client) }
                } catch (_: Throwable) {
                    if (socket.isClosed) break
                }
            }
        }, "SemifusaCastHttp")
        thread.isDaemon = true
        thread.start()
        acceptThread = thread
        return socket.localPort
    }

    @Synchronized
    fun stop() {
        try {
            serverSocket?.close()
        } catch (_: Throwable) {
        }
        serverSocket = null
        acceptThread = null
        try {
            workerPool?.shutdownNow()
        } catch (_: Throwable) {
        }
        workerPool = null
        hostedTracks.clear()
    }

    data class CastMediaUrls(
        val audioUrl: String,
        val coverUrl: String?,
        val backdropUrl: String?,
        val lyricsVttUrl: String?,
        val mimeType: String,
    )

    fun registerSong(song: Song, lyricsVttContent: String? = null): CastMediaUrls? {
        val file = song.file.toFile()
        if (!file.exists() || !file.canRead()) return null
        val ip = resolveLanIpv4Address() ?: return null
        val port = ensureStarted()

        val trackId = UUID.randomUUID().toString().replace("-", "").take(10)
        val mime = guessMimeType(song)
        val (coverBytes, backdropBytes) = buildCoverAndBackdropJpegs(song)
        val vttBytes = lyricsVttContent?.takeIf { it.isNotBlank() }?.toByteArray(Charsets.UTF_8)

        hostedTracks[trackId] = HostedTrack(
            audioFile = file,
            mimeType = mime,
            coverJpeg = coverBytes,
            backdropJpeg = backdropBytes,
            lyricsVtt = vttBytes,
        )

        val base = "http://$ip:$port/$sessionToken"
        return CastMediaUrls(
            audioUrl = "$base/audio/$trackId",
            coverUrl = if (coverBytes != null) "$base/cover/$trackId.jpg" else null,
            backdropUrl = if (backdropBytes != null) "$base/backdrop/$trackId.jpg" else null,
            lyricsVttUrl = if (vttBytes != null) "$base/lyrics/$trackId.vtt" else null,
            mimeType = mime,
        )
    }

    private fun buildCoverAndBackdropJpegs(song: Song): Pair<ByteArray?, ByteArray?> {
        val cover = song.cover ?: return null to null
        var highResBitmap: Bitmap? = null
        var shouldRecycleHighRes = false
        try {
            val rawBytes = try {
                cover.loadHighResBytes(song)
            } catch (_: Throwable) {
                null
            }
            if (rawBytes != null && rawBytes.isNotEmpty()) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
                var sample = 1
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                while (maxDim / (sample * 2) >= MAX_COVER_PX) {
                    sample *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                if (decoded != null) {
                    val curMax = maxOf(decoded.width, decoded.height)
                    if (curMax > MAX_COVER_PX) {
                        val scale = MAX_COVER_PX.toFloat() / curMax.toFloat()
                        val w = (decoded.width * scale).toInt().coerceAtLeast(1)
                        val h = (decoded.height * scale).toInt().coerceAtLeast(1)
                        val scaled = Bitmap.createScaledBitmap(decoded, w, h, true)
                        if (scaled !== decoded) decoded.recycle()
                        highResBitmap = scaled
                    } else {
                        highResBitmap = decoded
                    }
                    shouldRecycleHighRes = true
                }
            }

            // Fallback to previewImage only if high-res source couldn't be decoded
            val sourceBitmap = highResBitmap ?: try {
                cover.previewImage.asAndroidBitmap()
            } catch (_: Throwable) {
                null
            } ?: return null to null

            val coverJpeg = ByteArrayOutputStream().use { baos ->
                sourceBitmap.compress(Bitmap.CompressFormat.JPEG, 92, baos)
                baos.toByteArray()
            }

            // Pre-blur a tiny 96x96 ambient backdrop on the phone (~2ms, ~3KB) so Chromecast TV
            // renders an ultra-smooth ambient background with ZERO CSS filter:blur GPU lag.
            val backdropJpeg = try {
                val blurSource = try {
                    cover.previewImage.asAndroidBitmap()
                } catch (_: Throwable) {
                    sourceBitmap
                }
                val blurred = createBlurredBackgroundBitmap(
                    source = blurSource,
                    targetSize = BACKDROP_BLUR_PX,
                    radius = 10,
                )
                try {
                    ByteArrayOutputStream().use { baos ->
                        blurred.compress(Bitmap.CompressFormat.JPEG, 82, baos)
                        baos.toByteArray()
                    }
                } finally {
                    blurred.recycle()
                }
            } catch (_: Throwable) {
                null
            }

            return coverJpeg to backdropJpeg
        } catch (_: Throwable) {
            return null to null
        } finally {
            if (shouldRecycleHighRes) {
                try {
                    highResBitmap?.recycle()
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun resolveLanIpv4Address(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            var fallback: String? = null
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                val name = iface.name.lowercase(Locale.US)
                for (addr in iface.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        val host = addr.hostAddress ?: continue
                        if (name.startsWith("wlan") || name.startsWith("eth")) {
                            return host
                        }
                        if (fallback == null) fallback = host
                    }
                }
            }
            fallback
        } catch (e: Exception) {
            Log.w(TAG, "Failed to resolve LAN IP", e)
            null
        }
    }

    private fun guessMimeType(song: Song): String {
        return when (song.file.extension.trim().lowercase(Locale.US)) {
            "flac" -> "audio/flac"
            "mp3" -> "audio/mpeg"
            "m4a", "mp4", "aac", "alac" -> "audio/mp4"
            "ogg", "oga" -> "audio/ogg"
            "opus" -> "audio/opus"
            "wav" -> "audio/wav"
            "webm" -> "audio/webm"
            else -> "audio/mpeg"
        }
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = 45_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.ISO_8859_1))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) return
            val method = parts[0].uppercase(Locale.US)
            val path = parts[1].substringBefore('?')

            var rangeHeader: String? = null
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Range:", ignoreCase = true)) {
                    rangeHeader = line.substringAfter(':').trim()
                }
            }

            val out = socket.getOutputStream()
            if (method == "OPTIONS") {
                val headers = buildString {
                    append("HTTP/1.1 204 No Content\r\n")
                    append("Access-Control-Allow-Origin: *\r\n")
                    append("Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n")
                    append("Access-Control-Allow-Headers: Range, Origin, Content-Type, Accept\r\n")
                    append("Access-Control-Expose-Headers: Content-Length, Content-Range, Accept-Ranges\r\n")
                    append("Access-Control-Max-Age: 86400\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(headers.toByteArray(Charsets.ISO_8859_1))
                out.flush()
                return
            }

            val expectedPrefix = "/$sessionToken/"
            if (!path.startsWith(expectedPrefix)) {
                writeSimpleStatus(out, "403 Forbidden")
                return
            }

            val subPath = path.removePrefix(expectedPrefix)
            when {
                subPath.startsWith("audio/") -> {
                    val trackId = subPath.removePrefix("audio/").substringBefore('.')
                    val track = hostedTracks[trackId]
                    if (track == null || !track.audioFile.exists()) {
                        writeSimpleStatus(out, "404 Not Found")
                        return
                    }
                    serveAudioFile(out, track.audioFile, track.mimeType, rangeHeader, headOnly = (method == "HEAD"))
                }

                subPath.startsWith("cover/") -> {
                    val trackId = subPath.removePrefix("cover/").substringBefore('.')
                    val bytes = hostedTracks[trackId]?.coverJpeg
                    if (bytes == null) {
                        writeSimpleStatus(out, "404 Not Found")
                        return
                    }
                    serveBytes(out, bytes, "image/jpeg", headOnly = (method == "HEAD"))
                }

                subPath.startsWith("backdrop/") -> {
                    val trackId = subPath.removePrefix("backdrop/").substringBefore('.')
                    val bytes = hostedTracks[trackId]?.backdropJpeg
                    if (bytes == null) {
                        writeSimpleStatus(out, "404 Not Found")
                        return
                    }
                    serveBytes(out, bytes, "image/jpeg", headOnly = (method == "HEAD"))
                }

                subPath.startsWith("lyrics/") -> {
                    val trackId = subPath.removePrefix("lyrics/").substringBefore('.')
                    val bytes = hostedTracks[trackId]?.lyricsVtt
                    if (bytes == null) {
                        writeSimpleStatus(out, "404 Not Found")
                        return
                    }
                    serveBytes(out, bytes, "text/vtt; charset=utf-8", headOnly = (method == "HEAD"))
                }

                else -> writeSimpleStatus(out, "404 Not Found")
            }
        } catch (_: Throwable) {
            // Normal when Cast closes connection early on seek/track skip
        } finally {
            try {
                socket.close()
            } catch (_: Throwable) {
            }
        }
    }

    private fun serveBytes(
        out: OutputStream,
        bytes: ByteArray,
        contentType: String,
        headOnly: Boolean,
    ) {
        val headers = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Cache-Control: public, max-age=3600\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(headers.toByteArray(Charsets.ISO_8859_1))
        if (!headOnly) {
            out.write(bytes)
        }
        out.flush()
    }

    private fun serveAudioFile(
        out: OutputStream,
        file: File,
        mime: String,
        rangeHeader: String?,
        headOnly: Boolean,
    ) {
        val fileLength = file.length()
        if (fileLength <= 0L) {
            writeSimpleStatus(out, "404 Not Found")
            return
        }

        var start = 0L
        var end = fileLength - 1L
        var isPartial = false

        if (rangeHeader != null && rangeHeader.startsWith("bytes=", ignoreCase = true)) {
            val rangeSpec = rangeHeader.substringAfter('=').substringBefore(',').trim()
            val dash = rangeSpec.indexOf('-')
            if (dash >= 0) {
                val startStr = rangeSpec.substring(0, dash).trim()
                val endStr = rangeSpec.substring(dash + 1).trim()
                val parsedStart = startStr.toLongOrNull()
                val parsedEnd = endStr.toLongOrNull()
                if (parsedStart != null) {
                    start = parsedStart.coerceIn(0L, fileLength - 1L)
                    end = (parsedEnd ?: (fileLength - 1L)).coerceIn(start, fileLength - 1L)
                    isPartial = true
                } else if (parsedEnd != null && parsedEnd > 0L) {
                    start = (fileLength - parsedEnd).coerceAtLeast(0L)
                    end = fileLength - 1L
                    isPartial = true
                }
            }
        }

        val contentLength = (end - start + 1L).coerceAtLeast(0L)
        val headers = buildString {
            append(if (isPartial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
            append("Content-Type: $mime\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Content-Length: $contentLength\r\n")
            if (isPartial) {
                append("Content-Range: bytes $start-$end/$fileLength\r\n")
            }
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Expose-Headers: Content-Length, Content-Range, Accept-Ranges\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(headers.toByteArray(Charsets.ISO_8859_1))
        if (headOnly) {
            out.flush()
            return
        }

        RandomAccessFile(file, "r").use { raf ->
            raf.seek(start)
            val buffer = ByteArray(64 * 1024)
            var remaining = contentLength
            while (remaining > 0L) {
                val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                val read = raf.read(buffer, 0, toRead)
                if (read <= 0) break
                out.write(buffer, 0, read)
                remaining -= read
            }
            out.flush()
        }
    }

    private fun writeSimpleStatus(out: OutputStream, status: String) {
        val resp = "HTTP/1.1 $status\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        out.write(resp.toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }
}
