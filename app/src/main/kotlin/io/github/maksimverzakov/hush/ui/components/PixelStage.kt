package io.github.maksimverzakov.hush.ui.components

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.maksimverzakov.hush.R
import io.github.maksimverzakov.hush.model.SleepTimerOption
import io.github.maksimverzakov.hush.model.SoundType
import io.github.maksimverzakov.hush.ui.HushUiState
import io.github.maksimverzakov.hush.ui.formatRemainingTime
import io.github.maksimverzakov.hush.ui.pixel.CellRect
import io.github.maksimverzakov.hush.ui.pixel.Emission
import io.github.maksimverzakov.hush.ui.pixel.FieldFrame
import io.github.maksimverzakov.hush.ui.pixel.FieldSpace
import io.github.maksimverzakov.hush.ui.pixel.PixelArt
import io.github.maksimverzakov.hush.ui.pixel.PixelField
import io.github.maksimverzakov.hush.ui.pixel.PixelGrid
import io.github.maksimverzakov.hush.ui.pixel.PixelMorph
import io.github.maksimverzakov.hush.ui.pixel.PixelScene
import io.github.maksimverzakov.hush.ui.pixel.PixelText
import io.github.maksimverzakov.hush.ui.pixel.Sprite
import io.github.maksimverzakov.hush.ui.theme.QUIET_INK_ALPHA
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The whole Hush screen as one pixel picture: generative background, sound icon and name, timer and
 * buttons share a single grid of equal cells. Invisible touch areas on top carry clicks and TalkBack.
 *
 * [soundPosition] is the one number behind every sound change: whole values are the sounds in order
 * (repeating in both directions) and fractions are the way between two of them. Finger, icon, name
 * and background all follow it. [timerPosition] does the same for the sleep timer options.
 * [areControlsDimmed] takes everything in full ink down to the quiet strength.
 */
@Composable
fun PixelStage(
    uiState: HushUiState,
    soundPosition: () -> Float,
    timerPosition: () -> Float,
    areControlsDimmed: Boolean,
    onSelectSound: (SoundType) -> Unit,
    onSelectTimer: (SleepTimerOption) -> Unit,
    onTogglePlayback: () -> Unit,
    onToggleVisualBackground: () -> Unit,
    onOpenInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val grid = pixelGrid(constraints) ?: return@BoxWithConstraints
        val playPress = remember { MutableInteractionSource() }
        PixelPicture(uiState, grid, soundPosition, timerPosition, areControlsDimmed, playPress)
        TouchAreas(
            uiState = uiState,
            grid = grid,
            playPress = playPress,
            onSelectSound = onSelectSound,
            onSelectTimer = onSelectTimer,
            onTogglePlayback = onTogglePlayback,
            onToggleVisualBackground = onToggleVisualBackground,
            onOpenInfo = onOpenInfo,
        )
    }
}

/** The grid for a window of this size, or null while it has no size. */
@Composable
internal fun pixelGrid(constraints: Constraints): PixelGrid? {
    if (constraints.maxWidth == 0 || constraints.maxHeight == 0) return null
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val bars = WindowInsets.systemBars
    return PixelGrid.create(
        widthPx = constraints.maxWidth,
        heightPx = constraints.maxHeight,
        density = density.density,
        fontScale = density.fontScale,
        insetLeftPx = bars.getLeft(density, direction),
        insetTopPx = bars.getTop(density),
        insetRightPx = bars.getRight(density, direction),
        insetBottomPx = bars.getBottom(density),
    )
}

