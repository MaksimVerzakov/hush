package io.github.maksimverzakov.hush.ui

import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.model.ThemeMode

data class HushUiState(
    val selectedSound: SoundType = SoundType.WHITE_NOISE,
    val isPlaying: Boolean = false,
    val selectedTimer: SleepTimerOption = SleepTimerOption.ENDLESS,
    val remainingSeconds: Long? = null,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val isTimerSheetVisible: Boolean = false,
) {
    val hasActiveTimer: Boolean
        get() = selectedTimer != SleepTimerOption.ENDLESS && remainingSeconds != null

    val isFadingOut: Boolean
        get() {
            val remaining = remainingSeconds ?: return false
            return isPlaying &&
                selectedTimer != SleepTimerOption.ENDLESS &&
                remaining in 1L..SleepTimerOption.FADE_OUT_DURATION_SECONDS
        }
}

/**
 * Formats remaining countdown seconds for lock-screen and in-app display:
 * - Under 1 hour: "MM:SS" (e.g., "30:00", "05:09")
 * - 1 hour or more: "H:MM:SS" (e.g., "1:00:00", "7:59:59")
 */
fun formatRemainingTime(totalSeconds: Long): String {
    val clamped = totalSeconds.coerceAtLeast(0L)
    val hours = clamped / 3600L
    val minutes = (clamped % 3600L) / 60L
    val seconds = clamped % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}
