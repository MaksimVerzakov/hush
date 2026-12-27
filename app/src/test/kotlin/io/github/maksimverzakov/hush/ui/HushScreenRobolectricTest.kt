package io.github.maksimverzakov.hush.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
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
import kotlin.math.abs
import org.junit.Assert.assertTrue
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
 * JVM Compose UI tests (via Robolectric) verifying the ultra-minimal always-dark UI:
 * - No header, no theme picker, no baby-volume banner, no segmented bar
 * - Circular sound carousel showing prev/active/next
 * - Unified digital timer format (`∞`, `30:00`, `1:00:00`...) with only next option below
 * - Global circular 2D swipe switching & live countdown on Play
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class HushScreenRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun rendersMinimalHeaderlessScreenWithPrevNextSoundAndNextTimerPreview() {
        val viewModel = HushViewModel(FakeController())

        composeRule.setContent {
            HushTheme {
                HushRoute(viewModel = viewModel)
            }
        }

        // Stripped chrome: no header, no theme toggle, no baby warning, no helper copy
        composeRule.onNodeWithText("Hush").assertDoesNotExist()
        composeRule.onNodeWithText("Keep volume low near a baby").assertDoesNotExist()
        composeRule.onNodeWithText("Ready to play").assertDoesNotExist()

        // Active sound (White) flanked circularly by Plane (prev) and Pink (next)
        composeRule.onNodeWithText("White").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithText("Plane").assertIsDisplayed()
        composeRule.onNodeWithText("Pink").assertIsDisplayed()

        // Active timer (∞) with ONLY next option (30:00) below
        composeRule.onNodeWithText("∞").assertIsDisplayed()
        composeRule.onNodeWithText("30:00").assertIsDisplayed()
        composeRule.onNodeWithText("8:00:00").assertDoesNotExist()
    }

    @Test
    fun circularSwipesWrapSoundsHorizontallyAndTimerVerticallyAndCountdownOnPlay() {
        val controller = FakeController()
        val viewModel = HushViewModel(controller)

        composeRule.setContent {
            HushTheme {
                HushRoute(viewModel = viewModel)
            }
        }

        // Swipe right from first sound (White) wraps circularly to last sound (Plane)
        composeRule.onNodeWithTag("hush_gesture_surface").performTouchInput { swipeRight() }
        composeRule.onNodeWithText("Plane").assertIsSelected()

        // Swipe left from Plane wraps back to White, then Pink
        composeRule.onNodeWithTag("hush_gesture_surface").performTouchInput { swipeLeft() }
        composeRule.onNodeWithText("White").assertIsSelected()
        composeRule.onNodeWithTag("hush_gesture_surface").performTouchInput { swipeLeft() }
        composeRule.onNodeWithText("Pink").assertIsSelected()

        // Swipe down from ∞ wraps circularly to 8:00:00 (with ∞ peeking below)
        composeRule.onNodeWithTag("hush_gesture_surface").performTouchInput { swipeDown() }
        composeRule.onNodeWithText("8:00:00").assertIsDisplayed()
        composeRule.onNodeWithText("∞").assertIsDisplayed()

        // Swipe up twice: 8:00:00 -> ∞ -> 30:00 (with 1:00:00 peeking below)
        composeRule.onNodeWithTag("hush_gesture_surface").performTouchInput { swipeUp() }
        composeRule.onNodeWithTag("hush_gesture_surface").performTouchInput { swipeUp() }
        composeRule.onNodeWithText("30:00").assertIsDisplayed()
        composeRule.onNodeWithText("1:00:00").assertIsDisplayed()

        // Hit Play -> 30:00 seamlessly ticks down in place (e.g. 29:59)
        composeRule.onNodeWithContentDescription("Play Pink").performClick()
        composeRule.onNodeWithContentDescription("Pause Pink").assertIsDisplayed()
        controller.emitRemaining(1_799L)
        composeRule.onNodeWithText("29:59").assertIsDisplayed()
    }

    @Test
    fun pausedMidCountdownPreservesRemainingTimeAndPreventsAccidentalActiveTapReset() {
        val controller = FakeController()
        val viewModel = HushViewModel(controller)

        composeRule.setContent {
            HushTheme {
                HushRoute(viewModel = viewModel)
            }
        }

        // Verify accessible sound and timer labels
        composeRule.onNodeWithContentDescription("Previous sound: Plane").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Next sound: Pink").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Set sleep timer to 30:00").performClick()

        // Start playback and advance partway through 30:00 countdown
        composeRule.onNodeWithContentDescription("Play White").performClick()
        controller.emitRemaining(1_080L)
        composeRule.onNodeWithText("18:00").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Sleep timer: 18:00").assertIsDisplayed()

        // Tapping active countdown readout must not accidentally wipe or advance timer
        composeRule.onNodeWithText("18:00").performClick()
        composeRule.onNodeWithText("18:00").assertIsDisplayed()

        // Pausing preserves 18:00 visually instead of snapping back to 30:00
        composeRule.onNodeWithContentDescription("Pause White").performClick()
        composeRule.onNodeWithText("18:00").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Sleep timer paused: 18:00").assertIsDisplayed()

        // Deliberately tapping the faded next timer option advances to 1:00:00
        composeRule.onNodeWithContentDescription("Set sleep timer to 1:00:00").performClick()
        composeRule.onNodeWithText("1:00:00").assertIsDisplayed()

        // Final 60s fade-out state renders cleanly in place
        composeRule.onNodeWithContentDescription("Play White").performClick()
        controller.emitRemaining(45L)
        composeRule.onNodeWithText("00:45").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Sleep timer: 00:45").assertIsDisplayed()

        // Sub-threshold horizontal drag springs back without switching sound
        composeRule.onNodeWithTag("hush_gesture_surface").performTouchInput {
            swipeLeft(startX = centerX, endX = centerX - 24f)
        }
        composeRule.onNodeWithText("White").assertIsSelected()
    }

    @Test
    fun horizontalDragMovesTitleRowWhileKeepingSoundIconStationary() {
        val viewModel = HushViewModel(FakeController())

        composeRule.setContent {
            HushTheme {
                HushRoute(viewModel = viewModel)
            }
        }

        val initialIconLeft = composeRule.onNodeWithTag("sound_carousel_icon").getBoundsInRoot().left.value
        val initialTitleLeft = composeRule.onNodeWithTag("sound_carousel_title_row").getBoundsInRoot().left.value

        composeRule.onNodeWithTag("hush_gesture_surface").performTouchInput {
            down(center)
            moveBy(Offset(x = -48f, y = 0f))
            moveBy(Offset(x = -96f, y = 0f))
        }
        composeRule.waitForIdle()

        val draggedIconLeft = composeRule.onNodeWithTag("sound_carousel_icon").getBoundsInRoot().left.value
        val draggedTitleLeft = composeRule.onNodeWithTag("sound_carousel_title_row").getBoundsInRoot().left.value

        assertTrue(
            "Expected sound icon to stay stationary during horizontal drag (was $initialIconLeft, now $draggedIconLeft)",
            abs(draggedIconLeft - initialIconLeft) < 0.5f,
        )
        assertTrue(
            "Expected sound title row to follow horizontal drag (was $initialTitleLeft, now $draggedTitleLeft)",
            draggedTitleLeft < initialTitleLeft - 5f,
        )

        composeRule.onNodeWithTag("hush_gesture_surface").performTouchInput { up() }
    }

    @Test
    fun topRightAmbientVisualToggle_switchesBackgroundAnimationOnAndOff() {
        val viewModel = HushViewModel(FakeController())

        composeRule.setContent {
            HushTheme {
                HushRoute(viewModel = viewModel)
            }
        }

        // Enabled by default: background canvas rendered and toggle offers to hide it
        composeRule.onNodeWithTag("acoustic_turbulence_background").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Hide background animation").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // Toggled off: background canvas unmounted and toggle offers to show it again
        composeRule.onNodeWithTag("acoustic_turbulence_background").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Show background animation").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // Toggled back on
        composeRule.onNodeWithTag("acoustic_turbulence_background").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Hide background animation").assertIsDisplayed()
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

        fun emitRemaining(seconds: Long?) {
            _snapshot.update { it.copy(remainingSeconds = seconds) }
        }
    }
}
