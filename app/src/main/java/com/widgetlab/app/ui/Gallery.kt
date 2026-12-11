package com.widgetlab.app.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.toArgb
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.text.CouiTextKind
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.GlassVariation
import com.widgetlab.app.engine.WidgetLook
import com.widgetlab.app.engine.data.DataRegistry
import com.widgetlab.app.engine.model.showsLiveData
import com.widgetlab.app.engine.model.WidgetDesign
import com.widgetlab.app.engine.render.WidgetRenderer
import com.widgetlab.app.engine.store.DesignRepository
import com.widgetlab.app.widget.WidgetSizes
import com.widgetlab.app.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.text.Text as CouiText

/** The gap between tiles, and the breathing room around a widget inside its tile. */
private val GAP = 12.dp

/**
 * Down the page the gaps are wider than across it, and deliberately so. A caption belongs to the
 * preview above it, so it sits close to that one and well clear of the next -- at an equal gap
 * either side it reads as floating between the two. ROW_GAP is the clear side, CAPTION_GAP the
 * close one.
 */
private val ROW_GAP = 26.dp
private val CAPTION_GAP = 10.dp

/** Room under the search bar, which otherwise sits straight on the first row of widgets. */
private val TOP_GAP = 18.dp

/** How tall a tile's preview may get before the widget is scaled down to fit. */

/**
 * Which tiles run the full width.
 *
 * Every design here has a layout for every size class, so nothing in the data decides this. Two
 * square tiles then one wide one gives the page the rhythm of a Home screen rather than a plain
 * two-column list, and it shows each design at both shapes as you scroll.
 */
private fun isWide(index: Int) = index % 3 == 2

/**
 * The home page: the whole gallery as tiles, each one the real widget drawn by the engine over a
 * stand-in wallpaper, at the size it would really be. Tapping a tile opens that design's sizes.
 */
/**
 * Reads every value once, then keeps reading while [live] -- a chart of the last few minutes
 * only fills in if somebody keeps asking. One second is the preview's own beat; a placed widget
 * is slower, since this only runs while the page is actually on screen.
 */
private suspend fun liveValues(ctx: Context, live: Boolean, onValues: (Map<String, String>) -> Unit) {
    while (true) {
        onValues(withContext(Dispatchers.Default) { DataRegistry.collect(ctx) })
        if (!live) return
        delay(1_000L)
    }
}

@Composable
internal fun WidgetGalleryPage(
    resumeTick: Int,
    scroll: LazyGridState,
    content: PaddingValues,
    inner: PaddingValues,
    colors: CouiPageColors,
    query: String,
    onOpen: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val all = remember { DesignRepository.all(ctx) }
    val live = remember(all) { all.any { showsLiveData(it) } }
    val values by produceState(emptyMap<String, String>(), resumeTick, live) {
        liveValues(ctx, live) { value = it }
    }
    val designs = remember(all, query) {
        if (query.isBlank()) all
        else all.filter {
            it.name.contains(query, ignoreCase = true) || it.description.contains(query, ignoreCase = true)
        }
    }
    val sizes = remember { WidgetSizes.gallery(ctx) }
    val look = remember(resumeTick) { AppSettings.look(ctx) }
    val variation = remember(resumeTick) { AppSettings.variation(ctx) }
    val square = remember(sizes) { sizes.firstOrNull { it.columns == 2 && it.rows == 2 } ?: sizes.first() }
    val wide = remember(sizes) { sizes.filter { it.rows == 2 }.maxByOrNull { it.columns } ?: square }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize().consumeWindowInsets(inner),
        state = scroll,
        contentPadding = PaddingValues(
            start = CouiPageDefaults.rowPadding,
            end = CouiPageDefaults.rowPadding,
            top = content.calculateTopPadding() + TOP_GAP,
            bottom = content.calculateBottomPadding() + BOTTOM_CLEARANCE,
        ),
        horizontalArrangement = Arrangement.spacedBy(GAP),
        verticalArrangement = Arrangement.spacedBy(ROW_GAP),
        overscrollEffect = rememberCouiOverscrollEffect(),
    ) {
        itemsIndexed(
            designs,
            key = { _, d -> d.id },
            span = { i, _ -> GridItemSpan(if (isWide(i)) 2 else 1) },
        ) { i, design ->
            GalleryTile(
                design = design,
                values = values,
                size = if (isWide(i)) wide else square,
                look = look,
                variation = variation,
                colors = colors,
            ) { onOpen(design.id) }
        }
    }
}

@Composable
private fun GalleryTile(
    design: WidgetDesign,
    values: Map<String, String>,
    size: WidgetSizes.GridSize,
    look: WidgetLook,
    variation: GlassVariation,
    colors: CouiPageColors,
    onOpen: () -> Unit,
) {
    Column(Modifier.clickable(onClickLabel = "Open ${design.name}", onClick = onOpen)) {
        WidgetOnField(design, values, size, look, variation, size.widthDp, colors.card.toArgb(), Modifier.fillMaxWidth())
        Spacer(Modifier.height(CAPTION_GAP))
        Row(verticalAlignment = Alignment.CenterVertically) {
            // fill = false so a short name keeps the size tight beside it rather than pushing
            // it to the far edge; a long one still gets the whole row and ellipsises.
            CouiText(
                text = design.name,
                kind = CouiTextKind.ItemTitle,
                color = colors.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(8.dp))
            CouiText(
                text = "${size.columns} × ${size.rows}",
                kind = CouiTextKind.ItemSummary,
                color = colors.summary,
                maxLines = 1,
            )
        }
    }
}

