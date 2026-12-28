package io.github.maksimverzakov.hush.audio.service

import android.graphics.Bitmap
import androidx.compose.ui.graphics.toArgb
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.ui.theme.DarkBackground
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NotificationArtTest {
    private fun Bitmap.pixels() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

    @Test
    fun everySound_hasItsOwnTwoColorPicture() {
        for (fillsCard in listOf(true, false)) {
            val art = NotificationArt(fillsCard)
            val pictures = SoundType.entries.map { art.of(it).pixels() }
            for (picture in pictures) assertEquals(2, picture.distinct().size)
            assertEquals(pictures.size, pictures.map { it.contentHashCode() }.distinct().size)
        }
    }

    @Test
    fun cardPicture_staysEmptyBehindTheText() {
        val art = NotificationArt(fillsCard = true)
        for (sound in SoundType.entries) {
            val picture = art.of(sound)
            val pixels = picture.pixels()
            val textEnd = picture.width / 3
            for (y in 0 until picture.height) for (x in 0 until textEnd) {
                assertEquals("$sound", DarkBackground.toArgb(), pixels[y * picture.width + x])
            }
            assertTrue("$sound", pixels.any { it != DarkBackground.toArgb() })
        }
    }

    @Test
    fun samePicture_isDrawnOnce() {
        val art = NotificationArt()
        assertSame(art.of(SoundType.RAIN), art.of(SoundType.RAIN))
    }
}
