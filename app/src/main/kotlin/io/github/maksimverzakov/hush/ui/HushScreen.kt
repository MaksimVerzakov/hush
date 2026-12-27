package io.github.maksimverzakov.hush.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import io.github.maksimverzakov.hush.ui.components.SleepTimerSheet
import io.github.maksimverzakov.hush.ui.components.SoundGrid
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
        onOpenTimerSheet = viewModel::openTimerSheet,
        onDismissTimerSheet = viewModel::dismissTimerSheet,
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
    onOpenTimerSheet: () -> Unit,
    onDismissTimerSheet: () -> Unit,
    onSelectTimer: (SleepTimerOption) -> Unit,
    onCycleThemeMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedSoundLabel = stringResource(uiState.selectedSound.labelRes)
    val timerPillLabel = when {
        uiState.selectedTimer == SleepTimerOption.ENDLESS ->
            stringResource(R.string.timer_endless)
        uiState.remainingSeconds != null && uiState.isPlaying ->
            stringResource(
                R.string.timer_remaining_label,
                formatRemainingTime(uiState.remainingSeconds),
            )
        else -> stringResource(uiState.selectedTimer.labelRes)
    }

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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.height(16.dp))

                // Now Playing hero
                Text(
                    text = stringResource(
                        if (uiState.isPlaying) R.string.status_playing else R.string.status_ready,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (uiState.isPlaying) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )

                Spacer(modifier = Modifier.height(6.dp))

                AnimatedContent(
                    targetState = selectedSoundLabel,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "selectedSoundTitle",
                ) { soundName ->
                    Text(
                        text = soundName,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                PlayPauseButton(
                    isPlaying = uiState.isPlaying,
                    soundLabel = selectedSoundLabel,
                    onClick = onTogglePlayback,
                )

                Spacer(modifier = Modifier.height(14.dp))

                SleepTimerPill(
                    label = timerPillLabel,
                    isActive = uiState.selectedTimer != SleepTimerOption.ENDLESS,
                    onClick = onOpenTimerSheet,
                )

                Spacer(modifier = Modifier.height(32.dp))

                // Sound selector section
                Text(
                    text = stringResource(R.string.section_sounds),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, bottom = 12.dp),
                )

                SoundGrid(
                    selectedSound = uiState.selectedSound,
                    onSelectSound = onSelectSound,
                )

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (uiState.isTimerSheetVisible) {
        SleepTimerSheet(
            selectedTimer = uiState.selectedTimer,
            onSelectTimer = onSelectTimer,
            onDismiss = onDismissTimerSheet,
        )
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
            .padding(horizontal = 20.dp, vertical = 12.dp),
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
private fun SleepTimerPill(
    label: String,
    isActive: Boolean,
    onClick: () -> Unit,
) {
    val pillDescription = stringResource(R.string.cd_sleep_timer, label)
    val containerColor = if (isActive) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val contentColor = if (isActive) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val border = if (isActive) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    }

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        border = border,
        modifier = Modifier.semantics {
            contentDescription = pillDescription
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_timer),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFeatureSettings = "tnum",
                ),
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
            onOpenTimerSheet = {},
            onDismissTimerSheet = {},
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
                selectedSound = SoundType.RAIN,
                isPlaying = true,
                selectedTimer = SleepTimerOption.TWO_HOURS,
                remainingSeconds = 5_842L,
            ),
            onSelectSound = {},
            onTogglePlayback = {},
            onOpenTimerSheet = {},
            onDismissTimerSheet = {},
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
                selectedSound = SoundType.WHITE_NOISE,
                isPlaying = true,
                selectedTimer = SleepTimerOption.THIRTY_MINUTES,
                remainingSeconds = 1_415L,
                themeMode = ThemeMode.LIGHT,
            ),
            onSelectSound = {},
            onTogglePlayback = {},
            onOpenTimerSheet = {},
            onDismissTimerSheet = {},
            onSelectTimer = {},
            onCycleThemeMode = {},
        )
    }
}
