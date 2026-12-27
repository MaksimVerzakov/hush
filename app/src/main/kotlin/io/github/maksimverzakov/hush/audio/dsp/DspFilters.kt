package io.github.maksimverzakov.hush.audio.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/** Simple 6 dB/oct one-pole low-pass filter with zero heap allocations per sample. */
class OnePoleLowPass(sampleRate: Int, cutoffHz: Float) {
    private val sr = sampleRate.toFloat().coerceAtLeast(8_000f)
    private var alpha: Float = 1f
    private var y: Float = 0f

    init {
        setCutoff(cutoffHz)
    }

    fun setCutoff(cutoffHz: Float) {
        val clamped = cutoffHz.coerceIn(10f, sr * 0.45f)
        alpha = (1.0 - exp(-2.0 * PI * clamped / sr)).toFloat()
    }

    fun process(x: Float): Float {
        y += alpha * (x - y)
        return y
    }

    fun reset() {
        y = 0f
    }
}

/** Simple 6 dB/oct one-pole high-pass / DC-blocking filter. */
class OnePoleHighPass(sampleRate: Int, cutoffHz: Float) {
    private val r: Float
    private var prevX: Float = 0f
    private var prevY: Float = 0f

    init {
        val sr = sampleRate.toFloat().coerceAtLeast(8_000f)
        val clamped = cutoffHz.coerceIn(5f, sr * 0.45f)
        r = exp(-2.0 * PI * clamped / sr).toFloat()
    }

    fun process(x: Float): Float {
        val y = r * (prevY + x - prevX)
        prevX = x
        prevY = y
        return y
    }

    fun reset() {
        prevX = 0f
        prevY = 0f
    }
}

/**
 * Second-order IIR biquad filter (RBJ Audio EQ Cookbook, Direct Form II Transposed).
 */
class BiquadFilter(private val sampleRate: Int) {
    private var b0 = 1f
    private var b1 = 0f
    private var b2 = 0f
    private var a1 = 0f
    private var a2 = 0f

    private var z1 = 0f
    private var z2 = 0f

    fun configureLowPass(cutoffHz: Float, q: Float = 0.7071f): BiquadFilter {
        val sr = sampleRate.toFloat().coerceAtLeast(8_000f)
        val w0 = 2.0 * PI * cutoffHz.coerceIn(20f, sr * 0.45f) / sr
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.1f))

        val a0 = 1.0 + alpha
        b0 = ((1.0 - cosW0) / 2.0 / a0).toFloat()
        b1 = ((1.0 - cosW0) / a0).toFloat()
        b2 = b0
        a1 = ((-2.0 * cosW0) / a0).toFloat()
        a2 = ((1.0 - alpha) / a0).toFloat()
        return this
    }

    fun configureHighPass(cutoffHz: Float, q: Float = 0.7071f): BiquadFilter {
        val sr = sampleRate.toFloat().coerceAtLeast(8_000f)
        val w0 = 2.0 * PI * cutoffHz.coerceIn(10f, sr * 0.45f) / sr
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.1f))

        val a0 = 1.0 + alpha
        b0 = ((1.0 + cosW0) / 2.0 / a0).toFloat()
        b1 = (-(1.0 + cosW0) / a0).toFloat()
        b2 = b0
        a1 = ((-2.0 * cosW0) / a0).toFloat()
        a2 = ((1.0 - alpha) / a0).toFloat()
        return this
    }

    fun configureBandPass(centerHz: Float, q: Float = 1.0f): BiquadFilter {
        val sr = sampleRate.toFloat().coerceAtLeast(8_000f)
        val w0 = 2.0 * PI * centerHz.coerceIn(20f, sr * 0.45f) / sr
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.1f))

        val a0 = 1.0 + alpha
        b0 = (alpha / a0).toFloat()
        b1 = 0f
        b2 = (-alpha / a0).toFloat()
        a1 = ((-2.0 * cosW0) / a0).toFloat()
        a2 = ((1.0 - alpha) / a0).toFloat()
        return this
    }

    fun process(x: Float): Float {
        val out = b0 * x + z1
        z1 = b1 * x - a1 * out + z2
        z2 = b2 * x - a2 * out
        return out
    }

    fun reset() {
        z1 = 0f
        z2 = 0f
    }
}

/**
 * Paul Kellet's 7-stage IIR pink noise filter (-3 dB/octave).
 * Converts white noise in [-1, 1] into warm, balanced pink noise.
 */
class PinkNoiseFilter {
    private var b0 = 0f
    private var b1 = 0f
    private var b2 = 0f
    private var b3 = 0f
    private var b4 = 0f
    private var b5 = 0f
    private var b6 = 0f

    fun process(white: Float): Float {
        b0 = 0.99886f * b0 + white * 0.0555179f
        b1 = 0.99332f * b1 + white * 0.0750759f
        b2 = 0.96900f * b2 + white * 0.1538520f
        b3 = 0.86650f * b3 + white * 0.3104856f
        b4 = 0.55000f * b4 + white * 0.5329522f
        b5 = -0.7616f * b5 - white * 0.0168980f
        val pink = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + white * 0.5362f) * 0.11f
        b6 = white * 0.115926f
        return pink
    }
}

/** Smooth soft-clipping limiter keeping output strictly inside (-1f, 1f). */
fun softClip(sample: Float): Float {
    if (!sample.isFinite()) return 0f
    return tanh(sample.toDouble()).toFloat()
}
