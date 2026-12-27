package io.github.maksimverzakov.hush.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.ui.theme.HushTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin

private const val MAX_DRAG_SCRUB_FRACTION = 0.42f
private const val MAX_BREATH_INSET = 0.055f
private const val MAX_ROTATION_DEGREES = 7.0f

/**
 * Stationary, pure-Compose smart vector stroke-morphing icon for [SoundType].
 *
 * Combines:
 * - **Optimal anti-twist primary silhouette morphing:** matches 4 balanced primary strokes via
 *   exact minimum-energy assignment & curve orientation so loops never twist inside-out.
 * - **Directional accent trim choreography:** small detail strokes (raindrops, headlights, tires,
 *   fan hub, inner womb cocoon, flanking bars) draw cleanly in/out along their paths.
 * - **Live thumb-scrubbing:** reading [dragFraction] inside the draw pass bends the stationary
 *   icon live toward the incoming prev/next sound while the user drags horizontally.
 * - **Expressive spring settle + micro-choreography:** picks up seamlessly from the exact live
 *   scrubbed or mid-flight strokes with spring physics, a subtle midpoint breath, and a whisper
 *   of directional rotation.
 */
@Composable
fun MorphingSoundIcon(
    soundType: SoundType,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    tint: Color = MaterialTheme.colorScheme.primary,
    dragFraction: () -> Float = { 0f },
) {
    var activePlan by remember {
        mutableStateOf(SoundIconGeometry.planFor(soundType, soundType))
    }
    var fromSound by remember { mutableStateOf(soundType) }
    var targetSound by remember { mutableStateOf(soundType) }
    var morphDirection by remember { mutableFloatStateOf(1f) }
    val progress = remember { Animatable(1f) }

    // Pre-allocated scratch buffers so 120fps draw frames allocate zero objects
    val renderPrimary = remember { SoundIconGeometry.shapeFor(soundType).copyPrimary() }
    val lastRenderedPrimary = remember { SoundIconGeometry.shapeFor(soundType).copyPrimary() }
    val drawPath = remember { Path() }

    LaunchedEffect(soundType) {
        if (soundType != targetSound) {
            val sounds = SoundType.entries
            val count = sounds.size
            val delta = (soundType.ordinal - targetSound.ordinal + count) % count
            morphDirection = if (delta in 1..(count / 2)) 1f else -1f

            // Pick up seamlessly from the exact live scrubbed or mid-flight strokes
            val targetShape = SoundIconGeometry.shapeFor(soundType)
            activePlan = SoundIconGeometry.computeOptimalPlan(
                fromPrimary = lastRenderedPrimary,
                toPrimary = targetShape.primary,
            )
            fromSound = targetSound
            targetSound = soundType

            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.80f,
                    stiffness = 340f,
                    visibilityThreshold = 0.001f,
                ),
            )
        }
    }

    Canvas(modifier = modifier.size(size)) {
        val animProgress = progress.value
        val drag = dragFraction().coerceIn(-1f, 1f)
        val isSettled = !progress.isRunning && animProgress >= 0.999f

        val effectivePlan: SoundIconGeometry.MorphPlan
        val effectiveFromSound: SoundType
        val effectiveToSound: SoundType
        val effectiveProgress: Float
        val effectiveDirection: Float

        if (isSettled && abs(drag) > 0.004f) {
            val sounds = SoundType.entries
            val count = sounds.size
            val index = targetSound.ordinal
            val peekSound = if (drag > 0f) {
                sounds[(index + 1) % count]
            } else {
                sounds[(index - 1 + count) % count]
            }
            effectivePlan = SoundIconGeometry.planFor(targetSound, peekSound)
            effectiveFromSound = targetSound
            effectiveToSound = peekSound
            effectiveProgress = abs(drag) * MAX_DRAG_SCRUB_FRACTION
            effectiveDirection = if (drag > 0f) 1f else -1f
        } else {
            effectivePlan = activePlan
            effectiveFromSound = fromSound
            effectiveToSound = targetSound
            effectiveProgress = animProgress
            effectiveDirection = morphDirection
        }

        drawMorphFrame(
            plan = effectivePlan,
            fromAccents = SoundIconGeometry.shapeFor(effectiveFromSound).accents,
            toAccents = SoundIconGeometry.shapeFor(effectiveToSound).accents,
            progress = effectiveProgress,
            direction = effectiveDirection,
            renderPrimary = renderPrimary,
            drawPath = drawPath,
            tint = tint,
        )

        // Snapshot rendered primary strokes for seamless interruptible transitions
        for (slot in 0 until SoundIconGeometry.PRIMARY_SLOTS) {
            renderPrimary[slot].copyInto(lastRenderedPrimary[slot])
        }
    }
}

/**
 * Stateless frame renderer used for mid-morph Compose `@Preview`s and visual verification.
 */
@Composable
internal fun MorphingSoundIconFrame(
    fromSound: SoundType,
    toSound: SoundType,
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    tint: Color = MaterialTheme.colorScheme.primary,
    direction: Float = 1f,
) {
    val plan = remember(fromSound, toSound) { SoundIconGeometry.planFor(fromSound, toSound) }
    val fromAccents = remember(fromSound) { SoundIconGeometry.shapeFor(fromSound).accents }
    val toAccents = remember(toSound) { SoundIconGeometry.shapeFor(toSound).accents }
    val renderPrimary = remember(fromSound) { SoundIconGeometry.shapeFor(fromSound).copyPrimary() }
    val drawPath = remember { Path() }

    Canvas(modifier = modifier.size(size)) {
        drawMorphFrame(
            plan = plan,
            fromAccents = fromAccents,
            toAccents = toAccents,
            progress = progress,
            direction = direction,
            renderPrimary = renderPrimary,
            drawPath = drawPath,
            tint = tint,
        )
    }
}

