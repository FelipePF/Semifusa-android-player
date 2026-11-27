package io.github.mmarco94.tambourine.audio

import android.content.ContentUris
import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Process
import android.provider.MediaStore
import io.github.mmarco94.tambourine.data.Song
import io.github.oshai.kotlinlogging.KotlinLogging
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

private val logger = KotlinLogging.logger {}

object WaveformExtractor {
    private const val TIMEOUT_US = 5_000L
    private const val MAX_DURATION_US = 3_600_000_000L // 1 hour cap

    fun extract(
        context: Context,
        song: Song,
        isCancelled: () -> Boolean = { false },
    ): SongDecoder.DecodedSongData? {
        val prevPriority = try {
            val p = Process.getThreadPriority(Process.myTid())
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            p
        } catch (_: Throwable) {
            null
        }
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

            val numBins = SongDecoder.WAVEFORM_SIZE
            // Integer accumulators for 16-bit PCM (eliminates per-sample Double divisions & conversions)
            val leftPeaksInt = IntArray(numBins)
            val rightPeaksInt = IntArray(numBins)
            val leftSumSqInt = LongArray(numBins)
            val rightSumSqInt = LongArray(numBins)

            // Floating-point accumulators used only if decoder outputs ENCODING_PCM_FLOAT
            var leftPeaksFloat: DoubleArray? = null
            var rightPeaksFloat: DoubleArray? = null
            var leftSumSqFloat: DoubleArray? = null
            var rightSumSqFloat: DoubleArray? = null

            val sampleCounts = IntArray(numBins)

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
            val step = 4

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

                                val ptsUs = bufferInfo.presentationTimeUs.coerceAtLeast(0L)

                                if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                                    if (leftPeaksFloat == null) {
                                        leftPeaksFloat = DoubleArray(numBins)
                                        rightPeaksFloat = DoubleArray(numBins)
                                        leftSumSqFloat = DoubleArray(numBins)
                                        rightSumSqFloat = DoubleArray(numBins)
                                    }
                                    val lPeaks = leftPeaksFloat
                                    val rPeaks = rightPeaksFloat!!
                                    val lSumSq = leftSumSqFloat!!
                                    val rSumSq = rightSumSqFloat!!

                                    val floatBuf = outputBuffer.asFloatBuffer()
                                    val totalFrames = floatBuf.remaining() / channelCount
                                    val endPtsUs = ptsUs + (totalFrames.toLong() * 1_000_000L) / sampleRate
                                    val startBin = ((ptsUs * numBins) / durationUs).toInt().coerceIn(0, numBins - 1)
                                    val endBin = ((endPtsUs * numBins) / durationUs).toInt().coerceIn(0, numBins - 1)

                                    var f = 0
                                    while (f < totalFrames) {
                                        val bin = if (startBin == endBin) {
                                            startBin
                                        } else {
                                            val frameTimeUs = ptsUs + (f.toLong() * 1_000_000L) / sampleRate
                                            ((frameTimeUs * numBins) / durationUs).toInt().coerceIn(0, numBins - 1)
                                        }
                                        val idx = f * channelCount
                                        if (channelCount >= 2) {
                                            val l = abs(floatBuf.get(idx)).toDouble().coerceIn(0.0, 1.0)
                                            val r = abs(floatBuf.get(idx + 1)).toDouble().coerceIn(0.0, 1.0)
                                            lSumSq[bin] += l * l
                                            rSumSq[bin] += r * r
                                            sampleCounts[bin]++
                                            if (l > lPeaks[bin]) lPeaks[bin] = l
                                            if (r > rPeaks[bin]) rPeaks[bin] = r
                                        } else {
                                            val m = abs(floatBuf.get(idx)).toDouble().coerceIn(0.0, 1.0)
                                            lSumSq[bin] += m * m
                                            rSumSq[bin] += m * m
                                            sampleCounts[bin]++
                                            if (m > lPeaks[bin]) lPeaks[bin] = m
                                            if (m > rPeaks[bin]) rPeaks[bin] = m
                                        }
                                        f += step
                                    }
                                } else {
                                    // Fast 16-bit PCM integer path: zero float divisions, local register accumulation when buffer falls in a single bin
                                    val shortBuf = outputBuffer.asShortBuffer()
                                    val totalFrames = shortBuf.remaining() / channelCount
                                    val endPtsUs = ptsUs + (totalFrames.toLong() * 1_000_000L) / sampleRate
                                    val startBin = ((ptsUs * numBins) / durationUs).toInt().coerceIn(0, numBins - 1)
                                    val endBin = ((endPtsUs * numBins) / durationUs).toInt().coerceIn(0, numBins - 1)

                                    if (startBin == endBin) {
                                        var sumSqL = leftSumSqInt[startBin]
                                        var sumSqR = rightSumSqInt[startBin]
                                        var peakL = leftPeaksInt[startBin]
                                        var peakR = rightPeaksInt[startBin]
                                        var count = sampleCounts[startBin]
                                        var f = 0

                                        if (channelCount >= 2) {
                                            while (f < totalFrames) {
                                                val idx = f * channelCount
                                                val sL = shortBuf.get(idx).toInt()
                                                val sR = shortBuf.get(idx + 1).toInt()
                                                val l = if (sL == -32768) 32768 else if (sL < 0) -sL else sL
                                                val r = if (sR == -32768) 32768 else if (sR < 0) -sR else sR
                                                sumSqL += l.toLong() * l.toLong()
                                                sumSqR += r.toLong() * r.toLong()
                                                if (l > peakL) peakL = l
                                                if (r > peakR) peakR = r
                                                count++
                                                f += step
                                            }
                                        } else {
                                            while (f < totalFrames) {
                                                val sM = shortBuf.get(f).toInt()
                                                val m = if (sM == -32768) 32768 else if (sM < 0) -sM else sM
                                                val sq = m.toLong() * m.toLong()
                                                sumSqL += sq
                                                sumSqR += sq
                                                if (m > peakL) peakL = m
                                                if (m > peakR) peakR = m
                                                count++
                                                f += step
                                            }
                                        }

                                        leftSumSqInt[startBin] = sumSqL
                                        rightSumSqInt[startBin] = sumSqR
                                        leftPeaksInt[startBin] = peakL
                                        rightPeaksInt[startBin] = peakR
                                        sampleCounts[startBin] = count
                                    } else {
                                        var f = 0
                                        while (f < totalFrames) {
                                            val frameTimeUs = ptsUs + (f.toLong() * 1_000_000L) / sampleRate
                                            val bin = ((frameTimeUs * numBins) / durationUs).toInt().coerceIn(0, numBins - 1)
                                            val idx = f * channelCount
                                            if (channelCount >= 2) {
                                                val sL = shortBuf.get(idx).toInt()
                                                val sR = shortBuf.get(idx + 1).toInt()
                                                val l = if (sL == -32768) 32768 else if (sL < 0) -sL else sL
                                                val r = if (sR == -32768) 32768 else if (sR < 0) -sR else sR
                                                leftSumSqInt[bin] += l.toLong() * l.toLong()
                                                rightSumSqInt[bin] += r.toLong() * r.toLong()
                                                sampleCounts[bin]++
                                                if (l > leftPeaksInt[bin]) leftPeaksInt[bin] = l
                                                if (r > rightPeaksInt[bin]) rightPeaksInt[bin] = r
                                            } else {
                                                val sM = shortBuf.get(idx).toInt()
                                                val m = if (sM == -32768) 32768 else if (sM < 0) -sM else sM
                                                val sq = m.toLong() * m.toLong()
                                                leftSumSqInt[bin] += sq
                                                rightSumSqInt[bin] += sq
                                                sampleCounts[bin]++
                                                if (m > leftPeaksInt[bin]) leftPeaksInt[bin] = m
                                                if (m > rightPeaksInt[bin]) rightPeaksInt[bin] = m
                                            }
                                            f += step
                                        }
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

            val leftPeaks = DoubleArray(numBins)
            val rightPeaks = DoubleArray(numBins)
            val invShortMax = 1.0 / 32768.0
            val lPeaksF = leftPeaksFloat
            val rPeaksF = rightPeaksFloat
            val lSumSqF = leftSumSqFloat
            val rSumSqF = rightSumSqFloat

            // Merge transient peaks (40%) with RMS energy (60%) once per bin (240 bins total)
            for (i in 0 until numBins) {
                val c = sampleCounts[i]
                if (c > 0) {
                    val lPeak: Double
                    val rPeak: Double
                    val lRms: Double
                    val rRms: Double
                    if (lPeaksF != null && rPeaksF != null && lSumSqF != null && rSumSqF != null) {
                        lPeak = lPeaksF[i]
                        rPeak = rPeaksF[i]
                        lRms = sqrt(lSumSqF[i] / c)
                        rRms = sqrt(rSumSqF[i] / c)
                    } else {
                        lPeak = leftPeaksInt[i] * invShortMax
                        rPeak = rightPeaksInt[i] * invShortMax
                        lRms = sqrt(leftSumSqInt[i].toDouble() / c) * invShortMax
                        rRms = sqrt(rightSumSqInt[i].toDouble() / c) * invShortMax
                    }
                    leftPeaks[i] = 0.40 * lPeak + 0.60 * (lRms * 2.2).coerceIn(0.0, 1.0)
                    rightPeaks[i] = 0.40 * rPeak + 0.60 * (rRms * 2.2).coerceIn(0.0, 1.0)
                }
            }

            // Smooth gaps/silence floors
            for (i in 0 until numBins) {
                if (leftPeaks[i] <= 0.0) {
                    val prev = if (i > 0) leftPeaks[i - 1] else 0.05
                    val next = if (i + 1 < numBins) leftPeaks[i + 1] else prev
                    leftPeaks[i] = ((prev + next) / 2.0).coerceAtLeast(0.02)
                }
                if (rightPeaks[i] <= 0.0) {
                    val prev = if (i > 0) rightPeaks[i - 1] else 0.05
                    val next = if (i + 1 < numBins) rightPeaks[i + 1] else prev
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
            if (prevPriority != null) {
                try {
                    Process.setThreadPriority(prevPriority)
                } catch (_: Throwable) {}
            }
        }
    }
}
