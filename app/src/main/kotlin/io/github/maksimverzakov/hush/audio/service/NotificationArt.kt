package io.github.maksimverzakov.hush.audio.service

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.ui.pixel.FieldSpace
import io.github.maksimverzakov.hush.ui.pixel.PixelArt
import io.github.maksimverzakov.hush.ui.pixel.PixelField
import io.github.maksimverzakov.hush.ui.theme.DarkBackground
import io.github.maksimverzakov.hush.ui.theme.DarkInk

/**
 * The picture on the system media player. The player takes its colors from it too, so this is what
 * turns the card into night canvas and moonlit ink.
 *
 * From Android 13 the picture fills the whole card, so it is one still frame of the app's own
 * background. It seems to come from the play button and falls apart towards the text. It is drawn in
 * full ink because the player lays a dark veil over it. Older versions show a small square, which
 * holds the sound's icon instead.
 */
internal class NotificationArt(private val fillsCard: Boolean = Build.VERSION.SDK_INT >= 33) {
    private var last: Pair<SoundType, Bitmap>? = null

    fun of(sound: SoundType): Bitmap {
        last?.let { (drawn, bitmap) -> if (drawn == sound) return bitmap }
        return (if (fillsCard) field(sound) else icon(sound)).also { last = sound to it }
    }

    private fun field(sound: SoundType): Bitmap {
        val cells = ByteArray(CARD_CELLS * CARD_CELLS)
        val moment = ByteArray(CARD_CELLS * CARD_CELLS)
        // The card shows the middle band of the square, with the play button near its right end.
        val space = FieldSpace(CARD_CELLS, CARD_CELLS, CARD_CELLS * 86 / 100, CARD_CELLS / 2, PLAY_RADIUS)
        // One moment of rain is only a few drops on an area this small, so several fall together.
        repeat(if (sound == SoundType.RAIN) 6 else 1) { i ->
            PixelField.fill(sound, moment, space, STILL_SECONDS + i * 1.7)
            for (c in cells.indices) if (moment[c].toInt() == 1) cells[c] = 1
        }
        return paint(CARD_CELLS, CARD_CELL_PX, DarkInk.toArgb()) { x, y ->
            val kept = (x / CARD_CELLS.toFloat() - TEXT_END) / 0.4f
            cells[y * CARD_CELLS + x].toInt() == 1 && PixelField.hash(x, y, 15) < kept
        }
    }

    private fun icon(sound: SoundType): Bitmap {
        val sprite = PixelArt.icon(sound)
        val lit = sprite.xs.indices.map { sprite.xs[it] to sprite.ys[it] }.toSet()
        val edge = (ICON_CELLS - sprite.width) / 2
        return paint(ICON_CELLS, ICON_CELL_PX, DarkInk.toArgb()) { x, y -> (x - edge to y - edge) in lit }
    }

    private inline fun paint(size: Int, cell: Int, ink: Int, isLit: (x: Int, y: Int) -> Boolean): Bitmap {
        val side = size * cell
        val pixels = IntArray(side * side) { DarkBackground.toArgb() }
        for (y in 0 until size) for (x in 0 until size) {
            if (!isLit(x, y)) continue
            for (row in y * cell until (y + 1) * cell) pixels.fill(ink, row * side + x * cell, row * side + (x + 1) * cell)
        }
        return createBitmap(side, side).apply { setPixels(pixels, 0, side, 0, 0, side, side) }
    }

    private companion object {
        const val CARD_CELLS = 112
        const val CARD_CELL_PX = 6
        const val ICON_CELLS = 36
        const val ICON_CELL_PX = 12
        const val PLAY_RADIUS = 11

        /** The share of the width that stays empty for the text. */
        const val TEXT_END = 0.35f
        const val STILL_SECONDS = 40.0
    }
}
