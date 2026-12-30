package io.github.maksimverzakov.hush.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.ui.theme.HushTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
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
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun rendersMinimalHeaderlessScreenWithPrevNextSoundAndNextTimerPreview() {
        val viewModel = HushViewModel(FakePlaybackController())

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
        composeRule.onNodeWithContentDescription("Previous sound: Plane").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Next sound: Pink").assertIsDisplayed()

        // Active timer (30:00) with ONLY next option (1:00:00) below
        composeRule.onNodeWithText("30:00").assertIsDisplayed()
        composeRule.onNodeWithText("1:00:00").assertIsDisplayed()
        composeRule.onNodeWithText("∞").assertDoesNotExist()
    }

    @Test
    fun circularSwipesWrapSoundsHorizontallyAndTimerVerticallyAndCountdownOnPlay() {
        val controller = FakePlaybackController()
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

        // Swipe down from 30:00 to ∞, then wrap circularly to 8:00:00 (with ∞ peeking below)
        composeRule.onNodeWithTag("hush_gesture_surface").performTouchInput { swipeDown() }
        composeRule.onNodeWithText("∞").assertIsDisplayed()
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
        // The next option is hidden while playing, and swiping still changes the timer
        composeRule.onNodeWithText("1:00:00").assertDoesNotExist()
        composeRule.onNodeWithTag("hush_gesture_surface").performTouchInput { swipeUp() }
        composeRule.onNodeWithText("1:00:00").assertIsDisplayed()
    }

    @Test
    fun pausedMidCountdownPreservesRemainingTimeAndPreventsAccidentalActiveTapReset() {
        val controller = FakePlaybackController()
        val viewModel = HushViewModel(controller)

        composeRule.setContent {
            HushTheme {
                HushRoute(viewModel = viewModel)
            }
        }

        // Verify accessible sound and timer labels
        composeRule.onNodeWithContentDescription("Previous sound: Plane").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Next sound: Pink").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Sleep timer: 30:00").assertIsDisplayed()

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
    fun heldDragOnlySelectsOnReleaseAndPullingBackCancels() {
        val viewModel = HushViewModel(FakePlaybackController())

        composeRule.setContent {
            HushTheme {
                HushRoute(viewModel = viewModel)
            }
        }
        val surface = composeRule.onNodeWithTag("hush_gesture_surface")

        // Dragging far enough to switch, but still holding: nothing is selected yet
        surface.performTouchInput {
            down(center)
            repeat(8) { moveBy(Offset(x = -60f, y = 0f)) }
        }
        composeRule.onNodeWithText("White").assertIsSelected()

        // Pulling back to the start before letting go keeps the sound
        surface.performTouchInput {
            repeat(8) { moveBy(Offset(x = 60f, y = 0f)) }
            up()
        }
        composeRule.onNodeWithText("White").assertIsSelected()
    }

    @Test
    fun soundChangedElsewhere_isShownOnScreen() {
        val controller = FakePlaybackController()
        val viewModel = HushViewModel(controller)

        composeRule.setContent {
            HushTheme {
                HushRoute(viewModel = viewModel)
            }
        }

        controller.selectSound(SoundType.RAIN)
        composeRule.onNodeWithText("Rain").assertIsSelected()
        composeRule.onNodeWithContentDescription("Next sound: Ocean").assertIsDisplayed()
    }

    @Test
    fun backgroundButton_switchesBackgroundAnimationOnAndOff() {
        val viewModel = HushViewModel(FakePlaybackController())

        composeRule.setContent {
            HushTheme {
                HushRoute(viewModel = viewModel)
            }
        }

        // Enabled by default: toggle offers to hide the background
        composeRule.onNodeWithContentDescription("Hide background animation").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // Toggled off: controls stay on screen and toggle offers to show it again
        composeRule.onNodeWithTag("pixel_stage").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Show background animation").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // Toggled back on
        composeRule.onNodeWithContentDescription("Hide background animation").assertIsDisplayed()
    }

    @Test
    fun infoPage_explainsTheAppOpensLinksAndClosesAgain() {
        val opened = mutableListOf<String>()
        val browser = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalUriHandler provides browser) {
                HushTheme {
                    HushRoute(viewModel = HushViewModel(FakePlaybackController()))
                }
            }
        }

        composeRule.onNodeWithTag("info_page").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("How it works").performClick()
        composeRule.onNodeWithText("Swipe left or right to change the sound").assertIsDisplayed()
        composeRule.onNodeWithText("Swipe up or down to set the timer").assertIsDisplayed()
        composeRule.onNodeWithText("Tap the moon to turn the background on or off").assertIsDisplayed()
        // The main screen is out of reach while it is covered
        composeRule.onNodeWithContentDescription("Play White").assertDoesNotExist()
        composeRule.onNodeWithTag("info_page").performTouchInput { swipeLeft() }
        // and a sideways swipe across the footer opens nothing
        composeRule.onNodeWithContentDescription("Punk Tactics").performTouchInput { swipeLeft() }
        assertEquals(emptyList<String>(), opened)

        composeRule.onNodeWithContentDescription("Punk Tactics").performClick()
        composeRule.onNodeWithText("Do good.\nThrow it in the water.").assertIsDisplayed()
        composeRule.onNodeWithText("Privacy policy").performScrollTo().performClick()
        composeRule.onNodeWithText("Version 1.0.0").assertIsDisplayed()
        val versionBottom = composeRule.onNodeWithText("Version 1.0.0").getUnclippedBoundsInRoot().bottom
        val bannerTop = composeRule.onNodeWithContentDescription("Punk Tactics").getUnclippedBoundsInRoot().top
        assertTrue("The maker's banner comes last", bannerTop >= versionBottom)
        assertEquals(
            listOf(
                "https://punk-tactics.github.io/hush.html",
                "https://github.com/Punk-Tactics/hush/blob/main/docs/PRIVACY_POLICY.md",
            ),
            opened,
        )

        composeRule.onNodeWithContentDescription("Close").performClick()
        composeRule.onNodeWithTag("info_page").assertDoesNotExist()
        composeRule.onNodeWithText("White").assertIsSelected()

        // Back closes it too
        composeRule.onNodeWithContentDescription("How it works").performClick()
        composeRule.waitForIdle()
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.onNodeWithTag("info_page").assertDoesNotExist()
        assertFalse(composeRule.activity.isFinishing)
    }

    @Test
    fun tappingPreviousSoundWrapsAndDiagonalDragLocksToDominantAxis() {
        val viewModel = HushViewModel(FakePlaybackController())

        composeRule.setContent {
            HushTheme {
                HushRoute(viewModel = viewModel)
            }
        }

        // Tapping accessible Previous sound wraps circularly White -> Plane
        composeRule.onNodeWithContentDescription("Previous sound: Plane").performClick()
        composeRule.onNodeWithText("Plane").assertIsSelected()

        // Diagonal drag dominated by horizontal motion locks horizontal: switches sound, preserves timer
        composeRule.onNodeWithTag("hush_gesture_surface").performTouchInput {
            swipe(
                start = center,
                end = Offset(x = center.x - 240f, y = center.y - 60f),
            )
        }
        composeRule.onNodeWithText("White").assertIsSelected()
        composeRule.onNodeWithText("30:00").assertIsDisplayed()
    }
}
