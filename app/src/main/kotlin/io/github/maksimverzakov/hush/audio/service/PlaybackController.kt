package io.github.maksimverzakov.hush.audio.service

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType
import kotlin.math.ceil
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Snapshot of authoritative playback & sleep-timer state published by [HushPlaybackService].
 */
data class PlaybackSnapshot(
    val selectedSound: SoundType = SoundType.WHITE_NOISE,
    val isPlaying: Boolean = false,
    val selectedTimer: SleepTimerOption = SleepTimerOption.DEFAULT,
    val remainingSeconds: Long? = selectedTimer.durationSeconds,
)

/**
 * Process-wide holder for live playback state shared between [HushPlaybackService] and UI.
 */
object PlaybackRepository {
    private val _snapshot = MutableStateFlow(PlaybackSnapshot())
    val snapshot: StateFlow<PlaybackSnapshot> = _snapshot.asStateFlow()

    @Volatile
    var isServiceActive: Boolean = false

    fun initializeFromPreferencesIfIdle(
        sound: SoundType,
        timer: SleepTimerOption,
        pausedRemainingMs: Long?,
    ) {
        _snapshot.update { current ->
            if (current.isPlaying || isServiceActive) {
                current
            } else {
                val remSeconds = when {
                    timer == SleepTimerOption.ENDLESS -> null
                    pausedRemainingMs != null && pausedRemainingMs > 0L ->
                        ceil(pausedRemainingMs / 1_000.0).toLong()
                    else -> timer.durationSeconds
                }
                current.copy(
                    selectedSound = sound,
                    selectedTimer = timer,
                    remainingSeconds = remSeconds,
                )
            }
        }
    }

    fun update(transform: (PlaybackSnapshot) -> PlaybackSnapshot) {
        _snapshot.update(transform)
    }

    fun set(snapshot: PlaybackSnapshot) {
        _snapshot.value = snapshot
    }
}

/**
 * Boundary between UI ViewModels and the playback service, allowing pure JVM unit testing.
 */
interface PlaybackController {
    val snapshot: StateFlow<PlaybackSnapshot>
    fun selectSound(sound: SoundType)
    fun togglePlayback()
    fun selectTimer(option: SleepTimerOption)
}

class ServicePlaybackController(context: Context) : PlaybackController {
    private val appContext = context.applicationContext
    private val preferences = HushPreferences(appContext)

    init {
        // Restore last selected sound, timer preset, and any unfinished paused countdown
        // so fresh idle launches match lock-screen/Bluetooth resume with zero drift.
        // After a timer expires cleanly, pausedRemainingMs is null, so the preset starts fresh.
        PlaybackRepository.initializeFromPreferencesIfIdle(
            sound = preferences.loadSound(),
            timer = preferences.loadTimerOption(),
            pausedRemainingMs = preferences.loadPausedRemainingMs(),
        )
    }

    override val snapshot: StateFlow<PlaybackSnapshot>
        get() = PlaybackRepository.snapshot

    override fun selectSound(sound: SoundType) {
        preferences.saveSound(sound)
        PlaybackRepository.update { it.copy(selectedSound = sound) }
        if (PlaybackRepository.isServiceActive) {
            dispatchToService(
                HushPlaybackService.createSelectSoundIntent(appContext, sound),
                asForeground = false,
            )
        }
    }

    override fun togglePlayback() {
        val current = snapshot.value
        if (current.isPlaying) {
            dispatchToService(
                HushPlaybackService.createPauseIntent(appContext),
                asForeground = false,
            )
        } else {
            dispatchToService(
                HushPlaybackService.createPlayIntent(
                    context = appContext,
                    sound = current.selectedSound,
                    timer = current.selectedTimer,
                ),
                asForeground = true,
            )
        }
    }

    override fun selectTimer(option: SleepTimerOption) {
        preferences.saveTimerOption(option)
        preferences.savePausedRemainingMs(null)
        PlaybackRepository.update {
            it.copy(
                selectedTimer = option,
                remainingSeconds = option.durationSeconds,
            )
        }
        if (PlaybackRepository.isServiceActive) {
            dispatchToService(
                HushPlaybackService.createSelectTimerIntent(appContext, option),
                asForeground = false,
            )
        }
    }

    private fun dispatchToService(intent: Intent, asForeground: Boolean) {
        if (asForeground) {
            ContextCompat.startForegroundService(appContext, intent)
        } else {
            appContext.startService(intent)
        }
    }
}
