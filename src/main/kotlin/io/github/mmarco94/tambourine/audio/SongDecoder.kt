package io.github.mmarco94.tambourine.audio

import io.github.mmarco94.tambourine.AppContextHolder
import io.github.mmarco94.tambourine.data.Song
import io.github.mmarco94.tambourine.utils.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sin
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.ZERO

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
            Preferences.realWaveform.flow.collectLatest { realEnabled ->
                if (!realEnabled) {
                    emitSimulatedWaveform()
                } else {
                    val cached = WaveformCache.get(song)
                    if (cached != null) {
                        decodedSongDataFlow.value = cached
                    } else {
                        // Not in cache yet: decode real peaks directly without showing simulated placeholder
                        val ctx = AppContextHolder.appContext
                        if (ctx != null) {
                            val real = WaveformExtractor.extract(ctx, song) { !isActive }
                            if (real != null && isActive) {
                                WaveformCache.put(song, real)
                                decodedSongDataFlow.value = real
                            }
                        }
                    }
                }
            }
        }
    }

    private fun emitSimulatedWaveform() {
        val seed = (song.title.hashCode() * 31 + song.album.title.hashCode() * 17 + song.length.inWholeMilliseconds.toInt())
        val rng = Random(seed)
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
            analyzedFrames = 1L,
            done = true,
        )
    }

    companion object {
        const val WAVEFORM_SIZE = 240
    }
}
