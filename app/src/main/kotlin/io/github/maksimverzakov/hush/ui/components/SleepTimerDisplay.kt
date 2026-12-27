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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
 * Borderless, background-free sleep timer display paired directly beneath the active sound title
 * so the two lines read as a single calm sentence (e.g. "Brown noise / 30 minutes").
 *
 * When playback starts with a timed option, the same line becomes the live tabular countdown
 * (e.g. "29:59"). Swiping up/down anywhere on the screen or tapping this text changes duration
 * with a vertical slide transition.
 */
@Composable
fun SleepTimerDisplay(
    selectedTimer: SleepTimerOption,
    remainingSeconds: Long?,
    isPlaying: Boolean,
    onSelectTimer: (SleepTimerOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isCountingDown = isPlaying && selectedTimer != SleepTimerOption.ENDLESS && remainingSeconds != null
    val displayText = if (isPlaying && selectedTimer != SleepTimerOption.ENDLESS && remainingSeconds != null) {
        formatRemainingTime(remainingSeconds)
    } else {
        stringResource(selectedTimer.labelRes)
    }
    val accessibilityLabel = stringResource(R.string.cd_sleep_timer, displayText)

    val textColor by animateColorAsState(
        targetValue = if (isCountingDown) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(durationMillis = 240),
        label = "timerDisplayColor",
    )

    val options = SleepTimerOption.entries
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = accessibilityLabel
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    val nextIndex = (options.indexOf(selectedTimer) + 1) % options.size
                    onSelectTimer(options[nextIndex])
                },
            )
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = selectedTimer,
            transitionSpec = {
                val upward = targetState.ordinal > initialState.ordinal
                val enter = slideInVertically(
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                ) { height -> if (upward) height else -height } + fadeIn(tween(200))
                val exit = slideOutVertically(
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                ) { height -> if (upward) -height else height } + fadeOut(tween(180))
                (enter togetherWith exit).using(SizeTransform(clip = false))
            },
            label = "sleepTimerSlide",
        ) { timerOption ->
            val text = if (isPlaying && timerOption != SleepTimerOption.ENDLESS && remainingSeconds != null) {
                formatRemainingTime(remainingSeconds)
            } else {
                stringResource(timerOption.labelRes)
            }
            Text(
                text = text,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontFeatureSettings = "tnum",
                ),
                color = textColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
