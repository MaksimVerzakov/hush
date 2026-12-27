package io.github.maksimverzakov.hush.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Holds UI state for the main Hush screen.
 *
 * In Milestone 1, playback and timer ticks are managed purely in-memory so the UI shell
 * can be exercised and tested independently. Milestone 3 wires these intents to the
 * foreground MediaSession playback service.
 */
class HushViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(HushUiState())
    val uiState: StateFlow<HushUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null

    fun selectSound(sound: SoundType) {
        _uiState.update { state ->
            if (state.selectedSound == sound) state else state.copy(selectedSound = sound)
        }
    }

    fun togglePlayback() {
        val current = _uiState.value
        if (current.isPlaying) {
            pausePlayback()
        } else {
            startPlayback()
        }
    }

    fun openTimerSheet() {
        _uiState.update { it.copy(isTimerSheetVisible = true) }
    }

    fun dismissTimerSheet() {
        _uiState.update { it.copy(isTimerSheetVisible = false) }
    }

    fun selectTimer(option: SleepTimerOption) {
        _uiState.update { state ->
            state.copy(
                selectedTimer = option,
                remainingSeconds = option.durationSeconds,
                isTimerSheetVisible = false,
            )
        }
        if (_uiState.value.isPlaying) {
            restartTimerIfNeeded()
        } else {
            cancelTimerJob()
        }
    }

    fun cycleThemeMode() {
        _uiState.update { state ->
            state.copy(themeMode = state.themeMode.next())
        }
    }

    private fun startPlayback() {
        _uiState.update { state ->
            val initialRemaining = when {
                state.selectedTimer == SleepTimerOption.ENDLESS -> null
                state.remainingSeconds == null || state.remainingSeconds <= 0L ->
                    state.selectedTimer.durationSeconds
                else -> state.remainingSeconds
            }
            state.copy(
                isPlaying = true,
                remainingSeconds = initialRemaining,
            )
        }
        restartTimerIfNeeded()
    }

    private fun pausePlayback() {
        cancelTimerJob()
        _uiState.update { it.copy(isPlaying = false) }
    }

    private fun restartTimerIfNeeded() {
        cancelTimerJob()
        val state = _uiState.value
        if (!state.isPlaying || state.selectedTimer == SleepTimerOption.ENDLESS) {
            return
        }
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1_000L)
                val current = _uiState.value
                val remaining = current.remainingSeconds ?: break
                if (!current.isPlaying) break
                val next = remaining - 1L
                if (next <= 0L) {
                    _uiState.update {
                        it.copy(
                            isPlaying = false,
                            remainingSeconds = it.selectedTimer.durationSeconds,
                        )
                    }
                    break
                } else {
                    _uiState.update { it.copy(remainingSeconds = next) }
                }
            }
        }
    }

    private fun cancelTimerJob() {
        timerJob?.cancel()
        timerJob = null
    }

    override fun onCleared() {
        cancelTimerJob()
        super.onCleared()
    }
}
