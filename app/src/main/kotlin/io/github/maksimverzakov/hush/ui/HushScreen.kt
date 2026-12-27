package io.github.maksimverzakov.hush.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.ui.components.PlayPauseButton
import io.github.maksimverzakov.hush.ui.components.SleepTimerDisplay
import io.github.maksimverzakov.hush.ui.components.SoundCarousel
import io.github.maksimverzakov.hush.ui.theme.HushTheme
import kotlin.math.abs

@Composable
fun HushRoute(
    viewModel: HushViewModel,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    HushScreen(
        uiState = uiState,
        onSelectSound = viewModel::selectSound,
        onTogglePlayback = viewModel::togglePlayback,
        onSelectTimer = viewModel::selectTimer,
        modifier = modifier,
    )
}

@Composable
fun HushScreen(
    uiState: HushUiState,
    onSelectSound: (SoundType) -> Unit,
    onTogglePlayback: () -> Unit,
    onSelectTimer: (SleepTimerOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedSoundLabel = stringResource(uiState.selectedSound.labelRes)
    val currentSound by rememberUpdatedState(uiState.selectedSound)
    val currentTimer by rememberUpdatedState(uiState.selectedTimer)
    val currentOnSelectSound by rememberUpdatedState(onSelectSound)
    val currentOnSelectTimer by rememberUpdatedState(onSelectTimer)
    val haptic = LocalHapticFeedback.current
    val swipeThresholdPx = with(LocalDensity.current) { 52.dp.toPx() }

    // Always-dark, headerless, full-screen 2D circular swipe surface:
    // - Swipe left/right anywhere to cycle sounds circularly
    // - Swipe up/down anywhere to cycle sleep timer durations circularly
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
            .testTag("hush_gesture_surface")
            .pointerInput(swipeThresholdPx) {
                var totalX = 0f
                var totalY = 0f
                detectDragGestures(
                    onDragStart = {
                        totalX = 0f
                        totalY = 0f
                    },
                    onDragCancel = {
                        totalX = 0f
                        totalY = 0f
                    },
                    onDrag = { _, dragAmount ->
                        totalX += dragAmount.x
                        totalY += dragAmount.y
                    },
                    onDragEnd = {
                        if (abs(totalX) >= abs(totalY)) {
                            val sounds = SoundType.entries
                            val count = sounds.size
                            val index = sounds.indexOf(currentSound)
                            val nextIndex = when {
                                totalX <= -swipeThresholdPx -> (index + 1) % count
                                totalX >= swipeThresholdPx -> (index - 1 + count) % count
                                else -> index
                            }
                            if (nextIndex != index) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnSelectSound(sounds[nextIndex])
                            }
                        } else {
                            val timers = SleepTimerOption.entries
                            val count = timers.size
                            val index = timers.indexOf(currentTimer)
                            val nextIndex = when {
                                totalY <= -swipeThresholdPx -> (index + 1) % count
                                totalY >= swipeThresholdPx -> (index - 1 + count) % count
                                else -> index
                            }
                            if (nextIndex != index) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnSelectTimer(timers[nextIndex])
                            }
                        }
                        totalX = 0f
                        totalY = 0f
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // Centered sound carousel (icon on top, prev | active | next below)
            SoundCarousel(
                selectedSound = uiState.selectedSound,
                onSelectSound = onSelectSound,
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Paired beneath sound title: active timer (or countdown) + faded next below
            SleepTimerDisplay(
                selectedTimer = uiState.selectedTimer,
                remainingSeconds = uiState.remainingSeconds,
                isPlaying = uiState.isPlaying,
                isFadingOut = uiState.isFadingOut,
                onSelectTimer = onSelectTimer,
            )

            Spacer(modifier = Modifier.height(28.dp))

            // Primary Play/Pause button centered directly beneath in comfortable thumb reach
            PlayPauseButton(
                isPlaying = uiState.isPlaying,
                soundLabel = selectedSoundLabel,
                isFadingOut = uiState.isFadingOut,
                onClick = onTogglePlayback,
            )
        }
    }
}

@Preview(name = "Paused mid-countdown - Brown 18:00", showSystemUi = true)
@Composable
private fun HushScreenPausedPreview() {
    HushTheme {
        HushScreen(
            uiState = HushUiState(
                selectedSound = SoundType.BROWN_NOISE,
                isPlaying = false,
                selectedTimer = SleepTimerOption.THIRTY_MINUTES,
                remainingSeconds = 1_080L,
            ),
            onSelectSound = {},
            onTogglePlayback = {},
            onSelectTimer = {},
        )
    }
}

@Preview(name = "Playing - Womb countdown", showSystemUi = true)
@Composable
private fun HushScreenPlayingPreview() {
    HushTheme {
        HushScreen(
            uiState = HushUiState(
                selectedSound = SoundType.WOMB,
                isPlaying = true,
                selectedTimer = SleepTimerOption.THIRTY_MINUTES,
                remainingSeconds = 1_799L,
            ),
            onSelectSound = {},
            onTogglePlayback = {},
            onSelectTimer = {},
        )
    }
}
