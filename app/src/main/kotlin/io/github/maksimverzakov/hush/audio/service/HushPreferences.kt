package io.github.maksimverzakov.hush.audio.service

import android.content.Context
import androidx.core.content.edit
import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType

/**
 * On-device preferences for remembering the last chosen sound, sleep timer, and paused
 * remaining countdown across pauses and process restarts.
 * Stored purely locally via SharedPreferences (offline, no account, no data collection).
 */
class HushPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadSound(): SoundType {
        val raw = prefs.getString(KEY_SOUND, null)
        return SoundType.entries.firstOrNull { it.name == raw } ?: SoundType.WHITE_NOISE
    }

    fun saveSound(sound: SoundType) {
        prefs.edit { putString(KEY_SOUND, sound.name) }
    }

    fun loadTimerOption(): SleepTimerOption {
        val raw = prefs.getString(KEY_TIMER_OPTION, null)
        return SleepTimerOption.entries.firstOrNull { it.name == raw } ?: SleepTimerOption.ENDLESS
    }

    fun saveTimerOption(option: SleepTimerOption) {
        prefs.edit { putString(KEY_TIMER_OPTION, option.name) }
    }

    fun loadPausedRemainingMs(): Long? {
        if (!prefs.contains(KEY_PAUSED_REMAINING_MS)) return null
        val value = prefs.getLong(KEY_PAUSED_REMAINING_MS, -1L)
        return value.takeIf { it > 0L }
    }

    fun savePausedRemainingMs(remainingMs: Long?) {
        prefs.edit {
            if (remainingMs != null && remainingMs > 0L) {
                putLong(KEY_PAUSED_REMAINING_MS, remainingMs)
            } else {
                remove(KEY_PAUSED_REMAINING_MS)
            }
        }
    }

    fun loadVisualBackgroundEnabled(): Boolean =
        prefs.getBoolean(KEY_VISUAL_BACKGROUND_ENABLED, true)

    fun saveVisualBackgroundEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_VISUAL_BACKGROUND_ENABLED, enabled) }
    }

    companion object {
        private const val PREFS_NAME = "hush_prefs"
        private const val KEY_SOUND = "selected_sound"
        private const val KEY_TIMER_OPTION = "selected_timer_option"
        private const val KEY_PAUSED_REMAINING_MS = "paused_remaining_ms"
        private const val KEY_VISUAL_BACKGROUND_ENABLED = "visual_background_enabled"
    }
}
