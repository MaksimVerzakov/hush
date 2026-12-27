package io.github.maksimverzakov.hush.ui

import io.github.maksimverzakov.hush.audio.service.PlaybackController
import io.github.maksimverzakov.hush.audio.service.PlaybackSnapshot
import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.model.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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
    fun initialState_isDarkFirstPausedAndEndless() {
        val viewModel = HushViewModel(FakePlaybackController())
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
    fun timerSheetAndFadeOutState_reflectControllerSnapshot() {
        val controller = FakePlaybackController()
        val viewModel = HushViewModel(controller)

        viewModel.openTimerSheet()
        assertTrue(viewModel.uiState.value.isTimerSheetVisible)

        viewModel.selectTimer(SleepTimerOption.TWO_HOURS)
        assertFalse(viewModel.uiState.value.isTimerSheetVisible)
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
    fun cycleThemeMode_rotatesAndInvokesPersistenceCallback() {
        val savedThemes = mutableListOf<ThemeMode>()
        val viewModel = HushViewModel(
            playbackController = FakePlaybackController(),
            initialThemeMode = ThemeMode.DARK,
            onThemeModeChanged = savedThemes::add,
        )

        viewModel.cycleThemeMode()
        assertEquals(ThemeMode.LIGHT, viewModel.uiState.value.themeMode)
        viewModel.cycleThemeMode()
        assertEquals(ThemeMode.SYSTEM, viewModel.uiState.value.themeMode)
        viewModel.cycleThemeMode()
        assertEquals(ThemeMode.DARK, viewModel.uiState.value.themeMode)

        assertEquals(listOf(ThemeMode.LIGHT, ThemeMode.SYSTEM, ThemeMode.DARK), savedThemes)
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

    private class FakePlaybackController : PlaybackController {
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
}
