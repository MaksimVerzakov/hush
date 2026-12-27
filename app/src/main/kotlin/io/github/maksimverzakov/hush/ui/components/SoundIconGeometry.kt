package io.github.maksimverzakov.hush.ui.components

import io.github.maksimverzakov.hush.model.SoundType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Pure-Kotlin vector stroke representation & arc-length resampling engine for Hush's 8 sound icons.
 *
 * Every [SoundType] is represented in a canonical 24×24 viewport as exactly [STROKE_SLOTS] (6)
 * non-degenerate stroke curves, each uniformly resampled by arc-length to [POINTS_PER_STROKE] (32)
 * points. Slots are ordered spatially (left → center → right) so every adjacent transition in the
 * circular carousel morphs fluidly in place with minimal stroke crossover.
 */
internal object SoundIconGeometry {

    const val VIEWPORT_SIZE = 24f
    const val STROKE_WIDTH_VP = 1.8f
    const val STROKE_SLOTS = 6
    const val POINTS_PER_STROKE = 32
    private const val FLOATS_PER_STROKE = POINTS_PER_STROKE * 2
    private const val MAX_STAGGER = 0.14f

    /** Immutable canonical icon shape: [STROKE_SLOTS] strokes × ([POINTS_PER_STROKE] * 2) floats. */
    class IconShape(val strokes: Array<FloatArray>) {
        init {
            require(strokes.size == STROKE_SLOTS) { "Expected $STROKE_SLOTS strokes, got ${strokes.size}" }
            strokes.forEach { stroke ->
                require(stroke.size == FLOATS_PER_STROKE) {
                    "Expected $FLOATS_PER_STROKE floats per stroke, got ${stroke.size}"
                }
            }
        }

        fun deepCopy(): IconShape = IconShape(Array(STROKE_SLOTS) { i -> strokes[i].copyOf() })
    }

    private val shapesBySound: Map<SoundType, IconShape> by lazy {
        SoundType.entries.associateWith(::buildShape)
    }

    fun shapeFor(soundType: SoundType): IconShape = shapesBySound.getValue(soundType)

    /**
     * Interpolates [from] into [to] at normalized [progress] in `[0f, 1f]`, writing into [out]
     * without allocating. Applies a subtle per-slot stagger ripple so strokes flow organically
     * like a handcrafted vector morph while reaching exact endpoints at `0f` and `1f`.
     */
    fun interpolateInto(from: IconShape, to: IconShape, progress: Float, out: IconShape) {
        val t = progress.coerceIn(0f, 1f)
        for (slot in 0 until STROKE_SLOTS) {
            val localT = when {
                t <= 0f -> 0f
                t >= 1f -> 1f
                else -> {
                    val delay = (slot.toFloat() / (STROKE_SLOTS - 1).toFloat()) * MAX_STAGGER
                    val u = ((t - delay) / (1f - MAX_STAGGER)).coerceIn(0f, 1f)
                    // Smoothstep S-curve per slot for silky ease-in/out endpoints
                    u * u * (3f - 2f * u)
                }
            }
            val a = from.strokes[slot]
            val b = to.strokes[slot]
            val dst = out.strokes[slot]
            val invT = 1f - localT
            for (i in 0 until FLOATS_PER_STROKE) {
                dst[i] = a[i] * invT + b[i] * localT
            }
        }
    }

    private fun buildShape(sound: SoundType): IconShape = when (sound) {
        SoundType.WHITE_NOISE -> buildWhiteNoise()
        SoundType.PINK_NOISE -> buildPinkNoise()
        SoundType.BROWN_NOISE -> buildBrownNoise()
        SoundType.WOMB -> buildWomb()
        SoundType.RAIN -> buildRain()
        SoundType.FAN -> buildFan()
        SoundType.CAR -> buildCar()
        SoundType.PLANE -> buildPlane()
    }

