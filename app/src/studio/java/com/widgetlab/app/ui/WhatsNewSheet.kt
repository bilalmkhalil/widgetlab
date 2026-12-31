package com.widgetlab.app.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.sheet.BottomSheet
import com.widgetlab.app.BuildConfig
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.trCount
import com.widgetlab.app.update.Change
import com.widgetlab.app.update.ReleaseNotes
import com.widgetlab.app.update.WhatsNew
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Taller than any phone: the sheet stops by itself just under the status bar. */
internal val FULL_SHEET = 2000.dp

/**
 * This version's changes, over the whole screen, the first time WidgetLab opens after an update. A swipe
 * down, Back or Got it puts it away, and it stays away until the next update. True while it is up.
 */
@Composable
internal fun whatsNewSheet(): Boolean {
    val ctx = LocalContext.current
    // Survives the screen being made anew, by a turn or a change to dark, though the version is
    // marked as seen the moment this shows.
    val visible = rememberSaveable { mutableStateOf(WhatsNew.due(ctx) != null) }
    val release = remember { if (visible.value) WhatsNew.current(ctx) else null }
    LaunchedEffect(Unit) { WhatsNew.seen(ctx) }
    BottomSheet(
        visible = visible,
        sheetHeight = FULL_SHEET,
        nestedScrollEnabled = true,
        showDragHandle = true,
        // The app's own screens stay opaque.
        colors = sheetColors(), material = null,
    ) {
        release?.let { r ->
            PageName(tr("What's new"), Modifier.padding(start = TEXT_PAD, end = TEXT_PAD, top = 8.dp))
            ReleaseBody(r)
        }
        MainButton(tr("Got it"), Modifier.padding(horizontal = EDGE_PAD, vertical = 16.dp)) { visible.value = false }
    }
    return visible.value
}

/** 11 new things and 2 fixes. */
private fun ReleaseNotes.count(): String {
    val new = changes.count { it.title != null }
    val fixes = changes.size - new
    val a = trCount(new, "{0} new thing", "{0} new things")
    val b = trCount(fixes, "{0} fix", "{0} fixes")
    return if (new > 0 && fixes > 0) tr("{0} and {1}", a, b) else if (new > 0) a else b
}

/**
 * A release in full: the first of its new things large, those about one widget with a small picture
 * of it, the others with a picture of their own, and the fixes together at the end.
 */
@Composable
private fun ReleaseBody(r: ReleaseNotes) = Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
    Reading("WidgetLab ${r.version}, ${day(r.date)}. " + r.count(), Modifier.padding(horizontal = TEXT_PAD))
    val (new, fixes) = r.changes.partition { it.title != null }
    new.forEachIndexed { i, change ->
        val small = if (i == 0) null else thumbOf(change.title!!)
        if (small != null) Row(Modifier.padding(horizontal = TEXT_PAD), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Thumb(small, 72.dp)
            Told(change, Modifier.weight(1f))
        } else Column(Modifier.padding(horizontal = TEXT_PAD), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            pictureOf(change.title!!)?.invoke(pageColors())
            Told(change)
        }
    }
    if (fixes.isNotEmpty()) Group(colors = pageColors()) {
        fixes.forEachIndexed { i, change ->
            if (i > 0) Divider()
            Line(tr(change.text))
        }
    }
}

@Composable
private fun Told(change: Change, modifier: Modifier = Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
    PartName(tr(change.title.orEmpty()))
    Reading(tr(change.text))
}

/** The widget that shows a change best, where one does; the others have a picture of their own. */
private fun thumbOf(title: String): String? = when (title) {
    "Storage in three styles" -> "storage_hanging"
    "What fills your storage" -> "storage_ruler"
    "Memory in three styles" -> "memory_ticks"
    "Your month and its events" -> "month_dots"
    "Month on a flip calendar" -> "month_flip"
    "Tap for the weather or the calendar" -> "day_arc"
    "Steps in three styles" -> "steps_stairs"
    "Days in a row" -> "steps"
    "Network speed in six styles" -> "speed_hud"
    "City clock" -> "city_clock"
    "Clock in five styles" -> "clock_roman"
    "Weather clock" -> "weather_clock_sky"
    "Music widget" -> "music"
    "Six Battery styles" -> "battery_skyline"
    "Battery, over the last day" -> "battery_zones"
    "Today, as a dial" -> "day_arc"
    "System, redrawn" -> "system_stats"
    else -> null
}

/** One release, opened from the Changelog and laid out as in What's new. */
@Composable
internal fun ReleasePage(version: String, scroll: ScrollState, padding: PaddingValues) {
    val ctx = LocalContext.current
    val release = remember(version) { WhatsNew.all(ctx).firstOrNull { it.version == version } } ?: return
    Column(
        Modifier.fillMaxSize().couiVerticalScroll(scroll)
            .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + BOTTOM_CLEARANCE),
    ) { ReleaseBody(release) }
}

/**
 * Every release so far, newest first, each with what it brought in a line and the widgets it was
 * about. It reads the changelog the app carries, so each new version adds itself on top.
 */
@Composable
internal fun ChangelogPage(state: LazyListState, padding: PaddingValues, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val releases = remember { WhatsNew.all(ctx) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = state,
        contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + BOTTOM_CLEARANCE),
        overscrollEffect = rememberCouiOverscrollEffect(),
    ) {
        item("about") { Reading(tr("Every release, newest first. Tap one to read it all."), Modifier.padding(start = TEXT_PAD, end = TEXT_PAD, bottom = 8.dp)) }
        items(releases, key = { it.version }) { ReleaseRow(it) { onOpen(it.version) } }
    }
}

@Composable
private fun ReleaseRow(r: ReleaseNotes, onOpen: () -> Unit) = Column(
    Modifier.padding(horizontal = 12.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).tap(tr("Open {0}", r.version), onOpen)
        .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp),
) {
    val t = tones()
    val new = r.changes.mapNotNull { it.title }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PartName(r.version)
        if (r.version == BuildConfig.VERSION_NAME) Box(Modifier.background(t.greenBg, RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 2.dp)) {
            Words(tr("Your version"), 12, color = t.green, bold = true, maxLines = 1)
        }
        Box(Modifier.weight(1f))
        Words(day(r.date), 12, color = t.sub, maxLines = 1)
        Arrow()
    }
    Words(if (new.isEmpty()) tr(r.changes.first().text) else new.take(3).joinToString(" · ") { tr(it) }, 14, maxLines = 2)
    Words(r.count(), 12, color = t.sub)
    val shown = new.mapNotNull { thumbOf(it) }.distinct().take(IN_STRIP)
    if (shown.size > 1) BoxWithConstraints(Modifier.padding(top = 10.dp)) {
        val each: Dp = (maxWidth - 8.dp * (IN_STRIP - 1)) / IN_STRIP
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (id in shown) Thumb(id, each) }
    }
}

private const val IN_STRIP = 4

internal fun day(iso: String) =
    runCatching { LocalDate.parse(iso).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Lang.locale)) }.getOrDefault(iso)
