package io.github.maksimverzakov.hush.ui.components

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.core.graphics.createBitmap
import io.github.maksimverzakov.hush.R
import io.github.maksimverzakov.hush.ui.pixel.PixelArt
import io.github.maksimverzakov.hush.ui.pixel.PixelField
import io.github.maksimverzakov.hush.ui.pixel.PixelGrid
import io.github.maksimverzakov.hush.ui.pixel.PunkTacticsArt
import io.github.maksimverzakov.hush.ui.pixel.Sprite
import io.github.maksimverzakov.hush.ui.theme.QUIET_INK_ALPHA

/** The logo's cells are about half the usual size, so that the motto fits beside it on common phones. */
private val LOGO_CELL = 1.6.dp

private val SIDE_MARGIN = 32.dp
private val MAX_TEXT_WIDTH = 420.dp

/**
 * How the app works, who built it, the privacy policy and the app version. It covers the main screen cell by cell and
 * leaves the same way. The close button takes the place of the button that opened it.
 */
@Composable
fun InfoPage(isOpen: Boolean, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(
        targetValue = if (isOpen) 1f else 0f,
        animationSpec = tween(durationMillis = 400, easing = LinearEasing),
        label = "infoPage",
    )
    BackHandler(enabled = isOpen, onBack = onClose)
    if (!isOpen && shown == 0f) return

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .testTag("info_page")
            // Keeps touches from reaching the main screen below, and a sideways swipe from opening a link.
            .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> change.consume() } },
    ) {
        val grid = pixelGrid(constraints) ?: return@BoxWithConstraints
        Box(
            Modifier
                .fillMaxSize()
                .coveringCellByCell(grid) { shown }
                .background(MaterialTheme.colorScheme.background),
        ) {
            InfoText(grid)
            PixelSprite(PixelArt.close, grid, Modifier.placeOn(grid, grid.info))
            if (isOpen) {
                TouchArea(
                    area = grid.info,
                    grid = grid,
                    description = stringResource(R.string.cd_info_close),
                    onClick = onClose,
                )
            }
        }
    }
}

/** The tips in the middle, then the privacy policy and version, and the maker's banner last, beside the close button. */
@Composable
private fun InfoText(grid: PixelGrid) {
    val cell = with(LocalDensity.current) { grid.cellPx.toDp() }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(bottom = cell * (grid.rows - grid.info.top - grid.info.height)),
    ) {
        val textWidth = min(maxWidth - SIDE_MARGIN * 2, MAX_TEXT_WIDTH)
        val closeButtonLeft = maxWidth - cell * (grid.cols - grid.info.left)
        val bottomRowWidth = min(textWidth, closeButtonLeft - (maxWidth - textWidth) / 2)
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            BoxWithConstraints(Modifier.weight(1f)) {
                Column(
                    // Fills the space above the banner, and scrolls when there is more.
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = maxHeight)
                        .padding(top = 24.dp)
                        .width(textWidth),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Spacer(Modifier)
                    Tips(grid)
                    PrivacyAndVersion(Modifier.padding(top = 32.dp))
                }
            }
            Box(Modifier.width(textWidth)) {
                MakerBanner(grid, Modifier.width(bottomRowWidth).heightIn(min = cell * grid.info.height))
            }
        }
    }
}

@Composable
private fun Tips(grid: PixelGrid) {
    Column {
        Text(
            text = stringResource(R.string.info_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(24.dp))
        Tip(PixelArt.swipeSideways, R.string.info_sound, grid)
        Tip(PixelArt.swipeUpDown, R.string.info_timer, grid)
        Tip(PixelArt.moon.last(), R.string.info_background, grid)
    }
}

@Composable
private fun PrivacyAndVersion(modifier: Modifier) {
    val context = LocalContext.current
    val version = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.Center,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Link(stringResource(R.string.info_privacy), stringResource(R.string.link_privacy))
        Text(
            text = stringResource(R.string.info_version, version),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = QUIET_INK_ALPHA),
        )
    }
}

