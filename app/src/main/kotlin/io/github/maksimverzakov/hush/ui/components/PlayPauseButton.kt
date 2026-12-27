package io.github.maksimverzakov.hush.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.maksimverzakov.hush.R

/**
 * Tactile Material 3 primary Play/Pause button.
 *
 * Smoothly morphs from a soft circle (paused) to a rounded squircle (playing)
 * and renders a gentle, low-luminance breathing halo while audio is active.
 */
@Composable
fun PlayPauseButton(
    isPlaying: Boolean,
    soundLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val cornerRadius by animateDpAsState(
        targetValue = if (isPlaying) 28.dp else 48.dp,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "playPauseCornerRadius",
    )

    val containerColor by animateColorAsState(
        targetValue = if (isPlaying) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = tween(durationMillis = 300),
        label = "playPauseContainerColor",
    )

    val contentColor by animateColorAsState(
        targetValue = if (isPlaying) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(durationMillis = 300),
        label = "playPauseContentColor",
    )

    val actionDescription = if (isPlaying) {
        stringResource(R.string.cd_pause_sound, soundLabel)
    } else {
        stringResource(R.string.cd_play_sound, soundLabel)
    }

    Box(
        modifier = modifier.size(132.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (isPlaying) {
            val infiniteTransition = rememberInfiniteTransition(label = "breathingHalo")
            val haloScale by infiniteTransition.animateFloat(
                initialValue = 1.0f,
                targetValue = 1.24f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 4200, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "haloScale",
            )
            val haloAlpha by infiniteTransition.animateFloat(
                initialValue = 0.16f,
                targetValue = 0.04f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 4200, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "haloAlpha",
            )
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .scale(haloScale)
                    .background(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = haloAlpha),
                        shape = CircleShape,
                    ),
            )
        }

        Surface(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
            shape = RoundedCornerShape(cornerRadius),
            color = containerColor,
            contentColor = contentColor,
            tonalElevation = if (isPlaying) 0.dp else 2.dp,
            modifier = Modifier
                .size(96.dp)
                .semantics {
                    role = Role.Button
                    contentDescription = actionDescription
                },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
                )
            }
        }
    }
}
