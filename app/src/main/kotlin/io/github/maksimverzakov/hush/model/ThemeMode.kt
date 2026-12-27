package io.github.maksimverzakov.hush.model

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.maksimverzakov.hush.R

/**
 * Appearance mode for Hush. Defaults to [DARK] for low-glare bedside use.
 */
enum class ThemeMode(
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val iconRes: Int,
) {
    DARK(labelRes = R.string.theme_dark, iconRes = R.drawable.ic_theme_dark),
    LIGHT(labelRes = R.string.theme_light, iconRes = R.drawable.ic_theme_light),
    SYSTEM(labelRes = R.string.theme_system, iconRes = R.drawable.ic_theme_system),
    ;

    fun next(): ThemeMode = when (this) {
        DARK -> LIGHT
        LIGHT -> SYSTEM
        SYSTEM -> DARK
    }
}
