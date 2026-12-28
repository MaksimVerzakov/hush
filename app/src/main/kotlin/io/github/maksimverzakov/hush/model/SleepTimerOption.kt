package io.github.maksimverzakov.hush.model

import androidx.annotation.StringRes
import io.github.maksimverzakov.hush.R

/**
 * Sleep timer options from the v1 spec.
 * When [durationSeconds] is null, playback continues endlessly until stopped.
 */
enum class SleepTimerOption(
    val durationSeconds: Long?,
    @param:StringRes val labelRes: Int,
    @param:StringRes val notificationLabelRes: Int,
) {
    ENDLESS(
        durationSeconds = null,
        labelRes = R.string.timer_endless,
        notificationLabelRes = R.string.notification_timer_endless,
    ),
    THIRTY_MINUTES(
        durationSeconds = 30L * 60L,
        labelRes = R.string.timer_30m,
        notificationLabelRes = R.string.notification_timer_30m,
    ),
    ONE_HOUR(
        durationSeconds = 60L * 60L,
        labelRes = R.string.timer_1h,
        notificationLabelRes = R.string.notification_timer_1h,
    ),
    TWO_HOURS(
        durationSeconds = 2L * 60L * 60L,
        labelRes = R.string.timer_2h,
        notificationLabelRes = R.string.notification_timer_2h,
    ),
    FOUR_HOURS(
        durationSeconds = 4L * 60L * 60L,
        labelRes = R.string.timer_4h,
        notificationLabelRes = R.string.notification_timer_4h,
    ),
    EIGHT_HOURS(
        durationSeconds = 8L * 60L * 60L,
        labelRes = R.string.timer_8h,
        notificationLabelRes = R.string.notification_timer_8h,
    ),
    ;

    companion object {
        /** The first launch starts here, so the next time below it shows that the list scrolls. */
        val DEFAULT = THIRTY_MINUTES

        const val FADE_OUT_DURATION_SECONDS: Long = 60L
    }
}
