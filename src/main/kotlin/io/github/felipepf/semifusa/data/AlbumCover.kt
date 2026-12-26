package io.github.felipepf.semifusa.data

import android.content.ContentUris
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.felipepf.semifusa.AppContextHolder
import io.github.felipepf.semifusa.ui.SemifusaTheme
import io.github.felipepf.semifusa.utils.*
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import org.jaudiotagger.audio.AudioFileIO
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readBytes

private val logger = KotlinLogging.logger {}

private const val PREVIEW_SIZE = 256
private val COVER_FILE_NAMES = listOf("cover", "folder", "album", "front")
private val COVER_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

@Stable
@Immutable
class RawImage(val bytes: ByteArray) {
    private val hc: Int = bytes.fastHashCode()

    override fun equals(other: Any?): Boolean {
        return other is RawImage && other.hc == hc && other.bytes.contentEquals(bytes)
    }

    override fun hashCode(): Int {
        return hc
    }
}

sealed interface AlbumCover {
    val fullWidth: Int
    val fullHeight: Int
    val previewImage: ImageBitmap
    val colorPalette: List<Color>
    val colorScheme: SemifusaTheme.ColorSchemeContainer

    suspend fun decodeFullImage(
        song: Song,
        targetW: Int,
        targetH: Int,
        currentDecodedImage: ImageBitmap? = null
    ): ImageBitmap?

    @Stable
    @Immutable
    data class File(
        override val fullWidth: Int,
        override val fullHeight: Int,
        val file: Path,
        override val previewImage: ImageBitmap,
        val precomputedPalette: List<Color>? = null,
    ) : AlbumCover {
        override val colorPalette: List<Color> = precomputedPalette ?: previewImage.palette(4)
        override val colorScheme: SemifusaTheme.ColorSchemeContainer by lazy(LazyThreadSafetyMode.PUBLICATION) {
            SemifusaTheme.colorScheme(colorPalette.map { it.hsb() })
        }

        override suspend fun decodeFullImage(
            song: Song,
            targetW: Int,
            targetH: Int,
            currentDecodedImage: ImageBitmap?
        ): ImageBitmap? {
            return decode(
                logTag = file,
                targetW = targetW,
                targetH = targetH,
                currentDecodedImage = currentDecodedImage,
            ) {
                decodeByteArrayToBitmap(file.readBytes(), targetW, targetH, preferHardware = true)
            }
        }
    }

    @Stable
    @Immutable
    data class UriBacked(
        override val fullWidth: Int,
        override val fullHeight: Int,
        val uri: Uri,
        override val previewImage: ImageBitmap,
        val precomputedPalette: List<Color>? = null,
    ) : AlbumCover {
        override val colorPalette: List<Color> = precomputedPalette ?: previewImage.palette(4)
        override val colorScheme: SemifusaTheme.ColorSchemeContainer by lazy(LazyThreadSafetyMode.PUBLICATION) {
            SemifusaTheme.colorScheme(colorPalette.map { it.hsb() })
        }

        override suspend fun decodeFullImage(
            song: Song,
            targetW: Int,
            targetH: Int,
            currentDecodedImage: ImageBitmap?
        ): ImageBitmap? {
            return decode(
                logTag = uri,
                targetW = targetW,
                targetH = targetH,
                currentDecodedImage = currentDecodedImage,
            ) {
                val uriBitmap = AppContextHolder.appContext?.let { ctx ->
                    try {
                        ctx.contentResolver.openInputStream(uri)?.use { stream ->
                            decodeByteArrayToBitmap(stream.readBytes(), targetW, targetH, preferHardware = true)
                        }
                    } catch (_: Exception) {
                        null
                    }
                }
                if (uriBitmap != null && uriBitmap.width >= targetW && uriBitmap.height >= targetH) {
                    return@decode uriBitmap
                }
                val embeddedBitmap = extractHighResCoverBytes(song)?.let {
                    decodeByteArrayToBitmap(it, targetW, targetH, preferHardware = true)
                }
                when {
                    embeddedBitmap != null && uriBitmap != null -> {
                        if (embeddedBitmap.width.toLong() * embeddedBitmap.height >= uriBitmap.width.toLong() * uriBitmap.height) {
                            uriBitmap.recycle()
                            embeddedBitmap
                        } else {
                            embeddedBitmap.recycle()
                            uriBitmap
                        }
                    }
                    embeddedBitmap != null -> embeddedBitmap
                    else -> uriBitmap
                }
            }
        }
    }

