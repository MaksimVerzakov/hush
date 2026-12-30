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
        SoundType.PINK_NOISE -> PinkNoiseGenerator(sampleRate, seed)
        SoundType.BROWN_NOISE -> BrownNoiseGenerator(sampleRate, seed)
        SoundType.WOMB -> WombGenerator(sampleRate, seed)
        SoundType.RAIN -> RainGenerator(sampleRate, seed)
        SoundType.OCEAN -> OceanGenerator(sampleRate, seed)
        SoundType.FAN -> FanGenerator(sampleRate, seed)
        SoundType.CAR -> CarGenerator(sampleRate, seed)
        SoundType.TRAIN -> TrainGenerator(sampleRate, seed)
        SoundType.PLANE -> PlaneGenerator(sampleRate, seed)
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
        return dcBlock.process(lowPass.process(raw)) * 0.130f
    }
}

/**
 * Silky, balanced 1/f (-3 dB/octave) pink noise using Paul Kellet's 7-stage filter,
 * softened with a 7.5 kHz low-pass roll-off and 35 Hz DC block for warm overnight listening.
 */
class PinkNoiseGenerator(sampleRate: Int, seed: Long) : NoiseGenerator {
    private val rng = FastRandom(seed)
    private val pink = PinkNoiseFilter()
    private val warmRollOff = OnePoleLowPass(sampleRate, cutoffHz = 7_500f)
    private val dcBlock = OnePoleHighPass(sampleRate, cutoffHz = 35f)

    override fun nextSample(): Float {
        val sample = pink.process(rng.nextBipolarFloat())
        return dcBlock.process(warmRollOff.process(sample)) * 0.475f
    }
}

/**
 * Deep, velvety Brownian (1/f^2) noise using a sample-rate-compensated leaky integrator,
 * gentle warm low-mid body for small Bluetooth speakers, and a 38 Hz high-pass filter to
 * prevent speaker woofer DC drift.
 */
class BrownNoiseGenerator(sampleRate: Int, seed: Long) : NoiseGenerator {
    private val rng = FastRandom(seed)
    private val pink = PinkNoiseFilter()
    private val leak = exp(-2.0 * PI * 18.0 / sampleRate.toDouble()).toFloat()
    private val stepGain = (44_100f / sampleRate.toFloat().coerceAtLeast(8_000f)) * 0.052f
    private val dcBlock = OnePoleHighPass(sampleRate, cutoffHz = 38f)
    private val warmRollOff = OnePoleLowPass(sampleRate, cutoffHz = 1_050f)
    private val speakerWarmthBand = BiquadFilter(sampleRate).configureBandPass(centerHz = 190f, q = 0.72f)
    private var integrator = 0f

    override fun nextSample(): Float {
        val white = rng.nextBipolarFloat()
        integrator = (integrator + white * stepGain) * leak
        // Clamp internal state conservatively to keep long overnight runs rock-stable
        integrator = integrator.coerceIn(-2f, 2f)
        val deepBrown = warmRollOff.process(dcBlock.process(integrator)) * 0.78f
        val warmBody = speakerWarmthBand.process(pink.process(white)) * 0.48f
        return (deepBrown + warmBody) * 0.95f
    }
}

/**
 * Warm, deeply muffled intrauterine fluid ambience with a gentle resting maternal
 * lub-dub heartbeat rhythm (~66 BPM) and submerged arterial blood-flow swoosh.
 */
class WombGenerator(sampleRate: Int, seed: Long) : NoiseGenerator {
    private val sr = sampleRate.toDouble().coerceAtLeast(8_000.0)
    private val rng = FastRandom(seed)
    private val pink = PinkNoiseFilter()

    private val fluidLowPass1 = BiquadFilter(sampleRate).configureLowPass(cutoffHz = 340f, q = 0.70f)
    private val fluidLowPass2 = OnePoleLowPass(sampleRate, cutoffHz = 280f)
    private val arterialBand = BiquadFilter(sampleRate).configureBandPass(centerHz = 260f, q = 0.72f)
    private val cocoonOutLp = OnePoleLowPass(sampleRate, cutoffHz = 420f)
    private val dcBlock = OnePoleHighPass(sampleRate, cutoffHz = 48f)

