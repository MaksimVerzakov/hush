package io.github.maksimverzakov.hush.model

import androidx.annotation.StringRes
import io.github.maksimverzakov.hush.R

/**
 * The ten procedurally generated sleep sounds supported in Hush, ordered logically by type:
 * colored noise (White, Pink, Brown), organic/nature (Womb, Rain, Ocean), and mechanical (Fan, Car, Train, Plane).
 * Only one sound plays at a time (no mixing).
 */
enum class SoundType(
    @param:StringRes val labelRes: Int,
    @param:StringRes val notificationLabelRes: Int = labelRes,
) {
    WHITE_NOISE(
        labelRes = R.string.sound_white_noise,
        notificationLabelRes = R.string.notification_sound_white_noise,
    ),
    PINK_NOISE(
        labelRes = R.string.sound_pink_noise,
        notificationLabelRes = R.string.notification_sound_pink_noise,
    ),
    BROWN_NOISE(
        labelRes = R.string.sound_brown_noise,
        notificationLabelRes = R.string.notification_sound_brown_noise,
    ),
    WOMB(
        labelRes = R.string.sound_womb,
    ),
    RAIN(
        labelRes = R.string.sound_rain,
    ),
    OCEAN(
        labelRes = R.string.sound_ocean,
    ),
    FAN(
        labelRes = R.string.sound_fan,
    ),
    CAR(
        labelRes = R.string.sound_car,
    ),
    TRAIN(
        labelRes = R.string.sound_train,
    ),
    PLANE(
        labelRes = R.string.sound_plane,
    ),
    ;

    /** Steps circularly forward or backward through the available sounds. */
    fun stepped(delta: Int): SoundType {
        val count = entries.size
        val nextIndex = Math.floorMod(ordinal + delta, count)
        return entries[nextIndex]
    }
}
