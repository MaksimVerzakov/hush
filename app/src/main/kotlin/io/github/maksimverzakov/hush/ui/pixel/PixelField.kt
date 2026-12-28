package io.github.maksimverzakov.hush.ui.pixel

import io.github.maksimverzakov.hush.model.SoundType
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The area to draw on, in cells, and the main circle that sounds seem to come from. It also keeps what
 * stays the same from one frame to the next, so use one space from one thread at a time.
 */
class FieldSpace(val width: Int, val height: Int, val centerX: Int, val centerY: Int, val radius: Int) {
    internal val fanArcs by lazy { FanArcs(this) }
    internal val planeMap by lazy { PlaneMap(width, height) }
}

/** The cells on the arcs that the fan blades light up, with their distance and angle from the center. */
internal class FanArcs(space: FieldSpace) {
    val cells: IntArray
    val distances: DoubleArray
    val angles: DoubleArray

    init {
        val cells = ArrayList<Int>()
        val distances = ArrayList<Double>()
        val angles = ArrayList<Double>()
        for (y in 0 until space.height) for (x in 0 until space.width) {
            val dx = (x - space.centerX).toDouble()
            val dy = (y - space.centerY).toDouble()
            val d = hypot(dx, dy)
            if (d < space.radius || d.mod(5.0) >= 1) continue
            cells += y * space.width + x
            distances += d
            angles += atan2(dy, dx)
        }
        this.cells = cells.toIntArray()
        this.distances = distances.toDoubleArray()
        this.angles = angles.toDoubleArray()
    }
}

/** The rows of the plane's map that are on screen. Each new frame only has to draw the row that comes in. */
internal class PlaneMap(private val width: Int, private val height: Int) {
    private val rows = Array(height) { ByteArray(width) }
    private val drawn = arrayOfNulls<Int>(height)

    // Heights along the row drawn last, which the next row up needs again.
    private var heights = DoubleArray(width + 1)
    private var spare = DoubleArray(width + 1)
    private var heightsRow: Int? = null

    /** Row [v] of the map, one byte per cell. Asking for rows in rising order is cheapest. */
    fun row(v: Int): ByteArray {
        val slot = v.mod(height)
        val row = rows[slot]
        if (drawn[slot] == v) return row
        if (heightsRow != v - 1) measure(v - 1)
        val below = heights
        measure(v)
        for (x in 0 until width) {
            row[x] = if (PixelField.ground(x, v, heights[x], heights[x + 1], below[x])) 1 else 0
        }
        drawn[slot] = v
        return row
    }

    private fun measure(v: Int) {
        heights = spare.also { spare = heights }
        for (x in 0..width) heights[x] = PixelField.height(x, v)
        heightsRow = v
    }
}

/**
 * Remembers when playback was silent. Nothing new appears in a silent stretch, while everything that
 * was already on its way carries on, so a pause lets the picture run out instead of cutting it off.
 */
class Emission private constructor(private val silences: List<ClosedRange<Double>>) {
    /** Whether something that set off at [time] exists. */
    fun includes(time: Double): Boolean = silences.none { time > it.start && time < it.endInclusive }

    fun pausedAt(time: Double) = Emission(silences.filter { it.endInclusive > time - MEMORY_SEC } + (time..Double.MAX_VALUE))

    fun resumedAt(time: Double) = Emission(silences.dropLast(1) + silences.takeLast(1).map { it.start..time })

    companion object {
        /** Longer than anything stays on screen. */
        private const val MEMORY_SEC = 60.0
        val Always = Emission(emptyList())
        val Never = Emission(listOf(-Double.MAX_VALUE..Double.MAX_VALUE))
    }
}

/**
 * The generative background: one simple rule per sound. A cell is either on (1) or off (0), and only
 * a few percent are on, so a dark bedroom stays dark.
 */
object PixelField {
    private const val TAU = 2 * PI
    private const val HEARTBEAT_SEC = 60.0 / 66.0
    private const val DUB_DELAY_SEC = 0.25
    private const val RING_SPEED = 26.0

    /** How fast steady pictures spread out from their origin when a sound starts or stops. */
    private const val SPREAD_SPEED = 60.0

