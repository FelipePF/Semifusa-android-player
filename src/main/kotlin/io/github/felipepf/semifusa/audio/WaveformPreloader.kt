package io.github.felipepf.semifusa.audio

import android.content.Context
import android.os.PowerManager
import io.github.felipepf.semifusa.AppContextHolder
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.utils.Preferences
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

private val logger = KotlinLogging.logger {}

object WaveformPreloader {
    private var preloadJob: Job? = null
    private val isRunningFlag = AtomicBoolean(false)

    data class PreloadProgress(
        val total: Int = 0,
        val processed: Int = 0,
        val isRunning: Boolean = false,
    )

    private val progressFlow = MutableStateFlow(PreloadProgress())
    val progress: StateFlow<PreloadProgress> = progressFlow

    fun start(scope: CoroutineScope, songs: List<Song>) {
        if (!Preferences.realWaveform.get() || songs.isEmpty()) return

        preloadJob?.cancel()
        preloadJob = scope.launch(Dispatchers.Default) {
            // Brief startup grace window so background waveform extraction never competes with cold-start rendering
            delay(3500L)
            val ctx = AppContextHolder.appContext ?: return@launch
            isRunningFlag.set(true)

            try {
                // Quick filter using SHA-256 key presence
                val missingSongs = songs.filter { !WaveformCache.has(it) }
                if (missingSongs.isEmpty()) {
                    progressFlow.value = PreloadProgress(total = songs.size, processed = songs.size, isRunning = false)
                    return@launch
                }

                logger.info { "Starting background waveform preload for ${missingSongs.size} songs (${songs.size - missingSongs.size} already cached)" }
                val total = missingSongs.size
                val nextIndex = AtomicInteger(0)
                val doneCount = AtomicInteger(0)
                progressFlow.value = PreloadProgress(total = total, processed = 0, isRunning = true)

                // Fixed pool of 1-2 workers pulling via AtomicInteger (eliminates N upfront coroutine Job allocations)
                val powerManager = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
                val parallelism = if (powerManager?.isPowerSaveMode == true) 1 else 2

                coroutineScope {
                    repeat(parallelism) {
                        launch(Dispatchers.Default) {
                            while (isActive && Preferences.realWaveform.get()) {
                                val idx = nextIndex.getAndIncrement()
                                if (idx >= total) break
                                val song = missingSongs[idx]
                                if (!WaveformCache.has(song)) {
                                    val real = WaveformExtractor.extract(ctx, song) {
                                        !isActive || !Preferences.realWaveform.get()
                                    }
                                    if (real != null && isActive) {
                                        WaveformCache.put(song, real)
                                    }
                                }
                                val completed = doneCount.incrementAndGet()
                                progressFlow.value = PreloadProgress(total = total, processed = completed, isRunning = true)
                            }
                        }
                    }
                }
                logger.info { "Background waveform preload finished: ${doneCount.get()}/$total songs processed" }
            } catch (e: CancellationException) {
                logger.debug { "Waveform preload cancelled" }
            } catch (e: Exception) {
                logger.warn(e) { "Error during waveform preload" }
            } finally {
                isRunningFlag.set(false)
                progressFlow.value = progressFlow.value.copy(isRunning = false)
            }
        }
    }

    fun cancel() {
        preloadJob?.cancel()
        preloadJob = null
        isRunningFlag.set(false)
        progressFlow.value = progressFlow.value.copy(isRunning = false)
    }
}
