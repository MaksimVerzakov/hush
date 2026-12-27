package io.github.maksimverzakov.hush.audio.timer

import io.github.maksimverzakov.hush.audio.dsp.SleepSoundSynthesizer
import io.github.maksimverzakov.hush.model.SleepTimerOption
import kotlin.math.ceil

/**
 * Monotonic sleep-timer state machine with a 1-minute fade-out curve.
 *
 * Uses an injectable monotonic millisecond clock (backed by `SystemClock.elapsedRealtime()`
 * in production) so overnight countdowns are immune to wall-clock/NTP/timezone changes.
 */
class SleepTimerEngine(
    private val clockMs: () -> Long,
) {
    var option: SleepTimerOption = SleepTimerOption.ENDLESS
        private set

    private var isRunning: Boolean = false
    private var remainingMs: Long? = null
    private var deadlineMs: Long? = null

    /**
     * Restores a persisted timer option and optional paused remaining milliseconds
     * (e.g., after a service or process restart).
     */
    fun restore(savedOption: SleepTimerOption, savedRemainingMs: Long?) {
        option = savedOption
        val durationMs = savedOption.durationSeconds?.times(1_000L)
        isRunning = false
        deadlineMs = null
        remainingMs = if (durationMs == null) {
            null
        } else {
            savedRemainingMs?.takeIf { it in 1L..durationMs } ?: durationMs
        }
    }

    /**
     * Configures a new sleep timer option.
     * If [currentlyPlaying] is true and [newOption] is timed, starts counting down immediately.
     */
    fun selectOption(newOption: SleepTimerOption, currentlyPlaying: Boolean) {
        option = newOption
        val durationMs = newOption.durationSeconds?.times(1_000L)
        remainingMs = durationMs
        if (currentlyPlaying && durationMs != null) {
            isRunning = true
            deadlineMs = clockMs() + durationMs
        } else {
            isRunning = false
            deadlineMs = null
        }
    }

    /** Starts or resumes countdown when playback begins. */
    fun onPlaybackStarted() {
        val durationMs = option.durationSeconds?.times(1_000L)
        if (durationMs == null) {
            isRunning = false
            remainingMs = null
            deadlineMs = null
            return
        }
        val currentRemaining = remainingMs?.takeIf { it > 0L } ?: durationMs
        remainingMs = currentRemaining
        deadlineMs = clockMs() + currentRemaining
        isRunning = true
    }

    /** Pauses countdown, preserving remaining time for later resume. */
    fun onPlaybackPaused() {
        if (isRunning) {
            remainingMs = currentRemainingMs()
            deadlineMs = null
            isRunning = false
        }
    }

    /** Resets timer back to the configured option's full duration after expiry. */
    fun onTimerExpired() {
        isRunning = false
        deadlineMs = null
        remainingMs = option.durationSeconds?.times(1_000L)
    }

    /** Returns total duration in milliseconds for a timed preset, or null when endless. */
    fun totalDurationMs(): Long? = option.durationSeconds?.times(1_000L)

    /** Returns remaining milliseconds, or null when [option] is [SleepTimerOption.ENDLESS]. */
    fun currentRemainingMs(): Long? {
        if (option == SleepTimerOption.ENDLESS) return null
        val deadline = deadlineMs
        return if (isRunning && deadline != null) {
            (deadline - clockMs()).coerceAtLeast(0L)
        } else {
            remainingMs
        }
    }

    /** Returns elapsed milliseconds for a timed preset, or null when endless. */
    fun currentElapsedMs(): Long? {
        val total = totalDurationMs() ?: return null
        val rem = currentRemainingMs() ?: return null
        return (total - rem).coerceIn(0L, total)
    }

    /**
     * Adjusts a timed countdown to the requested [elapsedMs] position (e.g., from the
     * lock-screen media seek bar). Keeps at least 1 second remaining so scrubbing to the
     * end transitions cleanly instead of hard-chopping audio mid-drag.
     */
    fun seekToElapsedMs(elapsedMs: Long) {
        val total = totalDurationMs() ?: return
        val maxElapsed = (total - MIN_SEEK_REMAINING_MS).coerceAtLeast(0L)
        val clampedElapsed = elapsedMs.coerceIn(0L, maxElapsed)
        val newRemaining = (total - clampedElapsed).coerceIn(1L, total)
        remainingMs = newRemaining
        if (isRunning) {
            deadlineMs = clockMs() + newRemaining
        }
    }

    companion object {
        private const val MIN_SEEK_REMAINING_MS = 1_000L
    }

    /** Returns remaining whole seconds (rounded up while > 0), or null when endless. */
    fun currentRemainingSeconds(): Long? {
        val ms = currentRemainingMs() ?: return null
        if (ms <= 0L) return 0L
        return ceil(ms / 1_000.0).toLong()
    }

    /** Returns true when a timed countdown is actively running and has reached 0. */
    fun isExpired(): Boolean {
        if (!isRunning || option == SleepTimerOption.ENDLESS) return false
        return (currentRemainingMs() ?: 1L) <= 0L
    }

    /**
     * Computes the smooth fade-out gain in [0f, 1f].
     * Always returns 1f for [SleepTimerOption.ENDLESS] or when more than 60s remain.
     */
    fun currentFadeGain(): Float {
        if (option == SleepTimerOption.ENDLESS) return 1f
        val remMs = currentRemainingMs() ?: return 1f
        val fadeMs = SleepTimerOption.FADE_OUT_DURATION_SECONDS * 1_000L
        return SleepSoundSynthesizer.computeFadeOutGain(remMs, fadeMs)
    }
}