/** The small Punk Tactics logo with the motto beside it, in quiet ink. A tap opens the website, and the logo dips while pressed. */
@Composable
private fun MakerBanner(grid: PixelGrid, modifier: Modifier) {
    val ink = MaterialTheme.colorScheme.primary.copy(alpha = QUIET_INK_ALPHA)
    val maker = stringResource(R.string.maker)
    val website = stringResource(R.string.link_website)
    val uriHandler = LocalUriHandler.current
    val touches = remember { MutableInteractionSource() }
    val isPressed by touches.collectIsPressedAsState()
    val density = LocalDensity.current
    val cellPx = with(density) { LOGO_CELL.toPx() }.toInt().coerceAtLeast(1)
    val cell = with(density) { cellPx.toDp() }

    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clickable(interactionSource = touches, indication = null, role = Role.Button) {
                uriHandler.openInBrowser(website)
            }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(
            Modifier
                .size(cell * PunkTacticsArt.logo.width, cell * PunkTacticsArt.logo.height)
                .offset { IntOffset(0, if (isPressed) grid.cellPx else 0) }
                .drawSprite(PunkTacticsArt.logo, cellPx, ink)
                .semantics { contentDescription = maker },
        )
        Text(
            text = stringResource(R.string.info_motto),
            style = MaterialTheme.typography.bodyLarge,
            fontStyle = FontStyle.Italic,
            color = ink,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

/** Draws [sprite] from the top left corner, in cells of [cellPx] screen pixels. */
private fun Modifier.drawSprite(sprite: Sprite, cellPx: Int, color: Color): Modifier = drawWithCache {
    val cell = cellPx.toFloat()
    val path = Path().apply {
        for (i in 0 until sprite.size) {
            addRect(Rect(Offset(sprite.xs[i] * cell, sprite.ys[i] * cell), Size(cell, cell)))
        }
    }
    onDrawBehind { drawPath(path, color) }
}

@Composable
private fun Tip(sprite: Sprite, text: Int, grid: PixelGrid) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        PixelSprite(sprite, grid, Modifier.size(56.dp))
        Text(
            text = stringResource(text),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

/** An underlined line that opens [url]. */
@Composable
private fun Link(text: String, url: String) {
    val uriHandler = LocalUriHandler.current
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(interactionSource = null, indication = null, role = Role.Button) {
                uriHandler.openInBrowser(url)
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            textDecoration = TextDecoration.Underline,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

/** The browser does the rest: Hush itself has no internet access. Without a browser nothing happens. */
private fun UriHandler.openInBrowser(url: String) {
    try {
        openUri(url)
    } catch (_: IllegalArgumentException) {
    }
}

/** Draws [sprite] in the middle of its space, in the same cells as the main screen. */
@Composable
private fun PixelSprite(sprite: Sprite, grid: PixelGrid, modifier: Modifier) {
    val ink = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val cell = grid.cellPx.toFloat()
        val left = ((size.width - sprite.width * cell) / 2).toInt()
        val top = ((size.height - sprite.height * cell) / 2).toInt()
        for (i in 0 until sprite.size) {
            drawRect(ink, Offset(left + sprite.xs[i] * cell, top + sprite.ys[i] * cell), Size(cell, cell))
        }
    }
}

/** Shows only a share [shown] of the grid's cells, each one fully there or not at all. */
@Composable
private fun Modifier.coveringCellByCell(grid: PixelGrid, shown: () -> Float): Modifier {
    val mask = remember(grid) { CellMask(grid) }
    return graphicsLayer {
        compositingStrategy = if (shown() < 1f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }.drawWithContent {
        drawContent()
        val share = shown()
        if (share < 1f) {
            drawImage(
                image = mask.at(share),
                dstSize = IntSize(grid.cols * grid.cellPx, grid.rows * grid.cellPx),
                filterQuality = FilterQuality.None,
                blendMode = BlendMode.DstIn,
            )
        }
    }
}

/** Two bitmaps used in turn, because the GPU may still be reading the previous one. */
private class CellMask(private val grid: PixelGrid) {
    private val bitmaps = Array<Bitmap>(2) { createBitmap(grid.cols, grid.rows) }
    private val images = bitmaps.map { it.asImageBitmap() }
    private val cells = IntArray(grid.cols * grid.rows)
    private var current = 0

    fun at(share: Float): ImageBitmap {
        for (i in cells.indices) {
            cells[i] = if (PixelField.hash(i % grid.cols, i / grid.cols, 15) < share) -1 else 0
        }
        current = 1 - current
        bitmaps[current].setPixels(cells, 0, grid.cols, 0, 0, grid.cols, grid.rows)
        return images[current]
    }
}
