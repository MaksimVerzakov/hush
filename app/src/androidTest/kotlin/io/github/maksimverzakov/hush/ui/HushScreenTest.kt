package io.github.maksimverzakov.hush.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.maksimverzakov.hush.ui.theme.HushTheme
import org.junit.Rule
import org.junit.Test

class HushScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun displaysAllSixSoundsTimerAndBabyReminder() {
        val viewModel = HushViewModel()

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
    fun selectingSoundAndTogglingPlayUpdatesUi() {
        val viewModel = HushViewModel()

        composeRule.setContent {
            HushTheme {
                HushRoute(viewModel = viewModel)
            }
        }

        composeRule.onNodeWithText("Rain").performClick()
        composeRule.onNodeWithText("Rain").assertIsSelected()
        composeRule.onNodeWithContentDescription("Play Rain").performClick()
        composeRule.onNodeWithContentDescription("Pause Rain").assertIsDisplayed()
    }
}
