package io.github.maksimverzakov.hush.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.ui.theme.DarkInk
import io.github.maksimverzakov.hush.ui.theme.HushTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws the real screen and looks for cells in full ink, which only controls that are not dimmed have. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ControlsDimmingTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val controller = FakePlaybackController()

    @Before
    fun showScreen() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { HushTheme { HushRoute(viewModel = HushViewModel(controller)) } }
        advance(500)
    }

    @Test
    fun pausedControlsStayInFullInk() {
        advance(DIMMED_AFTER_MS)
        assertTrue(isAnythingInFullInk())
    }

    @Test
    fun playingDimsTheControlsAndPausingFromThereTakesOneTap() {
        composeRule.onNodeWithContentDescription("Play White").performClick()
        advance(DIM_DELAY_MS - 1_000)
        assertTrue(isAnythingInFullInk())
        advance(DIMMED_AFTER_MS)
        assertFalse(isAnythingInFullInk())

        composeRule.onNodeWithContentDescription("Pause White").performClick()
        advance(500)
        composeRule.onNodeWithContentDescription("Play White").assertExists()
        assertTrue(isAnythingInFullInk())
    }

    @Test
    fun touchingAnywhereBringsTheControlsBackUntilTheFingerHasBeenAwayForAWhile() {
        composeRule.onNodeWithContentDescription("Play White").performClick()
        advance(DIMMED_AFTER_MS)
        assertFalse(isAnythingInFullInk())

        val surface = composeRule.onNodeWithTag("hush_gesture_surface")
        surface.performTouchInput { down(topCenter) }
        advance(500)
        assertTrue(isAnythingInFullInk())
        advance(DIMMED_AFTER_MS)
        assertTrue("A finger on the screen keeps them lit", isAnythingInFullInk())

        surface.performTouchInput { up() }
        advance(DIMMED_AFTER_MS)
        assertFalse(isAnythingInFullInk())
    }

    @Test
    fun changingTheSoundElsewhereBringsTheControlsBack() {
        composeRule.onNodeWithContentDescription("Play White").performClick()
        advance(DIMMED_AFTER_MS)
        assertFalse(isAnythingInFullInk())

        controller.selectSound(SoundType.RAIN)
        advance(1_000)
        assertTrue(isAnythingInFullInk())
    }

    /** In small steps, because a touch only reaches the screen's state once the main thread has been idle. */
    private fun advance(millis: Long) {
        repeat((millis / STEP_MS).toInt()) {
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeBy(STEP_MS)
        }
        composeRule.waitForIdle()
    }

    private fun isAnythingInFullInk(): Boolean = composeRule.runOnIdle {
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val pixels = IntArray(view.width * view.height)
        bitmap.getPixels(pixels, 0, view.width, 0, 0, view.width, view.height)
        pixels.any { it == DarkInk.toArgb() }
    }

    private companion object {
        const val STEP_MS = 100L

        /** The wait, the slow change and a bit more. */
        const val DIMMED_AFTER_MS = DIM_DELAY_MS + 2_000
    }
}