    /** Clears [out] and draws [sound] at [t] seconds. [out] holds `width * height` cells, row by row. */
    fun fill(sound: SoundType, out: ByteArray, space: FieldSpace, t: Double, emission: Emission = Emission.Always) {
        out.fill(0, 0, space.width * space.height)
        val grid = Cells(out, space, emission)
        when (sound) {
            SoundType.WHITE_NOISE -> white(grid, t)
            SoundType.PINK_NOISE -> pink(grid, t)
            SoundType.BROWN_NOISE -> brown(grid, t)
            SoundType.WOMB -> womb(grid, t)
            SoundType.RAIN -> rain(grid, t)
            SoundType.FAN -> fan(grid, t)
            SoundType.CAR -> car(grid, t)
            SoundType.PLANE -> plane(grid, t)
        }
    }

    private class Cells(val out: ByteArray, val space: FieldSpace, val emission: Emission) {
        val w = space.width
        val h = space.height
        val centerX = space.centerX
        val centerY = space.centerY
        val radius = space.radius

        /** Whether something that left the origin and travelled [distance] by now, at [t], exists. */
        fun reached(distance: Double, t: Double) = emission.includes(t - distance / SPREAD_SPEED)

        fun plot(x: Int, y: Int) {
            if (x in 0 until w && y in 0 until h) out[y * w + x] = 1
        }

        fun square(x: Double, y: Double, size: Int) {
            val left = (x - size / 2.0).roundToInt()
            val top = (y - size / 2.0).roundToInt()
            for (j in 0 until size) for (i in 0 until size) plot(left + i, top + j)
        }
    }

    /** Every cell has the same chance to light up, whatever its neighbours do. */
    private fun white(g: Cells, t: Double) {
        for (y in 0 until g.h) for (x in 0 until g.w) {
            val offset = hash(x, y, 7) * 64
            val step = floor(t * 0.9 + offset)
            if (hash(x, y, step.toInt()) < 0.065f && g.emission.includes((step - offset) / 0.9)) g.plot(x, y)
        }
    }

    /** Small, medium and large grains share the light equally. Larger grains change more slowly. */
    private fun pink(g: Cells, t: Double) {
        for (size in intArrayOf(1, 2, 4, 8)) {
            val rate = 0.8 / size
            val dot = max(1, size * 3 / 4)
            for (y in 0..g.h / size) for (x in 0..g.w / size) {
                val offset = hash(x, y, size) * 64
                val step = floor(t * rate + offset)
                if (hash(x, y, step.toInt() + size * 1000) >= 0.021f) continue
                if (!g.emission.includes((step - offset) / rate)) continue
                for (j in 0 until dot) for (i in 0 until dot) g.plot(x * size + i, y * size + j)
            }
        }
    }

    /** Brown noise is a random walk, so it is drawn as slowly wandering lines. */
    private fun brown(g: Cells, t: Double) {
        val lines = max(4, g.h / 20)
        for (k in 0 until lines) {
            var previous = Int.MIN_VALUE
            for (x in 0 until g.w) {
                val u = x / 47.0 + t * 0.05
                val offset = (noise(u + k * 9.1, k * 3.3 + t * 0.05) - 0.5) * 30 +
                    (noise(u * 2.3 + k * 5, k + 40.0) - 0.5) * 11 +
                    (noise(u * 7 + k * 3, k + 80.0) - 0.5) * 3
                val y = ((k + 0.5) / lines * g.h + offset).roundToInt()
                val from = if (previous == Int.MIN_VALUE) y else previous
                if (g.reached(hypot((x - g.centerX).toDouble(), (y - g.centerY).toDouble()), t)) {
                    for (row in min(from, y)..max(from, y)) g.plot(x, row)
                }
                previous = y
            }
        }
    }

    /**
     * The main circle gives off one ring for each "lub" and a fainter one for each "dub", at the
     * 66 beats a minute you hear.
     */
    private fun womb(g: Cells, t: Double) {
        val reach = max(g.w, g.h) * 0.6
        for (beat in 0..1) {
            val phase = t - beat * DUB_DELAY_SEC
            val strength = if (beat == 0) 1.0 else 0.45
            var n = floor(phase / HEARTBEAT_SEC).toInt()
            while (true) {
                val radius = g.radius + (phase - n * HEARTBEAT_SEC) * RING_SPEED
                val density = strength * (1.15 - radius / reach)
                if (radius > reach * 1.15) break
                if (g.emission.includes(t - (phase - n * HEARTBEAT_SEC))) {
                    ring(g, g.centerX, g.centerY, radius, density, n * 2 + beat)
                }
                n--
            }
        }
    }

