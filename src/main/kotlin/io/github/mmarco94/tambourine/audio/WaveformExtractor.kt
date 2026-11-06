package io.github.mmarco94.tambourine.audio

import android.content.ContentUris
import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.MediaStore
import io.github.mmarco94.tambourine.data.Song
import io.github.oshai.kotlinlogging.KotlinLogging
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

private val logger = KotlinLogging.logger {}

object WaveformExtractor {

    private const val TIMEOUT_US = 2500L
    private const val MAX_DURATION_US = 30L * 60 * 1_000_000L // Cap at 30 minutes to prevent excessive CPU

    fun extract(
        context: Context,
        song: Song,
        isCancelled: () -> Boolean,
    ): SongDecoder.DecodedSongData? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null

        try {
            val pathStr = song.file.toString()
            when {
                pathStr.startsWith("/mediastore/") -> {
                    val mediaId = pathStr.removePrefix("/mediastore/").substringBefore('/').toLongOrNull() ?: return null
                    val mediaUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaId)
                    extractor.setDataSource(context, mediaUri, null)
                }
                pathStr.startsWith("content://") -> {
                    extractor.setDataSource(context, Uri.parse(pathStr), null)
                }
                song.file.toFile().exists() -> {
                    extractor.setDataSource(song.file.toFile().absolutePath)
                }
                else -> return null
            }

            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = format
                    break
                }
            }

            if (audioTrackIndex < 0 || audioFormat == null) return null
            extractor.selectTrack(audioTrackIndex)

            val mime = audioFormat.getString(MediaFormat.KEY_MIME) ?: return null
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(audioFormat, null, null, 0)
            codec.start()

            val rawDurationUs = if (audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
                audioFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                song.length.inWholeMicroseconds
            }
            val durationUs = rawDurationUs.coerceIn(1_000_000L, MAX_DURATION_US)

            val leftPeaks = DoubleArray(SongDecoder.WAVEFORM_SIZE)
            val rightPeaks = DoubleArray(SongDecoder.WAVEFORM_SIZE)
            val leftSumSq = DoubleArray(SongDecoder.WAVEFORM_SIZE)
            val rightSumSq = DoubleArray(SongDecoder.WAVEFORM_SIZE)
            val sampleCounts = IntArray(SongDecoder.WAVEFORM_SIZE)

            var channelCount = if (audioFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else 2
            var sampleRate = if (audioFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else 44100
            if (sampleRate <= 0) sampleRate = 44100
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            val bufferInfo = MediaCodec.BufferInfo()
            var sawInputEOS = false
            var sawOutputEOS = false
            var triesWithoutOutput = 0

            while (!sawOutputEOS && !isCancelled() && triesWithoutOutput < 100) {
                if (!sawInputEOS) {
                    val inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val inputBuffer = codec.getInputBuffer(inputIndex)
                        if (inputBuffer != null) {
                            val sampleSize = extractor.readSampleData(inputBuffer, 0)
                            if (sampleSize < 0) {
                                sawInputEOS = true
                                codec.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            } else {
                                val presentationTimeUs = extractor.sampleTime
                                codec.queueInputBuffer(inputIndex, 0, sampleSize, presentationTimeUs, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outputIndex = codec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
                when {
                    outputIndex >= 0 -> {
                        triesWithoutOutput = 0
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            sawOutputEOS = true
                        }
                        if (bufferInfo.size > 0) {
                            val outputBuffer = codec.getOutputBuffer(outputIndex)
                            if (outputBuffer != null) {
                                outputBuffer.position(bufferInfo.offset)
                                outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
                                outputBuffer.order(ByteOrder.LITTLE_ENDIAN)

                                val timePerFrameUs = 1_000_000.0 / sampleRate.toDouble()
                                val step = 4

                                if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                                    val floatBuf = outputBuffer.asFloatBuffer()
                                    val totalFrames = floatBuf.remaining() / channelCount
                                    var f = 0
                                    while (f < totalFrames) {
                                        val frameTimeUs = bufferInfo.presentationTimeUs + (f * timePerFrameUs).toLong()
                                        val bin = ((frameTimeUs * SongDecoder.WAVEFORM_SIZE) / durationUs).toInt().coerceIn(0, SongDecoder.WAVEFORM_SIZE - 1)
                                        val idx = f * channelCount
                                        if (channelCount >= 2) {
                                            val l = abs(floatBuf.get(idx)).toDouble().coerceIn(0.0, 1.0)
                                            val r = abs(floatBuf.get(idx + 1)).toDouble().coerceIn(0.0, 1.0)
                                            leftSumSq[bin] += l * l
                                            rightSumSq[bin] += r * r
                                            sampleCounts[bin]++
                                            if (l > leftPeaks[bin]) leftPeaks[bin] = l
                                            if (r > rightPeaks[bin]) rightPeaks[bin] = r
                                        } else {
                                            val m = abs(floatBuf.get(idx)).toDouble().coerceIn(0.0, 1.0)
                                            leftSumSq[bin] += m * m
                                            rightSumSq[bin] += m * m
                                            sampleCounts[bin]++
                                            if (m > leftPeaks[bin]) leftPeaks[bin] = m
                                            if (m > rightPeaks[bin]) rightPeaks[bin] = m
                                        }
                                        f += step
                                    }
                                } else {
                                    // Standard 16-bit PCM
                                    val shortBuf = outputBuffer.asShortBuffer()
                                    val totalFrames = shortBuf.remaining() / channelCount
                                    var f = 0
                                    while (f < totalFrames) {
                                        val frameTimeUs = bufferInfo.presentationTimeUs + (f * timePerFrameUs).toLong()
                                        val bin = ((frameTimeUs * SongDecoder.WAVEFORM_SIZE) / durationUs).toInt().coerceIn(0, SongDecoder.WAVEFORM_SIZE - 1)
                                        val idx = f * channelCount
                                        if (channelCount >= 2) {
                                            val l = abs(shortBuf.get(idx).toInt()) / 32768.0
                                            val r = abs(shortBuf.get(idx + 1).toInt()) / 32768.0
                                            leftSumSq[bin] += l * l
                                            rightSumSq[bin] += r * r
                                            sampleCounts[bin]++
                                            if (l > leftPeaks[bin]) leftPeaks[bin] = l
                                            if (r > rightPeaks[bin]) rightPeaks[bin] = r
                                        } else {
                                            val m = abs(shortBuf.get(idx).toInt()) / 32768.0
                                            leftSumSq[bin] += m * m
                                            rightSumSq[bin] += m * m
                                            sampleCounts[bin]++
                                            if (m > leftPeaks[bin]) leftPeaks[bin] = m
                                            if (m > rightPeaks[bin]) rightPeaks[bin] = m
                                        }
                                        f += step
                                    }
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outputIndex, false)
                    }
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val newFormat = codec.outputFormat
                        if (newFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = newFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        if (newFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = newFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                        }
                        if (newFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = newFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                    }
                    outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (sawInputEOS) {
                            triesWithoutOutput++
                        }
                    }
                }
            }

            if (isCancelled()) return null

            // Mescla picos de transientes com energia RMS para obter dinâmica musical real (evitando platô plano / efeito cano)
            for (i in 0 until SongDecoder.WAVEFORM_SIZE) {
                val c = sampleCounts[i]
                if (c > 0) {
                    val lRms = sqrt(leftSumSq[i] / c)
                    val rRms = sqrt(rightSumSq[i] / c)
                    // 40% pico (transientes de bateria/ataques) + 60% RMS (densidade harmônica percebida)
                    val lCombined = 0.40 * leftPeaks[i] + 0.60 * (lRms * 2.2).coerceIn(0.0, 1.0)
                    val rCombined = 0.40 * rightPeaks[i] + 0.60 * (rRms * 2.2).coerceIn(0.0, 1.0)
                    leftPeaks[i] = lCombined
                    rightPeaks[i] = rCombined
                }
            }

            // Smooth gaps/silence floors
            for (i in 0 until SongDecoder.WAVEFORM_SIZE) {
                if (leftPeaks[i] <= 0.0) {
                    val prev = if (i > 0) leftPeaks[i - 1] else 0.05
                    val next = if (i + 1 < SongDecoder.WAVEFORM_SIZE) leftPeaks[i + 1] else prev
                    leftPeaks[i] = ((prev + next) / 2.0).coerceAtLeast(0.02)
                }
                if (rightPeaks[i] <= 0.0) {
                    val prev = if (i > 0) rightPeaks[i - 1] else 0.05
                    val next = if (i + 1 < SongDecoder.WAVEFORM_SIZE) rightPeaks[i + 1] else prev
                    rightPeaks[i] = ((prev + next) / 2.0).coerceAtLeast(0.02)
                }
            }

            val maxVal = maxOf(leftPeaks.maxOrNull() ?: 1.0, rightPeaks.maxOrNull() ?: 1.0).coerceAtLeast(0.05)
            return SongDecoder.DecodedSongData(
                waveformsPerChannel = listOf(leftPeaks, rightPeaks),
                maxAmplitude = maxVal,
                analyzedFrames = 2L,
                done = true,
            )
        } catch (e: Exception) {
            logger.warn(e) { "Failed to extract waveform for ${song.title}" }
            return null
        } finally {
            try {
                codec?.stop()
            } catch (_: Exception) {}
            try {
                codec?.release()
            } catch (_: Exception) {}
            try {
                extractor.release()
            } catch (_: Exception) {}
        }
    }
}
