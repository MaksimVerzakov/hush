package io.github.maksimverzakov.hush.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.maksimverzakov.hush.R
import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.ui.formatRemainingTime

/**
 * Borderless, background-free sleep timer display paired directly beneath [SoundCarousel].
 *
 * Uses unified digital duration labels (`∞`, `30:00`, `1:00:00`, `2:00:00`, `4:00:00`, `8:00:00`)
 * that seamlessly begin ticking down (`29:59`) when playback starts and preserve the remaining
 * countdown when paused. Shows ONLY the next circular option faded below — never above — so the
 * sound title and its duration stay directly connected as one visual unit.
 */
@Composable
fun SleepTimerDisplay(
    selectedTimer: SleepTimerOption,
    remainingSeconds: Long?,
    isPlaying: Boolean,
    onSelectTimer: (SleepTimerOption) -> Unit,
    modifier: Modifier = Modifier,
    isFadingOut: Boolean = false,
) {
    val options = SleepTimerOption.entries
    val count = options.size
    val haptic = LocalHapticFeedback.current
    val isCountingDown = isPlaying && selectedTimer != SleepTimerOption.ENDLESS && remainingSeconds != null
    val activeRemainingSeconds = if (selectedTimer != SleepTimerOption.ENDLESS) remainingSeconds else null
    val activeText = if (activeRemainingSeconds != null) {
        formatRemainingTime(activeRemainingSeconds)
    } else {
        stringResource(selectedTimer.labelRes)
    }
    val isPausedMidCountdown = !isPlaying &&
        activeRemainingSeconds != null &&
        activeRemainingSeconds < (selectedTimer.durationSeconds ?: Long.MAX_VALUE)
    val accessibilityLabel = if (isPausedMidCountdown) {
        stringResource(R.string.cd_sleep_timer_paused, activeText)
    } else {
        stringResource(R.string.cd_sleep_timer, activeText)
    }

    val activeColor by animateColorAsState(
        targetValue = when {
            isCountingDown && isFadingOut -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            isCountingDown -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(durationMillis = 300),
        label = "timerDisplayColor",
    )

    AnimatedContent(
        targetState = selectedTimer,
        transitionSpec = {
            val delta = (targetState.ordinal - initialState.ordinal + count) % count
            val upward = delta in 1..(count / 2)
            val enter = slideInVertically(
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
            ) { height -> if (upward) height / 2 else -height / 2 } + fadeIn(tween(200))
            val exit = slideOutVertically(
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
            ) { height -> if (upward) -height / 2 else height / 2 } + fadeOut(tween(180))
            (enter togetherWith exit).using(SizeTransform(clip = false))
        },
        modifier = modifier.fillMaxWidth(),
        label = "sleepTimerSlide",
    ) { timerOption ->
        val index = options.indexOf(timerOption)
        val nextOption = options[(index + 1) % count]
        val nextLabel = stringResource(nextOption.labelRes)
        val nextOptionDescription = stringResource(R.string.cd_set_sleep_timer, nextLabel)
        val currentText = if (
            timerOption == selectedTimer &&
            timerOption != SleepTimerOption.ENDLESS &&
            remainingSeconds != null
        ) {
            formatRemainingTime(remainingSeconds)
        } else {
            stringResource(timerOption.labelRes)
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Active duration or live/paused countdown readout (non-clickable to prevent accidental reset)
            Text(
                text = currentText,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontFeatureSettings = "tnum",
                ),
                color = activeColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics {
                    contentDescription = accessibilityLabel
                },
            )

            // Next option preview below ONLY (smaller, faded, >= 48dp accessible touch target)
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 72.dp, minHeight = 48.dp)
                    .semantics {
                        contentDescription = nextOptionDescription
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectTimer(nextOption)
                        },
                    )
                    .padding(top = 6.dp, start = 24.dp, end = 24.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                Text(
                    text = nextLabel,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.alpha(0.48f),
                )
            }
        }
    }
}