    private fun ring(g: Cells, cx: Int, cy: Int, radius: Double, density: Double, seed: Int) {
        for (y in max(0, floor(cy - radius).toInt() - 1)..min(g.h - 1, (cy + radius).toInt() + 1)) {
            val dy = (y - cy).toDouble()
            // Only visit the few cells of this row that can touch the ring.
            val outer = radius * radius - dy * dy
            if (outer < 0) continue
            val inner = (radius - 1.15) * (radius - 1.15) - dy * dy
            val to = sqrt(outer).toInt()
            val from = if (inner > 0) sqrt(inner).toInt() + 1 else 0
            for (dx in from..to) {
                if (hash(cx + dx, y, seed) < density) g.plot(cx + dx, y)
                if (hash(cx - dx, y, seed) < density) g.plot(cx - dx, y)
            }
        }
    }

    /** Drops at three distances. Each one ends in a small splash where it lands. */
    private fun rain(g: Cells, t: Double) {
        for (i in 0 until (g.w * g.h / 153).coerceIn(60, 260)) {
            val depth = i % 3
            val speed = RAIN_SPEED[depth]
            val ground = g.h * (RAIN_GROUND[depth] - hash(i, 3, 0) * 0.1)
            val period = (ground + 30) / speed + 0.9 + hash(i, 1, 0) * 1.4
            val local = t + hash(i, 2, 0) * period
            val n = floor(local / period).toInt()
            val age = local - n * period
            if (!g.emission.includes(t - age)) continue
            val x = hash(i, n, 5) * g.w
            val y = age * speed - 20
            if (y < ground) {
                for (k in 0 until RAIN_LENGTH[depth]) g.plot(x.roundToInt(), (y - k).roundToInt())
            } else {
                val splash = age - (ground + 20) / speed
                if (splash > 0.4) continue
                val radius = 1 + splash * RAIN_SPLASH[depth]
                for (q in 0 until 10) {
                    val a = q / 10.0 * TAU
                    g.plot((x + cos(a) * radius).roundToInt(), (ground + sin(a) * radius * 0.3).roundToInt())
                }
            }
        }
    }

    /** Four curved blades sweep around the main circle. */
    private fun fan(g: Cells, t: Double) {
        val arcs = g.space.fanArcs
        for (i in arcs.cells.indices) {
            val d = arcs.distances[i]
            if (!g.reached(d - g.radius, t)) continue
            val blade = (arcs.angles[i] - t * 0.9 + d * 0.011).mod(PI / 2) / (PI / 2)
            val cell = arcs.cells[i]
            if (blade < 0.2 || (blade < 0.42 && (cell % g.w + cell / g.w) and 1 == 0)) g.out[cell] = 1
        }
    }

    /** A night road: lane marks, edges and roadside posts come from one point just above the main circle. */
    private fun car(g: Cells, t: Double) {
        val cx = g.centerX + g.w * 0.03 * sin(t * 0.5)
        val cy = max(4, g.centerY - g.radius - 3).toDouble()
        fun mark(x: Double, y: Double, size: Int) {
            if (g.reached(hypot(x - cx, y - cy), t)) g.square(x, y, size)
        }
        for (x in 0 until g.w) if (hash(x, 1, 0) < 0.34f) mark(x + 0.5, cy + 0.5, 1)
        for (y in (cy + 3).toInt() + 1 until g.h) {
            val z = 100 / (y - cy)
            for (side in SIDES) if (hash(y, side + 5, 0) < 0.8f) mark(cx + side * 46 / z, y.toDouble(), 1)
            if (z < 9 && (z * 2.4 + t * 2.6).mod(1.5) < 0.55) mark(cx, y.toDouble(), if (z < 1.6) 2 else 1)
        }
        for (k in 0 until 14) {
            val near = (k / 14.0 + t * 0.07).mod(1.0)
            val z = 0.5 + 9 * (1 - near) * (1 - near)
            for (side in SIDES) {
                val x = cx + side * 62 / z
                val y = cy - 20 / z
                mark(x, y, max(1, (2.6 / z).roundToInt()))
                for (q in 0 until 4) mark(x, y + (q + 2) * 5 / z, 1)
            }
        }
    }