    @Stable
    @Immutable
    class SongBacked(
        override val fullWidth: Int,
        override val fullHeight: Int,
        override val previewImage: ImageBitmap,
        precomputedPalette: List<Color>? = null,
    ) : AlbumCover {
        override val colorPalette: List<Color> = precomputedPalette ?: previewImage.palette(4)
        override val colorScheme: SemifusaTheme.ColorSchemeContainer by lazy(LazyThreadSafetyMode.PUBLICATION) {
            SemifusaTheme.colorScheme(colorPalette.map { it.hsb() })
        }

        fun getRawBytes(song: Song): ByteArray? = extractHighResCoverBytes(song)

        override suspend fun decodeFullImage(
            song: Song,
            targetW: Int,
            targetH: Int,
            currentDecodedImage: ImageBitmap?
        ): ImageBitmap? {
            return decode(
                logTag = song.file,
                targetW = targetW,
                targetH = targetH,
                currentDecodedImage = currentDecodedImage,
            ) {
                getRawBytes(song)?.let {
                    decodeByteArrayToBitmap(it, targetW, targetH, preferHardware = true)
                }
            }
        }
    }
}

fun AlbumCover.loadHighResBytes(song: Song): ByteArray? {
    return when (this) {
        is AlbumCover.File -> {
            try {
                if (file.exists()) file.readBytes() else extractHighResCoverBytes(song)
            } catch (_: Exception) {
                extractHighResCoverBytes(song)
            }
        }
        is AlbumCover.UriBacked -> {
            val embedded = extractHighResCoverBytes(song)
            val fromUri = AppContextHolder.appContext?.let { ctx ->
                try {
                    ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                } catch (_: Exception) {
                    null
                }
            }
            when {
                embedded != null && fromUri != null -> {
                    if (embedded.size >= fromUri.size) embedded else fromUri
                }
                embedded != null -> embedded
                else -> fromUri
            }
        }
        is AlbumCover.SongBacked -> getRawBytes(song)
    }
}

private fun extractHighResCoverBytes(song: Song): ByteArray? {
    try {
        val retriever = MediaMetadataRetriever()
        try {
            val ctx = AppContextHolder.appContext
            val pathStr = song.file.toString()
            when {
                ctx != null && pathStr.startsWith("/mediastore/") -> {
                    val mediaId = pathStr.removePrefix("/mediastore/").substringBefore('/').toLongOrNull()
                    if (mediaId != null) {
                        val mediaUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaId)
                        retriever.setDataSource(ctx, mediaUri)
                    }
                }
                ctx != null && pathStr.startsWith("content://") -> {
                    retriever.setDataSource(ctx, Uri.parse(pathStr))
                }
                song.file.exists() -> {
                    retriever.setDataSource(song.file.toFile().absolutePath)
                }
            }
            retriever.embeddedPicture?.let { return it }
        } finally {
            retriever.release()
        }
    } catch (_: Exception) {
    }
    try {
        if (song.file.exists()) {
            val audioFileTag = AudioFileIO.read(song.file.toFile()).tag
            audioFileTag?.firstArtwork?.binaryData?.let { return it }
        }
    } catch (_: Exception) {
    }
    try {
        val parent = song.file.parent
        if (parent != null && parent.exists()) {
            Files.newDirectoryStream(parent).use { stream ->
                val candidates = stream.filter { p ->
                    p.extension.lowercase() in COVER_EXTENSIONS
                }
                val best = candidates.maxByOrNull { p ->
                    val idx = COVER_FILE_NAMES.indexOf(p.nameWithoutExtension.lowercase())
                    if (idx >= 0) COVER_FILE_NAMES.size - idx else 0
                }
                if (best != null) {
                    return best.readBytes()
                }
            }
        }
    } catch (_: Exception) {
    }
    return null
}

private val fullImageDecodeSemaphore = Semaphore(4)

