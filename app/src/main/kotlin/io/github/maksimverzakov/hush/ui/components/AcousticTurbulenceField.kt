package io.github.maksimverzakov.hush.ui.components

import io.github.maksimverzakov.hush.model.SoundType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure-Kotlin procedural 1-bit Bayer-dithered acoustic turbulence generator for all 8 Hush sounds.
 *
 * Designed for zero per-frame allocations on the rendering hot path: callers reuse [bufA], [bufB],
 * and [outPixels] across frames. All coordinates are normalized in isotropic portrait space
 * (`x in [0, 1]`, `y in [0, aspect]`, typically `aspect ~= 2.0`).
 */
internal object AcousticTurbulenceField {

    private const val NOISE_SIZE = 256
    private const val NOISE_MASK = NOISE_SIZE - 1
    private const val TWO_PI = (2.0 * PI).toFloat()

    // Seamless tileable 256x256 deterministic value-noise lookup table (Mulberry32 seeded).
    private val noiseGrid: FloatArray = FloatArray(NOISE_SIZE * NOISE_SIZE).also { grid ->
        var s = 0x9E3779B9.toInt()
        for (i in grid.indices) {
            s += 0x6D2B79F5
            var t = (s xor (s ushr 15)) * (1 or s)
            t = (t + ((t xor (t ushr 7)) * (61 or t))) xor t
            val u = (t xor (t ushr 14)).toLong() and 0xFFFF_FFFFL
            grid[i] = u.toFloat() / 4294967296f
        }
    }

    // Pre-normalized 4x4 ordered Bayer dithering thresholds in (0, 1).
    private val bayer4: FloatArray = floatArrayOf(
        0.5f / 16f, 8.5f / 16f, 2.5f / 16f, 10.5f / 16f,
        12.5f / 16f, 4.5f / 16f, 14.5f / 16f, 6.5f / 16f,
        3.5f / 16f, 11.5f / 16f, 1.5f / 16f, 9.5f / 16f,
        15.5f / 16f, 7.5f / 16f, 13.5f / 16f, 5.5f / 16f,
    )

    private class RainStreak(
        val x0: Float,
        val y0: Float,
        val speed: Float,
        val length: Float,
        val brightness: Float,
        val isNear: Boolean,
    )

    private class HorizonSplash(
        val offset: Float,
        val period: Float,
        val seed: Float,
    )

    // 110 multi-depth raindrop streaks (distant drizzle, mid drops, near heavier drops).
    private val rainStreaks: Array<RainStreak> = Array(110) { i ->
        fun hash(n: Int): Float {
            val v = sin((i + 1) * 127.1 + n * 311.7) * 43758.5453
            return (v - floor(v)).toFloat()
        }
        val tier = when {
            i < 60 -> 0
            i < 94 -> 1
            else -> 2
        }
        RainStreak(
            x0 = hash(1) * 1.4f - 0.2f,
            y0 = hash(2) * 2.2f,
            speed = when (tier) {
                0 -> 0.95f + hash(3) * 0.35f
                1 -> 1.55f + hash(3) * 0.45f
                else -> 2.25f + hash(3) * 0.55f
            },
            length = when (tier) {
                0 -> 0.055f + hash(4) * 0.030f
                1 -> 0.095f + hash(4) * 0.045f
                else -> 0.145f + hash(4) * 0.055f
            },
            brightness = when (tier) {
                0 -> 0.44f
                1 -> 0.72f
                else -> 0.96f
            },
            isNear = tier == 2,
        )
    }

    private val horizonSplashes: Array<HorizonSplash> = Array(14) { i ->
        HorizonSplash(
            offset = i * 0.29f,
            period = 1.05f + (i % 4) * 0.32f,
            seed = i * 19.7f + 2.3f,
        )
    }