@Composable
private fun PixelPicture(
    uiState: HushUiState,
    grid: PixelGrid,
    soundPosition: () -> Float,
    timerPosition: () -> Float,
    areControlsDimmed: Boolean,
    playPress: MutableInteractionSource,
) {
    val sounds = SoundType.entries
    val context = LocalContext.current
    val names = sounds.map { stringResource(it.labelRes) }
    val smallNames = remember(names) {
        val text = PixelText(checkNotNull(ResourcesCompat.getFont(context, R.font.jersey10)))
        names.map(text::render)
    }
    val nameSprites = remember(smallNames, grid.textScale) { smallNames.map { it.enlarged(grid.textScale) } }
    val iconSprites = remember { sounds.map(PixelArt::icon) }
    val iconMorphs = rememberMorphs(iconSprites, scale = 1)
    val nameMorphs = rememberMorphs(smallNames, grid.textScale)
    val playMorph = remember { PixelMorph.between(PixelArt.play, PixelArt.pause) }

    // On pause nothing new appears, and what is left keeps moving while it falls apart.
    val isFieldActive = uiState.isPlaying && uiState.isVisualBackgroundEnabled
    val density = animateFloatAsState(
        targetValue = if (!isFieldActive) 0f else if (uiState.isFadingOut) FADING_DENSITY else 1f,
        animationSpec = if (isFieldActive) {
            tween(durationMillis = 700)
        } else {
            tween(durationMillis = DISSOLVE_MS, easing = FastOutLinearInEasing)
        },
        label = "fieldDensity",
    )
    val playing by animateFloatAsState(
        targetValue = if (uiState.isPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = 320),
        label = "playGlyph",
    )
    val backgroundShown by animateFloatAsState(
        targetValue = if (uiState.isVisualBackgroundEnabled) 1f else 0f,
        animationSpec = tween(durationMillis = 450, easing = LinearEasing),
        label = "backgroundButton",
    )
    val dimmed by animateFloatAsState(
        targetValue = if (areControlsDimmed) 1f else 0f,
        animationSpec = tween(durationMillis = if (areControlsDimmed) DIM_MS else WAKE_MS),
        label = "controlsDimmed",
    )
    val pressed by playPress.collectIsPressedAsState()
    val frame by rememberFieldFrame(
        grid = grid,
        soundPosition = soundPosition,
        isActive = isFieldActive,
        density = { density.value },
        speed = if (uiState.isFadingOut) FADING_SPEED else 1.0,
    )

    val timerText = timerText(uiState)
    val timerLabels = SleepTimerOption.entries.map { stringResource(it.labelRes) }
    val leavingTimer = rememberLeavingTimer(uiState.selectedTimer, timerText, timerPosition)
    val durations = remember { DurationSprites() }

    val colors = MaterialTheme.colorScheme
    // One ink: full strength for what is active or can be tapped, quiet for what is behind or next.
    val quietInk = colors.primary.copy(alpha = QUIET_INK_ALPHA)
    val ink = lerp(colors.primary, quietInk, dimmed)
    val surface = remember(grid) { PixelSurface(grid) }

    Canvas(Modifier.fillMaxSize().testTag("pixel_stage")) {
        val position = soundPosition()
        val base = floor(position + SETTLED).toInt()
        val progress = (position - base).let { if (it < SETTLED) 0f else it }
        val index = base.mod(sounds.size)
        val scene = surface.scene
        scene.clear()

        frame?.let {
            scene.drawField(it, index, progress, density.value, quietInk.toArgb())
        }

        fun drawChanging(sprites: List<Sprite>, morphs: List<PixelMorph>?, area: CellRect, color: Int) {
            val here = sprites[index]
            val next = sprites[(index + 1) % sprites.size]
            if (progress == 0f || morphs == null) {
                scene.drawCentered(if (progress < 0.5f) here else next, area, color)
            } else {
                scene.drawMorph(morphs[index], progress, area.centerX - MORPH_CENTER, area.top, color)
            }
        }
        scene.clearInside(iconSprites[index], iconSprites[(index + 1) % sounds.size], progress, grid.icon)
        drawChanging(iconSprites, iconMorphs, grid.icon, ink.toArgb())

        val timerAt = timerPosition()
        val timerBase = floor(timerAt + SETTLED).toInt()
        val timerProgress = (timerAt - timerBase).let { if (it < SETTLED) 0f else it }
        fun activeTime(step: Int): String = when (val option = (timerBase + step).mod(timerLabels.size)) {
            uiState.selectedTimer.ordinal -> timerText
            leavingTimer?.first -> leavingTimer.second
            else -> timerLabels[option]
        }
        // The times scroll like a list. Offset 0 is the active time, 1 is the next one below it.
        // Anything leaving the list loses its pixels on the way, before it can reach the sound name.
        val slotHeight = grid.timerPreview.top - grid.timer.top
        for (step in -1..2) {
            val offset = step - timerProgress
            val visible = when {
                offset < 0f -> 1f + offset * 2f
                offset <= 1f -> maxOf(1f - playing, (1f - offset) * 2f)
                else -> (2f - offset) * (1f - playing)
            }.coerceIn(0f, 1f)
            if (visible == 0f) continue
            scene.drawCentered(
                durations.sprite(activeTime(step)),
                grid.timer.copy(top = grid.timer.top + (offset * slotHeight).roundToInt()),
                lerp(ink, quietInk, abs(offset).coerceAtMost(1f)).toArgb(),
                grid.textScale,
                density = visible,
            )
        }
        drawChanging(nameSprites, nameMorphs, grid.name, ink.toArgb())

        val arrowColor = ink.toArgb()
        // Both arrows stretch outward halfway through a swipe and then spring back.
        val stretch = (sin(PI * progress) * (PixelArt.next.size - 1)).roundToInt()
        fun drawArrow(steps: List<Sprite>, area: CellRect, side: Int) =
            scene.drawCentered(steps[stretch], area.copy(left = area.left + side * stretch), arrowColor)
        drawArrow(PixelArt.previous, grid.previous, side = -1)
        drawArrow(PixelArt.next, grid.next, side = 1)
        // The moon is filled while the background is on. Both corner buttons are rarely needed, so they stay quiet.
        val moon = PixelArt.moon[(backgroundShown * (PixelArt.moon.size - 1)).roundToInt()]
        for ((button, area) in listOf(moon to grid.visualToggle, PixelArt.info to grid.info)) {
            scene.clearInside(button, button, 0f, area.copy(top = area.centerY - button.height / 2))
            scene.drawCentered(button, area, quietInk.toArgb())
        }

        val radius = PixelGrid.BUTTON_SIZE / 2 - if (pressed) 1 else 0
        scene.drawDisc(
            grid.button,
            radius,
            colors.primaryContainer.toArgb(),
        )
        // The play mark sits one cell to the right so it looks centred.
        val nudge = if (playing < 0.5f) 1 else 0
        scene.drawMorph(
            playMorph,
            playing,
            left = grid.button.centerX - PixelArt.pause.width / 2 + nudge,
            top = grid.button.centerY - PixelArt.pause.height / 2,
            color = ink.toArgb(),
            clearEdges = false,
        )

        drawImage(
            image = surface.upload(),
            dstSize = IntSize(grid.cols * grid.cellPx, grid.rows * grid.cellPx),
            filterQuality = FilterQuality.None,
        )
    }
}