    // 1. White: 5 balanced vertical bars (center bar split cleanly into top & bottom halves = 6 slots)
    private fun buildWhiteNoise(): IconShape = IconShape(
        arrayOf(
            sampleSegment(line(4f, 10f, 4f, 14f)),
            sampleSegment(line(8f, 6.5f, 8f, 17.5f)),
            sampleSegment(line(12f, 4.5f, 12f, 12f)),
            sampleSegment(line(12f, 12f, 12f, 19.5f)),
            sampleSegment(line(16f, 7f, 16f, 17f)),
            sampleSegment(line(20f, 10f, 20f, 14f)),
        ),
    )

    // 2. Pink: 1 smooth continuous 2-cycle wave sliced seamlessly into 6 contiguous left→right segments
    private fun buildPinkNoise(): IconShape {
        val wave = polyCurve(
            cubic(3.5f, 12f, 4.9f, 7.2f, 6.4f, 7.2f, 7.75f, 12f),
            cubic(7.75f, 12f, 9.1f, 16.8f, 10.65f, 16.8f, 12f, 12f),
            cubic(12f, 12f, 13.35f, 7.2f, 14.9f, 7.2f, 16.25f, 12f),
            cubic(16.25f, 12f, 17.6f, 16.8f, 19.1f, 16.8f, 20.5f, 12f),
        )
        return IconShape(splitCurveInto(wave, STROKE_SLOTS))
    }

    // 3. Brown: 2 slow deep rolling waves (interleaved left/mid/right so Pink splits cleanly vertically)
    private fun buildBrownNoise(): IconShape {
        val topWave = polyCurve(
            cubic(3.5f, 9.2f, 6.3f, 5.8f, 9.2f, 5.8f, 12f, 9.2f),
            cubic(12f, 9.2f, 14.8f, 12.6f, 17.7f, 12.6f, 20.5f, 9.2f),
        )
        val bottomWave = polyCurve(
            cubic(3.5f, 15.2f, 6.3f, 11.8f, 9.2f, 11.8f, 12f, 15.2f),
            cubic(12f, 15.2f, 14.8f, 18.6f, 17.7f, 18.6f, 20.5f, 15.2f),
        )
        val topParts = splitCurveInto(topWave, 3)
        val botParts = splitCurveInto(bottomWave, 3)
        return IconShape(
            arrayOf(
                topParts[0],
                botParts[0],
                topParts[1],
                botParts[1],
                topParts[2],
                botParts[2],
            ),
        )
    }

    // 4. Womb: nested eccentric cocoon circles (outer 4 arcs + inner 2 arcs, spatially aligned)
    private fun buildWomb(): IconShape = IconShape(
        arrayOf(
            sampleArc(cx = 12f, cy = 12f, r = 7.5f, startDeg = 180f, endDeg = 270f),
            sampleArc(cx = 12f, cy = 12f, r = 7.5f, startDeg = 180f, endDeg = 90f),
            sampleArc(cx = 12f, cy = 13.5f, r = 3.5f, startDeg = 180f, endDeg = 360f),
            sampleArc(cx = 12f, cy = 13.5f, r = 3.5f, startDeg = 180f, endDeg = 0f),
            sampleArc(cx = 12f, cy = 12f, r = 7.5f, startDeg = 270f, endDeg = 360f),
            sampleArc(cx = 12f, cy = 12f, r = 7.5f, startDeg = 0f, endDeg = 90f),
        ),
    )

    // 5. Rain: soft cloud (3 contiguous arcs) + 3 slanted raindrops
    private fun buildRain(): IconShape {
        val cloudLeft = polyCurve(
            line(12f, 14f, 6.8f, 14f),
            cubic(6.8f, 14f, 5.53f, 14f, 4.5f, 13.15f, 4.5f, 12.1f),
            cubic(4.5f, 12.1f, 4.5f, 10.42f, 5.78f, 9.02f, 7.42f, 8.79f),
        )
        val cloudTop = polyCurve(
            cubic(7.42f, 8.79f, 7.62f, 6.05f, 9.91f, 3.9f, 12.7f, 3.9f),
            cubic(12.7f, 3.9f, 15.08f, 3.9f, 17.07f, 5.48f, 17.72f, 7.61f),
        )
        val cloudRight = polyCurve(
            cubic(17.72f, 7.61f, 19.34f, 7.77f, 20.6f, 9.14f, 20.6f, 10.8f),
            cubic(20.6f, 10.8f, 20.6f, 12.57f, 19.17f, 14f, 17.4f, 14f),
            line(17.4f, 14f, 12f, 14f),
        )
        return IconShape(
            arrayOf(
                sampleSegment(cloudLeft),
                sampleSegment(line(8.2f, 17.2f, 7.3f, 20f)),
                sampleSegment(cloudTop),
                sampleSegment(line(12.5f, 17.2f, 11.6f, 20f)),
                sampleSegment(cloudRight),
                sampleSegment(line(16.8f, 17.2f, 15.9f, 20f)),
            ),
        )
    }