    // Resting maternal rhythm (~66 BPM -> 0.909 s per cycle).
    // Deterministic phase start keeps L/R channels phase-aligned on the centered heartbeat pulse.
    private val cycleSamples = sr * (60.0 / 66.0)
    private var cyclePos = 0.0

    private val breathInc = TWO_PI * 0.22 / sr
    private var breathPhase = 0.0

    // Sub-low pitch-gliding oscillator phase for muffled lub & dub thumps
    private var thumpPhase = 0.0

    override fun nextSample(): Float {
        val pinkSample = pink.process(rng.nextBipolarFloat())
        val baseFluid = fluidLowPass2.process(fluidLowPass1.process(pinkSample))
        val arterialNoise = arterialBand.process(pinkSample)

        val tSec = cyclePos / sr
        cyclePos += 1.0
        if (cyclePos >= cycleSamples) {
            cyclePos -= cycleSamples
            thumpPhase = 0.0
        }

        // Gentle lub-dub muffled thump + warm arterial whoosh surge
        var thumpEnv = 0.0
        var thumpFreqHz = 52.0
        var whooshBoost = 0.0

        when {
            // "Lub" (primary muffled thump: 0.00s .. 0.11s)
            tSec < 0.11 -> {
                val u = tSec / 0.11
                thumpEnv = 0.5 * (1.0 - cos(TWO_PI * u)) * 0.24
                thumpFreqHz = 82.0 - 26.0 * u
            }
            // "Dub" (slightly softer secondary thump: 0.25s .. 0.34s)
            tSec in 0.25..0.34 -> {
                val u = (tSec - 0.25) / 0.09
                thumpEnv = 0.5 * (1.0 - cos(TWO_PI * u)) * 0.17
                thumpFreqHz = 92.0 - 28.0 * u
            }
        }

        // Arterial fluid whoosh swells softly right behind lub and dub (makes rhythm clear on phone & JBL)
        if (tSec in 0.03..0.24) {
            val u = (tSec - 0.03) / 0.21
            whooshBoost = 0.5 * (1.0 - cos(TWO_PI * u)) * 0.52
        } else if (tSec in 0.27..0.44) {
            val u = (tSec - 0.27) / 0.17
            whooshBoost = 0.5 * (1.0 - cos(TWO_PI * u)) * 0.30
        }

        val thumpSample = if (thumpEnv > 0.0001) {
            thumpPhase += TWO_PI * thumpFreqHz / sr
            if (thumpPhase >= TWO_PI) thumpPhase -= TWO_PI
            // Fundamental + warm 2nd harmonic (~110-180 Hz) keeps the pulse clear on small JBL speakers
            ((sin(thumpPhase) * 0.58 + sin(thumpPhase * 2.0) * 0.42) * thumpEnv).toFloat()
        } else {
            thumpPhase = 0.0
            0f
        }

        val breath = 1.0f + (sin(breathPhase) * 0.08).toFloat()
        breathPhase += breathInc
        if (breathPhase >= TWO_PI) breathPhase -= TWO_PI

        val fluid = baseFluid * (1.0f + whooshBoost.toFloat() * 0.60f) * breath
        val swoosh = arterialNoise * (0.68f + whooshBoost.toFloat() * 1.45f)
        val combined = fluid * 0.85f + swoosh + thumpSample * 1.05f

        return dcBlock.process(cocoonOutLp.process(combined)) * 2.55f
    }

    companion object {
        private const val TWO_PI = 2.0 * PI
    }
}

/**
 * Natural steady rainfall built purely from layered filtered broadband noise (zero sine oscillators):
 * - Distant warm rain wash (low-passed pink noise)
 * - Steady rain curtain with subtle organic gust modulation
 * - Stochastic filtered-noise micro-bursts for soft surface patter (fine & heavier drops)
 */
