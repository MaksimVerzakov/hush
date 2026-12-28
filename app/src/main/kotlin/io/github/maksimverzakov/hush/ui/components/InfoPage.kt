package io.github.maksimverzakov.hush.ui.components

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import io.github.maksimverzakov.hush.R
import io.github.maksimverzakov.hush.ui.pixel.PixelArt
import io.github.maksimverzakov.hush.ui.pixel.PixelField
import io.github.maksimverzakov.hush.ui.pixel.PixelGrid
import io.github.maksimverzakov.hush.ui.pixel.Sprite

/**
 * How the app works, who built it, how to support it and the privacy policy. It covers the main screen cell by cell and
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
            // Keeps swipes and taps from reaching the main screen below.
            .pointerInput(Unit) {},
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

@Composable
private fun InfoText(grid: PixelGrid) {
    val cell = with(LocalDensity.current) { grid.cellPx.toDp() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            // Keeps clear of the close button.
            .padding(bottom = cell * (grid.rows - grid.info.top))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Column(Modifier.widthIn(max = 420.dp).fillMaxWidth()) {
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
            Spacer(Modifier.height(32.dp))
            val maker = stringResource(R.string.maker)
            Link(stringResource(R.string.info_website, maker), underlined = maker, stringResource(R.string.link_website))
            Text(
                text = stringResource(R.string.info_motto),
                style = MaterialTheme.typography.titleLarge,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(24.dp))
            val support = stringResource(R.string.info_support, maker)
            Link(support, underlined = support, stringResource(R.string.link_support))
            val privacy = stringResource(R.string.info_privacy)
            Link(privacy, underlined = privacy, stringResource(R.string.link_privacy))
        }
    }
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

/** A line that opens [url]. All of it can be tapped, and [underlined] is the part that looks like a link. */
@Composable
private fun Link(text: String, underlined: String, url: String) {
    val uriHandler = LocalUriHandler.current
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(interactionSource = null, indication = null, role = Role.Button) {
                // The browser does the rest: Hush itself has no internet access. Without a browser nothing happens.
                try {
                    uriHandler.openUri(url)
                } catch (_: IllegalArgumentException) {
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = buildAnnotatedString {
                append(text)
                val start = text.indexOf(underlined)
                addStyle(SpanStyle(textDecoration = TextDecoration.Underline), start, start + underlined.length)
            },
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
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
