package io.github.maksimverzakov.hush.audio.dsp

import io.github.maksimverzakov.hush.model.SoundType
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepSoundSynthesizerTest {

    @Test
    fun allEightSounds_generateBoundedNonSilentGaplessStereoAudio() {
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

            assertTrue("$sound left RMS too quiet: $rmsLeft", rmsLeft > 0.0033)
            assertTrue("$sound right RMS too quiet: $rmsRight", rmsRight > 0.0033)
            assertTrue("$sound RMS too loud/clipped: $rmsLeft", rmsLeft < 0.125)
            assertTrue("$sound DC offset too high: $dcOffset", dcOffset < 0.0033)
            assertTrue("$sound stereo L/R should be decorrelated", stereoDiffRms > 0.00165)
        }
    }

    @Test
    fun spectralCharacter_coloredAndMechanicalSoundsHaveDistinctBrightness() {
        val whiteZcr = measureZeroCrossingRate(SoundType.WHITE_NOISE)
        val pinkZcr = measureZeroCrossingRate(SoundType.PINK_NOISE)
        val brownZcr = measureZeroCrossingRate(SoundType.BROWN_NOISE)
        val rainZcr = measureZeroCrossingRate(SoundType.RAIN)
        val wombZcr = measureZeroCrossingRate(SoundType.WOMB)
        val carZcr = measureZeroCrossingRate(SoundType.CAR)
        val planeZcr = measureZeroCrossingRate(SoundType.PLANE)

        assertTrue(
            "Expected white noise ($whiteZcr) to be brighter than pink noise ($pinkZcr)",
            whiteZcr > pinkZcr * 1.4,
        )
        assertTrue(
            "Expected pink noise ($pinkZcr) to be brighter than brown noise ($brownZcr)",
            pinkZcr > brownZcr * 2.0,
        )
        assertTrue(
            "Expected rain ($rainZcr) to have higher ZCR than womb ($wombZcr)",
            rainZcr > wombZcr * 2.5,
        )
        assertTrue(
            "Expected plane cabin ($planeZcr) to be airier/brighter than car cabin ($carZcr)",
            planeZcr > carZcr * 1.2,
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
            boundaryJump < 0.042f,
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
    fun duckingAndTimerFadeGains_attenuateAndRecoverRenderedAudio() {
        val sampleRate = 44_100
        val frames = 4_096
        val buf = FloatArray(frames * 2)
        val synth = SleepSoundSynthesizer(sampleRate = sampleRate, initialSound = SoundType.WHITE_NOISE)
        synth.setPlaying(true)
        repeat(4) { synth.renderStereo(buf, frames) }

        fun measureRms(): Double {
            synth.renderStereo(buf, frames)
            var sumSq = 0.0
            for (v in buf) sumSq += v * v
            return sqrt(sumSq / buf.size)
        }

        val fullRms = measureRms()

        // Ducking to 0.25f should smoothly attenuate RMS to roughly a quarter
        synth.setDuckingGain(0.25f)
        repeat(4) { synth.renderStereo(buf, frames) }
        val duckedRms = measureRms()
        val duckRatio = duckedRms / fullRms
        assertTrue("Expected ducked RMS ratio near 0.25 (got $duckRatio)", duckRatio in 0.15..0.35)

        // Restoring ducking gain to 1f recovers full volume
        synth.setDuckingGain(1f)
        repeat(4) { synth.renderStereo(buf, frames) }
        val recoveredRms = measureRms()
        assertTrue("Expected recovered RMS near full ($fullRms vs $recoveredRms)", recoveredRms > fullRms * 0.8)

        // Timer fade gain to 0f attenuates smoothly to near-silence
        synth.setTimerFadeGain(0f)
        repeat(8) { synth.renderStereo(buf, frames) }
        val fadedRms = measureRms()
        assertTrue("Expected near-silent output when timer fade gain is 0 (got $fadedRms)", fadedRms < 0.00033)
    }

    @Test
    fun fastRandomAndSoftClip_handleEdgeInputsSafely() {
        val rng = FastRandom(seed = 0L)
        val samples = FloatArray(128) { rng.nextBipolarFloat() }
        assertTrue("Zero seed must fall back to non-degenerate sequence", samples.toSet().size > 100)
        assertTrue("All bipolar samples must stay in [-1, 1]", samples.all { it in -1f..1f })

        assertEquals(0f, softClip(Float.NaN), 0f)
        assertEquals(0f, softClip(Float.POSITIVE_INFINITY), 0f)
        assertEquals(0f, softClip(Float.NEGATIVE_INFINITY), 0f)
        assertTrue(softClip(100f) in 0.99f..1f)
        assertTrue(softClip(-100f) in -1f..-0.99f)
    }

    @Test
    fun renderStereo_handlesZeroFramesUndersizedBufferAndRapidSoundSwitches() {
        val synth = SleepSoundSynthesizer(sampleRate = 44_100, initialSound = SoundType.WHITE_NOISE)
        val buf = FloatArray(2_048 * 2)

        // Zero frames is a valid no-op
        synth.renderStereo(buf, frameCount = 0)

        // Undersized buffer must throw IllegalArgumentException
        var threw = false
        try {
            synth.renderStereo(FloatArray(4), frameCount = 4)
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("Expected IllegalArgumentException for undersized output buffer", threw)

        // Switching while paused stays silent, then rapid mid-crossfade switch stays finite & bounded
        synth.setSound(SoundType.RAIN)
        synth.renderStereo(buf, frameCount = 2_048)
        assertTrue(buf.all { it == 0f })

        synth.setPlaying(true)
        repeat(3) { synth.renderStereo(buf, frameCount = 2_048) }
        synth.setSound(SoundType.FAN)
        synth.renderStereo(buf, frameCount = 512)
        synth.setSound(SoundType.PLANE)
        repeat(4) {
            synth.renderStereo(buf, frameCount = 2_048)
            assertTrue(buf.all { it.isFinite() && it in -1f..1f })
        }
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

    /**
     * Strict volume-normalization guardrail (see AGENTS.md §6 and SECURITY.md §4).
     * Automatically gates EVERY sound in [SoundType.entries] — including future additions —
     * so switching sounds never causes sudden loudness jumps or goes inaudible on small speakers.
     */
    @Test
    fun everySound_isNormalizedToTargetLoudnessAndAudibleAbove100Hz() {
        val sampleRate = 44_100
        val warmupFrames = sampleRate / 2
        val measureFrames = sampleRate * 3 // ~3 seconds (3+ womb cardiac cycles)
        val buf = FloatArray(measureFrames * 2)

        val loudnessBySound = mutableMapOf<SoundType, Double>()
        val highEnergyRatioBySound = mutableMapOf<SoundType, Double>()

        SoundType.entries.forEach { sound ->
            val synth = SleepSoundSynthesizer(sampleRate = sampleRate, initialSound = sound)
            synth.setPlaying(true)
            synth.renderStereo(FloatArray(warmupFrames * 2), warmupFrames)
            synth.renderStereo(buf, measureFrames)

            val aWeight = AWeightingFilter(sampleRate)
            val hp100 = BiquadFilter(sampleRate).configureHighPass(cutoffHz = 100f, q = 0.7071f)

            var weightedSq = 0.0
            var totalSq = 0.0
            var above100Sq = 0.0

            for (frame in 0 until measureFrames) {
                val mono = (buf[frame * 2] + buf[frame * 2 + 1]) * 0.5f
                val aw = aWeight.process(mono)
                val hi = hp100.process(mono)
                weightedSq += aw * aw
                totalSq += mono * mono
                above100Sq += hi * hi
            }

            val rmsWeighted = sqrt(weightedSq / measureFrames).coerceAtLeast(1e-9)
            val dbA = 20.0 * log10(rmsWeighted)
            val ratioAbove100 = if (totalSq > 0.0) above100Sq / totalSq else 0.0

            loudnessBySound[sound] = dbA
            highEnergyRatioBySound[sound] = ratioAbove100
        }

        val minDb = loudnessBySound.values.min()
        val maxDb = loudnessBySound.values.max()
        val spreadDb = maxDb - minDb
        val summary = loudnessBySound.entries.joinToString { (sound, db) ->
            val pct = (highEnergyRatioBySound[sound]!! * 100.0).toInt()
            "${sound.name}=%.1f dBA (%d%% >100Hz)".format(db, pct)
        }
        val spreadText = "%.1f".format(spreadDb)

        val targetText = "%.1f ± %.1f dBA".format(TARGET_LOUDNESS_DBA, MAX_TARGET_DEVIATION_DB)
        val maxSpreadText = "%.1f dB".format(MAX_CATALOG_SPREAD_DB)
        val minHighPctText = "%.0f%%".format(MIN_ENERGY_RATIO_ABOVE_100HZ * 100.0)

        loudnessBySound.forEach { (sound, db) ->
            val deviation = abs(db - TARGET_LOUDNESS_DBA)
            val dbText = "%.1f dBA".format(db)
            assertTrue(
                "Expected $sound within $targetText (got $dbText): $summary",
                deviation <= MAX_TARGET_DEVIATION_DB,
            )
        }
        assertTrue(
            "Expected all ${SoundType.entries.size} sounds within $maxSpreadText A-weighted spread (got $spreadText dB): $summary",
            spreadDb <= MAX_CATALOG_SPREAD_DB,
        )
        highEnergyRatioBySound.forEach { (sound, ratio) ->
            assertTrue(
                "Expected $sound to have >= $minHighPctText energy above 100 Hz for small speakers ($summary)",
                ratio >= MIN_ENERGY_RATIO_ABOVE_100HZ,
            )
        }
    }

    companion object {
        private const val TARGET_LOUDNESS_DBA = -44.7
        private const val MAX_TARGET_DEVIATION_DB = 1.0
        private const val MAX_CATALOG_SPREAD_DB = 1.5
        private const val MIN_ENERGY_RATIO_ABOVE_100HZ = 0.35
    }

    /**
     * IEC 61672 A-weighting cascade (4 high-pass poles + 2 low-pass poles normalized to 0 dB at 1 kHz).
     */
    private class AWeightingFilter(sampleRate: Int) {
        private val hp1 = OnePoleHighPass(sampleRate, cutoffHz = 20.6f)
        private val hp2 = OnePoleHighPass(sampleRate, cutoffHz = 20.6f)
        private val hp3 = OnePoleHighPass(sampleRate, cutoffHz = 107.7f)
        private val hp4 = OnePoleHighPass(sampleRate, cutoffHz = 737.9f)
        private val lp1 = OnePoleLowPass(sampleRate, cutoffHz = 12_194f)
        private val lp2 = OnePoleLowPass(sampleRate, cutoffHz = 12_194f)
        // Unity gain calibration at 1 kHz (compensates cascade attenuation at 1 kHz)
        private val gainAt1kHz = 1.2589f

        fun process(x: Float): Float {
            var y = hp1.process(x)
            y = hp2.process(y)
            y = hp3.process(y)
            y = hp4.process(y)
            y = lp1.process(y)
            y = lp2.process(y)
            return y * gainAt1kHz
        }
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
