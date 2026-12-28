package io.github.maksimverzakov.hush.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val HushDarkColorScheme = darkColorScheme(
    primary = DarkInk,
    onPrimary = DarkBackground,
    primaryContainer = DarkInkFill,
    onPrimaryContainer = DarkInk,
    secondary = DarkInk,
    onSecondary = DarkBackground,
    secondaryContainer = DarkInkFill,
    onSecondaryContainer = DarkInk,
    background = DarkBackground,
    onBackground = DarkInk,
    surface = DarkBackground,
    onSurface = DarkInk,
    onSurfaceVariant = DarkInk,
    surfaceContainerLowest = DarkBackground,
    surfaceContainerLow = DarkBackground,
    surfaceContainer = DarkInkFill,
    surfaceContainerHigh = DarkInkFill,
    surfaceContainerHighest = DarkInkFill,
    outline = DarkInk,
    outlineVariant = DarkInkFill,
)

@Composable
fun HushTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = HushDarkColorScheme,
        typography = HushTypography,
        content = content,
    )
}