/** Two bitmaps used in turn, because the GPU may still be reading the previous one. */
private class PixelSurface(private val grid: PixelGrid) {
    val scene = PixelScene(grid)
    private val bitmaps = Array<Bitmap>(2) { createBitmap(grid.cols, grid.rows) }
    private val images: List<ImageBitmap> = bitmaps.map { it.asImageBitmap() }
    private var current = 0

    fun upload(): ImageBitmap {
        current = 1 - current
        bitmaps[current].setPixels(scene.argb, 0, grid.cols, 0, 0, grid.cols, grid.rows)
        return images[current]
    }
}

/**
 * The option that was just replaced and the time it last showed, until the change has finished.
 * Without it a running countdown would jump back to its full length on its way out.
 */
@Composable
private fun rememberLeavingTimer(
    selected: SleepTimerOption,
    text: String,
    position: () -> Float,
): Pair<Int, String>? {
    val shown = remember { arrayOf(selected.ordinal to text) }
    var leaving by remember { mutableStateOf<Pair<Int, String>?>(null) }
    val previous = shown[0]
    val changed = previous.first != selected.ordinal
    SideEffect {
        if (changed) leaving = previous
        shown[0] = selected.ordinal to text
    }
    LaunchedEffect(selected) {
        snapshotFlow { (position() - selected.ordinal).mod(SleepTimerOption.entries.size.toFloat()) }
            .first { it < SETTLED || it > SleepTimerOption.entries.size - SETTLED }
        leaving = null
    }
    return if (changed) previous else leaving
}