class RainGenerator(sampleRate: Int, seed: Long) : NoiseGenerator {
    private val sr = sampleRate.toFloat().coerceAtLeast(8_000f)
    private val rng = FastRandom(seed)
    private val pink = PinkNoiseFilter()

    private val distantWashLp = OnePoleLowPass(sampleRate, cutoffHz = 420f)
    private val curtainHp = BiquadFilter(sampleRate).configureHighPass(cutoffHz = 520f, q = 0.65f)
    private val curtainLp = BiquadFilter(sampleRate).configureLowPass(cutoffHz = 4_600f, q = 0.65f)

    // Two organic filtered-noise patter bands (no tonal sine pings)
    private val fineDropBand = BiquadFilter(sampleRate).configureBandPass(centerHz = 2_600f, q = 0.95f)
    private val heavyDropBand = BiquadFilter(sampleRate).configureBandPass(centerHz = 1_100f, q = 0.85f)
    private val finalWarmLp = OnePoleLowPass(sampleRate, cutoffHz = 6_400f)
    private val dcBlock = OnePoleHighPass(sampleRate, cutoffHz = 35f)

    private val gustInc1 = 2.0 * PI * 0.11 / sampleRate.toDouble()
    private val gustInc2 = 2.0 * PI * 0.067 / sampleRate.toDouble()
    private var gustPhase1 = (rng.nextUnitFloat() * TWO_PI)
    private var gustPhase2 = (rng.nextUnitFloat() * TWO_PI)

    // Allocation-free stochastic noise-burst envelopes for fine & heavier raindrop patter
    private val fineTriggerProb = 55f / sr
    private var fineEnv = 0f
    private var fineDecay = exp(-1.0 / (0.004 * sr)).toFloat()

    private val heavyTriggerProb = 14f / sr
    private var heavyTargetEnv = 0f
    private var heavySmoothedEnv = 0f
    private var heavyDecay = exp(-1.0 / (0.011 * sr)).toFloat()
    private val heavyAttackAlpha = (1.0 - exp(-1.0 / (0.0015 * sr))).toFloat()

    override fun nextSample(): Float {
        val whiteBed = rng.nextBipolarFloat()
        val whiteDrop = rng.nextBipolarFloat()
        val pinkSample = pink.process(whiteBed)

        val gust = 1.0f + (sin(gustPhase1) * 0.045 + sin(gustPhase2) * 0.035).toFloat()
        gustPhase1 += gustInc1
        if (gustPhase1 >= TWO_PI) gustPhase1 -= TWO_PI
        gustPhase2 += gustInc2
        if (gustPhase2 >= TWO_PI) gustPhase2 -= TWO_PI

        val wash = distantWashLp.process(pinkSample) * 0.56f
        val curtain = curtainLp.process(curtainHp.process(pinkSample)) * 0.64f * gust

        // Fine droplet splatter (short filtered noise burst)
        if (rng.nextUnitFloat() < fineTriggerProb) {
            val strength = 0.25f + rng.nextUnitFloat() * 0.55f
            if (strength > fineEnv) fineEnv = strength
            val decaySec = 0.0022 + rng.nextUnitFloat() * 0.0045
            fineDecay = exp(-1.0 / (decaySec * sr)).toFloat()
        }
        fineEnv *= fineDecay
        val fineDrops = fineDropBand.process(whiteDrop * fineEnv) * 0.34f

        // Heavier soft droplets (smoothed attack + mid-band filtered noise burst)
        if (rng.nextUnitFloat() < heavyTriggerProb) {
            val strength = 0.30f + rng.nextUnitFloat() * 0.65f
            if (strength > heavyTargetEnv) heavyTargetEnv = strength
            val decaySec = 0.007 + rng.nextUnitFloat() * 0.011
            heavyDecay = exp(-1.0 / (decaySec * sr)).toFloat()
        }
        heavyTargetEnv *= heavyDecay
        heavySmoothedEnv += heavyAttackAlpha * (heavyTargetEnv - heavySmoothedEnv)
        val heavyDrops = heavyDropBand.process(whiteDrop * heavySmoothedEnv) * 0.42f

        val combined = wash + curtain + fineDrops + heavyDrops
        return dcBlock.process(finalWarmLp.process(combined)) * 0.84f
    }