    // 6. Fan: 4 pinwheel blades + center hub split into top & bottom halves
    private fun buildFan(): IconShape {
        val topLeftBlade = polyCurve(
            cubic(9.9f, 12f, 6.4f, 12.2f, 4.2f, 9.8f, 5.1f, 7.6f),
            cubic(5.1f, 7.6f, 5.9f, 5.7f, 9.7f, 6.6f, 10.9f, 10.2f),
        )
        val botLeftBlade = polyCurve(
            cubic(12f, 14.1f, 12.2f, 17.6f, 9.8f, 19.8f, 7.6f, 18.9f),
            cubic(7.6f, 18.9f, 5.7f, 18.1f, 6.6f, 14.3f, 10.2f, 13.1f),
        )
        val topRightBlade = polyCurve(
            cubic(12f, 9.9f, 11.8f, 6.4f, 14.2f, 4.2f, 16.4f, 5.1f),
            cubic(16.4f, 5.1f, 18.3f, 5.9f, 17.4f, 9.7f, 13.8f, 10.9f),
        )
        val botRightBlade = polyCurve(
            cubic(14.1f, 12f, 17.6f, 11.8f, 19.8f, 14.2f, 18.9f, 16.4f),
            cubic(18.9f, 16.4f, 18.1f, 18.3f, 14.3f, 17.4f, 13.1f, 13.8f),
        )
        return IconShape(
            arrayOf(
                sampleSegment(topLeftBlade),
                sampleSegment(botLeftBlade),
                sampleArc(cx = 12f, cy = 12f, r = 2.1f, startDeg = 180f, endDeg = 360f),
                sampleArc(cx = 12f, cy = 12f, r = 2.1f, startDeg = 180f, endDeg = 0f),
                sampleSegment(topRightBlade),
                sampleSegment(botRightBlade),
            ),
        )
    }

    // 7. Car: minimal front-view cabin silhouette (6 native strokes)
    private fun buildCar(): IconShape {
        val cabinRoof = polyCurve(
            line(5.6f, 11.2f, 7.1f, 7.0f),
            cubic(7.1f, 7.0f, 7.5f, 5.9f, 8.5f, 5.2f, 9.7f, 5.2f),
            line(9.7f, 5.2f, 14.3f, 5.2f),
            cubic(14.3f, 5.2f, 15.5f, 5.2f, 16.5f, 5.9f, 16.9f, 7.0f),
            line(16.9f, 7.0f, 18.4f, 11.2f),
        )
        val body = polyCurve(
            line(5.8f, 11.2f, 18.2f, 11.2f),
            cubic(18.2f, 11.2f, 19.3f, 11.2f, 20.1f, 12.0f, 20.1f, 13.1f),
            line(20.1f, 13.1f, 20.1f, 15.5f),
            cubic(20.1f, 15.5f, 20.1f, 16.3f, 19.5f, 16.9f, 18.7f, 16.9f),
            line(18.7f, 16.9f, 5.3f, 16.9f),
            cubic(5.3f, 16.9f, 4.5f, 16.9f, 3.9f, 16.3f, 3.9f, 15.5f),
            line(3.9f, 15.5f, 3.9f, 13.1f),
            cubic(3.9f, 13.1f, 3.9f, 12.0f, 4.7f, 11.2f, 5.8f, 11.2f),
        )
        return IconShape(
            arrayOf(
                sampleSegment(cabinRoof),
                sampleSegment(line(6.4f, 17.0f, 6.4f, 19.0f)),
                sampleSegment(body),
                sampleSegment(line(7.2f, 14.1f, 8.4f, 14.1f)),
                sampleSegment(line(15.6f, 14.1f, 16.8f, 14.1f)),
                sampleSegment(line(17.6f, 17.0f, 17.6f, 19.0f)),
            ),
        )
    }

