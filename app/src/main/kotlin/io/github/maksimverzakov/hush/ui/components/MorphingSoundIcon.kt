package io.github.maksimverzakov.hush.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.ui.theme.HushTheme

private val MorphEasing = CubicBezierEasing(0.4f, 0.0f, 0.2f, 1.0f)
private const val MORPH_DURATION_MS = 380

/**
 * Stationary, pure-Compose vector stroke-morphing icon for [SoundType].
 *
 * Smoothly morphs all 6 unified-stroke (`1.8dp`) vector paths in place between any two sounds
 * with zero external dependencies and zero per-frame allocations. Mid-flight sound changes
 * snapshot the live interpolated strokes so rapid swipes remain fluid and interruptible.
 */
@Composable
fun MorphingSoundIcon(
    soundType: SoundType,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    tint: Color = MaterialTheme.colorScheme.primary,
) {
    var fromShape by remember { mutableStateOf(SoundIconGeometry.shapeFor(soundType)) }
    var targetSound by remember { mutableStateOf(soundType) }
    val progress = remember { Animatable(1f) }
    val renderBuffer = remember { SoundIconGeometry.shapeFor(soundType).deepCopy() }
    val drawPath = remember { Path() }

    LaunchedEffect(soundType) {
        if (soundType != targetSound) {
            // Snapshot exact mid-flight geometry so rapid swipes morph seamlessly without snapping
            SoundIconGeometry.interpolateInto(
                from = fromShape,
                to = SoundIconGeometry.shapeFor(targetSound),
                progress = progress.value,
                out = renderBuffer,
            )
            fromShape = renderBuffer.deepCopy()
            targetSound = soundType
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = MORPH_DURATION_MS, easing = MorphEasing),
            )
        }
    }

    MorphingSoundIconCanvas(
        fromShape = fromShape,
        toShape = SoundIconGeometry.shapeFor(targetSound),
        progress = progress.value,
        renderBuffer = renderBuffer,
        drawPath = drawPath,
        tint = tint,
        modifier = modifier.size(size),
    )
}

/**
 * Stateless frame renderer used by [MorphingSoundIcon] and mid-morph Compose `@Preview`s.
 */
@Composable
internal fun MorphingSoundIconFrame(
    fromSound: SoundType,
    toSound: SoundType,
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    tint: Color = MaterialTheme.colorScheme.primary,
) {
    val fromShape = remember(fromSound) { SoundIconGeometry.shapeFor(fromSound) }
    val toShape = remember(toSound) { SoundIconGeometry.shapeFor(toSound) }
    val renderBuffer = remember { fromShape.deepCopy() }
    val drawPath = remember { Path() }

    MorphingSoundIconCanvas(
        fromShape = fromShape,
        toShape = toShape,
        progress = progress,
        renderBuffer = renderBuffer,
        drawPath = drawPath,
        tint = tint,
        modifier = modifier.size(size),
    )
}

@Composable
private fun MorphingSoundIconCanvas(
    fromShape: SoundIconGeometry.IconShape,
    toShape: SoundIconGeometry.IconShape,
    progress: Float,
    renderBuffer: SoundIconGeometry.IconShape,
    drawPath: Path,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val scale = this.size.minDimension / SoundIconGeometry.VIEWPORT_SIZE
        val offsetX = (this.size.width - SoundIconGeometry.VIEWPORT_SIZE * scale) * 0.5f
        val offsetY = (this.size.height - SoundIconGeometry.VIEWPORT_SIZE * scale) * 0.5f

        SoundIconGeometry.interpolateInto(
            from = fromShape,
            to = toShape,
            progress = progress,
            out = renderBuffer,
        )

        val strokeStyle = Stroke(
            width = SoundIconGeometry.STROKE_WIDTH_VP * scale,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )

        for (slot in 0 until SoundIconGeometry.STROKE_SLOTS) {
            val pts = renderBuffer.strokes[slot]
            drawPath.reset()
            drawPath.moveTo(offsetX + pts[0] * scale, offsetY + pts[1] * scale)
            var idx = 2
            while (idx < pts.size) {
                drawPath.lineTo(offsetX + pts[idx] * scale, offsetY + pts[idx + 1] * scale)
                idx += 2
            }
            drawPath(
                path = drawPath,
                color = tint,
                style = strokeStyle,
            )
        }
    }
}

@Preview(name = "Morphing Sound Icons - Resting & Transitions")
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
