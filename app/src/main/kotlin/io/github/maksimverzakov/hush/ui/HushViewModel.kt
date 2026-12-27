package io.github.maksimverzakov.hush.ui

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.maksimverzakov.hush.audio.service.HushPreferences
import io.github.maksimverzakov.hush.audio.service.PlaybackController
import io.github.maksimverzakov.hush.audio.service.ServicePlaybackController
import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.model.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * Connects the Compose UI to [PlaybackController] (backed by [HushPlaybackService])
 * while managing purely local UI state (theme mode and sleep-timer sheet visibility).
 */
class HushViewModel(
    private val playbackController: PlaybackController,
    initialThemeMode: ThemeMode = ThemeMode.DARK,
    private val onThemeModeChanged: (ThemeMode) -> Unit = {},
) : ViewModel() {

    private val themeMode = MutableStateFlow(initialThemeMode)
    private val isTimerSheetVisible = MutableStateFlow(false)

    val uiState: StateFlow<HushUiState> = combine(
        playbackController.snapshot,
        themeMode,
        isTimerSheetVisible,
    ) { playback, theme, sheetVisible ->
        HushUiState(
            selectedSound = playback.selectedSound,
            isPlaying = playback.isPlaying,
            selectedTimer = playback.selectedTimer,
            remainingSeconds = playback.remainingSeconds,
            themeMode = theme,
            isTimerSheetVisible = sheetVisible,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = HushUiState(
            selectedSound = playbackController.snapshot.value.selectedSound,
            isPlaying = playbackController.snapshot.value.isPlaying,
            selectedTimer = playbackController.snapshot.value.selectedTimer,
            remainingSeconds = playbackController.snapshot.value.remainingSeconds,
            themeMode = initialThemeMode,
            isTimerSheetVisible = false,
        ),
    )

    fun selectSound(sound: SoundType) {
        playbackController.selectSound(sound)
    }

    fun togglePlayback() {
        playbackController.togglePlayback()
    }

    fun openTimerSheet() {
        isTimerSheetVisible.value = true
    }

    fun dismissTimerSheet() {
        isTimerSheetVisible.value = false
    }

    fun selectTimer(option: SleepTimerOption) {
        isTimerSheetVisible.value = false
        playbackController.selectTimer(option)
    }

    fun cycleThemeMode() {
        val next = themeMode.value.next()
        themeMode.value = next
        onThemeModeChanged(next)
    }

    companion object {
        fun factory(application: Application): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val prefs = HushPreferences(application)
                    val controller = ServicePlaybackController(application)
                    return HushViewModel(
                        playbackController = controller,
                        initialThemeMode = prefs.loadThemeMode(),
                        onThemeModeChanged = prefs::saveThemeMode,
                    ) as T
                }
            }
    }
}
