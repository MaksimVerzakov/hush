package io.github.maksimverzakov.hush.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
 * JVM Compose UI tests (via Robolectric) verifying the full single-screen Hush experience
 * without requiring an Android emulator.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class HushScreenRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun displaysAllSixSoundsTimerAndBabyVolumeReminder() {
        val viewModel = HushViewModel(FakeController())

        composeRule.setContent {
            HushTheme {
                HushRoute(viewModel = viewModel)
            }
        }

        composeRule.onNodeWithText("Hush").assertIsDisplayed()
        composeRule.onNodeWithText("Brown noise").assertIsDisplayed()
        composeRule.onNodeWithText("Fan").assertIsDisplayed()
        composeRule.onNodeWithText("Aircraft cabin").assertIsDisplayed()
        composeRule.onNodeWithText("Rain").assertIsDisplayed()
        composeRule.onNodeWithText("Womb").assertIsDisplayed()
        composeRule.onNodeWithText("Endless").assertIsDisplayed()
        composeRule.onNodeWithText("Keep volume low near a baby").assertIsDisplayed()
    }

    @Test
    fun selectingSoundPlayPauseTimerSheetAndThemeToggleWorkEndToEnd() {
        val viewModel = HushViewModel(FakeController())

        composeRule.setContent {
            HushTheme {
                HushRoute(viewModel = viewModel)
            }
        }

        // Single-select sound + Play/Pause toggle
        composeRule.onNode(hasText("Rain") and isSelectable()).performScrollTo().performClick()
        composeRule.onNode(hasText("Rain") and isSelectable()).assertIsSelected()
        composeRule.onNodeWithContentDescription("Play Rain").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("Pause Rain").assertIsDisplayed()

        // Open Sleep timer bottom sheet and verify fade-out note & timer choices
        composeRule.onNodeWithText("Endless").performScrollTo().performClick()
        composeRule.onNodeWithText("Sleep timer").assertIsDisplayed()
        composeRule.onNodeWithText("Fades out gently over the last minute").assertIsDisplayed()
        composeRule.onNodeWithText("2 hours").performClick()

        // Sheet dismisses and pill shows remaining time while playing
        composeRule.onNodeWithText("2:00:00 left").assertIsDisplayed()

        // Theme toggle cycles Dark -> Light
        composeRule.onNodeWithContentDescription("Switch appearance (current: Dark theme)").performClick()
        composeRule.onNodeWithContentDescription("Switch appearance (current: Light theme)").assertIsDisplayed()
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
