package io.github.maksimverzakov.hush.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.maksimverzakov.hush.R
import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.ui.formatRemainingTime
import kotlin.math.abs
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/**
 * Inline Material 3 vertical snap-scrolling timer wheel for choosing the sleep timer
 * (`Endless`, `30 min`, `1 hour`, `2 hours`, `4 hours`, `8 hours`), paired with a quiet
 * countdown / fade-out status line underneath.
 */
@Composable
fun SleepTimerWheel(
    selectedTimer: SleepTimerOption,
    remainingSeconds: Long?,
    isPlaying: Boolean,
    isFadingOut: Boolean,
    onSelectTimer: (SleepTimerOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = SleepTimerOption.entries
    val selectedIndex = options.indexOf(selectedTimer).coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex)
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)
    val scope = rememberCoroutineScope()

    val itemHeight = 52.dp
    val wheelHeight = itemHeight * 3

    // Keep wheel synchronized when selectedTimer changes externally
    LaunchedEffect(selectedIndex) {
        if (!listState.isScrollInProgress && centeredIndexOf(listState) != selectedIndex) {
            listState.animateScrollToItem(selectedIndex)
        }
    }

    // Commit whichever timer option settles in the center after scrolling/flinging
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .filter { inProgress -> !inProgress }
            .collect {
                val settled = centeredIndexOf(listState).coerceIn(0, options.lastIndex)
                val option = options[settled]
                if (option != selectedTimer) {
                    onSelectTimer(option)
                }
            }
    }

    val centeredIndex by remember {
        derivedStateOf { centeredIndexOf(listState).coerceIn(0, options.lastIndex) }
    }

    val isTimedActive = selectedTimer != SleepTimerOption.ENDLESS
    val highlightContainer by animateColorAsState(
        targetValue = if (isTimedActive) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = tween(durationMillis = 220),
        label = "timerWheelHighlightContainer",
    )
    val highlightBorderColor by animateColorAsState(
        targetValue = if (isTimedActive) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        },
        animationSpec = tween(durationMillis = 220),
        label = "timerWheelHighlightBorder",
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.timer_title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 260.dp)
                .height(wheelHeight),
            contentAlignment = Alignment.Center,
        ) {
            // Centered tonal selection band
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = highlightContainer,
                border = BorderStroke(1.dp, highlightBorderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight),
            ) {}

            LazyColumn(
                state = listState,
                flingBehavior = flingBehavior,
                contentPadding = PaddingValues(vertical = itemHeight),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(
                    items = options,
                    key = { _, option -> option.name },
                ) { index, option ->
                    val isCentered = index == centeredIndex
                    val isSelected = option == selectedTimer
                    val distance = abs(index - centeredIndex)
                    val itemAlpha = when (distance) {
                        0 -> 1f
                        1 -> 0.42f
                        else -> 0.22f
                    }
                    val textColor = when {
                        isCentered && isTimedActive -> MaterialTheme.colorScheme.onPrimaryContainer
                        isCentered -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(itemHeight)
                            .semantics {
                                selected = isSelected
                            }
                            .clickable(
                                role = Role.RadioButton,
                                onClick = {
                                    onSelectTimer(option)
                                    scope.launch { listState.animateScrollToItem(index) }
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(option.labelRes),
                            style = if (isCentered) {
                                MaterialTheme.typography.titleLarge
                            } else {
                                MaterialTheme.typography.titleMedium
                            },
                            color = textColor,
                            modifier = Modifier.alpha(itemAlpha),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Live countdown or calm fade-out note
        val subtitleText = when {
            isFadingOut && remainingSeconds != null ->
                stringResource(R.string.notification_fading_out, formatRemainingTime(remainingSeconds))
            isPlaying && isTimedActive && remainingSeconds != null ->
                stringResource(R.string.timer_remaining_label, formatRemainingTime(remainingSeconds))
            isTimedActive ->
                stringResource(R.string.timer_fade_note)
            else ->
                stringResource(R.string.timer_endless_note)
        }

        Text(
            text = subtitleText,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFeatureSettings = "tnum",
            ),
            color = if (isPlaying && isTimedActive) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

private fun centeredIndexOf(listState: LazyListState): Int {
    val layoutInfo = listState.layoutInfo
    val visible = layoutInfo.visibleItemsInfo
    if (visible.isEmpty()) return listState.firstVisibleItemIndex
    val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
    return visible.minByOrNull { item ->
        abs((item.offset + item.size / 2) - viewportCenter)
    }?.index ?: listState.firstVisibleItemIndex
}