private fun DrawScope.drawMorphFrame(
    plan: SoundIconGeometry.MorphPlan,
    fromAccents: List<FloatArray>,
    toAccents: List<FloatArray>,
    progress: Float,
    direction: Float,
    renderPrimary: Array<FloatArray>,
    drawPath: Path,
    tint: Color,
) {
    val scale = size.minDimension / SoundIconGeometry.VIEWPORT_SIZE
    val offsetX = (size.width - SoundIconGeometry.VIEWPORT_SIZE * scale) * 0.5f
    val offsetY = (size.height - SoundIconGeometry.VIEWPORT_SIZE * scale) * 0.5f

    SoundIconGeometry.interpolatePrimaryInto(
        plan = plan,
        progress = progress,
        outPrimary = renderPrimary,
    )

    val clampedT = progress.coerceIn(0f, 1f)
    val arcPulse = sin(PI * clampedT).toFloat()
    val breathScale = 1f - MAX_BREATH_INSET * arcPulse
    val rotationDeg = -direction * MAX_ROTATION_DEGREES * arcPulse

    val strokeStyle = Stroke(
        width = SoundIconGeometry.STROKE_WIDTH_VP * scale,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
    )

    withTransform({
        val pivot = Offset(size.width * 0.5f, size.height * 0.5f)
        scale(scaleX = breathScale, scaleY = breathScale, pivot = pivot)
        rotate(degrees = rotationDeg, pivot = pivot)
    }) {
        // 1. Draw the 4 optimally matched primary silhouette strokes
        for (slot in 0 until SoundIconGeometry.PRIMARY_SLOTS) {
            drawPolyline(
                pts = renderPrimary[slot],
                trimFraction = 1f,
                scale = scale,
                offsetX = offsetX,
                offsetY = offsetY,
                drawPath = drawPath,
                color = tint,
                strokeStyle = strokeStyle,
            )
        }

        // 2. Choreograph outgoing accent details retracting cleanly along their paths
        val outTrim = SoundIconGeometry.outgoingAccentTrim(clampedT)
        if (outTrim > 0.01f) {
            val outColor = tint.copy(alpha = tint.alpha * outTrim)
            for (accent in fromAccents) {
                drawPolyline(
                    pts = accent,
                    trimFraction = outTrim,
                    scale = scale,
                    offsetX = offsetX,
                    offsetY = offsetY,
                    drawPath = drawPath,
                    color = outColor,
                    strokeStyle = strokeStyle,
                )
            }
        }

        // 3. Choreograph incoming accent details drawing smoothly into place
        val inTrim = SoundIconGeometry.incomingAccentTrim(clampedT)
        if (inTrim > 0.01f) {
            val inColor = tint.copy(alpha = tint.alpha * inTrim)
            for (accent in toAccents) {
                drawPolyline(
                    pts = accent,
                    trimFraction = inTrim,
                    scale = scale,
                    offsetX = offsetX,
                    offsetY = offsetY,
                    drawPath = drawPath,
                    color = inColor,
                    strokeStyle = strokeStyle,
                )
            }
        }
    }
}

private fun DrawScope.drawPolyline(
    pts: FloatArray,
    trimFraction: Float,
    scale: Float,
    offsetX: Float,
    offsetY: Float,
    drawPath: Path,
    color: Color,
    strokeStyle: Stroke,
) {
    val pairCount = pts.size / 2
    if (pairCount < 2 || trimFraction <= 0f) return

    val maxSegments = pairCount - 1
    val exactIndex = (trimFraction.coerceIn(0f, 1f) * maxSegments)
    val fullSegments = floor(exactIndex).toInt().coerceIn(0, maxSegments)
    val remainder = exactIndex - fullSegments

    drawPath.reset()
    drawPath.moveTo(offsetX + pts[0] * scale, offsetY + pts[1] * scale)
    for (i in 1..fullSegments) {
        drawPath.lineTo(offsetX + pts[i * 2] * scale, offsetY + pts[i * 2 + 1] * scale)
    }
    if (remainder > 0.001f && fullSegments < maxSegments) {
        val x0 = pts[fullSegments * 2]
        val y0 = pts[fullSegments * 2 + 1]
        val x1 = pts[(fullSegments + 1) * 2]
        val y1 = pts[(fullSegments + 1) * 2 + 1]
        drawPath.lineTo(
            offsetX + (x0 + (x1 - x0) * remainder) * scale,
            offsetY + (y0 + (y1 - y0) * remainder) * scale,
        )
    }

    drawPath(
        path = drawPath,
        color = color,
        style = strokeStyle,
    )
}

@Preview(name = "Smart Morphing Sound Icons - Resting & Transitions")
@Composable
private fun MorphingSoundIconFilmstripPreview() {
    HushTheme {
        Column(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.background)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val pairs = listOf(
                SoundType.WHITE_NOISE to SoundType.PINK_NOISE,
                SoundType.PINK_NOISE to SoundType.BROWN_NOISE,
                SoundType.BROWN_NOISE to SoundType.WOMB,
                SoundType.WOMB to SoundType.RAIN,
                SoundType.RAIN to SoundType.FAN,
                SoundType.FAN to SoundType.CAR,
                SoundType.CAR to SoundType.PLANE,
                SoundType.PLANE to SoundType.WHITE_NOISE,
            )
            val steps = listOf(0f, 0.35f, 0.65f, 1f)
            pairs.forEach { (from, to) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        text = "${from.name.take(3)}→${to.name.take(3)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    steps.forEach { t ->
                        MorphingSoundIconFrame(
                            fromSound = from,
                            toSound = to,
                            progress = t,
                            size = 32.dp,
                        )
                    }
                }
            }
        }
    }
}
