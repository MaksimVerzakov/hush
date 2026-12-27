package io.github.maksimverzakov.hush.audio.dsp

import io.github.maksimverzakov.hush.model.SoundType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Generates continuous mono procedural audio samples in approximately [-0.8, 0.8].
 * Implementations must never allocate on the hot [nextSample] path.
 */
interface NoiseGenerator {
    fun nextSample(): Float
}

object SoundGeneratorFactory {
    fun create(soundType: SoundType, sampleRate: Int, seed: Long): NoiseGenerator = when (soundType) {
        SoundType.WHITE_NOISE -> WhiteNoiseGenerator(sampleRate, seed)
        SoundType.BROWN_NOISE -> BrownNoiseGenerator(sampleRate, seed)
        SoundType.FAN -> FanGenerator(sampleRate, seed)
        SoundType.AIRCRAFT_CABIN -> AircraftCabinGenerator(sampleRate, seed)
        SoundType.RAIN -> RainGenerator(sampleRate, seed)
        SoundType.WOMB -> WombGenerator(sampleRate, seed)
    }
}

/**
 * Gentle, full-spectrum white noise with subtle ultra-high roll-off (10 kHz) and DC block
 * so it remains smooth and non-fatiguing over overnight Bluetooth playback.
 */
class WhiteNoiseGenerator(sampleRate: Int, seed: Long) : NoiseGenerator {
    private val rng = FastRandom(seed)
    private val lowPass = OnePoleLowPass(sampleRate, cutoffHz = 10_000f)
    private val dcBlock = OnePoleHighPass(sampleRate, cutoffHz = 40f)

    override fun nextSample(): Float {
        val raw = rng.nextBipolarFloat()
        return dcBlock.process(lowPass.process(raw)) * 0.34f
    }
}

/**
 * Deep, velvety Brownian (1/f^2) noise using a sample-rate-compensated leaky integrator
 * and a 28 Hz high-pass filter to prevent speaker woofer DC drift.
 */
class BrownNoiseGenerator(sampleRate: Int, seed: Long) : NoiseGenerator {
    private val rng = FastRandom(seed)
    private val leak = exp(-2.0 * PI * 14.0 / sampleRate.toDouble()).toFloat()
    private val stepGain = (44_100f / sampleRate.toFloat().coerceAtLeast(8_000f)) * 0.048f
    private val dcBlock = OnePoleHighPass(sampleRate, cutoffHz = 28f)
    private val warmRollOff = OnePoleLowPass(sampleRate, cutoffHz = 1_100f)
    private var integrator = 0f

    override fun nextSample(): Float {
        val white = rng.nextBipolarFloat()
        integrator = (integrator + white * stepGain) * leak
        // Clamp internal state conservatively to keep long overnight runs rock-stable
        integrator = integrator.coerceIn(-2f, 2f)
        return warmRollOff.process(dcBlock.process(integrator)) * 0.72f
    }
}

/**
 * Steady bedroom box-fan sound: warm band-shaped airflow + subtle low motor hum
 * + slow organic breeze amplitude modulation.
 */
class FanGenerator(sampleRate: Int, seed: Long) : NoiseGenerator {
    private val rng = FastRandom(seed)
    private val pink = PinkNoiseFilter()
    private val bodyLowPass = BiquadFilter(sampleRate).configureLowPass(cutoffHz = 620f, q = 0.65f)
    private val airBandPass = BiquadFilter(sampleRate).configureBandPass(centerHz = 320f, q = 0.8f)
    private val dcBlock = OnePoleHighPass(sampleRate, cutoffHz = 35f)

    private val twoPiOverSr = (2.0 * PI / sampleRate.toDouble())
    private var humPhase = 0.0
    private var lfoPhase = 0.0
    private val humInc = twoPiOverSr * 114.0
    private val lfoInc = twoPiOverSr * 0.19

    override fun nextSample(): Float {
        val pinkSample = pink.process(rng.nextBipolarFloat())
        val airflow = bodyLowPass.process(pinkSample) * 0.85f + airBandPass.process(pinkSample) * 0.35f

        val hum = (sin(humPhase) * 0.022 + sin(humPhase * 2.0) * 0.008).toFloat()
        val lfo = 1.0f + (sin(lfoPhase) * 0.055).toFloat()

        humPhase += humInc
        if (humPhase >= TWO_PI) humPhase -= TWO_PI
        lfoPhase += lfoInc
        if (lfoPhase >= TWO_PI) lfoPhase -= TWO_PI

        return dcBlock.process((airflow + hum) * lfo) * 0.78f
    }

    companion object {
        private const val TWO_PI = 2.0 * PI
    }
}

/**
 * Cruising aircraft cabin ambience: deep turbine/fuselage rumble + gentle cabin warmth
 * + quiet overhead air-vent sheen with very slow atmospheric drift.
 */
class AircraftCabinGenerator(sampleRate: Int, seed: Long) : NoiseGenerator {
    private val rng = FastRandom(seed)
    private val pink = PinkNoiseFilter()
    private val rumbleFilter = BiquadFilter(sampleRate).configureLowPass(cutoffHz = 230f, q = 0.85f)
    private val cabinResonance = BiquadFilter(sampleRate).configureBandPass(centerHz = 105f, q = 1.6f)
    private val airVentFilter = BiquadFilter(sampleRate).configureBandPass(centerHz = 1_550f, q = 0.9f)
    private val dcBlock = OnePoleHighPass(sampleRate, cutoffHz = 26f)

