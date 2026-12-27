package io.github.maksimverzakov.hush.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.maksimverzakov.hush.model.SoundType
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * Full-bleed, single-ink 1-bit Bayer-dithered acoustic turbulence background driven by the active
 * [SoundType].
 *
 * Designed for dark-bedroom calm and negligible battery draw:
 * - Renders strictly in `MaterialTheme.colorScheme.primary` (low-glare bedside alpha) on a coarse
 *   nearest-neighbor pixel grid (`FilterQuality.None`) with zero per-frame allocations.
 * - Ticks at 18 fps only while [isEnabled] and the lifecycle is at least [Lifecycle.State.STARTED].
 * - Smoothly crossfades the scalar turbulence field when switching between sounds, softens during
 *   paused/fade-out states, and keeps a subtle quiet mask behind the centered controls.
 */
@Composable
fun AcousticTurbulenceBackground(
    selectedSound: SoundType,
    isPlaying: Boolean,
    isEnabled: Boolean,
    modifier: Modifier = Modifier,
    isFadingOut: Boolean = false,
) {
    val isInspection = LocalInspectionMode.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val enabledAlpha by animateFloatAsState(
        targetValue = if (isEnabled) 1f else 0f,
        animationSpec = tween(durationMillis = if (isEnabled) 360 else 280),
        label = "turbulenceEnabledAlpha",
    )

    val stateInkAlpha by animateFloatAsState(
        targetValue = when {
            !isPlaying -> PAUSED_INK_ALPHA
            isFadingOut -> FADING_INK_ALPHA
            else -> PLAYING_INK_ALPHA
        },
        animationSpec = tween(durationMillis = 500),
        label = "turbulenceInkAlpha",
    )

    val effectiveAlpha = enabledAlpha * stateInkAlpha
    if (effectiveAlpha <= 0.004f) return

    // Track previous sound so swiping morphs the 1-bit pixel turbulence organically
    var previousSound by remember { mutableStateOf(selectedSound) }
    var currentSound by remember { mutableStateOf(selectedSound) }
    val morphProgress = remember { Animatable(1f) }

    LaunchedEffect(selectedSound) {
        if (selectedSound != currentSound) {
            previousSound = currentSound
            currentSound = selectedSound
            morphProgress.snapTo(0f)
            morphProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
            )
            previousSound = selectedSound
        }
    }

    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestIsFadingOut by rememberUpdatedState(isFadingOut)
    var simTimeSec by remember { mutableFloatStateOf(PREVIEW_TIME_SEC) }
    var frameCounter by remember { mutableIntStateOf(0) }

    // 18 fps tactile 1-bit cadence, automatically suspended when backgrounded or disabled
    LaunchedEffect(isEnabled, isInspection, lifecycleOwner) {
        if (!isEnabled || isInspection) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(FRAME_DELAY_MS)
                val speed = when {
                    !latestIsPlaying -> PAUSED_FLOW_SPEED
                    latestIsFadingOut -> FADING_FLOW_SPEED
                    else -> PLAYING_FLOW_SPEED
                }
                simTimeSec += (FRAME_DELAY_MS / 1000f) * speed
                frameCounter++
            }
        }
    }

    val renderer = remember { DoubleBufferedBayerSurface() }
    val litColorArgb = MaterialTheme.colorScheme.primary.copy(alpha = effectiveAlpha).toArgb()
    val unlitColorArgb = Color.Transparent.toArgb()

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("acoustic_turbulence_background"),
    ) {
        if (size.width < 1f || size.height < 1f) return@Canvas

        // Read frameCounter so Compose invalidates draw on each 18 fps tick
        @Suppress("UNUSED_VARIABLE")
        val tick = frameCounter

        val aspect = (size.height / size.width).coerceIn(1.0f, 2.5f)
        val gridWidth = GRID_WIDTH
        val gridHeight = (gridWidth * aspect).roundToInt().coerceIn(96, 240)

        val imageBitmap = renderer.renderFrame(
            width = gridWidth,
            height = gridHeight,
            soundA = previousSound,
            soundB = currentSound,
            morphProgress = morphProgress.value,
            timeSec = simTimeSec,
            intensityScale = if (isPlaying) 1.0f else 0.72f,
            litColorArgb = litColorArgb,
            unlitColorArgb = unlitColorArgb,
        )

        drawImage(
            image = imageBitmap,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(gridWidth, gridHeight),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            filterQuality = FilterQuality.None,
        )
    }
}

/**
 * Reusable double-buffered offscreen bitmap + scalar work arrays so every 18 fps frame allocates
 * zero objects and avoids GPU texture caching artifacts when updating pixels in place.
 */
private class DoubleBufferedBayerSurface {
    private var width = 0
    private var height = 0
    private var bufA = FloatArray(0)
    private var bufB = FloatArray(0)
    private var pixels = IntArray(0)
    private var bitmapA: Bitmap? = null
    private var bitmapB: Bitmap? = null
    private var imageA: ImageBitmap? = null
    private var imageB: ImageBitmap? = null
    private var useBufferB = false

    fun renderFrame(
        width: Int,
        height: Int,
        soundA: SoundType,
        soundB: SoundType,
        morphProgress: Float,
        timeSec: Float,
        intensityScale: Float,
        litColorArgb: Int,
        unlitColorArgb: Int,
    ): ImageBitmap {
        if (this.width != width || this.height != height) {
            this.width = width
            this.height = height
            val count = width * height
            bufA = FloatArray(count)
            bufB = FloatArray(count)
            pixels = IntArray(count)
            bitmapA = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmapB = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            imageA = bitmapA!!.asImageBitmap()
            imageB = bitmapB!!.asImageBitmap()
        }

        AcousticTurbulenceField.renderBayerPixels(
            width = width,
            height = height,
            soundA = soundA,
            soundB = soundB,
            morphProgress = morphProgress,
            timeSec = timeSec,
            intensityScale = intensityScale,
            litColorArgb = litColorArgb,
            unlitColorArgb = unlitColorArgb,
            bufA = bufA,
            bufB = bufB,
            outPixels = pixels,
            applyCenterQuietMask = true,
        )

        useBufferB = !useBufferB
        val targetBitmap = if (useBufferB) bitmapB!! else bitmapA!!
        val targetImage = if (useBufferB) imageB!! else imageA!!
        targetBitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        return targetImage
    }
}

private const val GRID_WIDTH = 96
private const val FRAME_DELAY_MS = 56L // ~18 fps tactile 1-bit cadence
private const val PREVIEW_TIME_SEC = 3.2f
private const val PLAYING_INK_ALPHA = 0.20f
private const val PAUSED_INK_ALPHA = 0.11f
private const val FADING_INK_ALPHA = 0.09f
private const val PLAYING_FLOW_SPEED = 1.0f
private const val FADING_FLOW_SPEED = 0.55f
private const val PAUSED_FLOW_SPEED = 0.16f
