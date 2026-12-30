package io.github.maksimverzakov.hush.ui.pixel

import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.ui.commitSteps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelSceneTest {
    private val icons = SoundType.entries.map(PixelArt::icon)

    private fun Sprite.cells() = (0 until size).map { xs[it] to ys[it] }.toSet()

    private fun PixelMorph.cells(progress: Float) = buildSet { forEachCell(progress) { x, y -> add(x to y) } }

    @Test
    fun everyIcon_fitsItsSquare() {
        for (icon in icons) {
            assertEquals(PixelGrid.ICON_SIZE, icon.width)
            assertEquals(PixelGrid.ICON_SIZE, icon.height)
        }
    }

    @Test
    fun everyIconChange_startsAndEndsAsTheExactIcon() {
        icons.indices.forEach { i ->
            val next = icons[(i + 1) % icons.size]
            val morph = PixelMorph.between(icons[i], next)
            assertEquals(icons[i].cells(), morph.cells(0f))
            assertEquals(next.cells(), morph.cells(1f))
        }
    }

    @Test
    fun everyIconChange_keepsInkAndMovesInSmallSteps() {
        icons.indices.forEach { i ->
            val next = icons[(i + 1) % icons.size]
            val morph = PixelMorph.between(icons[i], next)
            val least = minOf(icons[i].size, next.size) * 0.5
            for (step in 0..20) assertTrue(morph.cells(step / 20f).size >= least)
            for (cell in 0 until morph.count) for (step in 0 until 100) {
                val a = morph.cellAt(cell, step / 100f)
                val b = morph.cellAt(cell, (step + 1) / 100f)
                assertTrue(kotlin.math.abs((a shr 16) - (b shr 16)) <= 2)
            }
        }
    }

    @Test
    fun enlargedChange_startsAndEndsAsTheExactEnlargedSprite() {
        // Different widths, odd and even, like the sound names.
        val sprites = listOf(PixelArt.duration("30:00"), PixelArt.duration("∞"), PixelArt.duration("1:00:00"), icons[0])
        for (scale in 1..2) for (from in sprites) for (to in sprites) {
            val morph = PixelMorph.centered(from, to, 64, scale)
            assertEquals(from.enlarged(scale).centeredAt(64).cells(), morph.cells(0f))
            assertEquals(to.enlarged(scale).centeredAt(64).cells(), morph.cells(1f))
        }
    }

    @Test
    fun cheapestMatching_findsTheLowestTotal() {
        val cost = arrayOf(
            doubleArrayOf(4.0, 1.0, 3.0),
            doubleArrayOf(2.0, 0.0, 5.0),
            doubleArrayOf(3.0, 2.0, 2.0),
        )
        val match = PixelMorph.cheapestMatching(cost)
        assertEquals(5.0, match.indices.sumOf { cost[it][match[it]] }, 0.0)
    }

    @Test
    fun durations_keepTheirWidthWhileCounting() {
        assertEquals(PixelArt.duration("29:59").width, PixelArt.duration("11:11").width)
        assertTrue(PixelArt.duration("∞").size > 0)
    }

    @Test
    fun layout_fitsPhonesLandscapeTabletsAndLargeText() {
        val screens = listOf(
            Triple(1080, 2400, 2.625f), Triple(1080, 1920, 3f), Triple(720, 1280, 2f),
            Triple(2400, 1080, 2.625f), Triple(1600, 2560, 2f), Triple(2560, 1600, 2f),
        )
        for ((w, h, density) in screens) for (fontScale in listOf(1f, 2f)) {
            val bar = (24 * density).toInt()
            val grid = PixelGrid.create(w, h, density, fontScale, insetTopPx = bar, insetBottomPx = bar)
            val drawn = listOf(grid.icon, grid.name, grid.timer, grid.timerPreview, grid.button)
            for (area in drawn + grid.previous + grid.next + grid.visualToggle + grid.info) {
                assertTrue("$area on $w x $h at $fontScale", area.left >= 0 && area.left + area.width <= grid.cols)
                assertTrue("$area on $w x $h at $fontScale", area.top >= 0 && area.top + area.height <= grid.rows)
            }
            for (i in drawn.indices) for (j in 0 until i) {
                assertTrue("${drawn[i]} overlaps ${drawn[j]} on $w x $h", !overlap(drawn[i], drawn[j]))
            }
            // Everything but the button belongs to the main circle, and the two circles never touch.
            for (area in listOf(grid.icon, grid.name, grid.timer, grid.timerPreview)) {
                assertTrue(area.top >= grid.main.top && area.top + area.height <= grid.main.top + grid.main.height)
            }
            // The corner buttons stay clear of both circles' contents and of the arrows.
            for (corner in listOf(grid.visualToggle, grid.info)) for (area in drawn + grid.previous + grid.next) {
                assertTrue("$corner overlaps $area on $w x $h at $fontScale", !overlap(corner, area))
            }
            assertTrue("circles touch on $w x $h", !overlap(grid.main, grid.button))
            if (grid.textScale == 1) {
                // The widest name, Brown, reaches 21 cells to each side.
                assertTrue(grid.previous.left + grid.previous.width <= grid.name.centerX - 21)
                assertTrue(grid.next.left >= grid.name.centerX + 21)
            }
            for (touch in listOf(grid.previous, grid.next, grid.visualToggle, grid.info, grid.button)) {
                assertTrue(touch.width * grid.cellPx >= 48 * density)
            }
        }
    }

    @Test
    fun mainCircle_isInTheMiddleOfTheScreen() {
        for (fontScale in listOf(1f, 2f)) {
            val grid = PixelGrid.create(1080, 2424, 2.625f, fontScale, insetTopPx = 130, insetBottomPx = 63)
            assertEquals(grid.rows / 2, grid.main.centerY)
            assertEquals(grid.cols / 2, grid.main.centerX)
        }
    }

    private fun overlap(a: CellRect, b: CellRect) = a.left < b.left + b.width && b.left < a.left + a.width &&
        a.top < b.top + b.height && b.top < a.top + a.height

    @Test
    fun field_swapsCellByCellBetweenSounds_andNeverDimsInk() {
        val grid = PixelGrid.create(1080, 2400, 2.625f, 1f)
        val size = grid.cols * grid.rows
        val frame = FieldFrame(0, 1, ByteArray(size) { 1 }, ByteArray(size))
        fun lit(progress: Float, density: Float = 1f): Int {
            val scene = PixelScene(grid)
            scene.drawField(frame, firstIndex = 0, progress = progress, density = density, ink = INK)
            assertTrue(scene.argb.all { it == 0 || it == INK })
            return scene.argb.count { it == INK }
        }
        assertTrue(lit(0f) > lit(0.5f) && lit(0.5f) > 0)
        assertEquals(0, lit(1f))
        assertTrue(lit(0f, density = 0.35f) < lit(0f) / 2)
    }

    @Test
    fun moon_staysInPlaceAndFillsUpAsItLights() {
        val steps = PixelArt.moon
        assertEquals(1, steps.map { it.width to it.height }.distinct().size)
        steps.zipWithNext { darker, lighter -> assertTrue(lighter.cells().containsAll(darker.cells())) }
        // Unlit is a closed outline of the lit moon.
        assertEquals(steps.last().size, steps.first().size + steps.first().inside.size)
        assertTrue(steps.first().inside.size > 10)
        // It must not look bigger than the info button next to it.
        assertTrue(steps.last().width < PixelArt.info.width && steps.last().height < PixelArt.info.height)
    }

    @Test
    fun closedIcons_hideTheBackgroundInside() {
        val grid = PixelGrid.create(1080, 2400, 2.625f, 1f)
        val icons = SoundType.entries.associateWith(PixelArt::icon)
        val closed = listOf(SoundType.WOMB, SoundType.RAIN, SoundType.OCEAN, SoundType.FAN, SoundType.CAR, SoundType.TRAIN, SoundType.PLANE)
        for (sound in closed) {
            val icon = icons.getValue(sound)
            assertTrue("$sound is not closed", icon.inside.size > 20)
            val scene = PixelScene(grid)
            scene.argb.fill(INK)
            scene.clearInside(icon, icon, 0f, grid.icon)
            assertEquals("$sound", icon.inside.size, scene.argb.count { it == 0 })
        }
        // An open shape holds nothing.
        assertEquals(0, icons.getValue(SoundType.BROWN_NOISE).inside.size)
    }

    @Test
    fun arrows_growAsTheyStretch_andMirrorEachOther() {
        for (arrows in listOf(PixelArt.previous, PixelArt.next)) {
            assertEquals(arrows.sortedBy { it.height }, arrows)
            assertEquals(arrows.size, arrows.map { it.height }.distinct().size)
        }
        PixelArt.previous.zip(PixelArt.next).forEach { (left, right) ->
            val mirrored = right.xs.indices.map { right.width - 1 - right.xs[it] to right.ys[it] }.toSet()
            assertEquals(left.xs.indices.map { left.xs[it] to left.ys[it] }.toSet(), mirrored)
        }
    }

    @Test
    fun sprite_fallsApartCellByCell() {
        val grid = PixelGrid.create(1080, 2400, 2.625f, 1f)
        val time = PixelArt.duration("8:00:00")
        val lit = listOf(1f, 0.6f, 0.2f, 0f).map { density ->
            val scene = PixelScene(grid)
            scene.drawCentered(time, grid.timer, INK, density = density)
            scene.argb.count { it == INK }
        }
        assertEquals(time.size, lit.first())
        assertEquals(0, lit.last())
        assertEquals(lit.sortedDescending().distinct(), lit)
    }

    @Test
    fun drag_commitsOnDistanceOrFlick_butNotWhenPulledBack() {
        assertEquals(1, commitSteps(60f, 0f, 52f))
        assertEquals(-1, commitSteps(-60f, 0f, 52f))
        assertEquals(1, commitSteps(20f, 900f, 52f))
        assertEquals(0, commitSteps(20f, 0f, 52f))
        assertEquals(0, commitSteps(70f, -900f, 52f))
        assertEquals(0, commitSteps(8f, 2_000f, 52f))
    }

    private companion object {
        const val INK = 0x69B8C9E2
    }
}
