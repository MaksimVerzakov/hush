package io.github.maksimverzakov.hush.ui

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.maksimverzakov.hush.audio.service.PlaybackController
import io.github.maksimverzakov.hush.audio.service.ServicePlaybackController
import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * Connects the Compose UI to [PlaybackController] (backed by [HushPlaybackService]).
 */
class HushViewModel(
    private val playbackController: PlaybackController,
) : ViewModel() {

    val uiState: StateFlow<HushUiState> = playbackController.snapshot
        .map { playback ->
            HushUiState(
                selectedSound = playback.selectedSound,
                isPlaying = playback.isPlaying,
                selectedTimer = playback.selectedTimer,
                remainingSeconds = playback.remainingSeconds,
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = HushUiState(
                selectedSound = playbackController.snapshot.value.selectedSound,
                isPlaying = playbackController.snapshot.value.isPlaying,
                selectedTimer = playbackController.snapshot.value.selectedTimer,
                remainingSeconds = playbackController.snapshot.value.remainingSeconds,
            ),
        )

    fun selectSound(sound: SoundType) {
        playbackController.selectSound(sound)
    }

    fun togglePlayback() {
        playbackController.togglePlayback()
    }

    fun selectTimer(option: SleepTimerOption) {
        playbackController.selectTimer(option)
    }

    companion object {
        fun factory(application: Application): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return HushViewModel(
                        playbackController = ServicePlaybackController(application),
                    ) as T
                }
            }
    }
}