    companion object {
        private const val TWO_PI = 2.0 * PI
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

        return dcBlock.process((airflow + hum) * lfo) * 1.18f
    }

    companion object {
        private const val TWO_PI = 2.0 * PI
    }
}

/**
 * Enclosed highway car-cabin sound:
 * - Warm tire-on-asphalt road roar with slow pavement undulation
 * - Subdued cruising engine purr (~76 Hz + warm harmonics) with subtle road-grade drift
 * - Soft sealed-window aerodynamic hush
 */
class CarGenerator(sampleRate: Int, seed: Long) : NoiseGenerator {
    private val sr = sampleRate.toDouble().coerceAtLeast(8_000.0)
    private val rng = FastRandom(seed)
    private val pink = PinkNoiseFilter()

    private val roadLowPass = BiquadFilter(sampleRate).configureLowPass(cutoffHz = 440f, q = 0.65f)
    private val asphaltBody = BiquadFilter(sampleRate).configureBandPass(centerHz = 185f, q = 0.72f)
    private val cabinWind = BiquadFilter(sampleRate).configureBandPass(centerHz = 780f, q = 0.75f)
    private val cabinRollOff = OnePoleLowPass(sampleRate, cutoffHz = 1_350f)
    private val dcBlock = OnePoleHighPass(sampleRate, cutoffHz = 38f)

    private val twoPiOverSr = TWO_PI / sr
    private var enginePhase = 0.0
    private var gradeLfoPhase = rng.nextUnitFloat() * TWO_PI
    private var roadLfoPhase1 = rng.nextUnitFloat() * TWO_PI
    private var roadLfoPhase2 = rng.nextUnitFloat() * TWO_PI

    private val gradeLfoInc = twoPiOverSr * 0.08
    private val roadLfoInc1 = twoPiOverSr * 0.13
    private val roadLfoInc2 = twoPiOverSr * 0.21

    override fun nextSample(): Float {
        val pinkSample = pink.process(rng.nextBipolarFloat())

        val roadMod = 1.0f + (sin(roadLfoPhase1) * 0.035 + sin(roadLfoPhase2) * 0.025).toFloat()
        roadLfoPhase1 += roadLfoInc1
        if (roadLfoPhase1 >= TWO_PI) roadLfoPhase1 -= TWO_PI
        roadLfoPhase2 += roadLfoInc2
        if (roadLfoPhase2 >= TWO_PI) roadLfoPhase2 -= TWO_PI

        val gradeDriftHz = sin(gradeLfoPhase) * 1.1
        gradeLfoPhase += gradeLfoInc
        if (gradeLfoPhase >= TWO_PI) gradeLfoPhase -= TWO_PI

        val engineFreq = 76.0 + gradeDriftHz
        enginePhase += twoPiOverSr * engineFreq
        if (enginePhase >= TWO_PI) enginePhase -= TWO_PI

        val roadRoar = (roadLowPass.process(pinkSample) * 0.80f + asphaltBody.process(pinkSample) * 0.62f) * roadMod
        val windHush = cabinWind.process(pinkSample) * 0.24f
        val enginePurr = (
            sin(enginePhase) * 0.026 +
                sin(enginePhase * 2.0) * 0.015 +
                sin(enginePhase * 3.0) * 0.006
            ).toFloat()

        val combined = roadRoar + windHush + enginePurr
        return dcBlock.process(cabinRollOff.process(combined)) * 1.42f
    }

    companion object {
        private const val TWO_PI = 2.0 * PI
    }
}

