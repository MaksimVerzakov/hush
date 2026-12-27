package io.github.maksimverzakov.hush.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.maksimverzakov.hush.R
import io.github.maksimverzakov.hush.model.SoundType

/**
 * Circular sound picker centered on the screen:
 * - Active sound icon (`32dp`) stacked cleanly on top
 * - Active sound title (`headlineMedium`) dead-center below the icon, flanked by smaller,
 *   faded previous/next sound names melting into horizontal edge vignettes.
 *
 * Wraps circularly (`Womb ↔ White noise`) with smooth directional slide transitions.
 */
@Composable
fun SoundCarousel(
    selectedSound: SoundType,
    onSelectSound: (SoundType) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sounds = SoundType.entries
    val count = sounds.size
    val bgColor = MaterialTheme.colorScheme.background
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Active sound icon stacked on top, gently sliding in sync with carousel direction
        AnimatedContent(
            targetState = selectedSound,
            transitionSpec = {
                val delta = (targetState.ordinal - initialState.ordinal + count) % count
                val forward = delta in 1..(count / 2)
                val enter = slideInHorizontally(
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                ) { width -> if (forward) width / 2 else -width / 2 } + fadeIn(tween(220))
                val exit = slideOutHorizontally(
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                ) { width -> if (forward) -width / 2 else width / 2 } + fadeOut(tween(180))
                (enter togetherWith exit).using(SizeTransform(clip = false))
            },
            label = "soundIconSlide",
        ) { sound ->
            Icon(
                painter = painterResource(sound.iconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp),
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Horizontal circular title row: prev (faded) | active title | next (faded)
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = selectedSound,
                transitionSpec = {
                    val delta = (targetState.ordinal - initialState.ordinal + count) % count
                    val forward = delta in 1..(count / 2)
                    val enter = slideInHorizontally(
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                    ) { fullWidth -> if (forward) fullWidth / 3 else -fullWidth / 3 } +
                        fadeIn(animationSpec = tween(durationMillis = 220))
                    val exit = slideOutHorizontally(
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                    ) { fullWidth -> if (forward) -fullWidth / 3 else fullWidth / 3 } +
                        fadeOut(animationSpec = tween(durationMillis = 180))
                    (enter togetherWith exit).using(SizeTransform(clip = false))
                },
                modifier = Modifier.fillMaxWidth(),
                label = "soundCarouselSlide",
            ) { sound ->
                val index = sounds.indexOf(sound)
                val prevSound = sounds[(index - 1 + count) % count]
                val nextSound = sounds[(index + 1) % count]
                val prevSoundLabel = stringResource(prevSound.labelRes)
                val nextSoundLabel = stringResource(nextSound.labelRes)
                val prevSoundDescription = stringResource(R.string.cd_previous_sound, prevSoundLabel)
                val nextSoundDescription = stringResource(R.string.cd_next_sound, nextSoundLabel)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Previous sound peeking on the left (smaller, faded, >= 48dp accessible touch target)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .semantics {
                                contentDescription = prevSoundDescription
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectSound(prevSound)
                                },
                            )
                            .padding(end = 20.dp),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Text(
                            text = prevSoundLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                            modifier = Modifier.alpha(0.52f),
                        )
                    }

                    // Active sound title dead-center
                    Text(
                        text = stringResource(sound.labelRes),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.semantics {
                            selected = true
                        },
                    )

                    // Next sound peeking on the right (smaller, faded, >= 48dp accessible touch target)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .semantics {
                                contentDescription = nextSoundDescription
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectSound(nextSound)
                                },
                            )
                            .padding(start = 20.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = nextSoundLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                            modifier = Modifier.alpha(0.52f),
                        )
                    }
                }
            }

            // Soft edge vignettes so peeking prev/next names melt smoothly into the dark canvas
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(44.dp)
                    .height(48.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(bgColor, Color.Transparent),
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(44.dp)
                    .height(48.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, bgColor),
                        ),
                    ),
            )
        }
    }
}
