package io.github.maksimverzakov.hush.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.ui.components.PixelStage
import io.github.maksimverzakov.hush.ui.theme.HushTheme
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.tanh
import kotlinx.coroutines.launch

private enum class DragAxis { NONE, HORIZONTAL, VERTICAL }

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
        onToggleVisualBackground = viewModel::toggleVisualBackground,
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
    onToggleVisualBackground: () -> Unit = {},
) {
    val currentSound by rememberUpdatedState(uiState.selectedSound)
    val currentTimer by rememberUpdatedState(uiState.selectedTimer)
    val currentOnSelectSound by rememberUpdatedState(onSelectSound)
    val currentOnSelectTimer by rememberUpdatedState(onSelectTimer)
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val commitDistancePx = with(density) { 52.dp.toPx() }
    val axisLockSlopPx = with(density) { 12.dp.toPx() }
    val maxTimerDragPx = with(density) { 32.dp.toPx() }

    // One continuous position drives the icon, name and background. Whole numbers are sounds, so a
    // swipe that is let go, caught again or reversed always carries on from where it is.
    val soundPosition = remember { Animatable(uiState.selectedSound.ordinal.toFloat()) }
    val timerShift = remember { Animatable(0f) }

    // Follow the selected sound by the shortest way round, whoever changed it (tap, swipe, lock screen).
    LaunchedEffect(uiState.selectedSound) {
        val count = SoundType.entries.size
        val from = soundPosition.targetValue.roundToInt()
        val forward = (uiState.selectedSound.ordinal - from).mod(count)
        val delta = if (forward > count / 2) forward - count else forward
        if (delta != 0) soundPosition.animateTo((from + delta).toFloat(), SettleSpring)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("hush_gesture_surface")
            .pointerInput(commitDistancePx, axisLockSlopPx) {
                val travelPerSoundPx = size.width * TRAVEL_PER_SOUND
                val velocityTracker = VelocityTracker()
                var total = Offset.Zero
                var lockedAxis = DragAxis.NONE
                var startPosition = 0f
                var startSound = 0

                fun settle(steps: Int, positionVelocity: Float) {
                    scope.launch {
                        soundPosition.animateTo((startSound + steps).toFloat(), SettleSpring, positionVelocity)
                    }
                    scope.launch { timerShift.animateTo(0f, SettleSpring) }
                }

                detectDragGestures(
                    onDragStart = {
                        velocityTracker.resetTracking()
                        total = Offset.Zero
                        lockedAxis = DragAxis.NONE
                        startPosition = soundPosition.value
                        startSound = soundPosition.targetValue.roundToInt()
                    },
                    onDragCancel = { settle(steps = 0, positionVelocity = 0f) },
                    onDrag = { change, dragAmount ->
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        total += dragAmount
                        if (lockedAxis == DragAxis.NONE && max(abs(total.x), abs(total.y)) >= axisLockSlopPx) {
                            lockedAxis = if (abs(total.x) >= abs(total.y)) DragAxis.HORIZONTAL else DragAxis.VERTICAL
                        }
                        when (lockedAxis) {
                            DragAxis.HORIZONTAL -> {
                                val position = (startPosition - total.x / travelPerSoundPx)
                                    .coerceIn(startSound - 1f, startSound + 1f)
                                scope.launch { soundPosition.snapTo(position) }
                            }
                            DragAxis.VERTICAL -> {
                                val damped = maxTimerDragPx * tanh(total.y / (maxTimerDragPx * 1.6f))
                                scope.launch { timerShift.snapTo(damped) }
                            }
                            DragAxis.NONE -> Unit
                        }
                    },
                    onDragEnd = {
                        val velocity = velocityTracker.calculateVelocity()
                        if (lockedAxis == DragAxis.VERTICAL) {
                            val steps = commitSteps(-total.y, -velocity.y, commitDistancePx)
                            if (steps != 0) {
                                val timers = SleepTimerOption.entries
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnSelectTimer(timers[(currentTimer.ordinal + steps).mod(timers.size)])
                                // The new time arrives from the side the old one was heading away from.
                                scope.launch {
                                    timerShift.snapTo(steps * maxTimerDragPx / 2)
                                    timerShift.animateTo(0f, SettleSpring)
                                }
                            } else {
                                settle(steps = 0, positionVelocity = 0f)
                            }
                        } else {
                            val steps = commitSteps(-total.x, -velocity.x, commitDistancePx)
                            settle(steps, positionVelocity = -velocity.x / travelPerSoundPx)
                            val sound = SoundType.entries[(startSound + steps).mod(SoundType.entries.size)]
                            if (sound != currentSound) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnSelectSound(sound)
                            }
                        }
                    },
                )
            },
    ) {
        PixelStage(
            uiState = uiState,
            soundPosition = { soundPosition.value },
            timerShiftPx = { timerShift.value },
            onSelectSound = onSelectSound,
            onSelectTimer = onSelectTimer,
            onTogglePlayback = onTogglePlayback,
            onToggleVisualBackground = onToggleVisualBackground,
        )
    }
}

/**
 * Whether a finished drag moves on: 1 for the next item, -1 for the previous one, 0 to spring back.
 * A quick flick counts even when it is short, and a drag that turns back does not.
 */
internal fun commitSteps(distancePx: Float, velocityPxPerSec: Float, commitDistancePx: Float): Int {
    val projected = distancePx + velocityPxPerSec * FLICK_LOOKAHEAD_SEC
    // Overshooting a little while pulling back must not count as a flick the other way.
    val shortestFlick = commitDistancePx / 3
    return when {
        distancePx >= shortestFlick && projected >= commitDistancePx -> 1
        distancePx <= -shortestFlick && projected <= -commitDistancePx -> -1
        else -> 0
    }
}

private val SettleSpring = spring<Float>(dampingRatio = 0.92f, stiffness = 150f)
private const val TRAVEL_PER_SOUND = 0.75f
private const val FLICK_LOOKAHEAD_SEC = 0.12f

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

@Preview(name = "Paused - Pink", showSystemUi = true)
@Composable
private fun HushScreenPinkPreview() {
    HushTheme {
        HushScreen(
            uiState = HushUiState(
                selectedSound = SoundType.PINK_NOISE,
                isPlaying = false,
                selectedTimer = SleepTimerOption.ENDLESS,
            ),
            onSelectSound = {},
            onTogglePlayback = {},
            onSelectTimer = {},
        )
    }
}

@Preview(name = "Paused - Car", showSystemUi = true)
@Composable
private fun HushScreenCarPreview() {
    HushTheme {
        HushScreen(
            uiState = HushUiState(
                selectedSound = SoundType.CAR,
                isPlaying = false,
                selectedTimer = SleepTimerOption.ENDLESS,
            ),
            onSelectSound = {},
            onTogglePlayback = {},
            onSelectTimer = {},
        )
    }
}

@Preview(name = "Paused - Plane", showSystemUi = true)
@Composable
private fun HushScreenPlanePreview() {
    HushTheme {
        HushScreen(
            uiState = HushUiState(
                selectedSound = SoundType.PLANE,
                isPlaying = false,
                selectedTimer = SleepTimerOption.ENDLESS,
            ),
            onSelectSound = {},
            onTogglePlayback = {},
            onSelectTimer = {},
        )
    }
}
