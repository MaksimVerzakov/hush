package io.github.maksimverzakov.hush.ui.pixel

import kotlin.math.roundToInt

/**
 * Moves the pixels of one sprite into the shape of the next.
 *
 * Every lit cell gets a destination, chosen so that all cells together travel the shortest distance.
 * When the two sprites hold different amounts of cells, some cells split or merge on the way.
 */
class PixelMorph private constructor(
    private val fromX: IntArray,
    private val fromY: IntArray,
    private val toX: IntArray,
    private val toY: IntArray,
) {
    private val right = fromX.maxOrNull() ?: 0
    private val width = right - (fromX.minOrNull() ?: 0) + 1

    /** Calls [plot] for every cell at [progress] 0..1. The change sweeps in from the right. */
    inline fun forEachCell(progress: Float, plot: (x: Int, y: Int) -> Unit) {
        for (i in 0 until count) {
            val packed = cellAt(i, progress)
            plot(packed shr 16, (packed shl 16) shr 16)
        }
    }

    val count: Int get() = fromX.size

    /** Cell [i] at [progress], packed as `x shl 16 or y`. */
    fun cellAt(i: Int, progress: Float): Int {
        val delay = (right - fromX[i]) / width.toFloat() * SWEEP
        val u = ((progress - delay) / (1f - SWEEP)).coerceIn(0f, 1f)
        val t = u * u * (3f - 2f * u)
        val x = (fromX[i] + (toX[i] - fromX[i]) * t).roundToInt()
        val y = (fromY[i] + (toY[i] - fromY[i]) * t).roundToInt()
        return (x shl 16) or (y and 0xFFFF)
    }

    companion object {
        private const val SWEEP = 0.25f
        private const val COVER_ALL = 1_000_000.0

        fun between(from: Sprite, to: Sprite): PixelMorph {
            val n = maxOf(from.size, to.size)
            if (from.size == 0 || to.size == 0) {
                val none = IntArray(0)
                return PixelMorph(none, none, none, none)
            }
            // The smaller sprite is repeated. Its first copy is made very cheap so no cell is left out.
            fun source(i: Int, size: Int) = i % size
            val cost = Array(n) { i ->
                val a = source(i, from.size)
                DoubleArray(n) { j ->
                    val b = source(j, to.size)
                    val dx = (from.xs[a] - to.xs[b]).toDouble()
                    val dy = (from.ys[a] - to.ys[b]).toDouble()
                    val firstCopy = if (from.size < to.size) i < from.size else j < to.size
                    dx * dx + dy * dy - if (from.size != to.size && firstCopy) COVER_ALL else 0.0
                }
            }
            val match = cheapestMatching(cost)
            return PixelMorph(
                fromX = IntArray(n) { from.xs[source(it, from.size)] },
                fromY = IntArray(n) { from.ys[source(it, from.size)] },
                toX = IntArray(n) { to.xs[source(match[it], to.size)] },
                toY = IntArray(n) { to.ys[source(match[it], to.size)] },
            )
        }

        /**
         * The change between two sprites that are [scale] times enlarged and share the middle column
         * [centerX]. Routes are chosen at the original size, because the work grows with the cube of
         * the number of cells: at double size it would take 64 times as long.
         */
        fun centered(from: Sprite, to: Sprite, centerX: Int, scale: Int): PixelMorph {
            val small = between(from.centeredAt(centerX), to.centeredAt(centerX))
            if (scale == 1) return small
            val copies = scale * scale
            val n = small.count * copies
            // Back to the sprite's own columns first, so both ends match the enlarged sprites exactly.
            fun columns(xs: IntArray, sprite: Sprite): IntArray {
                val smallLeft = centerX - sprite.width / 2
                val left = centerX - sprite.width * scale / 2
                return IntArray(n) { left + (xs[it / copies] - smallLeft) * scale + it % copies % scale }
            }
            fun rows(ys: IntArray) = IntArray(n) { ys[it / copies] * scale + it % copies / scale }
            return PixelMorph(columns(small.fromX, from), rows(small.fromY), columns(small.toX, to), rows(small.toY))
        }

        /** Hungarian algorithm: the column for each row that gives the lowest total cost. */
        internal fun cheapestMatching(cost: Array<DoubleArray>): IntArray {
            val n = cost.size
            val rowPotential = DoubleArray(n + 1)
            val colPotential = DoubleArray(n + 1)
            val rowOfCol = IntArray(n + 1)
            val previousCol = IntArray(n + 1)
            for (row in 1..n) {
                rowOfCol[0] = row
                var col = 0
                val slack = DoubleArray(n + 1) { Double.POSITIVE_INFINITY }
                val used = BooleanArray(n + 1)
                do {
                    used[col] = true
                    val r = rowOfCol[col]
                    var delta = Double.POSITIVE_INFINITY
                    var nextCol = 0
                    for (c in 1..n) {
                        if (used[c]) continue
                        val reduced = cost[r - 1][c - 1] - rowPotential[r] - colPotential[c]
                        if (reduced < slack[c]) {
                            slack[c] = reduced
                            previousCol[c] = col
                        }
                        if (slack[c] < delta) {
                            delta = slack[c]
                            nextCol = c
                        }
                    }
                    for (c in 0..n) {
                        if (used[c]) {
                            rowPotential[rowOfCol[c]] += delta
                            colPotential[c] -= delta
                        } else {
                            slack[c] -= delta
                        }
                    }
                    col = nextCol
                } while (rowOfCol[col] != 0)
                do {
                    val before = previousCol[col]
                    rowOfCol[col] = rowOfCol[before]
                    col = before
                } while (col != 0)
            }
            val result = IntArray(n)
            for (c in 1..n) result[rowOfCol[c] - 1] = c - 1
            return result
        }
    }
}
