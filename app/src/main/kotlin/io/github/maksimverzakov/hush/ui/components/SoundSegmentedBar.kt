package io.github.maksimverzakov.hush.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.maksimverzakov.hush.model.SoundType

/**
 * Top Material 3 single-choice segmented button bar for switching between the 5 sleep sounds.
 * Enforces single selection (no mixing in version 1).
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
            val shortLabel = stringResource(sound.shortLabelRes)

            SegmentedButton(
                selected = isSelected,
                onClick = { onSelectSound(sound) },
                shape = SegmentedButtonDefaults.itemShape(
                    index = index,
                    count = sounds.size,
                ),
                icon = {},
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    activeBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                    inactiveContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    inactiveBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                ),
                modifier = Modifier
                    .height(60.dp)
                    .semantics {
                        contentDescription = fullLabel
                    },
                label = {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            painter = painterResource(sound.iconRes),
                            contentDescription = null,
                            tint = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = shortLabel,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                        )
                    }
                },
            )
        }
    }
}