/** Keeps the few times on screen, so a frame does not lay them out again. */
private class DurationSprites {
    private val sprites = LruCache<String, Sprite>(8)

    fun sprite(text: String): Sprite =
        sprites[text] ?: PixelArt.duration(text).also { sprites.put(text, it) }
}

/** Works out the pixel routes between neighbours, drawn [scale] times enlarged, off the main thread. Null until ready. */
@Composable
private fun rememberMorphs(sprites: List<Sprite>, scale: Int): List<PixelMorph>? {
    val morphs by produceState<List<PixelMorph>?>(null, sprites, scale) {
        value = null
        value = withContext(Dispatchers.Default) {
            sprites.indices.map { i ->
                PixelMorph.centered(sprites[i], sprites[(i + 1) % sprites.size], MORPH_CENTER, scale)
            }
        }
    }
    return morphs
}

/**
 * Draws background frames off the main thread, at an even pace while the picture is moving.
 * Once a pause has let it run out, or off screen, it costs nothing. When the phone is set to remove
 * animations it holds still.
 */
@Composable
private fun rememberFieldFrame(
    grid: PixelGrid,
    soundPosition: () -> Float,
    isActive: Boolean,
    density: () -> Float,
    speed: Double,
): State<FieldFrame?> {
    val painter = remember(grid) { FieldPainter(grid) }
    val currentPosition by rememberUpdatedState(soundPosition)
    val active by rememberUpdatedState(isActive)
    val currentDensity by rememberUpdatedState(density)
    val currentSpeed by rememberUpdatedState(speed)
    val lifecycleOwner = LocalLifecycleOwner.current
    val isInspection = LocalInspectionMode.current
    val clock = remember { FieldClock(isActive) }
    val frame = remember(grid) {
        mutableStateOf(if (isActive) painter.paint(soundsAt(soundPosition()), clock.seconds, Emission.Always) else null)
    }

    LaunchedEffect(isActive) { clock.setActive(isActive) }
    LaunchedEffect(grid, isInspection, lifecycleOwner) {
        if (isInspection) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var due = 0L
            var last: Pair<Int, Int?>? = null
            while (true) {
                if (!active && currentDensity() <= 0f) {
                    // Nothing to show: wait for playback, which then starts from an empty picture.
                    clock.clear()
                    last = null
                    snapshotFlow { active || currentDensity() > 0f }.first { it }
                }
                val shown = soundsAt(currentPosition())
                val moving = ValueAnimator.areAnimatorsEnabled()
                val seconds = clock.seconds
                val emission = if (moving) clock.emission else Emission.Always
                val next = withContext(Dispatchers.Default) { painter.paint(shown, seconds, emission) }
                val changed = snapshotFlow { soundsAt(currentPosition()) != shown || (!moving && !active) }
                if (!moving) {
                    frame.value = next
                    changed.first { it }
                    continue
                }
                // The frame is ready early and waits for its turn, so painting time never shows as an
                // uneven step. Other sounds coming into view can't wait.
                if (shown == last) {
                    val wait = (due - System.nanoTime()) / 1_000_000
                    if (wait > 0 && withTimeoutOrNull(wait) { changed.first { it } } != null) {
                        last = null
                        continue
                    }
                } else {
                    due = System.nanoTime()
                }
                frame.value = next
                last = shown
                val step = frameNanos(shown)
                due = maxOf(due, System.nanoTime() - step) + step
                clock.seconds += step / 1e9 * currentSpeed
            }
        }
    }
    return frame
}

