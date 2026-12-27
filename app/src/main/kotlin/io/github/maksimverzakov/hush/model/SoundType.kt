package io.github.maksimverzakov.hush.model

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.maksimverzakov.hush.R

/**
 * The five procedurally generated sleep sounds supported in version 1.
 * Only one sound plays at a time (no mixing).
 */
enum class SoundType(
    @param:StringRes val labelRes: Int,
    @param:StringRes val shortLabelRes: Int,
    @param:DrawableRes val iconRes: Int,
) {
    WHITE_NOISE(
        labelRes = R.string.sound_white_noise,
        shortLabelRes = R.string.sound_short_white,
        iconRes = R.drawable.ic_sound_white_noise,
    ),
    BROWN_NOISE(
        labelRes = R.string.sound_brown_noise,
        shortLabelRes = R.string.sound_short_brown,
        iconRes = R.drawable.ic_sound_brown_noise,
    ),
    FAN(
        labelRes = R.string.sound_fan,
        shortLabelRes = R.string.sound_short_fan,
        iconRes = R.drawable.ic_sound_fan,
    ),
    RAIN(
        labelRes = R.string.sound_rain,
        shortLabelRes = R.string.sound_short_rain,
        iconRes = R.drawable.ic_sound_rain,
    ),
    WOMB(
        labelRes = R.string.sound_womb,
        shortLabelRes = R.string.sound_short_womb,
        iconRes = R.drawable.ic_sound_womb,
    ),
}
