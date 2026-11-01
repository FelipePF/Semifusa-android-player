package io.github.mmarco94.tambourine.audio

import android.content.ContentUris
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.provider.MediaStore
import io.github.mmarco94.tambourine.AppContextHolder
import io.github.mmarco94.tambourine.data.Song
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.nio.ByteOrder
import kotlin.io.path.exists
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.ZERO
import kotlin.time.DurationUnit

private val logger = KotlinLogging.logger {}

class SongDecoder(
    val song: Song,
) {
    data class DecodedSongData(
        val waveformsPerChannel: List<DoubleArray>,
        val maxAmplitude: Double,
        val analyzedFrames: Long,
        val done: Boolean = false,
    ) {
        fun songSilenceStart(): Duration = ZERO
        fun songSilenceEnd(): Duration = ZERO
    }

    private val decodedSongDataFlow: MutableStateFlow<DecodedSongData?> = MutableStateFlow(null)
    val decodedSongData: StateFlow<DecodedSongData?> = decodedSongDataFlow

    fun start(scope: CoroutineScope) {
        scope.launch(Dispatchers.Default) {
            try {
                if (!decodeWithMediaExtractor(this)) {
                    emitFallbackWaveform()
                }
            } catch (e: Exception) {
                logger.debug { "Fallback waveform for ${song.title}: ${e.message}" }
                emitFallbackWaveform()
            }
        }
    }

    private fun decodeWithMediaExtractor(scope: CoroutineScope): Boolean {
        val extractor = MediaExtractor()
        try {
            val pathStr = song.file.toString()
            val ctx = AppContextHolder.appContext
            if (pathStr.startsWith("/mediastore/") && ctx != null) {
                val id = pathStr.removePrefix("/mediastore/").substringBefore('/').toLongOrNull() ?: return false
                val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                extractor.setDataSource(ctx, uri, null)
            } else if (song.file.exists()) {
                extractor.setDataSource(song.file.toFile().absolutePath)
            } else {
                return false
            }

            var audioTrackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val trackFormat = extractor.getTrackFormat(i)
                val mime = trackFormat.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = trackFormat
                    break
                }
            }
            if (audioTrackIndex < 0 || format == null) return false
            extractor.selectTrack(audioTrackIndex)

            val mime = format.getString(MediaFormat.KEY_MIME) ?: return false
            val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
            } else 2

            val totalUs = (song.length.toDouble(DurationUnit.MICROSECONDS)).toLong().coerceAtLeast(1_000_000L)
            val stepUs = (totalUs / WAVEFORM_SIZE).coerceAtLeast(10_000L)

            val waveforms = List(channels) { DoubleArray(WAVEFORM_SIZE) }
            val codec = MediaCodec.createDecoderByType(mime)
            try {
                codec.configure(format, null, null, 0)
                codec.start()
                val bufferInfo = MediaCodec.BufferInfo()
                var maxVal = 0.05

                for (bucket in 0 until WAVEFORM_SIZE) {
                    if (!scope.isActive) return true
                    val targetUs = bucket * stepUs
                    extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                    codec.flush()

                    var bucketExtracted = false
                    var tries = 0
                    while (tries < 6 && !bucketExtracted && scope.isActive) {
                        tries++
                        val inIdx = codec.dequeueInputBuffer(5_000)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                val sampleSize = extractor.readSampleData(inBuf, 0)
                                if (sampleSize >= 0) {
                                    codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                    extractor.advance()
                                } else {
                                    codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                }
                            }
                        }

                        val outIdx = codec.dequeueOutputBuffer(bufferInfo, 5_000)
                        if (outIdx >= 0) {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && bufferInfo.size >= 2) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                val numShorts = shortBuf.remaining()
                                val frames = numShorts / channels
                                if (frames > 0) {
                                    for (ch in 0 until channels) {
                                        var sum = 0.0
                                        var count = 0
                                        var f = 0
                                        while (f < frames) {
                                            val sample = shortBuf.get(f * channels + ch).toInt()
                                            sum += abs(sample) / 32768.0
                                            count++
                                            f += 4
                                        }
                                        val avg = if (count > 0) sum / count else 0.0
                                        waveforms[ch][bucket] = avg
                                        if (avg > maxVal) maxVal = avg
                                    }
                                    bucketExtracted = true
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                        }
                    }

                    if (bucket % 24 == 0 || bucket == WAVEFORM_SIZE - 1) {
                        decodedSongDataFlow.value = DecodedSongData(
                            waveformsPerChannel = waveforms.map { it.copyOf() },
                            maxAmplitude = maxVal,
                            analyzedFrames = (bucket + 1).toLong(),
                            done = bucket == WAVEFORM_SIZE - 1,
                        )
                    }
                }
                return true
            } finally {
                try {
                    codec.stop()
                } catch (_: Exception) {
                }
                try {
                    codec.release()
                } catch (_: Exception) {
                }
            }
        } finally {
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun emitFallbackWaveform() {
        val rng = Random(song.title.hashCode() * 31 + song.length.inWholeMilliseconds.toInt())
        val left = DoubleArray(WAVEFORM_SIZE) { i ->
            val env = sin(Math.PI * (i + 1.0) / (WAVEFORM_SIZE + 1.0)).coerceAtLeast(0.15)
            (0.2 + rng.nextDouble(0.75)) * env
        }
        val right = DoubleArray(WAVEFORM_SIZE) { i ->
            val env = sin(Math.PI * (i + 1.0) / (WAVEFORM_SIZE + 1.0)).coerceAtLeast(0.15)
            (0.2 + rng.nextDouble(0.75)) * env
        }
        val maxVal = maxOf(left.maxOrNull() ?: 1.0, right.maxOrNull() ?: 1.0).coerceAtLeast(0.1)
        decodedSongDataFlow.value = DecodedSongData(
            waveformsPerChannel = listOf(left, right),
            maxAmplitude = maxVal,
            analyzedFrames = WAVEFORM_SIZE.toLong(),
            done = true,
        )
    }

    companion object {
        const val WAVEFORM_SIZE = 240
    }
}
