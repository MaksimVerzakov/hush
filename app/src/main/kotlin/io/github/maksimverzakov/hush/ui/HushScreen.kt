package io.github.maksimverzakov.hush.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.maksimverzakov.hush.R
import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.ui.components.AcousticTurbulenceBackground
import io.github.maksimverzakov.hush.ui.components.PlayPauseButton
import io.github.maksimverzakov.hush.ui.components.SleepTimerDisplay
import io.github.maksimverzakov.hush.ui.components.SoundCarousel
import io.github.maksimverzakov.hush.ui.theme.HushTheme
import kotlin.math.abs
import kotlin.math.max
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
    val selectedSoundLabel = stringResource(uiState.selectedSound.labelRes)
    val currentSound by rememberUpdatedState(uiState.selectedSound)
    val currentTimer by rememberUpdatedState(uiState.selectedTimer)
    val currentOnSelectSound by rememberUpdatedState(onSelectSound)
    val currentOnSelectTimer by rememberUpdatedState(onSelectTimer)
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 52.dp.toPx() }
    val axisLockSlopPx = with(density) { 12.dp.toPx() }
    val maxHorizontalDragPx = with(density) { 52.dp.toPx() }
    val maxVerticalDragPx = with(density) { 32.dp.toPx() }

    val dragOffsetX = remember { Animatable(0f) }
    val dragOffsetY = remember { Animatable(0f) }

    fun springBackOffsets() {
        val snapSpec = spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        )
        scope.launch { dragOffsetX.animateTo(0f, snapSpec) }
        scope.launch { dragOffsetY.animateTo(0f, snapSpec) }
    }

    // Always-dark, headerless, full-screen 2D circular swipe surface with optional 1-bit turbulence:
    // - Full-bleed edge-to-edge 1-bit Bayer turbulence background behind the gesture surface
    // - Swipe left/right anywhere to cycle sounds circularly (axis-locked with rubber-band follow)
    // - Swipe up/down anywhere to cycle sleep timer durations circularly
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        AcousticTurbulenceBackground(
            selectedSound = uiState.selectedSound,
            isPlaying = uiState.isPlaying,
            isEnabled = uiState.isVisualBackgroundEnabled,
            isFadingOut = uiState.isFadingOut,
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .testTag("hush_gesture_surface")
                .pointerInput(swipeThresholdPx, axisLockSlopPx) {
                    var totalX = 0f
                    var totalY = 0f
                    var lockedAxis = DragAxis.NONE
                    detectDragGestures(
                        onDragStart = {
                            totalX = 0f
                            totalY = 0f
                            lockedAxis = DragAxis.NONE
                        },
                        onDragCancel = {
                            totalX = 0f
                            totalY = 0f
                            lockedAxis = DragAxis.NONE
                            springBackOffsets()
                        },
                        onDrag = { _, dragAmount ->
                            totalX += dragAmount.x
                            totalY += dragAmount.y
                            if (lockedAxis == DragAxis.NONE && max(abs(totalX), abs(totalY)) >= axisLockSlopPx) {
                                lockedAxis = if (abs(totalX) >= abs(totalY)) {
                                    DragAxis.HORIZONTAL
                                } else {
                                    DragAxis.VERTICAL
                                }
                            }
                            when (lockedAxis) {
                                DragAxis.HORIZONTAL -> {
                                    val damped = maxHorizontalDragPx *
                                        tanh((totalX / (maxHorizontalDragPx * 1.6f)).toDouble()).toFloat()
                                    scope.launch { dragOffsetX.snapTo(damped) }
                                }
                                DragAxis.VERTICAL -> {
                                    val damped = maxVerticalDragPx *
                                        tanh((totalY / (maxVerticalDragPx * 1.6f)).toDouble()).toFloat()
                                    scope.launch { dragOffsetY.snapTo(damped) }
                                }
                                DragAxis.NONE -> Unit
                            }
                        },
                        onDragEnd = {
                            val effectiveAxis = if (lockedAxis != DragAxis.NONE) {
                                lockedAxis
                            } else if (abs(totalX) >= abs(totalY)) {
                                DragAxis.HORIZONTAL
                            } else {
                                DragAxis.VERTICAL
                            }

                            var committed = false
                            if (effectiveAxis == DragAxis.HORIZONTAL) {
                                val sounds = SoundType.entries
                                val count = sounds.size
                                val index = sounds.indexOf(currentSound)
                                val nextIndex = when {
                                    totalX <= -swipeThresholdPx -> (index + 1) % count
                                    totalX >= swipeThresholdPx -> (index - 1 + count) % count
                                    else -> index
                                }
                                if (nextIndex != index) {
                                    committed = true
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
                                    committed = true
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnSelectTimer(timers[nextIndex])
                                }
                            }

                            if (committed) {
                                scope.launch { dragOffsetX.snapTo(0f) }
                                scope.launch { dragOffsetY.snapTo(0f) }
                            } else {
                                springBackOffsets()
                            }
                            totalX = 0f
                            totalY = 0f
                            lockedAxis = DragAxis.NONE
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
                // Centered sound carousel (stationary icon scrubbing live on drag, draggable title row below)
                SoundCarousel(
                    selectedSound = uiState.selectedSound,
                    onSelectSound = onSelectSound,
                    titleDragOffsetPx = { dragOffsetX.value },
                    titleDragFraction = {
                        if (maxHorizontalDragPx > 0f) {
                            (-dragOffsetX.value / maxHorizontalDragPx).coerceIn(-1f, 1f)
                        } else {
                            0f
                        }
                    },
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Paired beneath sound title: active timer (or countdown) + faded next below
                SleepTimerDisplay(
                    selectedTimer = uiState.selectedTimer,
                    remainingSeconds = uiState.remainingSeconds,
                    isPlaying = uiState.isPlaying,
                    isFadingOut = uiState.isFadingOut,
                    onSelectTimer = onSelectTimer,
                    modifier = Modifier.graphicsLayer {
                        translationY = dragOffsetY.value
                    },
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

            // Whisper-quiet top-right icon to toggle the 1-bit acoustic turbulence background
            AmbientVisualToggleButton(
                isEnabled = uiState.isVisualBackgroundEnabled,
                onToggle = onToggleVisualBackground,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 8.dp, end = 8.dp),
            )
        }
    }
}

@Composable
private fun AmbientVisualToggleButton(
    isEnabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val description = stringResource(
        if (isEnabled) R.string.cd_ambient_visual_hide else R.string.cd_ambient_visual_show,
    )
    val tint by animateColorAsState(
        targetValue = if (isEnabled) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
        },
        animationSpec = tween(durationMillis = 220),
        label = "ambientVisualToggleTint",
    )

    IconButton(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onToggle()
        },
        modifier = modifier
            .size(48.dp)
            .testTag("ambient_visual_toggle")
            .semantics {
                role = Role.Switch
                toggleableState = ToggleableState(isEnabled)
                contentDescription = description
            },
    ) {
        AnimatedContent(
            targetState = isEnabled,
            transitionSpec = {
                fadeIn(tween(180)) togetherWith fadeOut(tween(140))
            },
            label = "ambientVisualToggleIcon",
        ) { enabled ->
            Icon(
                painter = painterResource(
                    if (enabled) R.drawable.ic_ambient_visual_on else R.drawable.ic_ambient_visual_off,
                ),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(22.dp),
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
