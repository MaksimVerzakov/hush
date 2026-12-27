package io.github.maksimverzakov.hush.ui.components

import io.github.maksimverzakov.hush.model.SoundType
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundIconGeometryTest {

    @Test
    fun everySoundType_hasSixBoundedNonDegenerateStrokesInViewport() {
        SoundType.entries.forEach { sound ->
            val shape = SoundIconGeometry.shapeFor(sound)
            assertEquals(SoundIconGeometry.STROKE_SLOTS, shape.strokes.size)

            shape.strokes.forEachIndexed { slot, pts ->
                assertEquals(SoundIconGeometry.POINTS_PER_STROKE * 2, pts.size)
                var length = 0.0
                for (i in 0 until SoundIconGeometry.POINTS_PER_STROKE) {
                    val x = pts[i * 2]
                    val y = pts[i * 2 + 1]
                    assertTrue("$sound slot $slot x not finite", x.isFinite())
                    assertTrue("$sound slot $slot y not finite", y.isFinite())
                    assertTrue("$sound slot $slot x=$x outside 24x24 viewport", x in 2f..22f)
                    assertTrue("$sound slot $slot y=$y outside 24x24 viewport", y in 2f..22f)
                    if (i > 0) {
                        val dx = (x - pts[(i - 1) * 2]).toDouble()
                        val dy = (y - pts[(i - 1) * 2 + 1]).toDouble()
                        length += hypot(dx, dy)
                    }
                }
                assertTrue("$sound slot $slot stroke is degenerate (length=$length)", length > 0.8)
            }
        }
    }

    @Test
    fun interpolateInto_matchesExactEndpointsAndStaysBoundedMidMorph() {
        val sounds = SoundType.entries
        val out = SoundIconGeometry.shapeFor(sounds.first()).deepCopy()

        for (index in sounds.indices) {
            val from = SoundIconGeometry.shapeFor(sounds[index])
            val to = SoundIconGeometry.shapeFor(sounds[(index + 1) % sounds.size])

            // t = 0f must match `from` exactly
            SoundIconGeometry.interpolateInto(from, to, progress = 0f, out = out)
            for (slot in 0 until SoundIconGeometry.STROKE_SLOTS) {
                for (i in from.strokes[slot].indices) {
                    assertEquals(from.strokes[slot][i], out.strokes[slot][i], 1e-5f)
                }
            }

            // Mid-morph t = 0.5f must stay strictly finite & within viewport bounds
            SoundIconGeometry.interpolateInto(from, to, progress = 0.5f, out = out)
            for (slot in 0 until SoundIconGeometry.STROKE_SLOTS) {
                for (i in out.strokes[slot].indices) {
                    val v = out.strokes[slot][i]
                    assertTrue("Mid-morph value not finite", v.isFinite())
                    assertTrue("Mid-morph coordinate $v outside viewport", v in 2f..22f)
                }
            }

            // t = 1f must match `to` exactly
            SoundIconGeometry.interpolateInto(from, to, progress = 1f, out = out)
            for (slot in 0 until SoundIconGeometry.STROKE_SLOTS) {
                for (i in to.strokes[slot].indices) {
                    assertEquals(to.strokes[slot][i], out.strokes[slot][i], 1e-5f)
                }
            }
        }
    }

    @Test
    fun interruptibleMidFlightSnapshot_producesZeroDiscontinuity() {
        val white = SoundIconGeometry.shapeFor(SoundType.WHITE_NOISE)
        val pink = SoundIconGeometry.shapeFor(SoundType.PINK_NOISE)
        val brown = SoundIconGeometry.shapeFor(SoundType.BROWN_NOISE)

        // Interrupt White -> Pink halfway at t = 0.45 and redirect to Brown
        val midFlight = white.deepCopy()
        SoundIconGeometry.interpolateInto(white, pink, progress = 0.45f, out = midFlight)

        val redirectedStart = midFlight.deepCopy()
        val redirectedFrame = midFlight.deepCopy()
        SoundIconGeometry.interpolateInto(redirectedStart, brown, progress = 0f, out = redirectedFrame)

        for (slot in 0 until SoundIconGeometry.STROKE_SLOTS) {
            for (i in midFlight.strokes[slot].indices) {
                val jump = abs(redirectedFrame.strokes[slot][i] - midFlight.strokes[slot][i])
                assertTrue("Interruptible morph snapped by $jump", jump < 1e-5f)
            }
        }
    }
}
