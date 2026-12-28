package io.github.maksimverzakov.hush.ui.pixel

import io.github.maksimverzakov.hush.model.SoundType
import kotlin.math.hypot

/** One finished background frame. [second] is present only while two sounds are on screen. */
class FieldFrame(val first: Int, val second: Int?, val cells: ByteArray, val secondCells: ByteArray)

/**
 * Puts the background and controls together as one picture of [PixelGrid.cols] x [PixelGrid.rows]
 * ARGB cells. Pure Kotlin, so it can be tested without a screen.
 */
class PixelScene(val grid: PixelGrid) {
    val argb = IntArray(grid.cols * grid.rows)

    fun clear() = argb.fill(0)

    /**
     * Draws the background. During a swipe each cell changes from the first sound to the second on its
     * own, sweeping in from the right. [density] 0..1 removes cells to calm the picture down, so ink is
     * never dimmed.
     */
    fun drawField(frame: FieldFrame, firstIndex: Int, progress: Float, density: Float, ink: Int) {
        if (density <= 0f) return
        // A frame for other sounds can still be here for a moment after a very fast swipe.
        val first = frame.cellsFor(firstIndex)
        val second = if (progress > 0f) frame.cellsFor((firstIndex + 1) % SOUND_COUNT) else null
        val edge = progress * 1.5f - 0.25f
        val cols = grid.cols
        val rows = grid.rows
        for (y in 0 until rows) {
            for (x in 0 until cols) {
                val i = y * cols + x
                val swapped = progress > 0f &&
                    edge > (1f - x / cols.toFloat()) * 0.9f + (PixelField.hash(x, y, 3) - 0.5f) * 0.35f + 0.05f
                val cells = (if (swapped) second else first) ?: continue
                if (cells[i].toInt() == 0) continue
                if (density < 1f && PixelField.hash(x, y, 12) >= density) continue
                argb[i] = ink
            }
        }
    }

    private fun FieldFrame.cellsFor(index: Int): ByteArray? = when (index) {
        first -> cells
        second -> secondCells
        else -> null
    }

    /**
     * Draws a sprite with its top-left corner at ([left], [top]) and keeps the background off its edges.
     * A [density] below 1 leaves cells out, so the sprite falls apart instead of fading.
     */
    fun drawSprite(sprite: Sprite, left: Int, top: Int, color: Int, scale: Int = 1, density: Float = 1f) {
        for (i in 0 until sprite.size) {
            clearAround(left + sprite.xs[i] * scale, top + sprite.ys[i] * scale)
        }
        for (i in 0 until sprite.size) {
            if (density < 1f && PixelField.hash(sprite.xs[i], sprite.ys[i], 13) >= density) continue
            for (j in 0 until scale) for (k in 0 until scale) {
                plot(left + sprite.xs[i] * scale + k, top + sprite.ys[i] * scale + j, color)
            }
        }
    }

    fun drawCentered(sprite: Sprite, area: CellRect, color: Int, scale: Int = 1, density: Float = 1f) = drawSprite(
        sprite = sprite,
        left = area.centerX - sprite.width * scale / 2,
        top = area.centerY - sprite.height * scale / 2,
        color = color,
        scale = scale,
        density = density,
    )

    /**
     * Hides the background inside the closed outlines of an icon, so it looks solid. On the way to
     * [next] the cells change over one by one, like everything else.
     */
    fun clearInside(sprite: Sprite, next: Sprite, progress: Float, area: CellRect) {
        fun clear(shape: Sprite, isShown: (Float) -> Boolean) {
            val left = area.centerX - shape.width / 2
            for (cell in shape.inside) {
                val x = cell % shape.width
                val y = cell / shape.width
                if (isShown(PixelField.hash(x, y, 14))) plot(left + x, area.top + y, 0)
            }
        }
        clear(sprite) { it >= progress }
        if (progress > 0f) clear(next) { it < progress }
    }

    fun drawMorph(
        morph: PixelMorph,
        progress: Float,
        left: Int,
        top: Int,
        color: Int,
        clearEdges: Boolean = true,
    ) {
        if (clearEdges) morph.forEachCell(progress) { x, y -> clearAround(left + x, top + y) }
        morph.forEachCell(progress) { x, y -> plot(left + x, top + y, color) }
    }

    fun drawDisc(area: CellRect, radius: Int, color: Int) {
        val clear = area.width / 2 + MARGIN
        for (y in -clear until clear) for (x in -clear until clear) {
            if (hypot(x + 0.5f, y + 0.5f) < clear) plot(area.centerX + x, area.centerY + y, 0)
        }
        for (y in -radius until radius) for (x in -radius until radius) {
            if (hypot(x + 0.5f, y + 0.5f) < radius) plot(area.centerX + x, area.centerY + y, color)
        }
    }

    private fun clearAround(x: Int, y: Int) {
        for (j in -MARGIN..MARGIN) for (i in -MARGIN..MARGIN) plot(x + i, y + j, 0)
    }

    private fun plot(x: Int, y: Int, color: Int) {
        if (x in 0 until grid.cols && y in 0 until grid.rows) argb[y * grid.cols + x] = color
    }

    private companion object {
        val SOUND_COUNT = SoundType.entries.size
        const val MARGIN = 2
    }
}
