package io.github.maksimverzakov.hush.ui.pixel

import io.github.maksimverzakov.hush.model.SoundType
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelFieldTest {
    private val width = 103
    private val height = 223

    private fun draw(sound: SoundType, t: Double, w: Int = width, h: Int = height) =
        ByteArray(w * h).also { PixelField.fill(sound, it, w, h, t) }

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
        // Straight above the centre, over a few columns so a gap in the ring does not hide it.
        return (0 until height / 2 - 36).filter { y ->
            (-3..3).any { cells[y * width + width / 2 + it].toInt() == 1 }
        }.map { height / 2 - it }.filter { it < 80 }.toSet()
    }
}
