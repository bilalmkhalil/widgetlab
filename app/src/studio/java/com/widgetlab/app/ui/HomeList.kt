package com.widgetlab.app.ui

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.GlassVariation
import com.widgetlab.app.engine.WidgetLook
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.model.WidgetDesign
import com.widgetlab.app.engine.tr
import com.widgetlab.app.helper.WidgetHelper
import com.itos.coui.button.Button as CouiButton

/** How every widget is drawn on a page: its readings, and the look chosen in Settings. */
@Immutable
internal class Shown(val values: Map<String, String>, val look: WidgetLook, val variation: GlassVariation) {
    companion object {
        fun of(ctx: Context, values: Map<String, String>) = Shown(values, AppSettings.look(ctx), AppSettings.variation(ctx))
    }
}

/** What a tap on a widget does, on every page that shows some. */
@Immutable
internal class Doing(val open: (String) -> Unit, val add: (id: String, columns: Int) -> Unit)

private val GAP = 12.dp

/** Two square ones, then a wide one, as on a Home screen; one left over at the end is wide too, so no row has a hole. */
internal fun isWide(index: Int, count: Int) = index % 3 == 2 || (index % 3 == 0 && index == count - 1)

/**
 * The widgets as a list: first those on the Home screen, or three to begin with where there are
 * none, then every widget by what it is about.
 */
@Composable
internal fun HomeListPage(
    shown: Shown, placed: List<WidgetHelper.Placed>?, still: Map<String, String>, shelf: Shelf?, onShelf: (Shelf?) -> Unit,
    scroll: LazyGridState, padding: PaddingValues, doing: Doing, onFind: () -> Unit,
) = LazyVerticalGrid(
    columns = GridCells.Fixed(2),
    modifier = Modifier.fillMaxSize(),
    state = scroll,
    contentPadding = PaddingValues(
        start = EDGE_PAD, end = EDGE_PAD, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + BOTTOM_CLEARANCE,
    ),
    horizontalArrangement = Arrangement.spacedBy(GAP),
    overscrollEffect = rememberCouiOverscrollEffect(),
) {
    // Empty while the helper cannot say, rather than wrong; its place is kept, or the list would
    // stand scrolled past it once the answer is there.
    item("home", span = { GridItemSpan(2) }) {
        if (placed == null) Gap(1.dp)
        else Box(Modifier.padding(bottom = 20.dp)) { if (placed.isEmpty()) FirstOnes(doing) else PlacedRow(placed, still, doing, onFind) }
    }
    item("shelves", span = { GridItemSpan(2) }) { ShelfChips(shelf, Modifier.bleed(EDGE_PAD).padding(bottom = 20.dp), onPick = onShelf) }
    if (shelf != null) shelfTiles(shelf.title, shelf.designs, shown, doing)
    else for (s in Shelf.entries) shelfTiles(s.title, s.designs, shown, doing)
}

/** A heading and its widgets, each with its name and a plus. */
internal fun LazyGridScope.shelfTiles(title: String?, designs: List<WidgetDesign>, shown: Shown, doing: Doing) {
    if (title != null) item("part $title", span = { GridItemSpan(2) }) { PartName(title, Modifier.padding(start = 8.dp, bottom = 12.dp)) }
    items(
        designs.size, key = { designs[it].id }, span = { GridItemSpan(if (isWide(it, designs.size)) 2 else 1) }, contentType = { "widget" },
    ) { i -> WidgetTile(designs[i], if (isWide(i, designs.size)) 4 else 2, shown, doing, Modifier.padding(bottom = 16.dp)) }
}

@Composable
internal fun WidgetTile(design: WidgetDesign, columns: Int, shown: Shown, doing: Doing, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val size = remember(columns) { sizeOf(ctx, columns, 2) }
    Column(modifier) {
        WidgetOnField(
            design, shown.values, size, shown.look, shown.variation, size.widthDp, cardColor().toArgb(),
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).tap(tr("Open {0}", design.title)) { doing.open(design.id) }
                .semantics { contentDescription = design.title },
            onWallpaper = true,
        )
        Row(Modifier.padding(start = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Words(design.title, 14, Modifier.weight(1f), bold = true, maxLines = 2)
            PlusButton(design.title) { doing.add(design.id, columns) }
        }
    }
}

/** What is on the Home screen now, the latest first, each opening its page. */
@Composable
private fun PlacedRow(placed: List<WidgetHelper.Placed>, still: Map<String, String>, doing: Doing, onFind: () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val ctx = LocalContext.current
    val t = tones()
    val w2 = 84.dp
    val (two, four) = remember { sizeOf(ctx, 2, 2) to sizeOf(ctx, 4, 2) }
    val scale = w2.value / two.widthDp
    val high = (two.heightDp * scale).dp
    Words(tr("On your Home screen"), 14, Modifier.padding(start = 8.dp), bold = true)
    Row(Modifier.bleed(EDGE_PAD).horizontalScroll(rememberScrollState()).padding(horizontal = EDGE_PAD), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (p in placed.asReversed()) {
            val name = Presets.find(p.design)?.title.orEmpty()
            val wide = p.columns == 4
            Thumb(
                p.design, if (wide) (four.widthDp * scale).dp else w2,
                Modifier.clip(RoundedCornerShape(14.dp)).tap(tr("Open {0}", name)) { doing.open(p.design) }.semantics { contentDescription = name },
                if (wide) 4 else 2, still,
            )
        }
        CouiButton(
            modifier = Modifier.size(w2, high).semantics { contentDescription = tr("Add a widget") },
            onClick = onFind,
            colors = CouiButtonDefaults.secondaryColors().copy(surface = t.tint, content = t.blue),
            contentPadding = PaddingValues(0.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Glyph(Glyphs.Plus, null, Modifier.size(24.dp), tint = t.blue)
                Words(tr("Add"), 12, color = t.blue, bold = true)
            }
        }
    }
}

/** An empty Home screen: three to begin with that need nothing allowed. */
@Composable
private fun FirstOnes(doing: Doing) = Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
    Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PartName(tr("Nothing on your Home screen yet"))
        Reading(tr("Start with one of these, no permission needed."))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (id in READY_IDS) {
            val name = Presets.find(id)?.title.orEmpty()
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).tap(tr("Open {0}", name)) { doing.open(id) }) { Thumb(id, maxWidth) }
                Words(name, 12, Modifier.padding(vertical = 8.dp), bold = true, align = TextAlign.Center, maxLines = 1)
                PillButton(tr("Add"), Modifier.fillMaxWidth(), calm = true, says = tr("Add {0}", name)) { doing.add(id, 2) }
            }
        }
    }
}

/** Out over the sides of what holds it, so that what scrolls goes on to the screen's edge. */
internal fun Modifier.bleed(by: Dp) = layout { m, c ->
    val more = by.roundToPx()
    val p = m.measure(c.copy(minWidth = 0, maxWidth = c.maxWidth + 2 * more))
    layout(c.maxWidth, p.height) { p.place(-more, 0) }
}

/** The same on all four sides. */
internal fun Modifier.bleedAll(by: Dp) = layout { m, c ->
    val more = by.roundToPx()
    val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(c.maxWidth + 2 * more, c.maxHeight + 2 * more))
    layout(c.maxWidth, c.maxHeight) { p.place(-more, -more) }
}

@Composable
internal fun Gap(h: Dp) = Spacer(Modifier.height(h))
