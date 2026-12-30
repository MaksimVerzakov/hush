package io.github.maksimverzakov.hush.ui.pixel

import io.github.maksimverzakov.hush.model.SoundType
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelFieldTest {
    @Test
    fun road_isAlwaysCenteredUnderTheCar_andWindsAhead() {
        val grid = PixelGrid.create(1080, 2424, 2.625f, 1f, insetTopPx = 130, insetBottomPx = 63)
        val space = FieldSpace(grid.cols, grid.rows, grid.main.centerX, grid.main.centerY, grid.main.width / 2)
        val cells = ByteArray(grid.cols * grid.rows)
        // The middle between the innermost road edges, where both are drawn in this row.
        fun middle(y: Int): Double? {
            val row = (0 until grid.cols).filter { cells[y * grid.cols + it].toInt() == 1 && it != grid.main.centerX }
            val left = row.lastOrNull { it < grid.main.centerX - 5 } ?: return null
            val right = row.firstOrNull { it > grid.main.centerX + 5 } ?: return null
            return (left + right) / 2.0
        }
        val wheels = grid.icon.top + 20
        var furthest = 0.0
        var seen = 0
        for (step in 0 until 60) {
            PixelField.fill(SoundType.CAR, cells, space, 40 + step * 0.7, Emission.Always)
            middle(wheels)?.let {
                seen++
                assertEquals("at step $step", grid.main.centerX.toDouble(), it, 1.0)
            }
            val ahead = (0 until grid.cols).filter { cells[(wheels - 58) * grid.cols + it].toInt() == 1 }
            if (ahead.isNotEmpty()) furthest = maxOf(furthest, kotlin.math.abs(ahead.average() - grid.main.centerX))
        }
        assertTrue("the edges are hardly ever drawn beside the wheels", seen > 10)
        assertTrue("the road hardly winds: $furthest", furthest > 6)
    }

    private val width = 103
    private val height = 223

    private fun space(w: Int = width, h: Int = height) = FieldSpace(w, h, w / 2, h * 2 / 5, 38)

    private fun draw(
        sound: SoundType,
        t: Double,
        w: Int = width,
        h: Int = height,
        emission: Emission = Emission.Always,
    ) = ByteArray(w * h).also { PixelField.fill(sound, it, space(w, h), t, emission) }

    @Test
    fun pause_letsEverySoundRunOut_andResumeStartsItAgain() {
        val paused = Emission.Always.pausedAt(40.0)
        val resumed = paused.resumedAt(60.0)
        for (sound in SoundType.entries) {
            fun lit(t: Double, emission: Emission) = draw(sound, t, emission = emission).sum()
            assertArrayEquals("$sound jumps on pause", draw(sound, 40.0), draw(sound, 40.0, emission = paused))
            assertTrue("$sound keeps going", lit(42.0, paused) < lit(42.0, Emission.Always))
            assertEquals("$sound never ends", 0, lit(80.0, paused))
            assertTrue("$sound does not come back", lit(75.0, resumed) > 0)
        }
        assertEquals(0, draw(SoundType.RAIN, 40.0, emission = Emission.Never).sum())
    }

    @Test
    fun secondPause_doesNotBringBackWhatTheFirstOneHeld() {
        val emission = Emission.Always.pausedAt(10.0).resumedAt(12.0).pausedAt(13.0)
        assertTrue(emission.includes(9.0) && emission.includes(12.5))
        assertFalse(emission.includes(11.0) || emission.includes(14.0))
    }

    @Test
    fun plane_groundScrollsDownAsOnePiece() {
        // Every frame moves it by exactly one cell, however long it has been flying.
        val step = 1.0 / PixelField.GROUND_SPEED
        var t = 40.0
        var last = draw(SoundType.PLANE, t)
        repeat(60) {
            t += step
            val now = draw(SoundType.PLANE, t)
            assertArrayEquals(last.copyOf((height - 1) * width), now.copyOfRange(width, height * width))
            last = now
        }
    }

    @Test
    fun train_viaductPassesInWholeCells_whileTheMoonStaysPut() {
        val step = 1.0 / PixelField.GROUND_SPEED
        val s = space()
        val rail = s.centerY - 7
        // Below the rail, left of the piers' misty ends, everything moves left by one cell per frame.
        fun arches(cells: ByteArray) = (rail + 1..rail + 30).map { y -> cells.copyOfRange(y * width, (y + 1) * width) }
        fun moon(cells: ByteArray) = (s.centerY - 80..s.centerY - 64).map { y ->
            cells.copyOfRange(y * width + s.centerX + 14, y * width + s.centerX + 34).sum()
        }
        var t = 40.0
        var last = draw(SoundType.TRAIN, t)
        assertTrue(moon(last).sum() > 60)
        repeat(60) {
            t += step
            val now = draw(SoundType.TRAIN, t)
            arches(last).zip(arches(now)).forEach { (before, after) ->
                assertArrayEquals(before.copyOfRange(1, width), after.copyOf(width - 1))
            }
            last = now
        }
    }

    @Test
    fun everySound_looksTheSameWhenItsSpaceIsReused() {
        // Frames in order, a jump back and one far ahead, also while the picture runs out.
        val times = List(20) { 40.0 + it / 15.0 } + listOf(12.0, 12.05, 3_600.0, 40.0)
        for (emission in listOf(Emission.Always, Emission.Always.pausedAt(40.5))) for (sound in SoundType.entries) {
            val reused = space()
            for (t in times) {
                val cells = ByteArray(width * height)
                PixelField.fill(sound, cells, reused, t, emission)
                assertArrayEquals("$sound at $t", draw(sound, t, emission = emission), cells)
            }
        }
    }

    @Test
    fun wombAndFan_comeFromTheMainCircle() {
        val s = space()
        for (sound in listOf(SoundType.WOMB, SoundType.FAN)) {
            val cells = draw(sound, 40.0)
            for (y in 0 until height) for (x in 0 until width) {
                if (cells[y * width + x].toInt() == 0) continue
                val distance = kotlin.math.hypot((x - s.centerX).toDouble(), (y - s.centerY).toDouble())
                assertTrue("$sound draws inside the circle", distance > s.radius - 2)
            }
        }
    }

    @Test
    fun everySound_staysSparseAndVisible() {
        for (sound in SoundType.entries) {
            for (t in listOf(0.0, 40.0, 3_600.0, 28_800.0)) {
                val lit = draw(sound, t).count { it.toInt() == 1 } * 100.0 / (width * height)
                assertTrue("$sound lights $lit% at $t s", lit in 0.5..10.0)
            }
        }
    }

    @Test
    fun everySound_onlyTurnsCellsOnOrOff_andRepeatsForTheSameTime() {
        for (sound in SoundType.entries) {
            val cells = draw(sound, 12.5)
            assertTrue(cells.all { it.toInt() == 0 || it.toInt() == 1 })
            assertArrayEquals("$sound", cells, draw(sound, 12.5))
        }
    }

    @Test
    fun everySound_movesOverTime_andLooksDifferentFromTheOthers() {
        val frames = SoundType.entries.map { draw(it, 40.0) }
        SoundType.entries.forEachIndexed { i, sound ->
            assertFalse("$sound does not move", frames[i].contentEquals(draw(sound, 41.0)))
            for (j in 0 until i) assertFalse(frames[i].contentEquals(frames[j]))
        }
    }

    @Test
    fun everySound_fitsWideAndTinyScreens() {
        for (sound in SoundType.entries) {
            draw(sound, 40.0, w = 286, h = 130)
            draw(sound, 40.0, w = 20, h = 20)
        }
    }

    @Test
    fun womb_repeatsAtTheHeartbeatYouHear() {
        // Rings keep their size from one beat to the next: 60 / 66 of a second apart.
        val now = ringRadii(40.0)
        assertEquals(now, ringRadii(40.0 + 60.0 / 66.0))
        assertFalse(now == ringRadii(40.0 + 30.0 / 66.0))
    }

    private fun ringRadii(t: Double): Set<Int> {
        val cells = draw(SoundType.WOMB, t)
        // Straight below the centre, over a few columns so a gap in the ring does not hide it.
        // Only near the circle: farther out the rings are mostly gaps.
        val center = space()
        return (39..70).filter { r ->
            (-3..3).any { cells[(center.centerY + r) * width + center.centerX + it].toInt() == 1 }
        }.toSet()
    }
}