    // 8. Plane: continuous top-down silhouette split at exact structural vertices into 6 segments
    private fun buildPlane(): IconShape {
        val leftWing = polyCurve(
            line(10.4f, 9.1f, 4.0f, 13.1f),
            cubic(4.0f, 13.1f, 3.7f, 13.3f, 3.6f, 13.7f, 3.8f, 14.0f),
            line(3.8f, 14.0f, 4.2f, 14.8f),
            cubic(4.2f, 14.8f, 4.35f, 15.1f, 4.7f, 15.2f, 5.0f, 15.1f),
            line(5.0f, 15.1f, 10.4f, 13.2f),
        )
        val leftTail = polyCurve(
            line(10.4f, 13.2f, 10.7f, 17.1f),
            line(10.7f, 17.1f, 7.9f, 18.9f),
            cubic(7.9f, 18.9f, 7.65f, 19.05f, 7.55f, 19.35f, 7.65f, 19.6f),
            line(7.65f, 19.6f, 7.9f, 20.2f),
            cubic(7.9f, 20.2f, 8.0f, 20.4f, 8.25f, 20.5f, 8.5f, 20.4f),
            line(8.5f, 20.4f, 12.0f, 19.3f),
        )
        val leftNose = polyCurve(
            cubic(12.0f, 3.6f, 11.05f, 3.6f, 10.4f, 4.55f, 10.4f, 5.9f),
            line(10.4f, 5.9f, 10.4f, 9.1f),
        )
        val rightNose = polyCurve(
            cubic(12.0f, 3.6f, 12.95f, 3.6f, 13.6f, 4.55f, 13.6f, 5.9f),
            line(13.6f, 5.9f, 13.6f, 9.1f),
        )
        val rightTail = polyCurve(
            line(13.6f, 13.2f, 13.3f, 17.1f),
            line(13.3f, 17.1f, 16.1f, 18.9f),
            cubic(16.1f, 18.9f, 16.35f, 19.05f, 16.45f, 19.35f, 16.35f, 19.6f),
            line(16.35f, 19.6f, 16.1f, 20.2f),
            cubic(16.1f, 20.2f, 16.0f, 20.4f, 15.75f, 20.5f, 15.5f, 20.4f),
            line(15.5f, 20.4f, 12.0f, 19.3f),
        )
        val rightWing = polyCurve(
            line(13.6f, 9.1f, 20.0f, 13.1f),
            cubic(20.0f, 13.1f, 20.3f, 13.3f, 20.4f, 13.7f, 20.2f, 14.0f),
            line(20.2f, 14.0f, 19.8f, 14.8f),
            cubic(19.8f, 14.8f, 19.65f, 15.1f, 19.3f, 15.2f, 19.0f, 15.1f),
            line(19.0f, 15.1f, 13.6f, 13.2f),
        )
        return IconShape(
            arrayOf(
                sampleSegment(leftWing),
                sampleSegment(leftTail),
                sampleSegment(leftNose),
                sampleSegment(rightNose),
                sampleSegment(rightTail),
                sampleSegment(rightWing),
            ),
        )
    }

    // --- Pure-Kotlin curve primitives & uniform arc-length resampling ---

    private fun line(x0: Float, y0: Float, x1: Float, y1: Float): FloatArray =
        floatArrayOf(x0, y0, x1, y1)