    /**
     * Fills [outPixels] (length >= `width * height`) with ordered 1-bit Bayer dither pixels
     * using strictly [litColorArgb] or [unlitColorArgb].
     */
    fun renderBayerPixels(
        width: Int,
        height: Int,
        soundA: SoundType,
        soundB: SoundType?,
        morphProgress: Float,
        timeSec: Float,
        intensityScale: Float,
        litColorArgb: Int,
        unlitColorArgb: Int,
        bufA: FloatArray,
        bufB: FloatArray,
        outPixels: IntArray,
        applyCenterQuietMask: Boolean = true,
    ) {
        if (width <= 0 || height <= 0) return
        val morph = morphProgress.coerceIn(0f, 1f)
        val morphTarget = if (morph > 0.001f && soundB != null && soundB != soundA) soundB else null

        fillScalarField(soundA, bufA, width, height, timeSec)
        if (morphTarget != null) {
            fillScalarField(morphTarget, bufB, width, height, timeSec)
        }

        val invW = 1f / width.toFloat()
        val invH = 2f / height.toFloat()

        for (py in 0 until height) {
            val y = py * invH
            val bayerRowOffset = (py and 3) shl 2
            val rowOffset = py * width
            for (px in 0 until width) {
                val idx = rowOffset + px
                var value = bufA[idx]
                if (morphTarget != null) {
                    value = value * (1f - morph) + bufB[idx] * morph
                }
                if (applyCenterQuietMask) {
                    value *= centerQuietMask(px * invW, y)
                }
                value *= intensityScale
                val threshold = bayer4[bayerRowOffset or (px and 3)]
                outPixels[idx] = if (value > threshold) litColorArgb else unlitColorArgb
            }
        }
    }

    /**
     * Computes the normalized `[0, 1]` scalar turbulence intensity field for [soundType]
     * into [outBuffer] (length >= `width * height`).
     */
    internal fun fillScalarField(
        soundType: SoundType,
        outBuffer: FloatArray,
        width: Int,
        height: Int,
        timeSec: Float,
    ) {
        if (soundType == SoundType.RAIN) {
            fillRainField(outBuffer, width, height, timeSec)
            return
        }

        val invW = 1f / width.toFloat()
        val invH = 2f / height.toFloat()

        for (py in 0 until height) {
            val y = py * invH
            val rowOffset = py * width
            for (px in 0 until width) {
                val x = px * invW
                outBuffer[rowOffset + px] = when (soundType) {
                    SoundType.WHITE_NOISE -> sampleWhite(x, y, timeSec)
                    SoundType.PINK_NOISE -> samplePink(x, y, timeSec)
                    SoundType.BROWN_NOISE -> sampleBrown(x, y, timeSec)
                    SoundType.WOMB -> sampleWomb(x, y, timeSec)
                    SoundType.FAN -> sampleFan(x, y, timeSec)
                    SoundType.CAR -> sampleCar(x, y, timeSec)
                    SoundType.PLANE -> samplePlane(x, y, timeSec)
                    SoundType.RAIN -> 0f // handled above
                }
            }
        }
    }

    private fun sampleWhite(x: Float, y: Float, t: Float): Float {
        val wx = fbm2(x * 2.6f + t * 0.18f, y * 2.6f - t * 0.14f) - 0.5f
        val wy = fbm2(x * 2.6f + 7.4f - t * 0.15f, y * 2.6f + 3.2f + t * 0.19f) - 0.5f
        val fine1 = n2((x + wx * 0.45f) * 12.0f + t * 0.48f, (y + wy * 0.45f) * 12.0f - t * 0.34f)
        val fine2 = n2((x - wy * 0.42f) * 18.0f - t * 0.36f, (y + wx * 0.42f) * 18.0f + t * 0.44f)
        val wisp = ridge(fbm2((x + wx * 0.70f) * 4.4f + t * 0.12f, (y + wy * 0.70f) * 4.4f - t * 0.10f))
        val breathe = 0.86f + 0.14f * sin(t * 0.65f + y * 1.4f)
        val combined = (fine1 * 0.34f + fine2 * 0.24f + wisp * 0.44f) * breathe
        return smoothstep(0.24f, 0.84f, combined) * 0.78f
    }

