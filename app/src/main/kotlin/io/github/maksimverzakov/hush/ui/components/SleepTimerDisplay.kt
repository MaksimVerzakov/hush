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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
 * that seamlessly begin ticking down (`29:59`) when playback starts. Shows ONLY the next
 * circular option faded below — never above — so the sound title and its duration stay
 * directly connected as one visual unit.
 */
@Composable
fun SleepTimerDisplay(
    selectedTimer: SleepTimerOption,
    remainingSeconds: Long?,
    isPlaying: Boolean,
    onSelectTimer: (SleepTimerOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = SleepTimerOption.entries
    val count = options.size
    val isCountingDown = isPlaying && selectedTimer != SleepTimerOption.ENDLESS && remainingSeconds != null
    val activeText = if (isPlaying && selectedTimer != SleepTimerOption.ENDLESS && remainingSeconds != null) {
        formatRemainingTime(remainingSeconds)
    } else {
        stringResource(selectedTimer.labelRes)
    }
    val accessibilityLabel = stringResource(R.string.cd_sleep_timer, activeText)

    val activeColor by animateColorAsState(
        targetValue = if (isCountingDown) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(durationMillis = 240),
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
        val currentText = if (isPlaying && timerOption != SleepTimerOption.ENDLESS && remainingSeconds != null) {
            formatRemainingTime(remainingSeconds)
        } else {
            stringResource(timerOption.labelRes)
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Active duration or live ticking countdown
            Text(
                text = currentText,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontFeatureSettings = "tnum",
                ),
                color = activeColor,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = accessibilityLabel
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = { onSelectTimer(nextOption) },
                    )
                    .padding(vertical = 4.dp),
            )

            Spacer(modifier = Modifier.height(2.dp))

            // Next option preview below ONLY (smaller, faded, tappable)
            Text(
                text = stringResource(nextOption.labelRes),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFeatureSettings = "tnum",
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .alpha(0.32f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = { onSelectTimer(nextOption) },
                    )
                    .padding(horizontal = 24.dp, vertical = 4.dp),
            )
        }
    }
}
