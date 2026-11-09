package io.github.mmarco94.tambourine.audio

import android.os.SystemClock
import io.github.mmarco94.tambourine.AppState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class SleepTimerState(
    val isRunning: Boolean = false,
    val remainingSeconds: Long = 0L,
    val totalMinutes: Int = 0,
) {
    val formattedRemaining: String
        get() {
            val minutes = remainingSeconds / 60
            val seconds = remainingSeconds % 60
            return "%02d:%02d".format(minutes, seconds)
        }
}

object SleepTimer {
    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    private var timerJob: Job? = null

    fun start(minutes: Int) {
        if (minutes <= 0) {
            cancel()
            return
        }

        timerJob?.cancel()

        val durationMs = minutes * 60 * 1000L
        val targetEndTime = SystemClock.elapsedRealtime() + durationMs

        _state.value = SleepTimerState(
            isRunning = true,
            remainingSeconds = minutes * 60L,
            totalMinutes = minutes,
        )

        timerJob = AppState.appScope.launch {
            while (isActive) {
                delay(1000)
                val now = SystemClock.elapsedRealtime()
                val diffMs = targetEndTime - now

                if (diffMs <= 0) {
                    _state.value = SleepTimerState(isRunning = false, remainingSeconds = 0, totalMinutes = 0)
                    try {
                        AppState.player.pause()
                    } catch (_: Exception) {}
                    break
                }

                val remainingSecs = (diffMs + 999) / 1000
                _state.value = SleepTimerState(
                    isRunning = true,
                    remainingSeconds = remainingSecs,
                    totalMinutes = minutes,
                )
            }
        }
    }

    fun cancel() {
        timerJob?.cancel()
        timerJob = null
        _state.value = SleepTimerState(isRunning = false, remainingSeconds = 0, totalMinutes = 0)
    }
}
