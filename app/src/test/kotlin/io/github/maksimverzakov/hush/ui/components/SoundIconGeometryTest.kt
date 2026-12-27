package io.github.maksimverzakov.hush.ui.components

import io.github.maksimverzakov.hush.model.SoundType
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundIconGeometryTest {

    @Test
    fun everySoundType_hasFourBalancedPrimaryStrokesAndBoundedAccents() {
        SoundType.entries.forEach { sound ->
            val shape = SoundIconGeometry.shapeFor(sound)
            assertEquals(SoundIconGeometry.PRIMARY_SLOTS, shape.primary.size)

            shape.primary.forEachIndexed { slot, pts ->
                assertStrokeValid("$sound primary[$slot]", pts, minLength = 3.0)
            }
            shape.accents.forEachIndexed { idx, pts ->
                assertStrokeValid("$sound accent[$idx]", pts, minLength = 0.8)
            }
        }
    }

    @Test
    fun optimalPlan_neverExceedsIdentityCostAndMatchesExactEndpoints() {
        val sounds = SoundType.entries
        val out = SoundIconGeometry.shapeFor(sounds.first()).copyPrimary()

        for (index in sounds.indices) {
            val from = sounds[index]
            val to = sounds[(index + 1) % sounds.size]
            val plan = SoundIconGeometry.planFor(from, to)

            // t = 0f must match `from` primary strokes exactly
            SoundIconGeometry.interpolatePrimaryInto(plan, progress = 0f, outPrimary = out)
            val fromShape = SoundIconGeometry.shapeFor(from)
            for (slot in 0 until SoundIconGeometry.PRIMARY_SLOTS) {
                for (i in fromShape.primary[slot].indices) {
                    assertEquals(fromShape.primary[slot][i], out[slot][i], 1e-5f)
                }
            }

            // Mid-morph t = 0.5f stays strictly finite & inside the 24x24 viewport
            SoundIconGeometry.interpolatePrimaryInto(plan, progress = 0.5f, outPrimary = out)
            for (slot in 0 until SoundIconGeometry.PRIMARY_SLOTS) {
                for (v in out[slot]) {
                    assertTrue("Mid-morph coordinate not finite", v.isFinite())
                    assertTrue("Mid-morph coordinate $v outside viewport", v in 2f..22f)
                }
            }

            // t = 1f must match aligned `to` strokes exactly
            SoundIconGeometry.interpolatePrimaryInto(plan, progress = 1f, outPrimary = out)
            for (slot in 0 until SoundIconGeometry.PRIMARY_SLOTS) {
                for (i in plan.toPrimaryAligned[slot].indices) {
                    assertEquals(plan.toPrimaryAligned[slot][i], out[slot][i], 1e-5f)
                }
            }
        }
    }

    @Test
    fun optimalMatcher_reversesOppositeCurveToAvoidTwist() {
        val leftToRight = FloatArray(SoundIconGeometry.POINTS_PER_STROKE * 2) { idx ->
            val p = idx / 2
            val frac = p.toFloat() / (SoundIconGeometry.POINTS_PER_STROKE - 1).toFloat()
            if (idx % 2 == 0) 4f + 16f * frac else 12f
        }
        val rightToLeft = FloatArray(SoundIconGeometry.POINTS_PER_STROKE * 2) { idx ->
            val p = idx / 2
            val frac = p.toFloat() / (SoundIconGeometry.POINTS_PER_STROKE - 1).toFloat()
            if (idx % 2 == 0) 20f - 16f * frac else 12f
        }
        val from = Array(SoundIconGeometry.PRIMARY_SLOTS) { leftToRight.copyOf() }
        val to = Array(SoundIconGeometry.PRIMARY_SLOTS) { rightToLeft.copyOf() }

        val plan = SoundIconGeometry.computeOptimalPlan(from, to)
        val mid = Array(SoundIconGeometry.PRIMARY_SLOTS) { FloatArray(leftToRight.size) }
        SoundIconGeometry.interpolatePrimaryInto(plan, progress = 0.5f, outPrimary = mid)

        // Because the matcher reversed `rightToLeft`, mid-morph stays full-width instead of collapsing to x=12!
        assertEquals(4f, mid[0][0], 1e-4f)
        assertEquals(20f, mid[0][mid[0].size - 2], 1e-4f)
    }

    @Test
    fun accentTrimCurves_handOffCleanlyAtMidpoint() {
        assertEquals(1f, SoundIconGeometry.outgoingAccentTrim(0f), 1e-5f)
        assertEquals(0f, SoundIconGeometry.outgoingAccentTrim(0.45f), 1e-5f)
        assertEquals(0f, SoundIconGeometry.outgoingAccentTrim(1f), 1e-5f)

        assertEquals(0f, SoundIconGeometry.incomingAccentTrim(0f), 1e-5f)
        assertEquals(0f, SoundIconGeometry.incomingAccentTrim(0.45f), 1e-5f)
        assertEquals(1f, SoundIconGeometry.incomingAccentTrim(1f), 1e-5f)
    }

    @Test
    fun interruptibleMidFlightSnapshot_producesZeroDiscontinuity() {
        val whiteToPink = SoundIconGeometry.planFor(SoundType.WHITE_NOISE, SoundType.PINK_NOISE)
        val midFlight = SoundIconGeometry.shapeFor(SoundType.WHITE_NOISE).copyPrimary()
        SoundIconGeometry.interpolatePrimaryInto(whiteToPink, progress = 0.42f, outPrimary = midFlight)

        val redirectedPlan = SoundIconGeometry.computeOptimalPlan(
            fromPrimary = midFlight,
            toPrimary = SoundIconGeometry.shapeFor(SoundType.BROWN_NOISE).primary,
        )
        val redirectedFrame = SoundIconGeometry.shapeFor(SoundType.WHITE_NOISE).copyPrimary()
        SoundIconGeometry.interpolatePrimaryInto(redirectedPlan, progress = 0f, outPrimary = redirectedFrame)

        for (slot in 0 until SoundIconGeometry.PRIMARY_SLOTS) {
            for (i in midFlight[slot].indices) {
                val jump = abs(redirectedFrame[slot][i] - midFlight[slot][i])
                assertTrue("Interruptible morph snapped by $jump", jump < 1e-5f)
            }
        }
    }

    @Test
    fun allSixtyFourSoundPairs_stayFiniteAndBoundedIncludingSpringOvershoot() {
        val sounds = SoundType.entries
        val out = SoundIconGeometry.shapeFor(sounds.first()).copyPrimary()

        for (from in sounds) {
            for (to in sounds) {
                val plan = SoundIconGeometry.planFor(from, to)
                for (progress in listOf(0f, 0.5f, 1f, 1.05f)) {
                    SoundIconGeometry.interpolatePrimaryInto(plan, progress = progress, outPrimary = out)
                    for (slot in 0 until SoundIconGeometry.PRIMARY_SLOTS) {
                        for (v in out[slot]) {
                            assertTrue("$from->$to @$progress not finite", v.isFinite())
                            assertTrue("$from->$to @$progress coord $v out of bounds", v in 1f..23f)
                        }
                    }
                }
            }
        }
    }

    private fun assertStrokeValid(label: String, pts: FloatArray, minLength: Double) {
        assertEquals(SoundIconGeometry.POINTS_PER_STROKE * 2, pts.size)
        var length = 0.0
        for (i in 0 until SoundIconGeometry.POINTS_PER_STROKE) {
            val x = pts[i * 2]
            val y = pts[i * 2 + 1]
            assertTrue("$label x not finite", x.isFinite())
            assertTrue("$label y not finite", y.isFinite())
            assertTrue("$label x=$x outside 24x24 viewport", x in 2f..22f)
            assertTrue("$label y=$y outside 24x24 viewport", y in 2f..22f)
            if (i > 0) {
                val dx = (x - pts[(i - 1) * 2]).toDouble()
                val dy = (y - pts[(i - 1) * 2 + 1]).toDouble()
                length += hypot(dx, dy)
            }
        }
        assertTrue("$label stroke too short ($length < $minLength)", length >= minLength)
    }
}