    private val lfoInc = 2.0 * PI * 0.085 / sampleRate.toDouble()
    private var lfoPhase = 0.0

    override fun nextSample(): Float {
        val white = rng.nextBipolarFloat()
        val pinkSample = pink.process(white)

        val rumble = rumbleFilter.process(pinkSample) * 1.05f
        val resonance = cabinResonance.process(pinkSample) * 0.38f
        val vent = airVentFilter.process(white) * 0.045f
        val drift = 1.0f + (sin(lfoPhase) * 0.04).toFloat()

        lfoPhase += lfoInc
        if (lfoPhase >= TWO_PI) lfoPhase -= TWO_PI

        return dcBlock.process((rumble + resonance + vent) * drift) * 0.76f
    }

    companion object {
        private const val TWO_PI = 2.0 * PI
    }
}

/**
 * Natural steady rainfall: pink-noise rain sheet + distant low wash + stochastic
 * soft droplet impulses (zero loops, zero heap allocations per sample).
 */
class RainGenerator(sampleRate: Int, seed: Long) : NoiseGenerator {
    private val sr = sampleRate.toFloat().coerceAtLeast(8_000f)
    private val rng = FastRandom(seed)
    private val pink = PinkNoiseFilter()

    private val rainSheetHp = BiquadFilter(sampleRate).configureHighPass(cutoffHz = 420f, q = 0.7f)
    private val rainSheetLp = BiquadFilter(sampleRate).configureLowPass(cutoffHz = 5_800f, q = 0.7f)
    private val distantWashLp = OnePoleLowPass(sampleRate, cutoffHz = 220f)
    private val dcBlock = OnePoleHighPass(sampleRate, cutoffHz = 35f)

    // Fixed pool of droplet resonators to avoid any per-sample object allocation
    private val dropCount = 8
    private val dropAmp = FloatArray(dropCount)
    private val dropDecay = FloatArray(dropCount)
    private val dropPhase = FloatArray(dropCount)
    private val dropPhaseInc = FloatArray(dropCount)
    private val dropTriggerProb = 26f / sr // ~26 soft droplets/sec per channel
    private var nextDropSlot = 0

    override fun nextSample(): Float {
        val white = rng.nextBipolarFloat()
        val pinkSample = pink.process(white)

        val sheet = rainSheetLp.process(rainSheetHp.process(pinkSample)) * 0.58f
        val wash = distantWashLp.process(pinkSample) * 0.38f

        if (rng.nextUnitFloat() < dropTriggerProb) {
            val slot = nextDropSlot
            nextDropSlot = (nextDropSlot + 1) % dropCount
            val freqHz = 950f + rng.nextUnitFloat() * 2_800f
            val decaySeconds = 0.012f + rng.nextUnitFloat() * 0.032f
            dropAmp[slot] = 0.06f + rng.nextUnitFloat() * 0.14f
            dropDecay[slot] = exp(-1.0 / (decaySeconds * sr)).toFloat()
            dropPhase[slot] = 0f
            dropPhaseInc[slot] = (2.0 * PI * freqHz / sr).toFloat()
        }

        var drops = 0f
        for (i in 0 until dropCount) {
            val amp = dropAmp[i]
            if (amp > 0.0004f) {
                val p = dropPhase[i]
                // Damped ping blended with a tiny noise splash
                drops += amp * (sin(p.toDouble()).toFloat() * 0.65f + white * 0.35f)
                dropPhase[i] = p + dropPhaseInc[i]
                dropAmp[i] = amp * dropDecay[i]
            } else {
                dropAmp[i] = 0f
            }
        }

        return dcBlock.process(sheet + wash + drops) * 0.72f
    }
}

/**
 * Warm, deeply muffled intrauterine fluid whoosh with slow rhythmic swell.
 * Deliberately excludes a distinct heartbeat sound (explicitly out of scope for v1).
 */
class WombGenerator(sampleRate: Int, seed: Long) : NoiseGenerator {
    private val rng = FastRandom(seed)
    private val pink = PinkNoiseFilter()
    private val lowPassStage1 = BiquadFilter(sampleRate).configureLowPass(cutoffHz = 230f, q = 0.72f)
    private val lowPassStage2 = OnePoleLowPass(sampleRate, cutoffHz = 190f)
    private val warmthResonance = BiquadFilter(sampleRate).configureBandPass(centerHz = 135f, q = 1.1f)
    private val dcBlock = OnePoleHighPass(sampleRate, cutoffHz = 24f)

    private val swellInc = 2.0 * PI * 0.24 / sampleRate.toDouble()
    private var swellPhase = 0.0

    override fun nextSample(): Float {
        val pinkSample = pink.process(rng.nextBipolarFloat())
        val muffled = lowPassStage2.process(lowPassStage1.process(pinkSample))
        val warm = warmthResonance.process(pinkSample) * 0.28f

        // Smooth sinusoidal whoosh modulation (0.82 .. 1.18)
        val swell = 1.0f + (0.18 * (0.5 * (1.0 - cos(swellPhase)) * 2.0 - 1.0)).toFloat()
        swellPhase += swellInc
        if (swellPhase >= TWO_PI) swellPhase -= TWO_PI

        return dcBlock.process((muffled * 1.15f + warm) * swell) * 0.85f
    }

    companion object {
        private const val TWO_PI = 2.0 * PI
    }
}
