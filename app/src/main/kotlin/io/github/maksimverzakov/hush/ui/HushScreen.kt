package io.github.maksimverzakov.hush.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.maksimverzakov.hush.R
import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.model.ThemeMode
import io.github.maksimverzakov.hush.ui.components.PlayPauseButton
import io.github.maksimverzakov.hush.ui.components.SleepTimerWheel
import io.github.maksimverzakov.hush.ui.components.SoundSegmentedBar
import io.github.maksimverzakov.hush.ui.theme.HushTheme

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
        onCycleThemeMode = viewModel::cycleThemeMode,
        modifier = modifier,
    )
}

@Composable
fun HushScreen(
    uiState: HushUiState,
    onSelectSound: (SoundType) -> Unit,
    onTogglePlayback: () -> Unit,
    onSelectTimer: (SleepTimerOption) -> Unit,
    onCycleThemeMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedSoundLabel = stringResource(uiState.selectedSound.labelRes)
    val currentSound by rememberUpdatedState(uiState.selectedSound)
    val currentOnSelectSound by rememberUpdatedState(onSelectSound)
    val haptic = LocalHapticFeedback.current
    val swipeThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            HushTopBar(
                themeMode = uiState.themeMode,
                onCycleThemeMode = onCycleThemeMode,
            )
        },
        bottomBar = {
            BabyVolumeReminderBar()
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 520.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.height(6.dp))

                // Top: Material 3 single-choice segmented buttons for the 5 sounds
                SoundSegmentedBar(
                    selectedSound = uiState.selectedSound,
                    onSelectSound = onSelectSound,
                )

                // Middle: Active sound title + inline snap-scrolling timer wheel
                // Supports horizontal swipe left/right to switch sounds without competing with vertical timer scroll
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1.1f)
                        .testTag("sound_swipe_area")
                        .pointerInput(swipeThresholdPx) {
                            var totalDrag = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { totalDrag = 0f },
                                onDragCancel = { totalDrag = 0f },
                                onHorizontalDrag = { _, dragAmount ->
                                    totalDrag += dragAmount
                                },
                                onDragEnd = {
                                    val sounds = SoundType.entries
                                    val index = sounds.indexOf(currentSound)
                                    val nextIndex = when {
                                        totalDrag <= -swipeThresholdPx && index < sounds.lastIndex -> index + 1
                                        totalDrag >= swipeThresholdPx && index > 0 -> index - 1
                                        else -> index
                                    }
                                    if (nextIndex != index) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        currentOnSelectSound(sounds[nextIndex])
                                    }
                                    totalDrag = 0f
                                },
                            )
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    AnimatedContent(
                        targetState = uiState.selectedSound,
                        transitionSpec = {
                            val forward = targetState.ordinal > initialState.ordinal
                            val enter = slideInHorizontally { width -> if (forward) width / 4 else -width / 4 } + fadeIn()
                            val exit = slideOutHorizontally { width -> if (forward) -width / 4 else width / 4 } + fadeOut()
                            enter togetherWith exit
                        },
                        label = "selectedSoundTitle",
                    ) { sound ->
                        Text(
                            text = stringResource(sound.labelRes),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    Spacer(modifier = Modifier.height(28.dp))

                    SleepTimerWheel(
                        selectedTimer = uiState.selectedTimer,
                        remainingSeconds = uiState.remainingSeconds,
                        isPlaying = uiState.isPlaying,
                        isFadingOut = uiState.isFadingOut,
                        onSelectTimer = onSelectTimer,
                    )
                }

                // Bottom half: Primary Play/Pause button in the one-handed thumb zone
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.85f),
                    contentAlignment = Alignment.Center,
                ) {
                    PlayPauseButton(
                        isPlaying = uiState.isPlaying,
                        soundLabel = selectedSoundLabel,
                        onClick = onTogglePlayback,
                    )
                }
            }
        }
    }
}

@Composable
private fun HushTopBar(
    themeMode: ThemeMode,
    onCycleThemeMode: () -> Unit,
) {
    val themeLabel = stringResource(themeMode.labelRes)
    val themeButtonDescription = stringResource(R.string.cd_switch_theme, themeLabel)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )

        IconButton(
            onClick = onCycleThemeMode,
            modifier = Modifier.semantics {
                contentDescription = themeButtonDescription
            },
        ) {
            Icon(
                painter = painterResource(themeMode.iconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun BabyVolumeReminderBar() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_volume_low),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
            modifier = Modifier.size(15.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = stringResource(R.string.baby_volume_reminder),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
        )
    }
}

@Preview(name = "Dark - Paused", showSystemUi = true)
@Composable
private fun HushScreenDarkPausedPreview() {
    HushTheme(themeMode = ThemeMode.DARK) {
        HushScreen(
            uiState = HushUiState(
                selectedSound = SoundType.BROWN_NOISE,
                isPlaying = false,
                selectedTimer = SleepTimerOption.ENDLESS,
            ),
            onSelectSound = {},
            onTogglePlayback = {},
            onSelectTimer = {},
            onCycleThemeMode = {},
        )
    }
}

@Preview(name = "Dark - Playing with Timer", showSystemUi = true)
@Composable
private fun HushScreenDarkPlayingPreview() {
    HushTheme(themeMode = ThemeMode.DARK) {
        HushScreen(
            uiState = HushUiState(
                selectedSound = SoundType.WOMB,
                isPlaying = true,
                selectedTimer = SleepTimerOption.TWO_HOURS,
                remainingSeconds = 5_842L,
            ),
            onSelectSound = {},
            onTogglePlayback = {},
            onSelectTimer = {},
            onCycleThemeMode = {},
        )
    }
}

@Preview(name = "Light - Playing", showSystemUi = true)
@Composable
private fun HushScreenLightPreview() {
    HushTheme(themeMode = ThemeMode.LIGHT) {
        HushScreen(
            uiState = HushUiState(
                selectedSound = SoundType.RAIN,
                isPlaying = true,
                selectedTimer = SleepTimerOption.THIRTY_MINUTES,
                remainingSeconds = 1_415L,
                themeMode = ThemeMode.LIGHT,
            ),
            onSelectSound = {},
            onTogglePlayback = {},
            onSelectTimer = {},
            onCycleThemeMode = {},
        )
    }
}
