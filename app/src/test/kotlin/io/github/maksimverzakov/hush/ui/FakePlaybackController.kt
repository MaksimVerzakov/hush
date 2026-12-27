package io.github.maksimverzakov.hush.ui

import io.github.maksimverzakov.hush.audio.service.PlaybackController
import io.github.maksimverzakov.hush.audio.service.PlaybackSnapshot
import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal class FakePlaybackController : PlaybackController {
    private val _snapshot = MutableStateFlow(PlaybackSnapshot())
    override val snapshot: StateFlow<PlaybackSnapshot> = _snapshot.asStateFlow()

    override fun selectSound(sound: SoundType) {
        _snapshot.update { it.copy(selectedSound = sound) }
    }

    override fun togglePlayback() {
        _snapshot.update { it.copy(isPlaying = !it.isPlaying) }
    }

    override fun selectTimer(option: SleepTimerOption) {
        _snapshot.update {
            it.copy(
                selectedTimer = option,
                remainingSeconds = option.durationSeconds,
            )
        }
    }

    fun emitRemaining(seconds: Long?) {
        _snapshot.update { it.copy(remainingSeconds = seconds) }
    }
}