    private fun samplePink(x: Float, y: Float, t: Float): Float {
        val qx = fbm2(x * 2.8f + t * 0.22f, y * 2.4f - t * 0.10f) - 0.5f
        val qy = fbm2(x * 2.8f + 4.9f - t * 0.18f, y * 2.4f + 8.3f + t * 0.12f) - 0.5f
        val silkWave = 0.5f + 0.5f * sin((y * 5.8f + x * 2.2f - t * 0.72f) + qx * 4.2f + qy * 3.0f)
        val body = fbm3((x + qy * 0.58f) * 3.8f + t * 0.18f, (y - qx * 0.58f) * 3.4f - t * 0.12f)
        val sheen = ridge(fbm2((x + qx * 0.60f) * 5.2f - t * 0.14f, (y + qy * 0.60f) * 4.6f + t * 0.16f))
        val combined = body * 0.46f + silkWave * 0.28f + sheen * 0.32f
        return smoothstep(0.26f, 0.84f, combined) * 0.84f
    }

    private fun sampleBrown(x: Float, y: Float, t: Float): Float {
        val qx = fbm2(x * 1.85f + t * 0.09f, y * 1.65f - t * 0.13f) - 0.5f
        val qy = fbm2(x * 1.85f + 9.2f - t * 0.07f, y * 1.65f + 4.1f - t * 0.11f) - 0.5f
        val rx = fbm2((x + qx * 0.95f) * 2.2f - t * 0.06f, (y + qy * 0.95f) * 2.0f - t * 0.18f) - 0.5f
        val ry = fbm2((x + qx * 0.95f) * 2.2f + 5.1f + t * 0.05f, (y + qy * 0.95f) * 2.0f + 11.4f - t * 0.16f) - 0.5f
        val swell = fbm3((x + rx * 0.85f) * 2.1f + t * 0.04f, (y + ry * 0.85f) * 1.85f - t * 0.24f)
        val rollers = 0.5f + 0.5f * sin((y * 2.8f - t * 0.42f) + (rx + qy) * 4.6f)
        val combined = swell * 0.68f + rollers * 0.32f
        return smoothstep(0.30f, 0.82f, combined) * 0.90f
    }

    private fun sampleWomb(x: Float, y: Float, t: Float): Float {
        val cx = x - 0.5f
        val cy = y - 1.0f
        val dist = hypot(cx, cy) + 0.0001f
        val cycleSec = 60f / 66f // Matches WombGenerator ~66 BPM maternal rhythm
        val twoCycles = cycleSec * 2f
        val breath = 0.88f + 0.14f * sin(t * 1.38f)

        val lubR = (positiveMod(t, twoCycles) / twoCycles) * 1.55f
        val dubR = (positiveMod(t - 0.25f, twoCycles) / twoCycles) * 1.55f

        val lubDiff = (dist - lubR) / 0.14f
        val dubDiff = (dist - dubR) / 0.11f
        val lubWave = exp(-lubDiff * lubDiff) * (1f - lubR / 1.75f)
        val dubWave = exp(-dubDiff * dubDiff) * 0.72f * (1f - dubR / 1.75f)
        val pulseWave = max(0f, lubWave + dubWave)

        val push = pulseWave * 0.075f
        val px = x - (cx / dist) * push
        val py = y - (cy / dist) * push

        val qx = fbm2(px * 2.4f + t * 0.10f, py * 2.4f + t * 0.16f) - 0.5f
        val qy = fbm2(px * 2.4f + 8.1f - t * 0.12f, py * 2.4f + 3.4f + t * 0.14f) - 0.5f
        val fluid = fbm3((px + qy * 0.82f) * 2.6f, (py - qx * 0.82f) * 2.6f + t * 0.15f)
        val filaments = ridge(fbm2((px + qx * 0.95f) * 3.1f + t * 0.06f, (py + qy * 0.95f) * 3.1f + t * 0.11f))
        val cocoon = 0.72f + 0.35f * smoothstep(0.18f, 0.92f, dist)
        val combined = (fluid * 0.46f + filaments * 0.40f + pulseWave * 0.44f) * cocoon * breath
        return smoothstep(0.24f, 0.86f, combined) * 0.90f
    }

