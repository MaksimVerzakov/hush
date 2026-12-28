package io.github.maksimverzakov.hush.ui.pixel

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Integer rectangle measured in grid cells. */
data class CellRect(val left: Int, val top: Int, val width: Int, val height: Int) {
    val centerX: Int get() = left + width / 2
    val centerY: Int get() = top + height / 2
}

/**
 * The single pixel grid shared by the background, icon, text and buttons, plus where each of them
 * sits on it. A cell is always a whole number of screen pixels, so every cell is the same size.
 */
data class PixelGrid(
    val cellPx: Int,
    val cols: Int,
    val rows: Int,
    /** Whole-number enlargement of text for people who use a large system font. */
    val textScale: Int,
    /** The square around the main circle, which holds the icon, name and timer. It is not drawn: Womb and Fan start from it. */
    val main: CellRect,
    val icon: CellRect,
    val name: CellRect,
    val timer: CellRect,
    val timerPreview: CellRect,
    val previous: CellRect,
    val next: CellRect,
    val button: CellRect,
    val visualToggle: CellRect,
    val info: CellRect,
) {
    companion object {
        const val ICON_SIZE = 24
        const val NAME_CAP_HEIGHT = 10
        const val DIGIT_HEIGHT = 5
        const val BUTTON_SIZE = 28

        /** Space between the two circles, so the background shows between them. */
        const val CIRCLE_GAP = 8
        /** From the middle of the name to the middle of an arrow. The widest name reaches 21 cells. */
        const val ARROW_DISTANCE = 28
        /** Keeps the corner buttons away from rounded screen corners and the back gesture. */
        private const val CORNER_GAP = 6
        private const val CELL_DP = 3.5f
        private const val MAX_CELLS_ON_SHORT_SIDE = 130f
        private const val LARGE_TEXT_FONT_SCALE = 1.5f
        private const val MIN_TOUCH_DP = 48f

        /** Lays out the screen. Insets and sizes are in screen pixels. */
        fun create(
            widthPx: Int,
            heightPx: Int,
            density: Float,
            fontScale: Float,
            insetLeftPx: Int = 0,
            insetTopPx: Int = 0,
            insetRightPx: Int = 0,
            insetBottomPx: Int = 0,
        ): PixelGrid {
            val cell = max(CELL_DP * density, min(widthPx, heightPx) / MAX_CELLS_ON_SHORT_SIDE)
                .roundToInt()
                .coerceAtLeast(1)
            val cols = ceil(widthPx / cell.toFloat()).toInt().coerceAtLeast(1)
            val rows = ceil(heightPx / cell.toFloat()).toInt().coerceAtLeast(1)
            val touch = ceil(MIN_TOUCH_DP * density / cell).toInt()

            val left = ceil(insetLeftPx / cell.toFloat()).toInt()
            val top = ceil(insetTopPx / cell.toFloat()).toInt()
            val right = cols - ceil(insetRightPx / cell.toFloat()).toInt()
            val bottom = rows - ceil(insetBottomPx / cell.toFloat()).toInt()

            val s = if (fontScale >= LARGE_TEXT_FONT_SCALE) 2 else 1
            val textBlock = ICON_SIZE + 5 + NAME_CAP_HEIGHT * s + 7 + DIGIT_HEIGHT * s + 7 + DIGIT_HEIGHT * s
            val radius = if (s == 1) 38 else 47
            val stacked = radius * 2 + CIRCLE_GAP + BUTTON_SIZE
            // Short windows (landscape phones) put the button beside the main circle instead of below it.
            val sideBySide = bottom - top < stacked
            val centerX = if (sideBySide) left + (right - left) * 2 / 5 else (left + right) / 2
            val mainTop = if (sideBySide) {
                (top + bottom) / 2 - radius
            } else {
                // The main circle sits in the middle of the screen, or higher if the button needs the room.
                min(rows / 2 - radius, bottom - stacked).coerceAtLeast(top)
            }
            val main = CellRect(centerX - radius, mainTop, radius * 2, radius * 2)
            val start = main.centerY - textBlock / 2

            val icon = CellRect(centerX - ICON_SIZE / 2, start, ICON_SIZE, ICON_SIZE)
            val nameTop = start + ICON_SIZE + 5
            val name = CellRect(centerX - 30, nameTop, 60, NAME_CAP_HEIGHT * s)
            val timerTop = nameTop + NAME_CAP_HEIGHT * s + 7
            val timer = CellRect(centerX - 30, timerTop, 60, DIGIT_HEIGHT * s)
            val previewTop = timerTop + DIGIT_HEIGHT * s + 7
            val preview = CellRect(centerX - 30, previewTop, 60, DIGIT_HEIGHT * s)
            val button = if (sideBySide) {
                val x = left + (right - left) * 4 / 5
                CellRect(x - BUTTON_SIZE / 2, main.centerY - BUTTON_SIZE / 2, BUTTON_SIZE, BUTTON_SIZE)
            } else {
                CellRect(centerX - BUTTON_SIZE / 2, mainTop + radius * 2 + CIRCLE_GAP, BUTTON_SIZE, BUTTON_SIZE)
            }
            // Arrows sit close to the name. Double-size names need that room, so there they flank the icon.
            val arrowTop = (if (s == 1) name else icon).centerY - touch / 2
            return PixelGrid(
                cellPx = cell,
                cols = cols,
                rows = rows,
                textScale = s,
                main = main,
                icon = icon,
                name = name,
                timer = timer,
                timerPreview = preview,
                previous = CellRect(centerX - ARROW_DISTANCE - touch / 2, arrowTop, touch, touch),
                next = CellRect(centerX + ARROW_DISTANCE - touch / 2, arrowTop, touch, touch),
                button = button,
                // The two small buttons sit in the bottom corners, within reach of a thumb.
                visualToggle = CellRect(left + CORNER_GAP, bottom - touch - CORNER_GAP, touch, touch),
                info = CellRect(right - touch - CORNER_GAP, bottom - touch - CORNER_GAP, touch, touch),
            )
        }
    }
}
