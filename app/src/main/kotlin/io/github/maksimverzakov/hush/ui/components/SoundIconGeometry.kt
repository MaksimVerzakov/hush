package io.github.maksimverzakov.hush.ui.components

import io.github.maksimverzakov.hush.model.SoundType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Pure-Kotlin vector stroke representation, optimal anti-twist stroke matcher, and trim-path
 * engine for Hush's 8 sound icons.
 *
 * Architecture:
 * - Every [SoundType] separates its geometry into:
 *   1. **Primary silhouette** ([PRIMARY_SLOTS] = 4 balanced strokes, ~8–15dp each, resampled to
 *      [POINTS_PER_STROKE] = 32 uniform arc-length points in the 24×24 viewport).
 *   2. **Accent details** (short structural strokes such as raindrops, headlights, tires,
 *      flanking equalizer bars, fan hub, or inner womb cocoon) that draw cleanly in/out via
 *      directional path-trim instead of stretching wildly into large silhouettes.
 * - For any pair `(from, to)`, [computeOptimalPlan] evaluates all `4! = 24` slot assignments and
 *   both forward/reversed curve orientations per slot to find the mathematically minimum-energy,
 *   zero-twist morph mapping.
 */
internal object SoundIconGeometry {

    const val VIEWPORT_SIZE = 24f
    const val STROKE_WIDTH_VP = 1.8f
    const val PRIMARY_SLOTS = 4
    const val POINTS_PER_STROKE = 32
    private const val FLOATS_PER_STROKE = POINTS_PER_STROKE * 2
    private const val MAX_STAGGER = 0.12f

    /** Immutable canonical icon shape: 4 primary silhouette strokes + 0..N accent detail strokes. */
    class IconShape(
        val primary: Array<FloatArray>,
        val accents: List<FloatArray>,
    ) {
        init {
            require(primary.size == PRIMARY_SLOTS) {
                "Expected $PRIMARY_SLOTS primary strokes, got ${primary.size}"
            }
            primary.forEach { stroke ->
                require(stroke.size == FLOATS_PER_STROKE) {
                    "Expected $FLOATS_PER_STROKE floats per primary stroke, got ${stroke.size}"
                }
            }
            accents.forEach { accent ->
                require(accent.size == FLOATS_PER_STROKE) {
                    "Expected $FLOATS_PER_STROKE floats per accent stroke, got ${accent.size}"
                }
            }
        }

        fun copyPrimary(): Array<FloatArray> = Array(PRIMARY_SLOTS) { i -> primary[i].copyOf() }
    }

    /**
     * Precomputed zero-twist mapping from a source 4-stroke primary silhouette to a target
     * [SoundType]'s primary silhouette: `targetForSlot[slot]` is already reordered and
     * forward/reverse oriented for minimum transport energy.
     */
    class MorphPlan(
        val fromPrimary: Array<FloatArray>,
        val toPrimaryAligned: Array<FloatArray>,
    )

    private val shapesBySound: Map<SoundType, IconShape> by lazy {
        SoundType.entries.associateWith(::buildShape)
    }

    private val cachedPairPlans: Map<Pair<SoundType, SoundType>, MorphPlan> by lazy {
        buildMap {
            for (a in SoundType.entries) {
                for (b in SoundType.entries) {
                    put(a to b, computeOptimalPlan(shapeFor(a).primary, shapeFor(b).primary))
                }
            }
        }
    }

    private val allPermutations: List<IntArray> = listOf(
        intArrayOf(0, 1, 2, 3), intArrayOf(0, 1, 3, 2), intArrayOf(0, 2, 1, 3), intArrayOf(0, 2, 3, 1),
        intArrayOf(0, 3, 1, 2), intArrayOf(0, 3, 2, 1), intArrayOf(1, 0, 2, 3), intArrayOf(1, 0, 3, 2),
        intArrayOf(1, 2, 0, 3), intArrayOf(1, 2, 3, 0), intArrayOf(1, 3, 0, 2), intArrayOf(1, 3, 2, 0),
        intArrayOf(2, 0, 1, 3), intArrayOf(2, 0, 3, 1), intArrayOf(2, 1, 0, 3), intArrayOf(2, 1, 3, 0),
        intArrayOf(2, 3, 0, 1), intArrayOf(2, 3, 1, 0), intArrayOf(3, 0, 1, 2), intArrayOf(3, 0, 2, 1),
        intArrayOf(3, 1, 0, 2), intArrayOf(3, 1, 2, 0), intArrayOf(3, 2, 0, 1), intArrayOf(3, 2, 1, 0),
    )