/**
 * Commercial jetliner cruising cabin ambience:
 * - Broad, silky pressurized cabin airflow and fuselage boundary-layer slipstream
 * - Steady twin-engine fuselage resonance (~92 Hz + gentle beat shimmer)
 * - Warm pressurized cabin floor with ultra-calm high-altitude cruise drift
 */
class PlaneGenerator(sampleRate: Int, seed: Long) : NoiseGenerator {
    private val sr = sampleRate.toDouble().coerceAtLeast(8_000.0)
    private val rng = FastRandom(seed)
    private val pink = PinkNoiseFilter()

    private val cabinFloorLp = OnePoleLowPass(sampleRate, cutoffHz = 190f)
    private val slipstreamLp = BiquadFilter(sampleRate).configureLowPass(cutoffHz = 1_650f, q = 0.62f)
    private val airVentBand = BiquadFilter(sampleRate).configureBandPass(centerHz = 950f, q = 0.68f)
    private val turbineBed = BiquadFilter(sampleRate).configureBandPass(centerHz = 240f, q = 1.35f)
    private val cabinOutLp = OnePoleLowPass(sampleRate, cutoffHz = 3_400f)
    private val dcBlock = OnePoleHighPass(sampleRate, cutoffHz = 38f)

    private val twoPiOverSr = TWO_PI / sr
    private var engineLeftPhase = 0.0
    private var engineRightPhase = 0.0
    private var cruiseLfoPhase1 = rng.nextUnitFloat() * TWO_PI
    private var cruiseLfoPhase2 = rng.nextUnitFloat() * TWO_PI

    private val engineLeftInc = twoPiOverSr * 92.0
    private val engineRightInc = twoPiOverSr * 92.35
    private val cruiseLfoInc1 = twoPiOverSr * 0.055
    private val cruiseLfoInc2 = twoPiOverSr * 0.089

    override fun nextSample(): Float {
        val pinkSample = pink.process(rng.nextBipolarFloat())

        val cruiseMod = 1.0f + (sin(cruiseLfoPhase1) * 0.022 + sin(cruiseLfoPhase2) * 0.014).toFloat()
        cruiseLfoPhase1 += cruiseLfoInc1
        if (cruiseLfoPhase1 >= TWO_PI) cruiseLfoPhase1 -= TWO_PI
        cruiseLfoPhase2 += cruiseLfoInc2
        if (cruiseLfoPhase2 >= TWO_PI) cruiseLfoPhase2 -= TWO_PI

        engineLeftPhase += engineLeftInc
        if (engineLeftPhase >= TWO_PI) engineLeftPhase -= TWO_PI
        engineRightPhase += engineRightInc
        if (engineRightPhase >= TWO_PI) engineRightPhase -= TWO_PI

        val cabinFloor = cabinFloorLp.process(pinkSample) * 0.52f
        val slipstream = (slipstreamLp.process(pinkSample) * 0.64f + airVentBand.process(pinkSample) * 0.34f) * cruiseMod
        val turbineNoise = turbineBed.process(pinkSample) * 0.36f
        val twinDrone = (
            (sin(engineLeftPhase) + sin(engineRightPhase)) * 0.012 +
                sin(engineLeftPhase * 2.0) * 0.008
            ).toFloat()

        val combined = cabinFloor + slipstream + turbineNoise + twinDrone
        return dcBlock.process(cabinOutLp.process(combined)) * 0.76f
    }

    companion object {
        private const val TWO_PI = 2.0 * PI
    }
}

/**
 * Calm surf heard from the beach, built from filtered noise only:
 * - A low, distant sea that never stops
 * - One wave after another, each a little different: a deep swell, the break, then foam running out
 *
 * A wave starts before the last one has run out, so the sound rises and falls but never goes silent.
 */
class OceanGenerator(sampleRate: Int, seed: Long) : NoiseGenerator {
    private val sr = sampleRate.toFloat().coerceAtLeast(8_000f)
    private val rng = FastRandom(seed)

    // Both channels must hear the same waves, so their timing has its own seed.
    private val waveRng = FastRandom(WAVE_SEED)
    private val pink = PinkNoiseFilter()

