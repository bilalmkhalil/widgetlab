package com.widgetlab.app.ui

import com.itos.coui.layout.CouiPageDefaults
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.model.WidgetDesign
import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.trCount

/** What was looked for before, the latest first. Kept on the phone. */
internal object Recent {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("view", Context.MODE_PRIVATE)

    fun all(ctx: Context) = prefs(ctx).getString("recent", null).orEmpty().lines().filter { it.isNotBlank() }

    fun add(ctx: Context, text: String) {
        val said = text.trim().take(30)
        if (said.length < 2) return
        prefs(ctx).edit().putString("recent", (listOf(said) + all(ctx).filterNot { it.equals(said, ignoreCase = true) }).take(4).joinToString("\n")).apply()
    }
}

/** Found by what it is called and what it says, in the language on screen or in English. */
internal fun WidgetDesign.matches(query: String) =
    listOf(title, about, name, description, briefOf(id)).any { it.contains(query.trim(), ignoreCase = true) }

/**
 * Looking for a widget. Before a word is typed there is already something to pick: what was looked
 * for last, the shelves, and those that work without allowing anything.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchPage(
    query: String, shelf: Shelf?, shown: Shown, padding: PaddingValues, doing: Doing, onQuery: (String) -> Unit, onShelf: (Shelf) -> Unit,
) {
    val ctx = LocalContext.current
    val looking = query.isNotBlank()
    val found = remember(query, shelf, Lang.current) { if (looking) Shelf.all.filter { it.matches(query) } else shelf?.designs }
    val recent = remember { Recent.all(ctx) }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = EDGE_PAD, end = EDGE_PAD, top = padding.calculateTopPadding() + 16.dp, bottom = padding.calculateBottomPadding() + BOTTOM_CLEARANCE + 16.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        overscrollEffect = rememberCouiOverscrollEffect(),
    ) {
        fun wide(key: String, content: @Composable () -> Unit) = item(key, span = { GridItemSpan(2) }) { content() }
        if (!found.isNullOrEmpty()) {
            shelfTiles(if (looking) null else shelf?.title, found, shown, doing)
            return@LazyVerticalGrid
        }
        if (looking) wide("none") { NothingFound(query, onShelf) }
        else {
            if (recent.isNotEmpty()) wide("recent") {
                Column(Modifier.padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Over(tr("Recent"), Modifier.padding(start = 8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (r in recent) ChoiceChip(r, false, icon = Glyphs.Search) { onQuery(r) }
                    }
                }
            }
            wide("what") { PartName(tr("What do you want to see?"), Modifier.padding(start = 8.dp, bottom = 12.dp)) }
            items(Shelf.entries.size, key = { Shelf.entries[it] }) { ShelfCard(Shelf.entries[it]) { onShelf(Shelf.entries[it]) } }
        }
        wide("ready") {
            Column(Modifier.padding(top = 12.dp)) {
                PartName(tr("Ready to use, no permission needed"), Modifier.padding(start = 8.dp))
                Group(Modifier.bleed(EDGE_PAD), colors = pageColors()) {
                    READY_IDS.forEachIndexed { i, id ->
                        if (i > 0) Divider()
                        WidgetLine(id, onOpen = { doing.open(id) }) { doing.add(id, 2) }
                    }
                }
            }
        }
        if (looking) wide("ask") {
            Group(Modifier.bleed(EDGE_PAD), colors = pageColors()) {
                Line(
                    tr("Ask for a widget"), tr("Opens WidgetLab on GitHub"),
                    onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ASK))) } },
                    lead = { Disc(Glyphs.Ask) }, tail = { Arrow() },
                )
            }
        }
    }
}

/** A shelf as a calm blue card, with two of its widgets looking out of its foot. */
@Composable
private fun ShelfCard(shelf: Shelf, onOpen: () -> Unit) {
    val (a, b) = when (shelf) {
        Shelf.WEATHER -> "day_arc" to "moon_phase"
        Shelf.TIME -> "city_clock" to "month_dots"
        Shelf.PHONE -> "storage_ruler" to "battery_zones"
        Shelf.EVERYDAY -> "steps" to "music"
    }
    Card(Modifier.padding(bottom = 12.dp), tones().tint) { Box(Modifier.fillMaxWidth().height(148.dp).clip(CouiPageDefaults.shape).tap(tr("Open {0}", shelf.title), onOpen)) {
        Column(Modifier.padding(start = 16.dp, top = 16.dp, end = 12.dp)) {
            Words(shelf.title, 14, bold = true, maxLines = 1)
            Words(trCount(shelf.ids.size, "{0} widget", "{0} widgets"), 12, color = tones().sub)
        }
        Thumb(a, 84.dp, Modifier.offset(16.dp, 72.dp))
        Thumb(b, 84.dp, Modifier.offset(88.dp, 88.dp))
    } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NothingFound(query: String, onShelf: (Shelf) -> Unit) = Column(
    Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp),
) {
    val t = tones()
    Box(Modifier.size(192.dp, 108.dp).clearAndSetSemantics { }) {
        val ghost = RoundedCornerShape(14.dp)
        Box(Modifier.offset(14.dp, 20.dp).size(76.dp, 80.dp).rotate(-10f).background(t.fill, ghost))
        Box(Modifier.offset(102.dp, 20.dp).size(76.dp, 80.dp).rotate(10f).background(t.fill, ghost))
        Box(Modifier.offset(54.dp, 8.dp).size(84.dp, 89.dp).shadow(6.dp, ghost).background(cardColor(), ghost), contentAlignment = Alignment.Center) {
            Glyph(Glyphs.Search, null, Modifier.size(32.dp), tint = t.blue)
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PartName(tr("No widget for “{0}”", query.trim()), align = TextAlign.Center)
        Reading(tr("Try a shorter word, or look through a group."), align = TextAlign.Center)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (s in Shelf.entries) ChoiceChip(s.short, false) { onShelf(s) }
    }
}

private const val ASK = "https://github.com/bilalmkhalil/widgetlab/issues/new"