/**
 * One design at every size it can be put at -- what you get after tapping a tile.
 *
 * The launcher, not the app, decides how big a pinned widget lands, so these are previews rather
 * than choices: they show what the design does with each shape before you add it.
 */
@Composable
internal fun DesignDetailPage(
    designId: String,
    resumeTick: Int,
    scroll: LazyListState,
    content: PaddingValues,
    inner: PaddingValues,
    colors: CouiPageColors,
) {
    val ctx = LocalContext.current
    val design = remember(designId) { DesignRepository.find(ctx, designId) }
    val live = remember(design) { showsLiveData(design) }
    val values by produceState(emptyMap<String, String>(), resumeTick, designId, live) {
        liveValues(ctx, live) { value = it }
    }
    val sizes = remember { WidgetSizes.gallery(ctx) }
    // The moon design leaves out 2x1, too small for it.
    val own = remember(design, sizes) {
        if (design.id == "moon_phase") sizes.filter { it.rows > 1 || it.columns > 2 } else sizes
    }
    val look = remember(resumeTick) { AppSettings.look(ctx) }
    val variation = remember(resumeTick) { AppSettings.variation(ctx) }
    // The widest size this design offers sets the ruler for the whole page.
    val widest = remember(own) { own.maxOf { it.widthDp } }

    fun add() {
        if (!WidgetUpdater.requestPin(ctx, design.id)) {
            toast(ctx, "Long-press your Home screen → Widgets → WidgetLab")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().consumeWindowInsets(inner),
        state = scroll,
        contentPadding = PaddingValues(
            start = CouiPageDefaults.rowPadding,
            end = CouiPageDefaults.rowPadding,
            top = content.calculateTopPadding() + TOP_GAP,
            bottom = content.calculateBottomPadding() + BOTTOM_CLEARANCE,
        ),
        verticalArrangement = Arrangement.spacedBy(ROW_GAP),
        overscrollEffect = rememberCouiOverscrollEffect(),
    ) {
        item(key = "about") {
            Column {
                CouiText(text = design.description, kind = CouiTextKind.ItemSummary, color = colors.summary)
                Spacer(Modifier.height(CAPTION_GAP + 8.dp))
                CouiButton(
                    modifier = Modifier.fillMaxWidth(),
                    text = "Add to Home screen",
                    onClick = { add() },
                    style = CouiButtonStyle.Primary,
                )
            }
        }
        items(own, key = { "${it.columns}x${it.rows}" }) { size ->
            Column(Modifier.clickable(onClickLabel = "Add ${design.name}") { add() }) {
                WidgetOnField(design, values, size, look, variation, widest, colors.card.toArgb(), Modifier.fillMaxWidth())
                Spacer(Modifier.height(CAPTION_GAP))
                CouiText(
                    text = "${size.columns} × ${size.rows}",
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
            }
        }
    }
}

/**
 * A widget at life size, on the page's own background.
 *
 * There is deliberately no wallpaper stand-in behind it. The page and the preview share one
 * surface, so a tile reads as part of the page rather than a window cut into it. That does mean a
 * Live Blur widget shows only its tint and glow here: blurring a flat colour returns the same flat
 * colour, so there is nothing for the launcher's effect to bite on until the widget is on the Home
 * screen. The shape, the size and the material are still exactly what gets drawn there.
 */
@Composable
private fun WidgetOnField(
    design: WidgetDesign,
    values: Map<String, String>,
    size: WidgetSizes.GridSize,
    look: WidgetLook,
    variation: GlassVariation,
    flushWidthDp: Float,
    cardColor: Int,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current.density
    val dark = isSystemInDarkTheme()
    val seeThrough = look == WidgetLook.LIVE_BLUR
    // On Live Blur the card is painted INSIDE the bitmap, under the glass, rather than behind
    // the composable: the widget's outline is ColorOS's smooth corner, not a circular arc, so a
    // Compose shape behind it would not meet the same edge. Step 1 of the renderer fills this,
    // step 1b lays the glass over it, and the final clip rounds both at once.
    val tile = remember(look, dark, cardColor) {
        if (look == WidgetLook.LIVE_BLUR) cardColor else AppSettings.tileColor(ctx, look, dark)
    }
    val glass = if (seeThrough) variation.specFor(ctx) else null
    BoxWithConstraints(modifier) {
        // One scale per page, set by the caller: whichever width it names is the one that reaches
        // the page margins exactly, and every other size is drawn against that same ruler. On the
        // grid that is this tile's own widget, so previews sit flush left and right with no slack
        // around them; on a design's page it is the widest size, so the rest stay honestly smaller.
        val scale = maxWidth.value / flushWidthDp
        // Drawn off the main thread: a full-width preview is a big bitmap.
        val bmp by produceState<ImageBitmap?>(null, design, values, size, dark, tile, glass, scale) {
            value = withContext(Dispatchers.Default) {
                WidgetRenderer.render(
                    ctx, design, size.widthDp, size.heightDp, density * scale, values,
                    tile = true, dark = dark, blur = seeThrough, tileColor = tile, glass = glass,
                    // The preview card is white in light mode, so blurred content has to ink
                    // itself dark or it vanishes into it.
                    onLight = !dark,
                ).asImageBitmap()
            }
        }
        Box(
            Modifier.fillMaxWidth().height((size.heightDp * scale).dp),
            contentAlignment = Alignment.Center,
        ) {
            // The lit edge is in the bitmap (see ContourGlow), on the same corner the launcher
            // clips the blur to, so the preview needs nothing of its own.
            bmp?.let { WidgetImage(it, size.widthDp, size.heightDp, scale) }
        }
    }
}
