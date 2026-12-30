package io.github.maksimverzakov.hush.ui

import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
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

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialState_isPausedAtThirtyMinutes() {
        val viewModel = HushViewModel(FakePlaybackController())
        val state = viewModel.uiState.value

        assertEquals(SoundType.WHITE_NOISE, state.selectedSound)
        assertFalse(state.isPlaying)
        assertEquals(SleepTimerOption.THIRTY_MINUTES, state.selectedTimer)
        assertEquals(1_800L, state.remainingSeconds)
        assertTrue(state.isVisualBackgroundEnabled)
    }

    @Test
    fun toggleVisualBackground_updatesStateAndPersistsPreference() {
        val savedValues = mutableListOf<Boolean>()
        val viewModel = HushViewModel(
            playbackController = FakePlaybackController(),
            initialVisualBackgroundEnabled = false,
            onVisualBackgroundChanged = { savedValues += it },
        )

        assertFalse(viewModel.uiState.value.isVisualBackgroundEnabled)

        viewModel.toggleVisualBackground()
        assertTrue(viewModel.uiState.value.isVisualBackgroundEnabled)

        viewModel.toggleVisualBackground()
        assertFalse(viewModel.uiState.value.isVisualBackgroundEnabled)
        assertEquals(listOf(true, false), savedValues)
    }

    @Test
    fun soundCatalogAndTimerOptions_matchLogicalOrderingSpec() {
        assertEquals(
            listOf(
                SoundType.WHITE_NOISE,
                SoundType.PINK_NOISE,
                SoundType.BROWN_NOISE,
                SoundType.WOMB,
                SoundType.RAIN,
                SoundType.OCEAN,
                SoundType.FAN,
                SoundType.CAR,
                SoundType.TRAIN,
                SoundType.PLANE,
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
    fun selectSoundAndTogglePlayback_delegatesToController() {
        val controller = FakePlaybackController()
        val viewModel = HushViewModel(controller)

        viewModel.selectSound(SoundType.RAIN)
        assertEquals(SoundType.RAIN, viewModel.uiState.value.selectedSound)

        viewModel.togglePlayback()
        assertTrue(viewModel.uiState.value.isPlaying)

        viewModel.selectSound(SoundType.WOMB)
        assertEquals(SoundType.WOMB, viewModel.uiState.value.selectedSound)
        assertTrue(viewModel.uiState.value.isPlaying)

        viewModel.togglePlayback()
        assertFalse(viewModel.uiState.value.isPlaying)
    }

    @Test
    fun timerSelectionAndFadeOutState_reflectControllerSnapshot() {
        val controller = FakePlaybackController()
        val viewModel = HushViewModel(controller)

        viewModel.selectTimer(SleepTimerOption.TWO_HOURS)
        assertEquals(SleepTimerOption.TWO_HOURS, viewModel.uiState.value.selectedTimer)
        assertEquals(7_200L, viewModel.uiState.value.remainingSeconds)

        viewModel.togglePlayback()
        controller.emitRemaining(45L)
        assertTrue(viewModel.uiState.value.isFadingOut)

        viewModel.selectTimer(SleepTimerOption.ENDLESS)
        assertNull(viewModel.uiState.value.remainingSeconds)
        assertFalse(viewModel.uiState.value.isFadingOut)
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

    @Test
    fun isFadingOut_respectsExactBoundariesAndPlayingState() {
        assertFalse(
            HushUiState(
                isPlaying = true,
                selectedTimer = SleepTimerOption.ENDLESS,
                remainingSeconds = 30L,
            ).isFadingOut,
        )
        assertFalse(
            HushUiState(
                isPlaying = false,
                selectedTimer = SleepTimerOption.THIRTY_MINUTES,
                remainingSeconds = 30L,
            ).isFadingOut,
        )
        assertFalse(
            HushUiState(
                isPlaying = true,
                selectedTimer = SleepTimerOption.THIRTY_MINUTES,
                remainingSeconds = 0L,
            ).isFadingOut,
        )
        assertTrue(
            HushUiState(
                isPlaying = true,
                selectedTimer = SleepTimerOption.THIRTY_MINUTES,
                remainingSeconds = 1L,
            ).isFadingOut,
        )
        assertTrue(
            HushUiState(
                isPlaying = true,
                selectedTimer = SleepTimerOption.THIRTY_MINUTES,
                remainingSeconds = 60L,
            ).isFadingOut,
        )
        assertFalse(
            HushUiState(
                isPlaying = true,
                selectedTimer = SleepTimerOption.THIRTY_MINUTES,
                remainingSeconds = 61L,
            ).isFadingOut,
        )
    }
}
