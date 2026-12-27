package io.github.maksimverzakov.hush.model

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.maksimverzakov.hush.R

/**
 * The eight procedurally generated sleep sounds supported in Hush, ordered logically by type:
 * colored noise (White, Pink, Brown), organic/nature (Womb, Rain), and mechanical (Fan, Car, Plane).
 * Only one sound plays at a time (no mixing).
 */
enum class SoundType(
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val iconRes: Int,
    @param:StringRes val notificationLabelRes: Int = labelRes,
) {
    WHITE_NOISE(
        labelRes = R.string.sound_white_noise,
        iconRes = R.drawable.ic_sound_white_noise,
        notificationLabelRes = R.string.notification_sound_white_noise,
    ),
    PINK_NOISE(
        labelRes = R.string.sound_pink_noise,
        iconRes = R.drawable.ic_sound_pink_noise,
        notificationLabelRes = R.string.notification_sound_pink_noise,
    ),
    BROWN_NOISE(
        labelRes = R.string.sound_brown_noise,
        iconRes = R.drawable.ic_sound_brown_noise,
        notificationLabelRes = R.string.notification_sound_brown_noise,
    ),
    WOMB(
        labelRes = R.string.sound_womb,
        iconRes = R.drawable.ic_sound_womb,
    ),
    RAIN(
        labelRes = R.string.sound_rain,
        iconRes = R.drawable.ic_sound_rain,
    ),
    FAN(
        labelRes = R.string.sound_fan,
        iconRes = R.drawable.ic_sound_fan,
    ),
    CAR(
        labelRes = R.string.sound_car,
        iconRes = R.drawable.ic_sound_car,
    ),
    PLANE(
        labelRes = R.string.sound_plane,
        iconRes = R.drawable.ic_sound_plane,
    ),
    ;

    /** Steps circularly forward or backward through the available sounds. */
    fun stepped(delta: Int): SoundType {
        val count = entries.size
        val nextIndex = Math.floorMod(ordinal + delta, count)
        return entries[nextIndex]
    }
}
