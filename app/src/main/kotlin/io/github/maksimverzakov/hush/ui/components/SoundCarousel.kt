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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.maksimverzakov.hush.model.SoundType

/**
 * Circular horizontal sound picker centered on the screen.
 *
 * Displays the active sound with its icon dead-center, flanked by smaller, faded previous
 * and next sounds peeking from the left and right edges to afford horizontal swiping.
 * Wrapping from the last sound to the first (and vice versa) slides seamlessly in the
 * circular direction of travel.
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

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp),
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Previous sound peeking on the left (smaller, faded, tappable)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = { onSelectSound(prevSound) },
                        )
                        .padding(end = 18.dp, top = 8.dp, bottom = 8.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Text(
                        text = stringResource(prevSound.labelRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.alpha(0.36f),
                    )
                }

                // Active sound: icon + full title centered
                Row(
                    modifier = Modifier
                        .semantics(mergeDescendants = true) {
                            selected = true
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        painter = painterResource(sound.iconRes),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(sound.labelRes),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                    )
                }

                // Next sound peeking on the right (smaller, faded, tappable)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = { onSelectSound(nextSound) },
                        )
                        .padding(start = 18.dp, top = 8.dp, bottom = 8.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = stringResource(nextSound.labelRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.alpha(0.36f),
                    )
                }
            }
        }

        // Soft edge vignettes so peeking prev/next names melt smoothly into the dark canvas
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .width(44.dp)
                .fillMaxHeight()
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
                .fillMaxHeight()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, bgColor),
                    ),
                ),
        )
    }
}