    fun shapeFor(soundType: SoundType): IconShape = shapesBySound.getValue(soundType)

    fun planFor(from: SoundType, to: SoundType): MorphPlan = cachedPairPlans.getValue(from to to)

    /**
     * Computes the exact minimum-energy 1-to-1 stroke assignment & anti-twist orientation
     * between arbitrary [fromPrimary] strokes (including mid-flight snapshots) and [toPrimary].
     */
    fun computeOptimalPlan(
        fromPrimary: Array<FloatArray>,
        toPrimary: Array<FloatArray>,
    ): MorphPlan {
        val cost = Array(PRIMARY_SLOTS) { DoubleArray(PRIMARY_SLOTS) }
        val reverse = Array(PRIMARY_SLOTS) { BooleanArray(PRIMARY_SLOTS) }

        for (i in 0 until PRIMARY_SLOTS) {
            for (j in 0 until PRIMARY_SLOTS) {
                val fwd = squaredDistance(fromPrimary[i], toPrimary[j], reversed = false)
                val rev = squaredDistance(fromPrimary[i], toPrimary[j], reversed = true)
                if (rev < fwd) {
                    cost[i][j] = rev
                    reverse[i][j] = true
                } else {
                    cost[i][j] = fwd
                    reverse[i][j] = false
                }
            }
        }

        var bestPerm = allPermutations[0]
        var bestCost = Double.POSITIVE_INFINITY
        for (perm in allPermutations) {
            var total = 0.0
            for (i in 0 until PRIMARY_SLOTS) {
                total += cost[i][perm[i]]
            }
            if (total < bestCost) {
                bestCost = total
                bestPerm = perm
            }
        }

        val alignedTo = Array(PRIMARY_SLOTS) { i ->
            val targetIdx = bestPerm[i]
            val src = toPrimary[targetIdx]
            if (reverse[i][targetIdx]) reverseStroke(src) else src.copyOf()
        }
        return MorphPlan(
            fromPrimary = Array(PRIMARY_SLOTS) { i -> fromPrimary[i].copyOf() },
            toPrimaryAligned = alignedTo,
        )
    }

    /**
     * Interpolates primary strokes along [plan] at [progress] (which may slightly overshoot `1f`
     * under spring physics) into [outPrimary] with zero allocations.
     */
    fun interpolatePrimaryInto(
        plan: MorphPlan,
        progress: Float,
        outPrimary: Array<FloatArray>,
    ) {
        val clamped = progress.coerceIn(0f, 1f)
        val overshoot = progress - clamped
        for (slot in 0 until PRIMARY_SLOTS) {
            val baseT = when {
                clamped <= 0f -> 0f
                clamped >= 1f -> 1f
                else -> {
                    val delay = (slot.toFloat() / (PRIMARY_SLOTS - 1).toFloat()) * MAX_STAGGER
                    val u = ((clamped - delay) / (1f - MAX_STAGGER)).coerceIn(0f, 1f)
                    u * u * (3f - 2f * u)
                }
            }
            // Allow gentle spring settle overshoot (attenuated for poise)
            val localT = (baseT + overshoot * 0.45f).coerceIn(-0.08f, 1.08f)
            val invT = 1f - localT
            val a = plan.fromPrimary[slot]
            val b = plan.toPrimaryAligned[slot]
            val dst = outPrimary[slot]
            for (i in 0 until FLOATS_PER_STROKE) {
                dst[i] = a[i] * invT + b[i] * localT
            }
        }
    }

    /**
     * Computes accent trim fraction `[0f, 1f]` for outgoing accents (retracting cleanly during
     * the first 45% of a transition) and incoming accents (drawing cleanly on during 45%..100%).
     */
    fun outgoingAccentTrim(progress: Float): Float {
        val t = progress.coerceIn(0f, 1f)
        if (t <= 0f) return 1f
        if (t >= 0.45f) return 0f
        val u = 1f - (t / 0.45f)
        return u * u * (3f - 2f * u)
    }