    /**
     * Seen from above, like the icon and like old flying games: the plane stays put while one solid
     * map of coast, woods, fields and sea scrolls down below it. Everything on the ground moves
     * together, and that is what reads as flight.
     */
    private fun plane(g: Cells, t: Double) {
        // Rounded, so whole steps never land on the edge between two rows.
        val flown = (t * GROUND_SPEED).roundToInt()
        // Rows of the map count up in the direction of flight.
        for (y in g.h - 1 downTo 0) {
            val row = g.space.planeMap.row(flown - y)
            if (g.reached(y.toDouble(), t)) row.copyInto(g.out, y * g.w)
        }
    }

    /** Height of the land. The coast is at [COAST], so everything lower is sea. */
    internal fun height(x: Int, v: Int) =
        noise(x / 46.0, v / 46.0 + 500) * 0.72 + noise(x / 15.0 + 90, v / 15.0) * 0.28

    /** Whether the map is lit at ([x], [v]), given the height there and at two neighbours. */
    internal fun ground(x: Int, v: Int, here: Double, right: Double, below: Double): Boolean {
        fun crosses(level: Double) = (here > level) != (right > level) || (here > level) != (below > level)
        if (crosses(COAST)) return true
        if (here < COAST) {
            // Broken surf along the shore, then short waves out at sea.
            if (here > COAST - 0.07) return crosses(COAST - 0.045) && hash(x / 3, v / 3, 41) < 0.5f
            val wave = hash(x.floorDiv(12), v.floorDiv(7), 42)
            return wave < 0.22f && v.mod(7) == (wave * 30).toInt() && x.mod(12) in 2..4
        }
        if (here < COAST + 0.05) return false
        // Fields are ploughed plots with an empty border, woods are loose clumps of round trees.
        val plot = hash(x.floorDiv(FIELD_WIDTH), v.floorDiv(FIELD_HEIGHT), 43)
        if (plot < 0.3f) {
            val fx = x.mod(FIELD_WIDTH)
            val fy = v.mod(FIELD_HEIGHT)
            if (fx < 2 || fy < 2) return false
            return if (plot < 0.15f) fx % 4 == 2 && fy % 2 == 0 else fy % 4 == 2 && fx % 2 == 0
        }
        val tx = x.floorDiv(TREE_SIZE)
        val tv = v.floorDiv(TREE_SIZE)
        if (noise(tx / 5.0 + 30, tv / 5.0) < 0.5 || hash(tx, tv, 44) > 0.55f) return false
        // A ring of four cells around an empty middle.
        val dx = x.mod(TREE_SIZE)
        val dy = v.mod(TREE_SIZE)
        return (dx == 1 && dy != 1 || dy == 1 && dx != 1) && dx < 3 && dy < 3
    }

    /** Repeatable random number in 0..1 for a cell. */
    fun hash(x: Int, y: Int, z: Int): Float {
        var h = x * 374761393 + y * 668265263 + z * 1274126177
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)).toLong() and 0xFFFFFFFFL) / 4294967296f
    }

    /** Smooth value noise in 0..1. */
    private fun noise(x: Double, y: Double): Double {
        val xi = floor(x).toInt()
        val yi = floor(y).toInt()
        val fx = x - xi
        val fy = y - yi
        val u = fx * fx * (3 - 2 * fx)
        val v = fy * fy * (3 - 2 * fy)
        val top = hash(xi, yi, 0) + (hash(xi + 1, yi, 0) - hash(xi, yi, 0)) * u
        val bottom = hash(xi, yi + 1, 0) + (hash(xi + 1, yi + 1, 0) - hash(xi, yi + 1, 0)) * u
        return top + (bottom - top) * v
    }

    private val SIDES = intArrayOf(-1, 1)
    private val RAIN_SPEED = doubleArrayOf(62.0, 92.0, 130.0)
    private val RAIN_GROUND = doubleArrayOf(0.72, 0.85, 0.97)
    private val RAIN_LENGTH = intArrayOf(3, 5, 8)
    private val RAIN_SPLASH = doubleArrayOf(6.0, 10.0, 15.0)

    /** Cells of ground that pass each second. */
    const val GROUND_SPEED = 15
    private const val COAST = 0.5
    private const val FIELD_WIDTH = 22
    private const val FIELD_HEIGHT = 16
    private const val TREE_SIZE = 5
}
