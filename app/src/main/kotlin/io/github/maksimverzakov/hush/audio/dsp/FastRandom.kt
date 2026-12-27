package io.github.maksimverzakov.hush.audio.dsp

/**
 * Allocation-free xorshift64* PRNG suitable for real-time audio synthesis.
 * Period is 2^64 - 1 samples (over 12 million years at 48 kHz), eliminating loop repetition.
 */
class FastRandom(seed: Long) {
    private var state: Long = if (seed == 0L) DEFAULT_SEED else seed

    fun nextLong(): Long {
        var x = state
        x = x xor (x ushr 12)
        x = x xor (x shl 25)
        x = x xor (x ushr 27)
        state = x
        return x * MULTIPLIER
    }

    /** Returns a uniformly distributed float in [0f, 1f). */
    fun nextUnitFloat(): Float {
        val bits = (nextLong() ushr 40).toInt()
        return bits * INV_24_BIT
    }

    /** Returns a uniformly distributed float in [-1f, 1f]. */
    fun nextBipolarFloat(): Float = nextUnitFloat() * 2f - 1f

    companion object {
        private const val DEFAULT_SEED = -7046029254386353131L // 0x9E3779B97F4A7C15
        private const val MULTIPLIER = 0x2545F4914F6CDD1DL
        private const val INV_24_BIT = 1f / (1 shl 24).toFloat()
    }
}
