package io.github.maksimverzakov.hush.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
 * Smoothly morphs from a soft circle (paused, `surfaceContainerHigh`) to a low-glare rounded
 * squircle (playing, `primaryContainer` with subtle moonlit border) and renders a feathered
 * radial breathing glow while audio is active (softened further during the 60s fade-out).
 */
@Composable
fun PlayPauseButton(
    isPlaying: Boolean,
    soundLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isFadingOut: Boolean = false,
) {
    val haptic = LocalHapticFeedback.current
    val cornerRadius by animateDpAsState(
        targetValue = if (isPlaying) 28.dp else 48.dp,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "playPauseCornerRadius",
    )

    val containerColor by animateColorAsState(
        targetValue = if (isPlaying) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = tween(durationMillis = 300),
        label = "playPauseContainerColor",
    )

    val contentColor by animateColorAsState(
        targetValue = if (isPlaying) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(durationMillis = 300),
        label = "playPauseContentColor",
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            isPlaying && isFadingOut -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
            isPlaying -> MaterialTheme.colorScheme.primary.copy(alpha = 0.36f)
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = 320),
        label = "playPauseBorderColor",
    )

    val fadeMultiplier by animateFloatAsState(
        targetValue = if (isFadingOut) 0.45f else 1f,
        animationSpec = tween(durationMillis = 600),
        label = "playPauseFadeMultiplier",
    )

    val actionDescription = if (isPlaying) {
        stringResource(R.string.cd_pause_sound, soundLabel)
    } else {
        stringResource(R.string.cd_play_sound, soundLabel)
    }

    Box(
        modifier = modifier.size(144.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (isPlaying) {
            val infiniteTransition = rememberInfiniteTransition(label = "breathingHalo")
            val haloScale by infiniteTransition.animateFloat(
                initialValue = 0.94f,
                targetValue = 1.06f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 4200, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "haloScale",
            )
            val haloAlpha by infiniteTransition.animateFloat(
                initialValue = 0.24f,
                targetValue = 0.08f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 4200, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "haloAlpha",
            )
            val effectiveAlpha = haloAlpha * fadeMultiplier
            val primaryColor = MaterialTheme.colorScheme.primary
            Box(
                modifier = Modifier
                    .size(144.dp)
                    .scale(haloScale)
                    .background(
                        brush = Brush.radialGradient(
                            0.0f to primaryColor.copy(alpha = effectiveAlpha),
                            0.55f to primaryColor.copy(alpha = effectiveAlpha * 0.45f),
                            1.0f to Color.Transparent,
                        ),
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
            border = if (isPlaying) BorderStroke(1.dp, borderColor) else null,
            tonalElevation = if (isPlaying) 0.dp else 2.dp,
            modifier = Modifier
                .size(96.dp)
                .semantics {
                    role = Role.Button
                    contentDescription = actionDescription
                },
        ) {
            Box(contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = isPlaying,
                    transitionSpec = {
                        (fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.86f)) togetherWith
                            (fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.86f))
                    },
                    label = "playPauseGlyphMorph",
                ) { playing ->
                    Icon(
                        painter = painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                    )
                }
            }
        }
    }
}