    private val seaLp = BiquadFilter(sampleRate).configureLowPass(cutoffHz = 420f, q = 0.6f)
    private val swellLp = BiquadFilter(sampleRate).configureLowPass(cutoffHz = 620f, q = 0.6f)
    private val breakBand = BiquadFilter(sampleRate).configureBandPass(centerHz = 1_000f, q = 0.5f)
    private val foamHp = BiquadFilter(sampleRate).configureHighPass(cutoffHz = 1_900f, q = 0.6f)
    private val foamLp = OnePoleLowPass(sampleRate, cutoffHz = 4_800f)
    private val dcBlock = OnePoleHighPass(sampleRate, cutoffHz = 38f)

    // Age, length and strength of the waves that can be heard at once.
    private val ages = FloatArray(WAVES)
    private val lengths = FloatArray(WAVES)
    private val strengths = FloatArray(WAVES)
    private var turn = 0
    private var untilNext = 0f

    // Waves change slowly, so their levels are worked out every [BLOCK] samples and glide in between.
    private val blockSec = BLOCK / sr
    private var blockLeft = 0
    private var swell = 0f
    private var breaking = 0f
    private var foam = 0f
    private var swellStep = 0f
    private var breakingStep = 0f
    private var foamStep = 0f

    init {
        // Start with one wave coming in and one running out, not with an empty sea.
        addWave(age = 6.7f)
        addWave(age = 1.3f)
        untilNext = 4.9f
        measure()
        swell += swellStep * BLOCK
        breaking += breakingStep * BLOCK
        foam += foamStep * BLOCK
    }

    override fun nextSample(): Float {
        if (blockLeft == 0) {
            measure()
            blockLeft = BLOCK
        }
        blockLeft--
        swell += swellStep
        breaking += breakingStep
        foam += foamStep

        val pinkSample = pink.process(rng.nextBipolarFloat())
        val combined = seaLp.process(pinkSample) * 0.62f +
            swellLp.process(pinkSample) * swell * 0.80f +
            breakBand.process(pinkSample) * (0.13f + breaking) * 0.70f +
            foamLp.process(foamHp.process(pinkSample)) * foam * 0.58f
        return dcBlock.process(combined) * LEVEL
    }

    private fun addWave(age: Float) {
        ages[turn] = age
        lengths[turn] = 10.5f + waveRng.nextUnitFloat() * 3.5f
        strengths[turn] = 0.72f + waveRng.nextUnitFloat() * 0.28f
        turn = (turn + 1) % WAVES
        untilNext = 5.2f + waveRng.nextUnitFloat() * 2.6f
    }

    /** Moves every wave on by one block and aims the three levels at where they will be then. */
    private fun measure() {
        untilNext -= blockSec
        if (untilNext <= 0f) addWave(age = 0f)
        var swellTo = 0f
        var breakingTo = 0f
        var foamTo = 0f
        for (i in 0 until WAVES) {
            if (strengths[i] == 0f) continue
            ages[i] += blockSec
            val u = ages[i] / lengths[i]
            swellTo += strengths[i] * hump(u, 0f, 0.36f, 0.85f)
            breakingTo += strengths[i] * hump(u, 0.12f, 0.42f, 0.95f)
            foamTo += strengths[i] * hump(u, 0.26f, 0.50f, 1f)
        }
        swellStep = (swellTo - swell) / BLOCK
        breakingStep = (breakingTo - breaking) / BLOCK
        foamStep = (foamTo - foam) / BLOCK
    }

    /** Rises from [from] to 1 at [peak] and falls back to 0 at [to], level at all three. */
    private fun hump(u: Float, from: Float, peak: Float, to: Float): Float {
        if (u <= from || u >= to) return 0f
        val x = if (u < peak) (u - from) / (peak - from) else (to - u) / (to - peak)
        return x * x * (3f - 2f * x)
    }

    companion object {
        private const val WAVES = 4
        private const val BLOCK = 64
        private const val WAVE_SEED = 0x2F0CEA4L
        private const val LEVEL = 1.07f
    }
}

