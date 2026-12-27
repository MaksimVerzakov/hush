package io.github.maksimverzakov.hush.audio.dsp

import io.github.maksimverzakov.hush.model.SoundType
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepSoundSynthesizerTest {

    @Test
    fun allSixSounds_generateBoundedNonSilentGaplessStereoAudio() {
        val sampleRate = 44_100
        val chunkFrames = 2_048
        val buffer = FloatArray(chunkFrames * 2)

        SoundType.entries.forEach { sound ->
            val synth = SleepSoundSynthesizer(sampleRate = sampleRate, initialSound = sound)
            synth.setPlaying(true)

            // Warm up past start ramp (~120 ms)
            repeat(4) { synth.renderStereo(buffer, chunkFrames) }

            var sumSquaresLeft = 0.0
            var sumSquaresRight = 0.0
            var meanLeft = 0.0
            var diffChannelEnergy = 0.0
            var totalFrames = 0

            // Render ~1 second across multiple consecutive chunks to check continuity & stability
            repeat(20) {
                synth.renderStereo(buffer, chunkFrames)
                for (frame in 0 until chunkFrames) {
                    val left = buffer[frame * 2]
                    val right = buffer[frame * 2 + 1]
                    assertTrue("$sound left sample not finite", left.isFinite())
                    assertTrue("$sound right sample not finite", right.isFinite())
                    assertTrue("$sound left out of [-1, 1]: $left", left in -1f..1f)
                    assertTrue("$sound right out of [-1, 1]: $right", right in -1f..1f)

                    sumSquaresLeft += left * left
                    sumSquaresRight += right * right
                    meanLeft += left
                    val diff = left - right
                    diffChannelEnergy += diff * diff
                    totalFrames++
                }
            }

            val rmsLeft = sqrt(sumSquaresLeft / totalFrames)
            val rmsRight = sqrt(sumSquaresRight / totalFrames)
            val dcOffset = abs(meanLeft / totalFrames)
            val stereoDiffRms = sqrt(diffChannelEnergy / totalFrames)

            assertTrue("$sound left RMS too quiet: $rmsLeft", rmsLeft > 0.02)
            assertTrue("$sound right RMS too quiet: $rmsRight", rmsRight > 0.02)
            assertTrue("$sound RMS too loud/clipped: $rmsLeft", rmsLeft < 0.75)
            assertTrue("$sound DC offset too high: $dcOffset", dcOffset < 0.02)
            assertTrue("$sound stereo L/R should be decorrelated", stereoDiffRms > 0.01)
        }
    }

    @Test
    fun spectralCharacter_whiteNoiseIsBrighterThanBrownAndWomb() {
        val whiteZcr = measureZeroCrossingRate(SoundType.WHITE_NOISE)
        val rainZcr = measureZeroCrossingRate(SoundType.RAIN)
        val brownZcr = measureZeroCrossingRate(SoundType.BROWN_NOISE)
        val wombZcr = measureZeroCrossingRate(SoundType.WOMB)

        assertTrue(
            "Expected white noise ($whiteZcr) to have higher ZCR than brown noise ($brownZcr)",
            whiteZcr > brownZcr * 3.0,
        )
        assertTrue(
            "Expected rain ($rainZcr) to have higher ZCR than womb ($wombZcr)",
            rainZcr > wombZcr * 2.5,
        )
    }

    @Test
    fun startAndPauseEnvelopes_rampSmoothlyWithoutClicks() {
        val synth = SleepSoundSynthesizer(sampleRate = 44_100, initialSound = SoundType.WHITE_NOISE)
        val frameCount = 4_096
        val buf = FloatArray(frameCount * 2)

        // Start playback: very first frame should be near zero (fade-in ramp)
        synth.setPlaying(true)
        synth.renderStereo(buf, frameCount)
        assertTrue("First sample should start gently near zero", abs(buf[0]) < 0.01f)
        assertFalse(synth.isSilent)

        // Warm up to steady state
        repeat(3) { synth.renderStereo(buf, frameCount) }

        // Pause playback: should smoothly decay to complete silence within ~150 ms
        synth.setPlaying(false)
        repeat(3) { synth.renderStereo(buf, frameCount) }
        assertTrue("Synthesizer should reach silence after pause ramp", synth.isSilent)

        // Subsequent buffer while paused must be exact zeros
        synth.renderStereo(buf, frameCount)
        assertTrue(buf.all { it == 0f })

        // Resetting envelope before resume ensures clickless fade-in from near-zero
        synth.resetEnvelopeForStart()
        synth.setPlaying(true)
        synth.renderStereo(buf, frameCount)
        assertTrue("Resumed sample should start smoothly near zero", abs(buf[0]) < 0.01f)
    }

    @Test
    fun switchingSoundsWhilePlaying_crossfadesWithoutHardDiscontinuity() {
        val synth = SleepSoundSynthesizer(sampleRate = 44_100, initialSound = SoundType.BROWN_NOISE)
        val chunkFrames = 2_048
        val buf = FloatArray(chunkFrames * 2)

        synth.setPlaying(true)
        repeat(5) { synth.renderStereo(buf, chunkFrames) }
        val lastLeftBeforeSwitch = buf[(chunkFrames - 1) * 2]

        synth.setSound(SoundType.WOMB)
        synth.renderStereo(buf, chunkFrames)
        val firstLeftAfterSwitch = buf[0]

        val boundaryJump = abs(firstLeftAfterSwitch - lastLeftBeforeSwitch)
        assertTrue(
            "Boundary jump during crossfade too large ($boundaryJump)",
            boundaryJump < 0.25f,
        )
    }

    @Test
    fun computeFadeOutGain_followsSmoothOneMinuteCurve() {
        val fadeMs = 60_000L
        assertEquals(1f, SleepSoundSynthesizer.computeFadeOutGain(120_000L, fadeMs), 0.0001f)
        assertEquals(1f, SleepSoundSynthesizer.computeFadeOutGain(60_000L, fadeMs), 0.0001f)
        assertEquals(0.5f, SleepSoundSynthesizer.computeFadeOutGain(30_000L, fadeMs), 0.001f)
        assertEquals(0f, SleepSoundSynthesizer.computeFadeOutGain(0L, fadeMs), 0.0001f)
        assertEquals(0f, SleepSoundSynthesizer.computeFadeOutGain(-500L, fadeMs), 0.0001f)

        // Monotonically decreasing as remaining time approaches 0
        var prev = 1f
        for (sec in 60 downTo 0) {
            val gain = SleepSoundSynthesizer.computeFadeOutGain(sec * 1_000L, fadeMs)
            assertTrue("Fade gain must be non-increasing at ${sec}s", gain <= prev + 0.0001f)
            prev = gain
        }
    }

    @Test
    fun renderStereoPcm16_producesAudible16BitSamples() {
        val synth = SleepSoundSynthesizer(sampleRate = 44_100, initialSound = SoundType.FAN)
        val frames = 2_048
        val pcm = ShortArray(frames * 2)
        val scratch = FloatArray(frames * 2)

        synth.setPlaying(true)
        repeat(4) { synth.renderStereoPcm16(pcm, frames, scratch) }

        val peak = pcm.maxOf { abs(it.toInt()) }
        assertTrue("Expected audible PCM16 peak, got $peak", peak > 1_000)
        assertTrue("PCM16 peak should not hard-clip", peak <= Short.MAX_VALUE)
    }

    @Test
    fun wombGenerator_hasDistinctLubDubRhythmOverQuietRestPhase() {
        val sampleRate = 44_100
        val generator = WombGenerator(sampleRate = sampleRate, seed = 42L)
        val cycleSamples = (sampleRate * (60.0 / 66.0)).toInt()

        // Warm up one full cardiac cycle so filters settle
        repeat(cycleSamples) { generator.nextSample() }

        var beatEnergy = 0.0
        var beatCount = 0
        var restEnergy = 0.0
        var restCount = 0

        // Measure across 4 cycles: lub-dub window (0.00..0.38s) vs calm rest window (0.50..0.88s)
        repeat(4) {
            for (i in 0 until cycleSamples) {
                val sample = generator.nextSample().toDouble()
                val tSec = i.toDouble() / sampleRate.toDouble()
                if (tSec in 0.0..0.38) {
                    beatEnergy += sample * sample
                    beatCount++
                } else if (tSec in 0.50..0.88) {
                    restEnergy += sample * sample
                    restCount++
                }
            }
        }

        val beatRms = sqrt(beatEnergy / beatCount)
        val restRms = sqrt(restEnergy / restCount)
        assertTrue(
            "Expected Womb lub-dub window RMS ($beatRms) to clearly exceed rest phase RMS ($restRms)",
            beatRms > restRms * 1.35,
        )
    }

    private fun measureZeroCrossingRate(sound: SoundType): Double {
        val sampleRate = 44_100
        val frames = 16_384
        val buf = FloatArray(frames * 2)
        val synth = SleepSoundSynthesizer(sampleRate = sampleRate, initialSound = sound)
        synth.setPlaying(true)
        // Warm up filters & play ramp
        synth.renderStereo(buf, frames)
        synth.renderStereo(buf, frames)

        var crossings = 0
        var prev = buf[0]
        for (frame in 1 until frames) {
            val current = buf[frame * 2]
            if ((prev >= 0f && current < 0f) || (prev < 0f && current >= 0f)) {
                crossings++
            }
            prev = current
        }
        return crossings.toDouble() / frames.toDouble()
    }
}
