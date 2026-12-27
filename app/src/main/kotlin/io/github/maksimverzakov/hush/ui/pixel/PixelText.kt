package io.github.maksimverzakov.hush.ui.pixel

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import kotlin.math.ceil

/** Turns text in the bundled Jersey 10 pixel font into a [Sprite], one font pixel per grid cell. */
class PixelText(private val typeface: Typeface) {

    fun render(text: String, scale: Int = 1): Sprite {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = this@PixelText.typeface
            textSize = CELLS_PER_EM * OVERSAMPLE
            color = Color.WHITE
            hinting = Paint.HINTING_OFF
        }
        val cols = ceil(paint.measureText(text) / OVERSAMPLE).toInt() + 1
        val bitmap = createBitmap(cols * OVERSAMPLE, HEIGHT * OVERSAMPLE)
        Canvas(bitmap).drawText(text, 0f, (BASELINE * OVERSAMPLE).toFloat(), paint)

        // Reading the middle of each cell gives clean on/off pixels.
        val lit = ArrayList<Pair<Int, Int>>()
        for (y in 0 until HEIGHT) {
            for (x in 0 until cols) {
                val argb = bitmap[x * OVERSAMPLE + OVERSAMPLE / 2, y * OVERSAMPLE + OVERSAMPLE / 2]
                if (Color.alpha(argb) > 127) lit += x to (y - (BASELINE - PixelGrid.NAME_CAP_HEIGHT))
            }
        }
        bitmap.recycle()
        if (lit.isEmpty()) return Sprite(0, 0, IntArray(0), IntArray(0))

        val left = lit.minOf { it.first }
        val width = lit.maxOf { it.first } - left + 1
        val copies = scale * scale
        return Sprite(
            width = width * scale,
            height = PixelGrid.NAME_CAP_HEIGHT * scale,
            xs = IntArray(lit.size * copies) { (lit[it / copies].first - left) * scale + it % copies % scale },
            ys = IntArray(lit.size * copies) { lit[it / copies].second * scale + it % copies / scale },
        )
    }

    private companion object {
        /** Jersey 10 draws one pixel as 75 of its 1400 units per em. */
        const val CELLS_PER_EM = 1400f / 75f
        const val OVERSAMPLE = 8
        const val BASELINE = 14
        const val HEIGHT = 20
    }
}
