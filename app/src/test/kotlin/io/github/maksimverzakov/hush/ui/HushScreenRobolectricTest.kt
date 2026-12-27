package io.github.maksimverzakov.hush.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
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
 * top icon-only 5-sound segmented bar, sentence-style sound + borderless countdown timer,
 * global 2D swipe switching (left/right for sounds, up/down for timer), and bottom Play/Pause.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class HushScreenRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun displaysFiveSoundIconsSentenceTimerAndBabyVolumeReminder() {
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
        composeRule.onNodeWithText("White noise").assertIsDisplayed()
        composeRule.onNodeWithText("Endless").assertIsDisplayed()
        composeRule.onNodeWithText("Keep volume low near a baby").assertIsDisplayed()
        composeRule.onNodeWithText("Ready to play").assertDoesNotExist()
        composeRule.onNodeWithText("Fades out gently over the last minute").assertDoesNotExist()
    }

    @Test
    fun selectingTimerThenHittingPlayTurnsTimerIntoLiveCountdown() {
        val viewModel = HushViewModel(FakeController())

        composeRule.setContent {
            HushTheme {
                HushRoute(viewModel = viewModel)
            }
        }

        // Tap sound icon & cycle timer from Endless -> 30 minutes
        composeRule.onNodeWithContentDescription("Brown noise").performClick()
        composeRule.onNodeWithContentDescription("Brown noise").assertIsSelected()
        composeRule.onNodeWithText("Endless").performClick()
        composeRule.onNodeWithText("30 minutes").assertIsDisplayed()

        // Hit Play -> "30 minutes" becomes the live countdown "30:00"
        composeRule.onNodeWithContentDescription("Play Brown noise").performClick()
        composeRule.onNodeWithContentDescription("Pause Brown noise").assertIsDisplayed()
        composeRule.onNodeWithText("30:00").assertIsDisplayed()

        // Theme toggle cycles Dark -> Light
        composeRule.onNodeWithContentDescription("Switch appearance (current: Dark theme)").performClick()
        composeRule.onNodeWithContentDescription("Switch appearance (current: Light theme)").assertIsDisplayed()
    }

    @Test
    fun globalSwipesSwitchSoundsHorizontallyAndTimerVertically() {
        val viewModel = HushViewModel(FakeController())

        composeRule.setContent {
            HushTheme {
                HushRoute(viewModel = viewModel)
            }
        }

        // Horizontal swipe left/right switches sounds (White noise -> Brown noise -> Fan -> Brown noise)
        composeRule.onNodeWithContentDescription("White noise").assertIsSelected()
        composeRule.onNodeWithTag("hush_gesture_surface").performTouchInput { swipeLeft() }
        composeRule.onNodeWithContentDescription("Brown noise").assertIsSelected()
        composeRule.onNodeWithTag("hush_gesture_surface").performTouchInput { swipeLeft() }
        composeRule.onNodeWithContentDescription("Fan").assertIsSelected()
        composeRule.onNodeWithTag("hush_gesture_surface").performTouchInput { swipeRight() }
        composeRule.onNodeWithContentDescription("Brown noise").assertIsSelected()

        // Vertical swipe up/down changes timer duration (Endless -> 30 minutes -> 1 hour -> 30 minutes)
        composeRule.onNodeWithText("Endless").assertIsDisplayed()
        composeRule.onNodeWithTag("hush_gesture_surface").performTouchInput { swipeUp() }
        composeRule.onNodeWithText("30 minutes").assertIsDisplayed()
        composeRule.onNodeWithTag("hush_gesture_surface").performTouchInput { swipeUp() }
        composeRule.onNodeWithText("1 hour").assertIsDisplayed()
        composeRule.onNodeWithTag("hush_gesture_surface").performTouchInput { swipeDown() }
        composeRule.onNodeWithText("30 minutes").assertIsDisplayed()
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
