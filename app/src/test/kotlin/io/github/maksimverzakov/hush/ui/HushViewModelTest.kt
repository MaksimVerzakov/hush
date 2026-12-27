package io.github.maksimverzakov.hush.ui

import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.model.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HushViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialState_isDarkFirstPausedAndEndless() {
        val viewModel = HushViewModel()
        val state = viewModel.uiState.value

        assertEquals(SoundType.WHITE_NOISE, state.selectedSound)
        assertFalse(state.isPlaying)
        assertEquals(SleepTimerOption.ENDLESS, state.selectedTimer)
        assertNull(state.remainingSeconds)
        assertEquals(ThemeMode.DARK, state.themeMode)
        assertFalse(state.isTimerSheetVisible)
    }

    @Test
    fun soundCatalogAndTimerOptions_matchV1Spec() {
        assertEquals(
            listOf(
                SoundType.WHITE_NOISE,
                SoundType.BROWN_NOISE,
                SoundType.FAN,
                SoundType.AIRCRAFT_CABIN,
                SoundType.RAIN,
                SoundType.WOMB,
            ),
            SoundType.entries,
        )

        assertEquals(
            listOf(null, 1_800L, 3_600L, 7_200L, 14_400L, 28_800L),
            SleepTimerOption.entries.map { it.durationSeconds },
        )
        assertEquals(60L, SleepTimerOption.FADE_OUT_DURATION_SECONDS)
    }

    @Test
    fun selectSound_switchesActiveSoundWithoutMixing() {
        val viewModel = HushViewModel()

        viewModel.selectSound(SoundType.RAIN)
        assertEquals(SoundType.RAIN, viewModel.uiState.value.selectedSound)

        viewModel.selectSound(SoundType.WOMB)
        assertEquals(SoundType.WOMB, viewModel.uiState.value.selectedSound)
    }

    @Test
    fun timedPlayback_countsDownEntersFadeOutAndStopsAtZero() = runTest(testDispatcher) {
        val viewModel = HushViewModel()

        viewModel.openTimerSheet()
        assertTrue(viewModel.uiState.value.isTimerSheetVisible)

        viewModel.selectTimer(SleepTimerOption.THIRTY_MINUTES)
        assertFalse(viewModel.uiState.value.isTimerSheetVisible)
        assertEquals(1_800L, viewModel.uiState.value.remainingSeconds)

        viewModel.togglePlayback()
        assertTrue(viewModel.uiState.value.isPlaying)

        // Advance 29 minutes (1,740 seconds): 60 seconds left -> enters 1-minute fade-out
        advanceTimeBy(1_740_000L)
        runCurrent()
        assertEquals(60L, viewModel.uiState.value.remainingSeconds)
        assertTrue(viewModel.uiState.value.isFadingOut)
        assertTrue(viewModel.uiState.value.isPlaying)

        // Advance final 60 seconds -> stops playback and resets timer duration for next play
        advanceTimeBy(60_000L)
        runCurrent()
        assertFalse(viewModel.uiState.value.isPlaying)
        assertEquals(1_800L, viewModel.uiState.value.remainingSeconds)
    }

    @Test
    fun switchingSoundWhilePlaying_preservesPlaybackAndTimer() = runTest(testDispatcher) {
        val viewModel = HushViewModel()
        viewModel.selectTimer(SleepTimerOption.ONE_HOUR)
        viewModel.togglePlayback()

        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals(3_590L, viewModel.uiState.value.remainingSeconds)

        viewModel.selectSound(SoundType.AIRCRAFT_CABIN)
        assertTrue(viewModel.uiState.value.isPlaying)
        assertEquals(SoundType.AIRCRAFT_CABIN, viewModel.uiState.value.selectedSound)
        assertEquals(3_590L, viewModel.uiState.value.remainingSeconds)

        // Cleanly cancel coroutine before runTest finishes
        viewModel.togglePlayback()
    }

    @Test
    fun switchingToEndlessWhilePlaying_clearsRemainingTimeAndKeepsPlaying() = runTest(testDispatcher) {
        val viewModel = HushViewModel()
        viewModel.selectTimer(SleepTimerOption.THIRTY_MINUTES)
        viewModel.togglePlayback()

        advanceTimeBy(5_000L)
        runCurrent()
        assertEquals(1_795L, viewModel.uiState.value.remainingSeconds)

        viewModel.selectTimer(SleepTimerOption.ENDLESS)
        assertTrue(viewModel.uiState.value.isPlaying)
        assertNull(viewModel.uiState.value.remainingSeconds)
        assertFalse(viewModel.uiState.value.hasActiveTimer)
    }

    @Test
    fun cycleThemeMode_rotatesDarkLightSystemDark() {
        val viewModel = HushViewModel()

        assertEquals(ThemeMode.DARK, viewModel.uiState.value.themeMode)
        viewModel.cycleThemeMode()
        assertEquals(ThemeMode.LIGHT, viewModel.uiState.value.themeMode)
        viewModel.cycleThemeMode()
        assertEquals(ThemeMode.SYSTEM, viewModel.uiState.value.themeMode)
        viewModel.cycleThemeMode()
        assertEquals(ThemeMode.DARK, viewModel.uiState.value.themeMode)
    }

    @Test
    fun formatRemainingTime_handlesMinutesHoursAndClamping() {
        assertEquals("00:00", formatRemainingTime(-5L))
        assertEquals("00:00", formatRemainingTime(0L))
        assertEquals("00:45", formatRemainingTime(45L))
        assertEquals("30:00", formatRemainingTime(1_800L))
        assertEquals("59:59", formatRemainingTime(3_599L))
        assertEquals("1:00:00", formatRemainingTime(3_600L))
        assertEquals("8:00:00", formatRemainingTime(28_800L))
    }
}