/** The ground below the plane and the train moves one whole cell in each frame. Anything else would make it stutter. */
private fun frameNanos(sounds: Pair<Int, Int?>): Long {
    fun passesGround(sound: Int?) = sound == SoundType.PLANE.ordinal || sound == SoundType.TRAIN.ordinal
    val rate = if (passesGround(sounds.first) || passesGround(sounds.second)) PixelField.GROUND_SPEED else FRAME_RATE
    return 1_000_000_000L / rate
}

/** Time inside the background picture, and when it was silent. */
private class FieldClock(private var active: Boolean) {
    var seconds = START_SECONDS
    var emission = if (active) Emission.Always else Emission.Never
        private set

    /** Forgets what was on its way when the sound stopped. */
    fun clear() {
        if (!active) emission = Emission.Never
    }

    fun setActive(value: Boolean) {
        if (value == active) return
        active = value
        emission = if (value) emission.resumedAt(seconds) else emission.pausedAt(seconds)
    }
}

/** Reuses three sets of buffers: one on screen, one possibly still being read, one being painted. */
private class FieldPainter(private val grid: PixelGrid) {
    private val space = FieldSpace(grid.cols, grid.rows, grid.main.centerX, grid.main.centerY, grid.main.width / 2)
    private val buffers = Array(3) { ByteArray(grid.cols * grid.rows) to ByteArray(grid.cols * grid.rows) }
    private var turn = 0

    fun paint(sounds: Pair<Int, Int?>, seconds: Double, emission: Emission): FieldFrame {
        turn = (turn + 1) % buffers.size
        val (cells, secondCells) = buffers[turn]
        PixelField.fill(SoundType.entries[sounds.first], cells, space, seconds, emission)
        sounds.second?.let { PixelField.fill(SoundType.entries[it], secondCells, space, seconds, emission) }
        return FieldFrame(sounds.first, sounds.second, cells, secondCells)
    }
}

private fun soundsAt(position: Float): Pair<Int, Int?> {
    val count = SoundType.entries.size
    val base = floor(position + SETTLED).toInt()
    return base.mod(count) to if (position - base < SETTLED) null else (base + 1).mod(count)
}