private suspend fun AlbumCover.decode(
    logTag: Any,
    targetW: Int,
    targetH: Int,
    currentDecodedImage: ImageBitmap?,
    decoder: suspend () -> Bitmap?,
): ImageBitmap? {
    val fallback =
        if (currentDecodedImage != null && currentDecodedImage.width > previewImage.width && currentDecodedImage.height > previewImage.height) {
            currentDecodedImage
        } else {
            previewImage
        }
    return if (fallback.width >= targetW && fallback.height >= targetH) {
        fallback
    } else if (this !is AlbumCover.UriBacked && fallback.width == fullWidth && fallback.height == fullHeight) {
        fallback
    } else {
        fullImageDecodeSemaphore.withPermit {
            withContext(Dispatchers.IO) {
                try {
                    logger.debugElapsed("Decoding Full Image $logTag at $targetW:$targetH") {
                        val image = decoder() ?: return@debugElapsed null
                        val isHardware = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                            image.config == Bitmap.Config.HARDWARE
                        if (isHardware) {
                            image.asImageBitmap()
                        } else {
                            image.scaleToMin(targetW, targetH).asImageBitmap()
                        }
                    }
                } catch (e: Exception) {
                    logger.error(e) { "Error decoding image $logTag" }
                    null
                }
            }
        }
    }
}

class CoversDecoder(
    private val coroutineScope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val decodeSemaphore = Semaphore(4)
    private val jobs = mutableMapOf<RawImage, Deferred<AlbumCover?>>()
    private val uriJobs = mutableMapOf<Uri, Deferred<AlbumCover?>>()

    suspend fun decode(img: ByteArray): Deferred<AlbumCover?> {
        val rawImg = RawImage(img)
        return mutex.withLock {
            jobs.getOrPut(rawImg) {
                coroutineScope.async(Dispatchers.Default) {
                    decodeSemaphore.withPermit {
                        try {
                            val info = decodeByteArrayWithInfo(
                                img,
                                targetMinWidth = PREVIEW_SIZE,
                                targetMinHeight = PREVIEW_SIZE,
                                preferHardware = false,
                            ) ?: return@withPermit null
                            val previewImage = info.bitmap.asImageBitmap()
                            AlbumCover.SongBacked(
                                fullWidth = info.originalWidth,
                                fullHeight = info.originalHeight,
                                previewImage = previewImage,
                            )
                        } catch (e: Exception) {
                            logger.error { e.message }
                            null
                        }
                    }
                }
            }
        }
    }

    suspend fun decodeUri(uri: Uri): Deferred<AlbumCover?> {
        return mutex.withLock {
            uriJobs.getOrPut(uri) {
                coroutineScope.async(Dispatchers.IO) {
                    decodeSemaphore.withPermit {
                        try {
                            val ctx = AppContextHolder.appContext ?: return@withPermit null
                            val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                ?: return@withPermit null
                            val info = decodeByteArrayWithInfo(
                                bytes,
                                targetMinWidth = PREVIEW_SIZE,
                                targetMinHeight = PREVIEW_SIZE,
                                preferHardware = false,
                            ) ?: return@withPermit null
                            val previewImage = info.bitmap.asImageBitmap()
                            AlbumCover.UriBacked(
                                fullWidth = info.originalWidth,
                                fullHeight = info.originalHeight,
                                uri = uri,
                                previewImage = previewImage,
                            )
                        } catch (_: Exception) {
                            null
                        }
                    }
                }
            }
        }
    }

    fun decode(file: Path): Deferred<AlbumCover?> {
        return coroutineScope.async(Dispatchers.IO) {
            decodeSemaphore.withPermit {
                try {
                    val info = decodeByteArrayWithInfo(
                        file.readBytes(),
                        targetMinWidth = PREVIEW_SIZE,
                        targetMinHeight = PREVIEW_SIZE,
                        preferHardware = false,
                    ) ?: return@withPermit null
                    val previewImage = info.bitmap.asImageBitmap()
                    AlbumCover.File(
                        fullWidth = info.originalWidth,
                        fullHeight = info.originalHeight,
                        file = file,
                        previewImage = previewImage,
                    )
                } catch (e: Exception) {
                    logger.error { e.message }
                    null
                }
            }
        }
    }
}
