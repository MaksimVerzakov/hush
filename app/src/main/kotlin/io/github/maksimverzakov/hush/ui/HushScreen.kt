package io.github.maksimverzakov.hush.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.ui.components.InfoPage
import io.github.maksimverzakov.hush.ui.components.PixelStage
import io.github.maksimverzakov.hush.ui.theme.HushTheme
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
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
    var isInfoOpen by rememberSaveable { mutableStateOf(false) }
    val density = LocalDensity.current
    val commitDistancePx = with(density) { 52.dp.toPx() }
    val axisLockSlopPx = with(density) { 12.dp.toPx() }
    val travelPerTimerPx = with(density) { 84.dp.toPx() }

    // One continuous position drives the icon, name and background. Whole numbers are sounds, so a
    // swipe that is let go, caught again or reversed always carries on from where it is.
    val soundPosition = remember { Animatable(uiState.selectedSound.ordinal.toFloat()) }
    val timerPosition = remember { Animatable(uiState.selectedTimer.ordinal.toFloat()) }

    // Follow the selected sound and timer by the shortest way round, whoever changed it (tap, swipe, lock screen).
    LaunchedEffect(uiState.selectedSound) {
        soundPosition.settleOn(uiState.selectedSound.ordinal, SoundType.entries.size)
    }
    LaunchedEffect(uiState.selectedTimer) {
        timerPosition.settleOn(uiState.selectedTimer.ordinal, SleepTimerOption.entries.size)
    }

    var isTouched by remember { mutableStateOf(false) }
    // Counted as well, because a quick tap can be over before the screen has seen the finger.
    var touches by remember { mutableIntStateOf(0) }
    var areControlsDimmed by remember { mutableStateOf(false) }
    val canDim = uiState.isPlaying && !isTouched && !isInfoOpen
    LaunchedEffect(canDim, touches) {
        areControlsDimmed = false
        if (canDim) {
            delay(DIM_DELAY_MS)
            areControlsDimmed = true
        }
    }

    Box(
        modifier
            .fillMaxSize()
            // Only watches, so the touch that brings the controls back also does its normal job.
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    touches++
                    isTouched = true
                    try {
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                        } while (event.changes.any { it.pressed })
                    } finally {
                        isTouched = false
                    }
                }
            },
    ) {
        Box(
            modifier = Modifier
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
                    var startTimerPosition = 0f
                    var startTimer = 0

                    fun settleSound(steps: Int, velocity: Float) {
                        scope.launch { soundPosition.animateTo((startSound + steps).toFloat(), SettleSpring, velocity) }
                    }

                    fun settleTimer(steps: Int, velocity: Float) {
                        scope.launch { timerPosition.animateTo((startTimer + steps).toFloat(), SettleSpring, velocity) }
                    }

                    detectDragGestures(
                        onDragStart = {
                            velocityTracker.resetTracking()
                            total = Offset.Zero
                            lockedAxis = DragAxis.NONE
                            startPosition = soundPosition.value
                            startSound = soundPosition.targetValue.roundToInt()
                            startTimerPosition = timerPosition.value
                            startTimer = timerPosition.targetValue.roundToInt()
                        },
                        onDragCancel = {
                            settleSound(steps = 0, velocity = 0f)
                            settleTimer(steps = 0, velocity = 0f)
                        },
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
                                    val position = (startTimerPosition - total.y / travelPerTimerPx)
                                        .coerceIn(startTimer - 1f, startTimer + 1f)
                                    scope.launch { timerPosition.snapTo(position) }
                                }
                                DragAxis.NONE -> Unit
                            }
                        },
                        onDragEnd = {
                            val velocity = velocityTracker.calculateVelocity()
                            if (lockedAxis == DragAxis.VERTICAL) {
                                val steps = commitSteps(-total.y, -velocity.y, commitDistancePx)
                                settleTimer(steps, velocity = -velocity.y / travelPerTimerPx)
                                val timer = SleepTimerOption.entries[(startTimer + steps).mod(SleepTimerOption.entries.size)]
                                if (timer != currentTimer) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnSelectTimer(timer)
                                }
                            } else {
                                val steps = commitSteps(-total.x, -velocity.x, commitDistancePx)
                                settleSound(steps, velocity = -velocity.x / travelPerSoundPx)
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
                timerPosition = { timerPosition.value },
                areControlsDimmed = areControlsDimmed,
                onSelectSound = onSelectSound,
                onSelectTimer = onSelectTimer,
                onTogglePlayback = onTogglePlayback,
                onToggleVisualBackground = onToggleVisualBackground,
                onOpenInfo = { isInfoOpen = true },
                // The info page covers all of this, also for TalkBack.
                modifier = if (isInfoOpen) Modifier.clearAndSetSemantics {} else Modifier,
            )
        }
        InfoPage(isOpen = isInfoOpen, onClose = { isInfoOpen = false })
    }
}

/** Moves to [index] the short way round a loop of [count] items, unless it is already heading there. */
private suspend fun Animatable<Float, AnimationVector1D>.settleOn(index: Int, count: Int) {
    val from = targetValue.roundToInt()
    val forward = (index - from).mod(count)
    val delta = if (forward > count / 2) forward - count else forward
    if (delta != 0) animateTo((from + delta).toFloat(), SettleSpring)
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
internal const val DIM_DELAY_MS = 2_000L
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

@Preview(name = "Playing - Ocean", showSystemUi = true)
@Composable
private fun HushScreenOceanPreview() {
    HushTheme {
        HushScreen(
            uiState = HushUiState(
                selectedSound = SoundType.OCEAN,
                isPlaying = true,
                selectedTimer = SleepTimerOption.ENDLESS,
            ),
            onSelectSound = {},
            onTogglePlayback = {},
            onSelectTimer = {},
        )
    }
}

@Preview(name = "Playing - Train", showSystemUi = true)
@Composable
private fun HushScreenTrainPreview() {
    HushTheme {
        HushScreen(
            uiState = HushUiState(
                selectedSound = SoundType.TRAIN,
                isPlaying = true,
                selectedTimer = SleepTimerOption.ENDLESS,
            ),
            onSelectSound = {},
            onTogglePlayback = {},
            onSelectTimer = {},
        )
    }
}
