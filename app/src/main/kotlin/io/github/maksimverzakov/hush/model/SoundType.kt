package io.github.maksimverzakov.hush.model

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.maksimverzakov.hush.R

/**
 * The six procedurally generated sleep sounds supported in version 1.
 * Only one sound plays at a time (no mixing).
 */
enum class SoundType(
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val iconRes: Int,
) {
    WHITE_NOISE(
        labelRes = R.string.sound_white_noise,
        iconRes = R.drawable.ic_sound_white_noise,
    ),
    BROWN_NOISE(
        labelRes = R.string.sound_brown_noise,
        iconRes = R.drawable.ic_sound_brown_noise,
    ),
    FAN(
        labelRes = R.string.sound_fan,
        iconRes = R.drawable.ic_sound_fan,
    ),
    AIRCRAFT_CABIN(
        labelRes = R.string.sound_aircraft_cabin,
        iconRes = R.drawable.ic_sound_aircraft,
    ),
    RAIN(
        labelRes = R.string.sound_rain,
        iconRes = R.drawable.ic_sound_rain,
    ),
    WOMB(
        labelRes = R.string.sound_womb,
        iconRes = R.drawable.ic_sound_womb,
    ),
}
