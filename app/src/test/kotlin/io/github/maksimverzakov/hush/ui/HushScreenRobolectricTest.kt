package io.github.maksimverzakov.hush.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import io.github.maksimverzakov.hush.audio.service.PlaybackController
import io.github.maksimverzakov.hush.audio.service.PlaybackSnapshot
import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.ui.theme.HushTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * JVM Compose UI tests (via Robolectric) verifying the redesigned Hush screen:
 * top 5-sound segmented buttons, inline scrollable timer wheel, bottom-half play button,
 * and baby-volume safety reminder.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class HushScreenRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun displaysFiveSoundsSegmentedBarTimerWheelAndBabyVolumeReminder() {
        val viewModel = HushViewModel(FakeController())

        composeRule.setContent {
            HushTheme {
                HushRoute(viewModel = viewModel)
            }
        }

        composeRule.onNodeWithText("Hush").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("White noise").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Brown noise").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Fan").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Rain").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Womb").assertIsDisplayed()
        composeRule.onNodeWithText("Endless").assertIsDisplayed()
        composeRule.onNodeWithText("30 min").assertIsDisplayed()
        composeRule.onNodeWithText("Keep volume low near a baby").assertIsDisplayed()
        composeRule.onNodeWithText("Ready to play").assertDoesNotExist()
        composeRule.onNodeWithText("Fades out gently over the last minute").assertDoesNotExist()
    }

    @Test
    fun selectingSoundTimerWheelPlayPauseAndThemeToggleWorkEndToEnd() {
        val viewModel = HushViewModel(FakeController())

        composeRule.setContent {
            HushTheme {
                HushRoute(viewModel = viewModel)
            }
        }

        // Switch sound via top Material 3 segmented button
        composeRule.onNodeWithContentDescription("Rain").performClick()
        composeRule.onNodeWithContentDescription("Rain").assertIsSelected()

        // Start playback via bottom-half Play/Pause button
        composeRule.onNodeWithContentDescription("Play Rain").performClick()
        composeRule.onNodeWithContentDescription("Pause Rain").assertIsDisplayed()

        // Select 30 min on the inline scrollable timer wheel
        composeRule.onNodeWithText("30 min").performClick()
        composeRule.onNodeWithText("30:00").assertIsDisplayed()

        // Theme toggle cycles Dark -> Light
        composeRule.onNodeWithContentDescription("Switch appearance (current: Dark theme)").performClick()
        composeRule.onNodeWithContentDescription("Switch appearance (current: Light theme)").assertIsDisplayed()
    }

    @Test
    fun horizontalSwipeSwitchesBetweenSounds() {
        val viewModel = HushViewModel(FakeController())

        composeRule.setContent {
            HushTheme {
                HushRoute(viewModel = viewModel)
            }
        }

        composeRule.onNodeWithContentDescription("White noise").assertIsSelected()
        composeRule.onNodeWithTag("sound_swipe_area").performTouchInput { swipeLeft() }
        composeRule.onNodeWithContentDescription("Brown noise").assertIsSelected()
        composeRule.onNodeWithTag("sound_swipe_area").performTouchInput { swipeRight() }
        composeRule.onNodeWithContentDescription("White noise").assertIsSelected()
    }

    private class FakeController : PlaybackController {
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
    }
}
