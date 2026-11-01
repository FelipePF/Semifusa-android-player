package io.github.mmarco94.tambourine.data

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.mmarco94.tambourine.AppContextHolder
import io.github.mmarco94.tambourine.ui.TambourineTheme
import io.github.mmarco94.tambourine.utils.*
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jaudiotagger.audio.AudioFileIO
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readBytes

private val logger = KotlinLogging.logger {}

private const val PREVIEW_SIZE = 256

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
    val colorScheme: TambourineTheme.ColorSchemeContainer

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
        override val colorScheme: TambourineTheme.ColorSchemeContainer =
            TambourineTheme.colorScheme(colorPalette.map { it.hsb() })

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
                decodeByteArrayToBitmap(file.readBytes())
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
        override val colorScheme: TambourineTheme.ColorSchemeContainer =
            TambourineTheme.colorScheme(colorPalette.map { it.hsb() })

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
                val ctx = AppContextHolder.appContext ?: return@decode null
                ctx.contentResolver.openInputStream(uri)?.use { stream ->
                    decodeByteArrayToBitmap(stream.readBytes())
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
        override val colorScheme: TambourineTheme.ColorSchemeContainer =
            TambourineTheme.colorScheme(colorPalette.map { it.hsb() })

        fun getRawBytes(song: Song): ByteArray? {
            try {
                val retriever = MediaMetadataRetriever()
                try {
                    val ctx = AppContextHolder.appContext
                    val uriStr = song.file.toString()
                    if (ctx != null && uriStr.startsWith("content://")) {
                        retriever.setDataSource(ctx, Uri.parse(uriStr))
                    } else if (song.file.exists()) {
                        retriever.setDataSource(song.file.toFile().absolutePath)
                    }
                    retriever.embeddedPicture?.let { return it }
                } finally {
                    retriever.release()
                }
            } catch (_: Exception) {
            }
            return try {
                if (song.file.exists()) {
                    val audioFileTag = AudioFileIO.read(song.file.toFile()).tag
                    audioFileTag?.firstArtwork?.binaryData
                } else null
            } catch (_: Exception) {
                null
            }
        }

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
                    decodeByteArrayToBitmap(it)
                }
            }
        }
    }
}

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
    } else if (fallback.width == fullWidth && fallback.height == fullHeight) {
        fallback
    } else {
        withContext(Dispatchers.Default) {
            try {
                logger.debugElapsed("Decoding Full Image $logTag at $targetW:$targetH") {
                    val image = decoder()
                    image?.scaleToMin(targetW, targetH)?.asImageBitmap()
                }
            } catch (e: Exception) {
                logger.error(e) { "Error decoding image $logTag" }
                null
            }
        }
    }
}

class CoversDecoder(
    private val coroutineScope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val jobs = mutableMapOf<RawImage, Deferred<AlbumCover?>>()
    private val uriJobs = mutableMapOf<Uri, Deferred<AlbumCover?>>()

    suspend fun decode(img: ByteArray): Deferred<AlbumCover?> {
        val rawImg = RawImage(img)
        return mutex.withLock {
            jobs.getOrPut(rawImg) {
                coroutineScope.async {
                    try {
                        val image = decodeByteArrayToBitmap(img) ?: return@async null
                        val previewImage = image.scaleToMin(PREVIEW_SIZE, PREVIEW_SIZE).asImageBitmap()
                        AlbumCover.SongBacked(
                            fullWidth = image.width,
                            fullHeight = image.height,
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

    suspend fun decodeUri(uri: Uri): Deferred<AlbumCover?> {
        return mutex.withLock {
            uriJobs.getOrPut(uri) {
                coroutineScope.async(Dispatchers.IO) {
                    try {
                        val ctx = AppContextHolder.appContext ?: return@async null
                        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: return@async null
                        val image = decodeByteArrayToBitmap(bytes) ?: return@async null
                        val previewImage = image.scaleToMin(PREVIEW_SIZE, PREVIEW_SIZE).asImageBitmap()
                        AlbumCover.UriBacked(
                            fullWidth = image.width,
                            fullHeight = image.height,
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

    fun decode(file: Path): Deferred<AlbumCover?> {
        return coroutineScope.async {
            try {
                val image = decodeByteArrayToBitmap(file.readBytes()) ?: return@async null
                val previewImage = image.scaleToMin(PREVIEW_SIZE, PREVIEW_SIZE).asImageBitmap()
                AlbumCover.File(
                    fullWidth = image.width,
                    fullHeight = image.height,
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
