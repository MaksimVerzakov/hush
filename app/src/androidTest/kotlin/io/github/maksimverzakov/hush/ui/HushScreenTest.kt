package io.github.maksimverzakov.hush.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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

class HushScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun displaysSoundCarouselTimerAndPlayButtonWithoutHeader() {
        val viewModel = HushViewModel(FakeController())

        composeRule.setContent {
            HushTheme {
                HushRoute(viewModel = viewModel)
            }
        }

        composeRule.onNodeWithText("Hush").assertDoesNotExist()
        composeRule.onNodeWithText("White").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithContentDescription("Next sound: Pink").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Previous sound: Plane").assertIsDisplayed()
        composeRule.onNodeWithText("30:00").assertIsDisplayed()
        composeRule.onNodeWithText("1:00:00").assertIsDisplayed()
    }

    @Test
    fun tappingNextSoundAndPlayUpdatesUi() {
        val viewModel = HushViewModel(FakeController())

        composeRule.setContent {
            HushTheme {
                HushRoute(viewModel = viewModel)
            }
        }

        composeRule.onNodeWithContentDescription("Next sound: Pink").performClick()
        composeRule.onNodeWithText("Pink").assertIsSelected()
        composeRule.onNodeWithContentDescription("Play Pink").performClick()
        composeRule.onNodeWithContentDescription("Pause Pink").assertIsDisplayed()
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
            _snapshot.update { it.copy(selectedTimer = option, remainingSeconds = option.durationSeconds) }
        }
    }
}
