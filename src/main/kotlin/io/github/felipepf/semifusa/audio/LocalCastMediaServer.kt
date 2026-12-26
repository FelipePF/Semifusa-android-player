package io.github.felipepf.semifusa.audio

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.ui.graphics.asAndroidBitmap
import io.github.felipepf.semifusa.data.Song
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
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.io.path.extension

/**
 * Minimal, zero-dependency local HTTP media server for streaming local audio files and album art
 * to Chromecast / Google Home / Google TV devices over the home Wi-Fi LAN.
 *
 * - Runs ONLY while a Cast session is active (0% idle CPU/sockets when disconnected).
 * - Supports HTTP 206 Partial Content (Range) + HEAD probes so Chromecast seeking works cleanly.
 * - Protected by a per-session random URL token.
 */
object LocalCastMediaServer {
    private const val TAG = "LocalCastMediaServer"

    @Volatile
    private var serverSocket: ServerSocket? = null
    @Volatile
    private var acceptThread: Thread? = null
    @Volatile
    private var workerPool: ExecutorService? = null
    @Volatile
    private var sessionToken: String = ""
    @Volatile
    private var currentTrackId: String = ""
    @Volatile
    private var currentAudioFile: File? = null
    @Volatile
    private var currentAudioMime: String = "audio/mpeg"
    @Volatile
    private var currentCoverJpeg: ByteArray? = null
    @Volatile
    private var currentLyricsVtt: ByteArray? = null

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
        currentAudioFile = null
        currentCoverJpeg = null
        currentLyricsVtt = null
        currentTrackId = ""
    }

    data class CastMediaUrls(
        val audioUrl: String,
        val coverUrl: String?,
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
        val coverBytes = song.cover?.previewImage?.let { img ->
            try {
                val baos = ByteArrayOutputStream()
                img.asAndroidBitmap().compress(Bitmap.CompressFormat.JPEG, 88, baos)
                baos.toByteArray()
            } catch (_: Throwable) {
                null
            }
        }
        val vttBytes = lyricsVttContent?.takeIf { it.isNotBlank() }?.toByteArray(Charsets.UTF_8)

        currentTrackId = trackId
        currentAudioFile = file
        currentAudioMime = mime
        currentCoverJpeg = coverBytes
        currentLyricsVtt = vttBytes

        val base = "http://$ip:$port/$sessionToken"
        return CastMediaUrls(
            audioUrl = "$base/audio/$trackId",
            coverUrl = if (coverBytes != null) "$base/cover/$trackId.jpg" else null,
            lyricsVttUrl = if (vttBytes != null) "$base/lyrics/$trackId.vtt" else null,
            mimeType = mime,
        )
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
            socket.soTimeout = 15_000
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
                    val file = currentAudioFile
                    if (file == null || !file.exists()) {
                        writeSimpleStatus(out, "404 Not Found")
                        return
                    }
                    serveAudioFile(out, file, currentAudioMime, rangeHeader, headOnly = (method == "HEAD"))
                }

                subPath.startsWith("cover/") -> {
                    val bytes = currentCoverJpeg
                    if (bytes == null) {
                        writeSimpleStatus(out, "404 Not Found")
                        return
                    }
                    val headers = buildString {
                        append("HTTP/1.1 200 OK\r\n")
                        append("Content-Type: image/jpeg\r\n")
                        append("Content-Length: ${bytes.size}\r\n")
                        append("Access-Control-Allow-Origin: *\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    out.write(headers.toByteArray(Charsets.ISO_8859_1))
                    if (method != "HEAD") {
                        out.write(bytes)
                    }
                    out.flush()
                }

                subPath.startsWith("lyrics/") -> {
                    val bytes = currentLyricsVtt
                    if (bytes == null) {
                        writeSimpleStatus(out, "404 Not Found")
                        return
                    }
                    val headers = buildString {
                        append("HTTP/1.1 200 OK\r\n")
                        append("Content-Type: text/vtt; charset=utf-8\r\n")
                        append("Content-Length: ${bytes.size}\r\n")
                        append("Access-Control-Allow-Origin: *\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    out.write(headers.toByteArray(Charsets.ISO_8859_1))
                    if (method != "HEAD") {
                        out.write(bytes)
                    }
                    out.flush()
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