    private fun fillRainField(buf: FloatArray, width: Int, height: Int, t: Float) {
        // Dual slow wind-gust LFOs matching RainGenerator (0.11 Hz and 0.067 Hz)
        val gustSway = sin(t * 0.69f) * 0.065f + sin(t * 0.42f) * 0.045f
        val slant = -0.17f + gustSway
        val invW = 1f / width.toFloat()
        val invH = 2f / height.toFloat()

        // Pass 1: Soft wind-swept rain mist veil + subtle rising ground spray
        for (py in 0 until height) {
            val y = py * invH
            val groundMist = smoothstep(1.52f, 2.0f, y)
            val rowOffset = py * width
            for (px in 0 until width) {
                val x = px * invW
                val gx = x - slant * y
                val sheet = fbm2(gx * 2.4f - t * 0.28f, y * 1.45f - t * 0.78f)
                val fineVeil = n2(gx * 4.6f + t * 0.12f, y * 2.2f - t * 1.15f)
                val wash = smoothstep(0.36f, 0.88f, sheet * 0.72f + fineVeil * 0.28f) * 0.34f

                val spray = if (groundMist > 0.001f) {
                    val mistNoise = fbm2(x * 4.5f + t * 0.25f, y * 4.8f + t * 0.55f)
                    groundMist * smoothstep(0.32f, 0.85f, mistNoise) * 0.46f
                } else {
                    0f
                }
                buf[rowOffset + px] = min(0.95f, wash + spray)
            }
        }

        // Pass 2: Stamp 3 depth tiers of crisp slanted, tapered raindrop streaks
        for (i in rainStreaks.indices) {
            val st = rainStreaks[i]
            val travel = st.y0 + t * st.speed
            val yHead = positiveMod(travel, 2.24f) - 0.12f
            val xHead = positiveMod(st.x0 + slant * travel, 1.24f) - 0.12f
            val localGust = 0.70f + 0.35f * n2(xHead * 1.9f - t * 0.22f, yHead * 1.2f - t * 0.55f)
            val peak = st.brightness * localGust
            val steps = max(4, ceil((st.length * 0.5f) * height * 1.25f).toInt())
            val invSteps = 1f / steps.toFloat()

            for (k in 0..steps) {
                val u = k * invSteps
                val y = yHead - u * st.length
                val x = xHead - u * st.length * slant
                if (x < 0f || x >= 1f || y < 0f || y >= 2f) continue

                val ix = (x * width).toInt()
                val iy = (y * 0.5f * height).toInt()
                if (ix !in 0 until width || iy !in 0 until height) continue

                val taper = (1f - u) * (1f - u * 0.55f)
                val energy = min(1f, peak * taper)
                val idx = iy * width + ix
                if (energy > buf[idx]) buf[idx] = energy

                if (st.isNear && u < 0.45f && ix + 1 < width) {
                    val shoulder = energy * 0.42f
                    if (shoulder > buf[idx + 1]) buf[idx + 1] = shoulder
                }
            }
        }

        // Pass 3: Perspective-flattened impact ripples strictly along the bottom wet horizon
        for (i in horizonSplashes.indices) {
            val sp = horizonSplashes[i]
            val lt = t + sp.offset
            val cycle = floor(lt / sp.period)
            val u = positiveMod(lt, sp.period) / sp.period
            if (u > 0.72f) continue

            val h1 = sin(sp.seed + cycle * 12.9898) * 43758.5453
            val h2 = sin(sp.seed * 1.9 + cycle * 78.233) * 24634.6345
            val cx = 0.08f + (h1 - floor(h1)).toFloat() * 0.84f
            val cy = 1.79f + (h2 - floor(h2)).toFloat() * 0.17f
            val rx = 0.015f + u * 0.095f
            val ry = rx * 0.24f
            val strength = (1f - u / 0.72f) * 0.68f

            val points = 24
            for (p in 0 until points) {
                val angle = (p.toFloat() / points.toFloat()) * TWO_PI
                val x = cx + cos(angle) * rx
                val y = cy + sin(angle) * ry
                val ix = (x * width).toInt()
                val iy = (y * 0.5f * height).toInt()
                if (ix in 0 until width && iy in 0 until height) {
                    val idx = iy * width + ix
                    if (strength > buf[idx]) buf[idx] = strength
                }
            }
        }
    }