/**
 * A sleeping car on a night train:
 * - Deep, muffled rolling rumble with a slow sway
 * - Soft air along the outside of the car
 * - The wheels crossing the rail joints: two soft knocks, two fainter ones from the next car, a rest
 */
class TrainGenerator(sampleRate: Int, seed: Long) : NoiseGenerator {
    private val sr = sampleRate.toDouble().coerceAtLeast(8_000.0)
    private val rng = FastRandom(seed)
    private val pink = PinkNoiseFilter()

    private val rumbleLp = BiquadFilter(sampleRate).configureLowPass(cutoffHz = 300f, q = 0.65f)
    private val floorBand = BiquadFilter(sampleRate).configureBandPass(centerHz = 210f, q = 0.8f)
    private val airBand = BiquadFilter(sampleRate).configureBandPass(centerHz = 900f, q = 0.6f)
    private val knockBand = BiquadFilter(sampleRate).configureBandPass(centerHz = 340f, q = 0.9f)
    private val cabinLp = OnePoleLowPass(sampleRate, cutoffHz = 1_500f)
    private val dcBlock = OnePoleHighPass(sampleRate, cutoffHz = 38f)

    // Both channels start the rhythm together, so the knocks sit in the middle.
    private var railSec = 0.0
    private var paceSec = 0.0
    private val step = 1.0 / sr

    private var knockPhase = 0.0
    private var swayPhase = 0.0
    private val swayInc = TWO_PI * 0.17 / sr

    override fun nextSample(): Float {
        val pinkSample = pink.process(rng.nextBipolarFloat())

        // The train speeds up and slows down by a few percent, too slowly to notice as such.
        val pace = 1.0 + sin(paceSec * TWO_PI / 47.0) * 0.03
        paceSec += step
        if (paceSec >= 47.0) paceSec -= 47.0
        railSec += step * pace
        if (railSec >= RAIL_SEC) railSec -= RAIL_SEC

        var knock = 0.0
        for (i in KNOCK_AT.indices) {
            val since = railSec - KNOCK_AT[i]
            if (since < 0.0 || since > KNOCK_SEC) continue
            // A rounded start and a short tail: a knock felt through a mattress, not a click.
            val u = since / KNOCK_SEC
            val env = if (u < 0.12) 0.5 * (1.0 - cos(PI * u / 0.12)) else (1.0 - u) / 0.88 * exp(-(u - 0.12) * 3.2)
            knock += env * KNOCK_LEVEL[i]
        }
        val thump = if (knock > 0.0001) {
            knockPhase += TWO_PI * 88.0 / sr
            if (knockPhase >= TWO_PI) knockPhase -= TWO_PI
            (sin(knockPhase) * 0.070 + sin(knockPhase * 2.0) * 0.055) * knock
        } else {
            knockPhase = 0.0
            0.0
        }

        val sway = 1.0f + (sin(swayPhase) * 0.05).toFloat()
        swayPhase += swayInc
        if (swayPhase >= TWO_PI) swayPhase -= TWO_PI

        val rolling = (rumbleLp.process(pinkSample) * 0.86f + floorBand.process(pinkSample) * 0.50f) * sway
        val air = airBand.process(pinkSample) * 0.22f
        val clack = knockBand.process(pinkSample) * knock.toFloat() * 2.1f

        return dcBlock.process(cabinLp.process(rolling + air + clack + thump.toFloat())) * LEVEL
    }

    companion object {
        private const val TWO_PI = 2.0 * PI
        private const val LEVEL = 1.56f

        /** One 25 m rail at about 56 km/h. */
        private const val RAIL_SEC = 1.6
        private const val KNOCK_SEC = 0.13
        private val KNOCK_AT = doubleArrayOf(0.10, 0.26, 0.56, 0.72)
        private val KNOCK_LEVEL = doubleArrayOf(1.0, 0.85, 0.55, 0.45)
    }
}
