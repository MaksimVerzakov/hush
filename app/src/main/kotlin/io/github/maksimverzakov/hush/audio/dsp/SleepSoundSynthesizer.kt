package io.github.maksimverzakov.hush.audio.dsp

import io.github.maksimverzakov.hush.model.SoundType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Coordinates gapless, click-free stereo synthesis for a single active [SoundType].
 *
 * Guarantees:
 * - Zero audio recordings or loop boundaries (100% procedural).
 * - Smooth cosine fade-in on start and smooth fade-out on pause (no start/stop clicks).
 * - Equal-power crossfade (1.5 s) when switching between sounds while playing, also when the next
 *   switch comes before the last one is done.
 * - Zipper-free gain smoothing for the 1-minute sleep timer fade-out and audio-focus ducking.
 * - Soft-clipped stereo PCM16 output bounded strictly inside [-32767, 32767].
 *
 * Thread-safety: control setters ([setSound], [setPlaying], [setTimerFadeGain], [setDuckingGain])
 * are safe to call from any thread while [renderStereo] / [renderStereoPcm16] runs on the
 * audio thread.
 */
class SleepSoundSynthesizer(
    val sampleRate: Int = DEFAULT_SAMPLE_RATE,
    initialSound: SoundType = SoundType.WHITE_NOISE,
    private val baseSeed: Long = DEFAULT_BASE_SEED,
) {
    @Volatile
    private var requestedSound: SoundType = initialSound

    @Volatile
    private var requestedPlaying: Boolean = false

    @Volatile
    private var targetTimerFadeGain: Float = 1f

    @Volatile
    private var targetDuckingGain: Float = 1f

    private var active: Voice = createVoice(initialSound)

    /** Sounds still fading out behind [active], one place per [SoundType]. */
    private val outgoing = arrayOfNulls<Voice>(SoundType.entries.size)
    private var isCrossfading: Boolean = false

    private val crossfadeStep: Float = 1f / (sampleRate * CROSSFADE_SECONDS).coerceAtLeast(1f)
    private val playRampStep: Float = 1f / (sampleRate * PLAY_RAMP_SECONDS).coerceAtLeast(1f)
    private val gainSmoothAlpha: Float = 1f / (sampleRate * GAIN_SMOOTH_SECONDS).coerceAtLeast(1f)

    private var playEnvelope: Float = 0f
    private var currentTimerFadeGain: Float = 1f
    private var currentDuckingGain: Float = 1f

    fun setSound(sound: SoundType) {
        requestedSound = sound
    }

    fun setPlaying(playing: Boolean) {
        requestedPlaying = playing
    }

    /**
     * Resets the play envelope to silence before starting a fresh AudioTrack stream
     * so every start and resume ramps in smoothly with zero click. A crossfade cut short by the
     * pause does not come back.
     */
    fun resetEnvelopeForStart() {
        playEnvelope = 0f
        finishCrossfade()
    }

    /**
     * Sets the sleep-timer fade multiplier in [0f, 1f].
     * Typically 1f during normal playback and smoothly ramps to 0f over the final 60 seconds.
     */
    fun setTimerFadeGain(gain: Float) {
        targetTimerFadeGain = gain.coerceIn(0f, 1f)
    }

    /** Sets temporary audio-focus ducking gain in [0f, 1f] (e.g., 0.25f when ducking). */
    fun setDuckingGain(gain: Float) {
        targetDuckingGain = gain.coerceIn(0f, 1f)
    }

    /** Returns true once pause has completely ramped down to silence. */
    val isSilent: Boolean
        get() = !requestedPlaying && playEnvelope <= 0.0001f

    /**
     * Renders [frameCount] interleaved stereo float frames (L, R, L, R, ...) into [out].
     * [out] must have size >= [frameCount] * 2.
     */
    fun renderStereo(out: FloatArray, frameCount: Int) {
        require(frameCount >= 0) { "frameCount must be non-negative" }
        require(out.size >= frameCount * 2) {
            "Output buffer too small: need ${frameCount * 2}, got ${out.size}"
        }

        handlePendingSoundSwitch()

        val playingTarget = requestedPlaying
        val timerTarget = targetTimerFadeGain
        val duckTarget = targetDuckingGain

        var outIndex = 0
        for (frame in 0 until frameCount) {
            // Smooth start/stop play envelope with raised-cosine S-curve shaping (zero-slope ends)
            playEnvelope = if (playingTarget) {
                (playEnvelope + playRampStep).coerceAtMost(1f)
            } else {
                (playEnvelope - playRampStep).coerceAtLeast(0f)
            }
            val shapedPlayGain = (0.5 * (1.0 - cos(PI * playEnvelope))).toFloat()

            // Smooth timer fade & ducking gains to prevent zipper noise
            currentTimerFadeGain += (timerTarget - currentTimerFadeGain) * gainSmoothAlpha
            currentDuckingGain += (duckTarget - currentDuckingGain) * gainSmoothAlpha

            val masterGain = shapedPlayGain * currentTimerFadeGain * currentDuckingGain

            if (masterGain <= 0.00001f && !playingTarget) {
                out[outIndex++] = 0f
                out[outIndex++] = 0f
                continue
            }

            var left = active.left.nextSample()
            var right = active.right.nextSample()

            if (isCrossfading) {
                active.level = (active.level + crossfadeStep).coerceAtMost(1f)
                val activeWeight = active.weight()
                left *= activeWeight
                right *= activeWeight
                var power = activeWeight * activeWeight
                for (index in outgoing.indices) {
                    val voice = outgoing[index] ?: continue
                    voice.level -= crossfadeStep
                    if (voice.level <= 0f) {
                        outgoing[index] = null
                        continue
                    }
                    val weight = voice.weight()
                    left += voice.left.nextSample() * weight
                    right += voice.right.nextSample() * weight
                    power += weight * weight
                }
                // Two sounds always add up to full power. This holds it there for three or more.
                val evenOut = 1f / sqrt(power)
                left *= evenOut
                right *= evenOut
                if (active.level >= 1f) finishCrossfade()
            }

            out[outIndex++] = softClip(left * masterGain) * OUTPUT_GAIN
            out[outIndex++] = softClip(right * masterGain) * OUTPUT_GAIN
        }
    }

    /**
     * Renders [frameCount] interleaved stereo 16-bit PCM frames into [pcmOut],
     * reusing [scratchFloat] (length >= frameCount * 2) to stay 100% allocation-free.
     */
    fun renderStereoPcm16(
        pcmOut: ShortArray,
        frameCount: Int,
        scratchFloat: FloatArray = FloatArray(frameCount * 2),
    ) {
        require(pcmOut.size >= frameCount * 2) {
            "PCM buffer too small: need ${frameCount * 2}, got ${pcmOut.size}"
        }
        renderStereo(scratchFloat, frameCount)
        val totalSamples = frameCount * 2
        for (i in 0 until totalSamples) {
            val scaled = (scratchFloat[i].coerceIn(-1f, 1f) * Short.MAX_VALUE).roundToInt()
            pcmOut[i] = scaled.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun handlePendingSoundSwitch() {
        val next = requestedSound
        if (next == active.sound) return

        if (playEnvelope <= 0.001f) {
            finishCrossfade()
            active = createVoice(next)
            return
        }
        // Every sound goes on from the level it has now, so quick switches never jump. Going back
        // to a sound that is still fading out raises that same sound again.
        val returning = outgoing[next.ordinal]
        outgoing[next.ordinal] = null
        outgoing[active.sound.ordinal] = active
        active = returning ?: createVoice(next).also { it.level = 0f }
        isCrossfading = true
    }

    private fun finishCrossfade() {
        outgoing.fill(null)
        active.level = 1f
        isCrossfading = false
    }

    private fun createVoice(sound: SoundType) =
        Voice(sound, createGenerator(sound, channelOffset = 0), createGenerator(sound, channelOffset = 1))

    private fun createGenerator(sound: SoundType, channelOffset: Int): NoiseGenerator {
        // Distinct deterministic seeds per sound and L/R channel for natural stereo decorrelation
        val seed = baseSeed xor
            ((sound.ordinal.toLong() + 1L) * 0x9E3779B97F4A7C15uL.toLong()) xor
            (channelOffset.toLong() * 0xBF58476D1CE4E5B9uL.toLong())
        return SoundGeneratorFactory.create(sound, sampleRate, seed)
    }

    /** One sound in stereo and how far it is faded in, from 0 to 1. */
    private class Voice(val sound: SoundType, val left: NoiseGenerator, val right: NoiseGenerator) {
        var level: Float = 1f

        fun weight(): Float = sin(level * HALF_PI).toFloat()
    }

    companion object {
        const val DEFAULT_SAMPLE_RATE = 44_100
        private const val DEFAULT_BASE_SEED = 0x517CC1B727220A95L
        private const val CROSSFADE_SECONDS = 1.5f
        private const val PLAY_RAMP_SECONDS = 0.12f
        private const val GAIN_SMOOTH_SECONDS = 0.02f
        private const val HALF_PI = PI / 2.0

        /**
         * Fixed output level (-9.6 dB). Puts the loudest sound (Womb) at -23 LUFS, the EBU R 128
         * broadcast level, so quiet volumes are reachable on a loud Bluetooth speaker.
         * Applied after [softClip], so it changes the level but not the character of a sound.
         */
        private const val OUTPUT_GAIN = 0.331f

        /**
         * Computes a smooth cosine fade-out gain in [0f, 1f] for the final
         * [fadeDurationMs] milliseconds of a sleep timer.
         */
        fun computeFadeOutGain(remainingMs: Long, fadeDurationMs: Long): Float {
            if (fadeDurationMs <= 0L) return if (remainingMs > 0L) 1f else 0f
            if (remainingMs >= fadeDurationMs) return 1f
            if (remainingMs <= 0L) return 0f
            val ratio = remainingMs.toDouble() / fadeDurationMs.toDouble()
            // Half-cosine S-curve: perceptually smoother tail than a harsh linear drop
            return (0.5 * (1.0 - cos(PI * ratio))).toFloat().coerceIn(0f, 1f)
        }
    }
}