    private fun sampleFan(x: Float, y: Float, t: Float): Float {
        val breeze = 0.86f + 0.18f * sin(t * 1.19f) // Matches FanGenerator 0.19 Hz breeze LFO
        val dx = 0.74f
        val dy = -0.67f
        val sx = x * dx + y * dy

        val v1x = 0.34f + 0.16f * sin(t * 0.42f)
        val v1y = 1.24f + 0.18f * cos(t * 0.35f)
        val v2x = 0.72f + 0.14f * cos(t * 0.37f + 1.4f)
        val v2y = 0.66f + 0.16f * sin(t * 0.46f + 0.8f)

        var wx = x
        var wy = y
        run {
            val ex = wx - v1x
            val ey = wy - v1y
            val ang = 2.55f * exp(-(ex * ex + ey * ey) * 5.2f)
            val ca = cos(ang)
            val sa = sin(ang)
            wx = v1x + ex * ca - ey * sa
            wy = v1y + ex * sa + ey * ca
        }
        run {
            val ex = wx - v2x
            val ey = wy - v2y
            val ang = -2.35f * exp(-(ex * ex + ey * ey) * 5.6f)
            val ca = cos(ang)
            val sa = sin(ang)
            wx = v2x + ex * ca - ey * sa
            wy = v2y + ex * sa + ey * ca
        }

        val flowT = t * 0.82f
        val q1 = fbm2(wx * 2.8f - dx * flowT, wy * 2.8f - dy * flowT) - 0.5f
        val q2 = fbm2(wx * 2.8f + 6.3f - dx * flowT * 1.12f, wy * 2.8f + 2.9f - dy * flowT * 1.12f) - 0.5f
        val cx = wx + q2 * 0.68f
        val cy = wy - q1 * 0.68f

        val plume = fbm3(cx * 3.3f - dx * flowT * 1.15f, cy * 3.3f - dy * flowT * 1.15f)
        val ribbons = ridge(
            fbm2(cx * 4.4f - dx * flowT * 1.35f + q1 * 1.4f, cy * 4.4f - dy * flowT * 1.35f + q2 * 1.4f),
        )
        val pulse = 0.84f + 0.16f * sin(sx * 9.5f - t * 3.2f + q1 * 3.5f)
        val combined = (plume * 0.50f + ribbons * 0.58f) * pulse * breeze
        return smoothstep(0.26f, 0.84f, combined) * 0.92f
    }

    private fun sampleCar(x: Float, y: Float, t: Float): Float {
        // Matches CarGenerator slow road & grade LFOs (0.08, 0.13, 0.21 Hz)
        val gradeSway = sin(t * 0.50f) * 0.055f
        val roadMod = 0.90f + 0.12f * sin(t * 0.82f) + 0.08f * sin(t * 1.32f)

        val vx = x - (0.50f + gradeSway)
        val vy = y - 0.42f
        val r = hypot(vx, vy * 0.85f) + 0.08f
        val angle = atan2(vy, vx)

        val depth = ln(r) * 2.35f - t * 1.15f
        val stream1 = fbm2(angle * 2.4f + sin(depth * 0.6f) * 0.35f, depth * 1.35f)
        val streamRibbons = ridge(fbm2(angle * 3.8f + 3.1f, depth * 1.75f))

        val roadMask = smoothstep(0.75f, 1.85f, y)
        val asphalt = fbm2((vx / (0.28f + y * 0.45f)) * 3.2f, y * 2.6f - t * 2.45f)

        val sideEdge = smoothstep(0.18f, 0.50f, abs(x - 0.50f))
        val sideEddy = fbm2(x * 5.2f, y * 3.0f - t * 1.95f) * sideEdge

        val combined = (
            stream1 * 0.34f +
                streamRibbons * 0.36f +
                asphalt * roadMask * 0.44f +
                sideEddy * 0.28f
            ) * roadMod * smoothstep(0.08f, 0.36f, r)
        return smoothstep(0.24f, 0.86f, combined) * 0.88f
    }

