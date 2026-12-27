package io.github.maksimverzakov.hush.ui.components

import io.github.maksimverzakov.hush.model.SoundType
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AcousticTurbulenceFieldTest {

    @Test
    fun everySound_producesNormalizedFiniteScalarFieldWithVisibleTexture() {
        val width = 48
        val height = 96
        val buffer = FloatArray(width * height)

        for (sound in SoundType.entries) {
            AcousticTurbulenceField.fillScalarField(
                soundType = sound,
                outBuffer = buffer,
                width = width,
                height = height,
                timeSec = 3.2f,
            )

            var minVal = Float.POSITIVE_INFINITY
            var maxVal = Float.NEGATIVE_INFINITY
            var sum = 0.0
            for (v in buffer) {
                assertTrue("$sound produced non-finite value $v", v.isFinite())
                assertTrue("$sound value $v out of [0, 1]", v in 0f..1f)
                if (v < minVal) minVal = v
                if (v > maxVal) maxVal = v
                sum += v
            }
            val mean = sum / buffer.size
            assertTrue(
                "$sound should have non-flat texture (min=$minVal, max=$maxVal, mean=$mean)",
                maxVal - minVal > 0.25f && mean in 0.02..0.90,
            )
        }
    }

    @Test
    fun renderBayerPixels_outputsStrictlyTwoColorsAndMorphsCleanly() {
        val width = 32
        val height = 64
        val count = width * height
        val bufA = FloatArray(count)
        val bufB = FloatArray(count)
        val pixels = IntArray(count)
        val lit = 0x33B8C9E2
        val unlit = 0x00000000

        AcousticTurbulenceField.renderBayerPixels(
            width = width,
            height = height,
            soundA = SoundType.RAIN,
            soundB = SoundType.FAN,
            morphProgress = 0.5f,
            timeSec = 4.0f,
            intensityScale = 1.0f,
            litColorArgb = lit,
            unlitColorArgb = unlit,
            bufA = bufA,
            bufB = bufB,
            outPixels = pixels,
        )

        var litCount = 0
        var unlitCount = 0
        for (px in pixels) {
            when (px) {
                lit -> litCount++
                unlit -> unlitCount++
                else -> throw AssertionError("Unexpected color 0x${px.toString(16)} in strict 1-bit output")
            }
        }
        assertEquals(count, litCount + unlitCount)
        assertTrue("Expected both lit ($litCount) and unlit ($unlitCount) pixels", litCount > 0 && unlitCount > 0)
    }

    @Test
    fun distinctSounds_produceDistinctTurbulenceFields() {
        val width = 32
        val height = 64
        val bufFan = FloatArray(width * height)
        val bufRain = FloatArray(width * height)

        AcousticTurbulenceField.fillScalarField(SoundType.FAN, bufFan, width, height, 3.2f)
        AcousticTurbulenceField.fillScalarField(SoundType.RAIN, bufRain, width, height, 3.2f)

        var meanAbsDiff = 0.0
        for (i in bufFan.indices) {
            meanAbsDiff += abs(bufFan[i] - bufRain[i])
        }
        meanAbsDiff /= bufFan.size
        assertTrue("Expected Fan and Rain fields to differ meaningfully (diff=$meanAbsDiff)", meanAbsDiff > 0.05)
    }

    @Test
    fun renderBayerPixels_respectsCenterQuietMaskZeroIntensityAndMorphEndpoints() {
        val width = 48
        val height = 96
        val count = width * height
        val bufA = FloatArray(count)
        val bufB = FloatArray(count)
        val pixelsWithMask = IntArray(count)
        val pixelsNoMask = IntArray(count)
        val lit = 0x33B8C9E2
        val unlit = 0x00000000

        // intensityScale = 0 produces strictly unlit pixels
        AcousticTurbulenceField.renderBayerPixels(
            width, height, SoundType.BROWN_NOISE, null, 0f, 3.2f, 0f,
            lit, unlit, bufA, bufB, pixelsWithMask, applyCenterQuietMask = true,
        )
        assertTrue("Zero intensity must produce all unlit pixels", pixelsWithMask.all { it == unlit })

        // Center quiet mask attenuates lit pixel density in the central control region
        AcousticTurbulenceField.renderBayerPixels(
            width, height, SoundType.PINK_NOISE, null, 0f, 3.2f, 1.0f,
            lit, unlit, bufA, bufB, pixelsWithMask, applyCenterQuietMask = true,
        )
        AcousticTurbulenceField.renderBayerPixels(
            width, height, SoundType.PINK_NOISE, null, 0f, 3.2f, 1.0f,
            lit, unlit, bufA, bufB, pixelsNoMask, applyCenterQuietMask = false,
        )
        var centerLitMasked = 0
        var centerLitUnmasked = 0
        for (y in (height / 3) until (2 * height / 3)) {
            for (x in (width / 3) until (2 * width / 3)) {
                val idx = y * width + x
                if (pixelsWithMask[idx] == lit) centerLitMasked++
                if (pixelsNoMask[idx] == lit) centerLitUnmasked++
            }
        }
        assertTrue(
            "Center quiet mask should reduce central lit pixels ($centerLitMasked vs $centerLitUnmasked)",
            centerLitMasked < centerLitUnmasked,
        )

        // morphProgress = 1f equals rendering soundB directly
        val morphedEnd = IntArray(count)
        val directB = IntArray(count)
        AcousticTurbulenceField.renderBayerPixels(
            width, height, SoundType.WOMB, SoundType.CAR, 1f, 3.2f, 1.0f,
            lit, unlit, bufA, bufB, morphedEnd, applyCenterQuietMask = true,
        )
        AcousticTurbulenceField.renderBayerPixels(
            width, height, SoundType.CAR, null, 0f, 3.2f, 1.0f,
            lit, unlit, bufA, bufB, directB, applyCenterQuietMask = true,
        )
        assertTrue("morphProgress=1f should match direct soundB render", morphedEnd.contentEquals(directB))
    }

    @Test
    fun everySound_animatesOverTime() {
        val width = 32
        val height = 64
        val bufT1 = FloatArray(width * height)
        val bufT2 = FloatArray(width * height)

        for (sound in SoundType.entries) {
            AcousticTurbulenceField.fillScalarField(sound, bufT1, width, height, timeSec = 1.0f)
            AcousticTurbulenceField.fillScalarField(sound, bufT2, width, height, timeSec = 3.5f)
            var diff = 0.0
            for (i in bufT1.indices) diff += abs(bufT1[i] - bufT2[i])
            diff /= bufT1.size
            assertTrue("$sound field should animate over time (mean diff=$diff)", diff > 0.02)
        }
    }
}