    fun incomingAccentTrim(progress: Float): Float {
        val t = progress.coerceIn(0f, 1f)
        if (t <= 0.45f) return 0f
        if (t >= 1f) return 1f
        val u = (t - 0.45f) / 0.55f
        return u * u * (3f - 2f * u)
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

    // 1. White: 3 tall central bars (center split into top & bottom = 4 primary) + 2 flanking end bars (accents)
    private fun buildWhiteNoise(): IconShape = IconShape(
        primary = arrayOf(
            sampleSegment(line(8f, 6.5f, 8f, 17.5f)),
            sampleSegment(line(12f, 4.5f, 12f, 12f)),
            sampleSegment(line(12f, 12f, 12f, 19.5f)),
            sampleSegment(line(16f, 7f, 16f, 17f)),
        ),
        accents = listOf(
            sampleSegment(line(4f, 10f, 4f, 14f)),
            sampleSegment(line(20f, 10f, 20f, 14f)),
        ),
    )

    // 2. Pink: 4 natural half-cycles of the smooth 2-cycle wave (every join lands on y = 12)
    private fun buildPinkNoise(): IconShape = IconShape(
        primary = arrayOf(
            sampleSegment(cubic(3.5f, 12f, 4.9f, 7.2f, 6.4f, 7.2f, 7.75f, 12f)),
            sampleSegment(cubic(7.75f, 12f, 9.1f, 16.8f, 10.65f, 16.8f, 12f, 12f)),
            sampleSegment(cubic(12f, 12f, 13.35f, 7.2f, 14.9f, 7.2f, 16.25f, 12f)),
            sampleSegment(cubic(16.25f, 12f, 17.6f, 16.8f, 19.1f, 16.8f, 20.5f, 12f)),
        ),
        accents = emptyList(),
    )

    // 3. Brown: 2 slow deep rolling waves split cleanly at center (x = 12) into 4 balanced curves
    private fun buildBrownNoise(): IconShape = IconShape(
        primary = arrayOf(
            sampleSegment(cubic(3.5f, 9.2f, 6.3f, 5.8f, 9.2f, 5.8f, 12f, 9.2f)),
            sampleSegment(cubic(12f, 9.2f, 14.8f, 12.6f, 17.7f, 12.6f, 20.5f, 9.2f)),
            sampleSegment(cubic(3.5f, 15.2f, 6.3f, 11.8f, 9.2f, 11.8f, 12f, 15.2f)),
            sampleSegment(cubic(12f, 15.2f, 14.8f, 18.6f, 17.7f, 18.6f, 20.5f, 15.2f)),
        ),
        accents = emptyList(),
    )

    // 4. Womb: outer cocoon circle (4 consistent clockwise quadrants) + inner nested cocoon (accent)
    private fun buildWomb(): IconShape = IconShape(
        primary = arrayOf(
            sampleArc(cx = 12f, cy = 12f, r = 7.5f, startDeg = 180f, endDeg = 270f),
            sampleArc(cx = 12f, cy = 12f, r = 7.5f, startDeg = 270f, endDeg = 360f),
            sampleArc(cx = 12f, cy = 12f, r = 7.5f, startDeg = 0f, endDeg = 90f),
            sampleArc(cx = 12f, cy = 12f, r = 7.5f, startDeg = 90f, endDeg = 180f),
        ),
        accents = listOf(
            sampleArc(cx = 12f, cy = 13.5f, r = 3.5f, startDeg = -90f, endDeg = 270f),
        ),
    )

    // 5. Rain: soft cloud silhouette (4 balanced clockwise arcs) + 3 falling raindrops (accents)
    private fun buildRain(): IconShape {
        val cloudPerimeter = polyCurve(
            cubic(4.5f, 12.1f, 4.5f, 10.42f, 5.78f, 9.02f, 7.42f, 8.79f),
            cubic(7.42f, 8.79f, 7.62f, 6.05f, 9.91f, 3.9f, 12.7f, 3.9f),
            cubic(12.7f, 3.9f, 15.08f, 3.9f, 17.07f, 5.48f, 17.72f, 7.61f),
            cubic(17.72f, 7.61f, 19.34f, 7.77f, 20.6f, 9.14f, 20.6f, 10.8f),
            cubic(20.6f, 10.8f, 20.6f, 12.57f, 19.17f, 14f, 17.4f, 14f),
            line(17.4f, 14f, 6.8f, 14f),
            cubic(6.8f, 14f, 5.53f, 14f, 4.5f, 13.15f, 4.5f, 12.1f),
        )
        return IconShape(
            primary = splitCurveInto(cloudPerimeter, PRIMARY_SLOTS),
            accents = listOf(
                sampleSegment(line(8.2f, 17.2f, 7.3f, 20f)),
                sampleSegment(line(12.5f, 17.2f, 11.6f, 20f)),
                sampleSegment(line(16.8f, 17.2f, 15.9f, 20f)),
            ),
        )
    }

    // 6. Fan: 4 clockwise pinwheel blades (primary) + small center hub circle (accent)
    private fun buildFan(): IconShape {
        val topLeftBlade = polyCurve(
            cubic(9.9f, 12f, 6.4f, 12.2f, 4.2f, 9.8f, 5.1f, 7.6f),
            cubic(5.1f, 7.6f, 5.9f, 5.7f, 9.7f, 6.6f, 10.9f, 10.2f),
        )
        val topRightBlade = polyCurve(
            cubic(12f, 9.9f, 11.8f, 6.4f, 14.2f, 4.2f, 16.4f, 5.1f),
            cubic(16.4f, 5.1f, 18.3f, 5.9f, 17.4f, 9.7f, 13.8f, 10.9f),
        )
        val botRightBlade = polyCurve(
            cubic(14.1f, 12f, 17.6f, 11.8f, 19.8f, 14.2f, 18.9f, 16.4f),
            cubic(18.9f, 16.4f, 18.1f, 18.3f, 14.3f, 17.4f, 13.1f, 13.8f),
        )
        val botLeftBlade = polyCurve(
            cubic(12f, 14.1f, 12.2f, 17.6f, 9.8f, 19.8f, 7.6f, 18.9f),
            cubic(7.6f, 18.9f, 5.7f, 18.1f, 6.6f, 14.3f, 10.2f, 13.1f),
        )
        return IconShape(
            primary = arrayOf(
                sampleSegment(topLeftBlade),
                sampleSegment(topRightBlade),
                sampleSegment(botRightBlade),
                sampleSegment(botLeftBlade),
            ),
            accents = listOf(
                sampleArc(cx = 12f, cy = 12f, r = 2.1f, startDeg = -90f, endDeg = 270f),
            ),
        )
    }

    // 7. Car: balanced cabin roof + 3-segment body shell (4 primary) + headlights & tires (4 accents)
    private fun buildCar(): IconShape {
        val cabinRoof = polyCurve(
            line(5.6f, 11.2f, 7.1f, 7.0f),
            cubic(7.1f, 7.0f, 7.5f, 5.9f, 8.5f, 5.2f, 9.7f, 5.2f),
            line(9.7f, 5.2f, 14.3f, 5.2f),
            cubic(14.3f, 5.2f, 15.5f, 5.2f, 16.5f, 5.9f, 16.9f, 7.0f),
            line(16.9f, 7.0f, 18.4f, 11.2f),
        )
        val bodyPerimeter = polyCurve(
            line(5.8f, 11.2f, 18.2f, 11.2f),
            cubic(18.2f, 11.2f, 19.3f, 11.2f, 20.1f, 12.0f, 20.1f, 13.1f),
            line(20.1f, 13.1f, 20.1f, 15.5f),
            cubic(20.1f, 15.5f, 20.1f, 16.3f, 19.5f, 16.9f, 18.7f, 16.9f),
            line(18.7f, 16.9f, 5.3f, 16.9f),
            cubic(5.3f, 16.9f, 4.5f, 16.9f, 3.9f, 16.3f, 3.9f, 15.5f),
            line(3.9f, 15.5f, 3.9f, 13.1f),
            cubic(3.9f, 13.1f, 3.9f, 12.0f, 4.7f, 11.2f, 5.8f, 11.2f),
        )
        val bodyParts = splitCurveInto(bodyPerimeter, 3)
        return IconShape(
            primary = arrayOf(
                sampleSegment(cabinRoof),
                bodyParts[0],
                bodyParts[1],
                bodyParts[2],
            ),
            accents = listOf(
                sampleSegment(line(7.2f, 14.1f, 8.4f, 14.1f)),
                sampleSegment(line(15.6f, 14.1f, 16.8f, 14.1f)),
                sampleSegment(line(6.4f, 17.0f, 6.4f, 19.0f)),
                sampleSegment(line(17.6f, 17.0f, 17.6f, 19.0f)),
            ),
        )
    }

    // 8. Plane: continuous clockwise silhouette split at structural symmetry points into 4 balanced arcs
    private fun buildPlane(): IconShape {
        val topRight = polyCurve(
            cubic(12.0f, 3.6f, 12.95f, 3.6f, 13.6f, 4.55f, 13.6f, 5.9f),
            line(13.6f, 5.9f, 13.6f, 9.1f),
            line(13.6f, 9.1f, 20.0f, 13.1f),
            cubic(20.0f, 13.1f, 20.3f, 13.3f, 20.4f, 13.7f, 20.2f, 14.0f),
        )
        val bottomRight = polyCurve(
            line(20.2f, 14.0f, 19.8f, 14.8f),
            cubic(19.8f, 14.8f, 19.65f, 15.1f, 19.3f, 15.2f, 19.0f, 15.1f),
            line(19.0f, 15.1f, 13.6f, 13.2f),
            line(13.6f, 13.2f, 13.3f, 17.1f),
            line(13.3f, 17.1f, 16.1f, 18.9f),
            cubic(16.1f, 18.9f, 16.35f, 19.05f, 16.45f, 19.35f, 16.35f, 19.6f),
            line(16.35f, 19.6f, 16.1f, 20.2f),
            cubic(16.1f, 20.2f, 16.0f, 20.4f, 15.75f, 20.5f, 15.5f, 20.4f),
            line(15.5f, 20.4f, 12.0f, 19.3f),
        )
        val bottomLeft = polyCurve(
            line(12.0f, 19.3f, 8.5f, 20.4f),
            cubic(8.5f, 20.4f, 8.25f, 20.5f, 8.0f, 20.4f, 7.9f, 20.2f),
            line(7.9f, 20.2f, 7.65f, 19.6f),
            cubic(7.65f, 19.6f, 7.55f, 19.35f, 7.65f, 19.05f, 7.9f, 18.9f),
            line(7.9f, 18.9f, 10.7f, 17.1f),
            line(10.7f, 17.1f, 10.4f, 13.2f),
            line(10.4f, 13.2f, 5.0f, 15.1f),
            cubic(5.0f, 15.1f, 4.7f, 15.2f, 4.35f, 15.1f, 4.2f, 14.8f),
            line(4.2f, 14.8f, 3.8f, 14.0f),
        )
        val topLeft = polyCurve(
            cubic(3.8f, 14.0f, 3.6f, 13.7f, 3.7f, 13.3f, 4.0f, 13.1f),
            line(4.0f, 13.1f, 10.4f, 9.1f),
            line(10.4f, 9.1f, 10.4f, 5.9f),
            cubic(10.4f, 5.9f, 10.4f, 4.55f, 11.05f, 3.6f, 12.0f, 3.6f),
        )
        return IconShape(
            primary = arrayOf(
                sampleSegment(topLeft),
                sampleSegment(topRight),
                sampleSegment(bottomRight),
                sampleSegment(bottomLeft),
            ),
            accents = emptyList(),
        )
    }

    // --- Matching & pure-Kotlin curve helpers ---

    private fun squaredDistance(a: FloatArray, b: FloatArray, reversed: Boolean): Double {
        var sum = 0.0
        for (i in 0 until POINTS_PER_STROKE) {
            val j = if (reversed) (POINTS_PER_STROKE - 1 - i) else i
            val dx = (a[i * 2] - b[j * 2]).toDouble()
            val dy = (a[i * 2 + 1] - b[j * 2 + 1]).toDouble()
            sum += dx * dx + dy * dy
        }
        return sum
    }

    private fun reverseStroke(src: FloatArray): FloatArray {
        val out = FloatArray(src.size)
        for (i in 0 until POINTS_PER_STROKE) {
            val j = POINTS_PER_STROKE - 1 - i
            out[i * 2] = src[j * 2]
            out[i * 2 + 1] = src[j * 2 + 1]
        }
        return out
    }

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