    private fun samplePlane(x: Float, y: Float, t: Float): Float {
        // Matches PlaneGenerator twin-engine 0.35 Hz beat shimmer & ultra-calm cruise drift
        val twinBeat = 0.88f + 0.14f * sin(t * 2.20f)
        val cruiseDrift = sin(t * 0.35f) * 0.06f + sin(t * 0.56f) * 0.04f

        val sy = y + x * 0.12f + cruiseDrift
        val qx = fbm2(x * 1.6f - t * 0.45f, sy * 2.8f + t * 0.05f) - 0.5f
        val qy = fbm2(x * 1.6f + 8.3f - t * 0.42f, sy * 2.8f + 4.1f - t * 0.04f) - 0.5f

        val laminar = fbm3((x + qx * 0.35f) * 1.55f - t * 0.72f, (sy + qy * 0.24f) * 3.6f)
        val slipRibbons = ridge(fbm2((x + qx * 0.42f) * 2.1f - t * 0.96f, (sy + qy * 0.28f) * 5.2f))
        val harmonic = 0.5f + 0.5f * sin(sy * 11.5f - t * 1.15f + qy * 2.4f)

        val combined = (laminar * 0.46f + slipRibbons * 0.42f + harmonic * 0.18f) * twinBeat
        return smoothstep(0.26f, 0.84f, combined) * 0.84f
    }

    private fun centerQuietMask(x: Float, y: Float): Float {
        val dx = (x - 0.50f) / 0.34f
        val dy = (y - 1.00f) / 0.42f
        val r = hypot(dx, dy)
        return 0.28f + 0.72f * smoothstep(0.32f, 1.10f, r)
    }

    private fun n2(x: Float, y: Float): Float {
        val xi = floor(x).toInt()
        val yi = floor(y).toInt()
        val fx = x - xi
        val fy = y - yi
        val u = fx * fx * (3f - 2f * fx)
        val v = fy * fy * (3f - 2f * fy)
        val x0 = xi and NOISE_MASK
        val x1 = (x0 + 1) and NOISE_MASK
        val y0 = (yi and NOISE_MASK) shl 8
        val y1 = ((yi + 1) and NOISE_MASK) shl 8
        val a = noiseGrid[y0 or x0]
        val b = noiseGrid[y0 or x1]
        val c = noiseGrid[y1 or x0]
        val d = noiseGrid[y1 or x1]
        val ab = a + (b - a) * u
        val cd = c + (d - c) * u
        return ab + (cd - ab) * v
    }

    private fun fbm2(x: Float, y: Float): Float =
        n2(x, y) * 0.667f + n2(x * 2.03f + 13.7f, y * 2.03f + 7.1f) * 0.333f

    private fun fbm3(x: Float, y: Float): Float =
        n2(x, y) * 0.56f +
            n2(x * 2.05f + 11.3f, y * 2.05f + 5.7f) * 0.29f +
            n2(x * 4.12f + 23.1f, y * 4.12f + 19.4f) * 0.15f

    private fun ridge(v: Float): Float {
        val r = 1f - abs(2f * v - 1f)
        return r * r
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun positiveMod(value: Float, modulus: Float): Float {
        val rem = value % modulus
        return if (rem < 0f) rem + modulus else rem
    }
}