@Composable
private fun TouchAreas(
    uiState: HushUiState,
    grid: PixelGrid,
    playPress: MutableInteractionSource,
    onSelectSound: (SoundType) -> Unit,
    onSelectTimer: (SleepTimerOption) -> Unit,
    onTogglePlayback: () -> Unit,
    onToggleVisualBackground: () -> Unit,
    onOpenInfo: () -> Unit,
) {
    val sounds = SoundType.entries
    val previous = sounds[(uiState.selectedSound.ordinal - 1).mod(sounds.size)]
    val next = sounds[(uiState.selectedSound.ordinal + 1).mod(sounds.size)]
    val soundLabel = stringResource(uiState.selectedSound.labelRes)

    TouchArea(
        area = grid.previous,
        grid = grid,
        description = stringResource(R.string.cd_previous_sound, stringResource(previous.labelRes)),
        onClick = { onSelectSound(previous) },
    )
    TouchArea(
        area = grid.next,
        grid = grid,
        description = stringResource(R.string.cd_next_sound, stringResource(next.labelRes)),
        onClick = { onSelectSound(next) },
    )
    Box(
        Modifier.placeOn(grid, grid.name).semantics {
            text = AnnotatedString(soundLabel)
            selected = true
        },
    )

    val timerText = timerText(uiState)
    val isPausedMidCountdown = !uiState.isPlaying &&
        uiState.selectedTimer != SleepTimerOption.ENDLESS &&
        uiState.remainingSeconds != null &&
        uiState.remainingSeconds < (uiState.selectedTimer.durationSeconds ?: Long.MAX_VALUE)
    val timerDescription = stringResource(
        if (isPausedMidCountdown) R.string.cd_sleep_timer_paused else R.string.cd_sleep_timer,
        timerText,
    )
    val nextTimer = nextTimer(uiState.selectedTimer)
    val nextTimerText = stringResource(nextTimer.labelRes)
    val nextTimerDescription = stringResource(R.string.cd_set_sleep_timer, nextTimerText)
    // Not clickable, so a stray tap can't reset a running countdown. TalkBack can still change the
    // timer from here while the next time is hidden.
    Box(
        Modifier.placeOn(grid, grid.timer).semantics {
            text = AnnotatedString(timerText)
            contentDescription = timerDescription
            customActions = listOf(
                CustomAccessibilityAction(nextTimerDescription) {
                    onSelectTimer(nextTimer)
                    true
                },
            )
        },
    )
    val previewTouch = grid.previous.height
    if (!uiState.isPlaying) TouchArea(
        area = CellRect(
            left = grid.timerPreview.left,
            top = grid.timerPreview.top - 3,
            width = grid.timerPreview.width,
            height = maxOf(previewTouch, grid.timerPreview.height + 6),
        ),
        grid = grid,
        description = nextTimerDescription,
        label = nextTimerText,
        onClick = { onSelectTimer(nextTimer) },
    )
    TouchArea(
        area = grid.button,
        grid = grid,
        description = stringResource(
            if (uiState.isPlaying) R.string.cd_pause_sound else R.string.cd_play_sound,
            soundLabel,
        ),
        interactionSource = playPress,
        onClick = onTogglePlayback,
    )
    TouchArea(
        area = grid.visualToggle,
        grid = grid,
        description = stringResource(
            if (uiState.isVisualBackgroundEnabled) R.string.cd_ambient_visual_hide else R.string.cd_ambient_visual_show,
        ),
        toggled = uiState.isVisualBackgroundEnabled,
        onClick = onToggleVisualBackground,
    )
    TouchArea(
        area = grid.info,
        grid = grid,
        description = stringResource(R.string.cd_info_open),
        onClick = onOpenInfo,
    )
}

@Composable
internal fun TouchArea(
    area: CellRect,
    grid: PixelGrid,
    description: String,
    onClick: () -> Unit,
    label: String? = null,
    toggled: Boolean? = null,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val haptic = LocalHapticFeedback.current
    Box(
        Modifier
            .placeOn(grid, area)
            .clickable(interactionSource = interactionSource, indication = null, role = Role.Button) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .semantics {
                contentDescription = description
                if (label != null) text = AnnotatedString(label)
                if (toggled != null) {
                    role = Role.Switch
                    toggleableState = ToggleableState(toggled)
                }
            },
    )
}

@Composable
internal fun Modifier.placeOn(grid: PixelGrid, area: CellRect): Modifier = with(LocalDensity.current) {
    absoluteOffset { IntOffset(area.left * grid.cellPx, area.top * grid.cellPx) }
        .size((area.width * grid.cellPx).toDp(), (area.height * grid.cellPx).toDp())
}

@Composable
private fun timerText(uiState: HushUiState): String {
    val remaining = uiState.remainingSeconds
    return if (uiState.selectedTimer != SleepTimerOption.ENDLESS && remaining != null) {
        formatRemainingTime(remaining)
    } else {
        stringResource(uiState.selectedTimer.labelRes)
    }
}

private fun nextTimer(timer: SleepTimerOption): SleepTimerOption =
    SleepTimerOption.entries[(timer.ordinal + 1) % SleepTimerOption.entries.size]

private const val FRAME_RATE = 20
private const val START_SECONDS = 40.0
private const val DISSOLVE_MS = 2_600
private const val DIM_MS = 1_500
private const val WAKE_MS = 200
private const val FADING_DENSITY = 0.55f
private const val FADING_SPEED = 0.55
private const val SETTLED = 0.002f
private const val MORPH_CENTER = 64