    private fun cubic(
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        x3: Float,
        y3: Float,
        steps: Int = 24,
    ): FloatArray {
        val pts = FloatArray((steps + 1) * 2)
        for (i in 0..steps) {
            val t = i.toFloat() / steps.toFloat()
            val u = 1f - t
            val uu = u * u
            val tt = t * t
            val x = uu * u * x0 + 3f * uu * t * x1 + 3f * u * tt * x2 + tt * t * x3
            val y = uu * u * y0 + 3f * uu * t * y1 + 3f * u * tt * y2 + tt * t * y3
            pts[i * 2] = x
            pts[i * 2 + 1] = y
        }
        return pts
    }

    private fun polyCurve(vararg parts: FloatArray): FloatArray {
        var totalPairs = 0
        parts.forEachIndexed { idx, p ->
            val pairs = p.size / 2
            totalPairs += if (idx == 0) pairs else (pairs - 1).coerceAtLeast(0)
        }
        val out = FloatArray(totalPairs * 2)
        var cursor = 0
        parts.forEachIndexed { idx, p ->
            val startOffset = if (idx == 0) 0 else 2
            for (i in startOffset until p.size) {
                out[cursor++] = p[i]
            }
        }
        return out
    }

    private fun sampleArc(
        cx: Float,
        cy: Float,
        r: Float,
        startDeg: Float,
        endDeg: Float,
    ): FloatArray {
        val out = FloatArray(FLOATS_PER_STROKE)
        val startRad = startDeg * (PI / 180.0)
        val endRad = endDeg * (PI / 180.0)
        for (i in 0 until POINTS_PER_STROKE) {
            val frac = i.toDouble() / (POINTS_PER_STROKE - 1).toDouble()
            val angle = startRad + (endRad - startRad) * frac
            out[i * 2] = (cx + r * cos(angle)).toFloat()
            out[i * 2 + 1] = (cy + r * sin(angle)).toFloat()
        }
        return out
    }

    private fun sampleSegment(poly: FloatArray): FloatArray =
        resampleRange(poly, startFrac = 0f, endFrac = 1f)

    private fun splitCurveInto(poly: FloatArray, slices: Int): Array<FloatArray> =
        Array(slices) { idx ->
            val startFrac = idx.toFloat() / slices.toFloat()
            val endFrac = (idx + 1).toFloat() / slices.toFloat()
            resampleRange(poly, startFrac, endFrac)
        }

    private fun resampleRange(poly: FloatArray, startFrac: Float, endFrac: Float): FloatArray {
        val pairCount = poly.size / 2
        require(pairCount >= 2) { "Polyline needs at least 2 points" }

        val cumLen = FloatArray(pairCount)
        var total = 0f
        for (i in 1 until pairCount) {
            val dx = poly[i * 2] - poly[(i - 1) * 2]
            val dy = poly[i * 2 + 1] - poly[(i - 1) * 2 + 1]
            total += hypot(dx.toDouble(), dy.toDouble()).toFloat()
            cumLen[i] = total
        }

        val out = FloatArray(FLOATS_PER_STROKE)
        if (total <= 1e-6f) {
            for (i in 0 until POINTS_PER_STROKE) {
                out[i * 2] = poly[0]
                out[i * 2 + 1] = poly[1]
            }
            return out
        }

        val startDist = startFrac * total
        val endDist = endFrac * total
        var segIdx = 0

        for (i in 0 until POINTS_PER_STROKE) {
            val frac = i.toFloat() / (POINTS_PER_STROKE - 1).toFloat()
            val targetDist = startDist + (endDist - startDist) * frac
            while (segIdx < pairCount - 2 && cumLen[segIdx + 1] < targetDist) {
                segIdx++
            }
            val segStart = cumLen[segIdx]
            val segEnd = cumLen[segIdx + 1]
            val segLen = segEnd - segStart
            val localT = if (segLen > 1e-6f) ((targetDist - segStart) / segLen).coerceIn(0f, 1f) else 0f
            val x0 = poly[segIdx * 2]
            val y0 = poly[segIdx * 2 + 1]
            val x1 = poly[(segIdx + 1) * 2]
            val y1 = poly[(segIdx + 1) * 2 + 1]
            out[i * 2] = x0 + (x1 - x0) * localT
            out[i * 2 + 1] = y0 + (y1 - y0) * localT
        }
        return out
    }
}
