package io.github.maksimverzakov.hush.audio.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.ui.theme.DarkBackground
import io.github.maksimverzakov.hush.ui.theme.DarkPrimary
import io.github.maksimverzakov.hush.ui.theme.DarkPrimaryContainer
import io.github.maksimverzakov.hush.ui.theme.DarkSurfaceContainer
import java.util.EnumMap

/**
 * Renders and caches dark-bedside artwork bitmaps for [SoundType] media notifications.
 *
 * Uses Hush's midnight-slate palette tokens so Android 13+ SystemUI palette extraction stays
 * calm and low-glare, while displaying each sound's crisp vector icon centered within the
 * safe zone for both square thumbnails (API 26–32) and landscape media cards (API 33+).
 */
internal class NotificationArtworkRenderer(
    private val context: Context,
) {
    private val cache = EnumMap<SoundType, Bitmap>(SoundType::class.java)

    fun getArtwork(sound: SoundType): Bitmap {
        cache[sound]?.takeUnless { it.isRecycled }?.let { return it }
        val bitmap = renderArtwork(sound)
        cache[sound] = bitmap
        return bitmap
    }

    fun clear() {
        cache.values.forEach { bitmap ->
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
        cache.clear()
    }

    private fun renderArtwork(sound: SoundType): Bitmap {
        val bitmap = createBitmap(ARTWORK_SIZE_PX, ARTWORK_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val center = ARTWORK_SIZE_PX / 2f

        val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                center,
                center,
                ARTWORK_SIZE_PX * 0.62f,
                intArrayOf(
                    DarkPrimaryContainer.toArgb(),
                    DarkSurfaceContainer.toArgb(),
                    DarkBackground.toArgb(),
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, ARTWORK_SIZE_PX.toFloat(), ARTWORK_SIZE_PX.toFloat(), backgroundPaint)

        val drawable = ContextCompat.getDrawable(context, sound.iconRes)?.mutate()
        if (drawable != null) {
            drawable.setTint(DarkPrimary.toArgb())
            val iconSize = (ARTWORK_SIZE_PX * ICON_SIZE_RATIO).toInt()
            val offset = (ARTWORK_SIZE_PX - iconSize) / 2
            drawable.setBounds(offset, offset, offset + iconSize, offset + iconSize)
            drawable.draw(canvas)
        }
        return bitmap
    }

    private companion object {
        const val ARTWORK_SIZE_PX = 320
        const val ICON_SIZE_RATIO = 0.36f
    }
}
