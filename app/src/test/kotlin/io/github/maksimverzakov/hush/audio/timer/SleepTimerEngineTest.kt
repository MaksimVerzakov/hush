package io.github.maksimverzakov.hush.audio.timer

import io.github.maksimverzakov.hush.model.SleepTimerOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerEngineTest {

    @Test
    fun endlessTimer_neverExpiresAndMaintainsFullGain() {
        var nowMs = 1_000L
        val engine = SleepTimerEngine(clockMs = { nowMs })

        engine.onPlaybackStarted()
        assertNull(engine.currentRemainingMs())
        assertNull(engine.currentRemainingSeconds())
        assertFalse(engine.isExpired())
        assertEquals(1f, engine.currentFadeGain(), 0.0001f)

        // Advance 24 hours
        nowMs += 24L * 60L * 60L * 1_000L
        assertFalse(engine.isExpired())
        assertEquals(1f, engine.currentFadeGain(), 0.0001f)
    }

    @Test
    fun timedSession_countsDownFadesOverLastMinuteAndExpires() {
        var nowMs = 10_000L
        val engine = SleepTimerEngine(clockMs = { nowMs })

        engine.selectOption(SleepTimerOption.THIRTY_MINUTES, currentlyPlaying = false)
        assertEquals(1_800L, engine.currentRemainingSeconds())
        assertFalse(engine.isExpired())

        engine.onPlaybackStarted()

        // 28 minutes elapsed -> 2 minutes remaining -> full volume
        nowMs += 28L * 60L * 1_000L
        assertEquals(120L, engine.currentRemainingSeconds())
        assertEquals(1f, engine.currentFadeGain(), 0.0001f)
        assertFalse(engine.isExpired())

        // 29 minutes 30 seconds elapsed -> 30s remaining -> midpoint of 1-minute fade-out
        nowMs += 90_000L
        assertEquals(30L, engine.currentRemainingSeconds())
        assertEquals(0.5f, engine.currentFadeGain(), 0.01f)
        assertFalse(engine.isExpired())

        // Final 30 seconds elapsed -> expired & gain 0
        nowMs += 30_000L
        assertTrue(engine.isExpired())
        assertEquals(0L, engine.currentRemainingSeconds())
        assertEquals(0f, engine.currentFadeGain(), 0.0001f)

        // Expiry resets to configured option duration for next session
        engine.onTimerExpired()
        assertFalse(engine.isExpired())
        assertEquals(1_800L, engine.currentRemainingSeconds())
    }

    @Test
    fun pauseAndResume_preservesExactRemainingTime() {
        var nowMs = 5_000L
        val engine = SleepTimerEngine(clockMs = { nowMs })

        engine.selectOption(SleepTimerOption.ONE_HOUR, currentlyPlaying = true)

        // Play for 10 minutes
        nowMs += 600_000L
        assertEquals(3_000L, engine.currentRemainingSeconds())

        // Pause for 45 minutes — remaining time must freeze
        engine.onPlaybackPaused()
        nowMs += 2_700_000L
        assertEquals(3_000L, engine.currentRemainingSeconds())
        assertFalse(engine.isExpired())

        // Resume and play 100 more seconds
        engine.onPlaybackStarted()
        nowMs += 100_000L
        assertEquals(2_900L, engine.currentRemainingSeconds())
    }

    @Test
    fun switchingToEndlessWhilePlaying_clearsDeadlineImmediately() {
        var nowMs = 0L
        val engine = SleepTimerEngine(clockMs = { nowMs })

        engine.selectOption(SleepTimerOption.THIRTY_MINUTES, currentlyPlaying = true)
        nowMs += 1_750_000L // 50s left (in fade-out)
        assertTrue(engine.currentFadeGain() < 1f)

        engine.selectOption(SleepTimerOption.ENDLESS, currentlyPlaying = true)
        assertNull(engine.currentRemainingSeconds())
        assertEquals(1f, engine.currentFadeGain(), 0.0001f)
        assertFalse(engine.isExpired())
    }

    @Test
    fun restore_preservesExactPausedRemainingTimeAcrossRestarts() {
        var nowMs = 50_000L
        val engine = SleepTimerEngine(clockMs = { nowMs })

        // Restored after process kill with 28:39 (1,719,000 ms) left of a 30-minute timer
        engine.restore(SleepTimerOption.THIRTY_MINUTES, savedRemainingMs = 1_719_000L)
        assertEquals(1_719L, engine.currentRemainingSeconds())
        assertFalse(engine.isExpired())

        engine.onPlaybackStarted()
        nowMs += 19_000L
        assertEquals(1_700L, engine.currentRemainingSeconds())
    }

    @Test
    fun seekToElapsedMs_updatesRemainingTimeAndClampsSafely() {
        var nowMs = 1_000L
        val engine = SleepTimerEngine(clockMs = { nowMs })

        // Endless timer exposes no duration/elapsed and ignores seek
        assertNull(engine.totalDurationMs())
        assertNull(engine.currentElapsedMs())
        engine.seekToElapsedMs(60_000L)
        assertNull(engine.currentRemainingMs())

        // 30-minute timer started
        engine.selectOption(SleepTimerOption.THIRTY_MINUTES, currentlyPlaying = true)
        assertEquals(1_800_000L, engine.totalDurationMs())
        assertEquals(0L, engine.currentElapsedMs())

        // Seek 10 minutes in -> 20 minutes remaining
        engine.seekToElapsedMs(600_000L)
        assertEquals(600_000L, engine.currentElapsedMs())
        assertEquals(1_200L, engine.currentRemainingSeconds())
        assertFalse(engine.isExpired())

        // Seek back to 0 -> full 30 minutes restored
        engine.seekToElapsedMs(0L)
        assertEquals(0L, engine.currentElapsedMs())
        assertEquals(1_800L, engine.currentRemainingSeconds())

        // Seek to/past duration -> clamped to 1s remaining (smooth finish, no hard chop)
        engine.seekToElapsedMs(2_000_000L)
        assertEquals(1L, engine.currentRemainingSeconds())
        assertFalse(engine.isExpired())

        nowMs += 1_000L
        assertTrue(engine.isExpired())
    }

    @Test
    fun restore_fallsBackToFullDurationForOutOfRangeSavedRemaining() {
        val engine = SleepTimerEngine(clockMs = { 0L })

        engine.restore(SleepTimerOption.THIRTY_MINUTES, savedRemainingMs = 0L)
        assertEquals(1_800L, engine.currentRemainingSeconds())

        engine.restore(SleepTimerOption.THIRTY_MINUTES, savedRemainingMs = -500L)
        assertEquals(1_800L, engine.currentRemainingSeconds())

        engine.restore(SleepTimerOption.THIRTY_MINUTES, savedRemainingMs = 99_999_999L)
        assertEquals(1_800L, engine.currentRemainingSeconds())

        engine.restore(SleepTimerOption.ENDLESS, savedRemainingMs = 500_000L)
        assertNull(engine.currentRemainingMs())
        assertNull(engine.currentRemainingSeconds())
    }

    @Test
    fun seekToElapsedMs_updatesPausedTimerWithoutStartingAndClampsNegatives() {
        var nowMs = 10_000L
        val engine = SleepTimerEngine(clockMs = { nowMs })

        engine.selectOption(SleepTimerOption.ONE_HOUR, currentlyPlaying = false)
        engine.seekToElapsedMs(900_000L) // 15 min elapsed -> 45 min remaining
        assertEquals(2_700L, engine.currentRemainingSeconds())

        // Clock advances while paused -> remaining time must stay frozen
        nowMs += 600_000L
        assertEquals(2_700L, engine.currentRemainingSeconds())
        assertFalse(engine.isExpired())

        // Negative elapsed clamps cleanly to 0 elapsed (full duration)
        engine.seekToElapsedMs(-5_000L)
        assertEquals(0L, engine.currentElapsedMs())
        assertEquals(3_600L, engine.currentRemainingSeconds())
    }

    @Test
    fun switchingTimedOptionWhilePlaying_resetsDurationAndKeepsCountingDown() {
        var nowMs = 0L
        val engine = SleepTimerEngine(clockMs = { nowMs })

        engine.selectOption(SleepTimerOption.THIRTY_MINUTES, currentlyPlaying = true)
        nowMs += 600_000L
        assertEquals(1_200L, engine.currentRemainingSeconds())

        engine.selectOption(SleepTimerOption.TWO_HOURS, currentlyPlaying = true)
        assertEquals(7_200L, engine.currentRemainingSeconds())

        nowMs += 60_000L
        assertEquals(7_140L, engine.currentRemainingSeconds())
    }
}
