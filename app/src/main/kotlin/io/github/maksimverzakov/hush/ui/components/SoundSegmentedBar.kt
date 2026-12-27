package io.github.maksimverzakov.hush.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.maksimverzakov.hush.model.SoundType

/**
 * Top Material 3 icon-only single-choice segmented button bar for switching between the 5 sleep sounds.
 * The full active sound name is displayed prominently below, avoiding text redundancy.
 */
@Composable
fun SoundSegmentedBar(
    selectedSound: SoundType,
    onSelectSound: (SoundType) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sounds = SoundType.entries

    SingleChoiceSegmentedButtonRow(
        modifier = modifier.fillMaxWidth(),
    ) {
        sounds.forEachIndexed { index, sound ->
            val isSelected = sound == selectedSound
            val fullLabel = stringResource(sound.labelRes)

            SegmentedButton(
                selected = isSelected,
                onClick = { onSelectSound(sound) },
                shape = SegmentedButtonDefaults.itemShape(
                    index = index,
                    count = sounds.size,
                ),
                icon = {},
                contentPadding = PaddingValues(0.dp),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    activeContentColor = MaterialTheme.colorScheme.primary,
                    activeBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                    inactiveContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    inactiveBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                ),
                modifier = Modifier
                    .height(52.dp)
                    .semantics {
                        contentDescription = fullLabel
                    },
                label = {
                    Icon(
                        painter = painterResource(sound.iconRes),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                },
            )
        }
    }
}
