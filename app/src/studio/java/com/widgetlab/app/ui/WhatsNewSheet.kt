package com.widgetlab.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.sheet.BottomSheet
import com.itos.coui.sheet.CouiSheetButton
import com.itos.coui.sheet.CouiSheetDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.theme.CouiTheme
import com.widgetlab.app.update.Change
import com.widgetlab.app.update.ReleaseNotes
import com.widgetlab.app.update.WhatsNew
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import com.itos.coui.text.Text as CouiText
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.tr

/** Taller than any phone: the sheet stops by itself just under the status bar. */
internal val FULL_SHEET = 2000.dp

/**
 * This version's changes, over the whole screen, the first time WidgetLab opens after an update. A swipe
 * down, Back or Done puts it away, and it stays away until the next update. True while it is up.
 */
@Composable
internal fun whatsNewSheet(): Boolean {
    val ctx = LocalContext.current
    // Survives the screen being made anew, by a turn or a change to dark, though the version is
    // marked as seen the moment this shows.
    val visible = rememberSaveable { mutableStateOf(WhatsNew.due(ctx) != null) }
    val release = remember { if (visible.value) WhatsNew.current(ctx) else null }
    LaunchedEffect(Unit) { WhatsNew.seen(ctx) }
    val colors = pageColors()
    BottomSheet(
        visible = visible,
        sheetHeight = FULL_SHEET,
        nestedScrollEnabled = true,
        // The app's own screens stay opaque.
        showDragHandle = true,
        colors = CouiSheetDefaults.colors(CouiTheme.isDark).copy(surface = colors.background, title = colors.title),
        material = null,
        titleContent = { CouiText(text = tr("What's new"), kind = CouiTextKind.SheetTitle) },
        trailingButton = CouiSheetButton(label = tr("Done"), onClick = { visible.value = false }),
    ) {
        release?.let { r ->
            ReleaseHeading(r, colors)
            val (pictured, plain) = r.parts()
            for (change in pictured) PicturedChange(change, colors)
            if (plain.isNotEmpty()) Changes(plain, colors)
        }
        Spacer(Modifier.height(BOTTOM_CLEARANCE))
    }
    return visible.value
}

/** The picture sits this far inside its card, whose corner it follows. */
private val PICTURE_EDGE = 8.dp

/** The changes with a picture, which have a card each, and the rest, which share one. */
private fun ReleaseNotes.parts() = changes.partition { it.title != null && pictureOf(it.title) != null }

@Composable
private fun ReleaseHeading(r: ReleaseNotes, colors: CouiPageColors) = Row(
    Modifier.fillMaxWidth().padding(
        start = CouiPageDefaults.horizontalMargin + CouiPageDefaults.rowPadding, end = CouiPageDefaults.horizontalMargin + CouiPageDefaults.rowPadding,
        top = 8.dp,
    ).semantics(mergeDescendants = true) { heading() },
) {
    CouiText(text = tr("Version {0}", r.version), kind = CouiTextKind.SheetTitle, color = colors.title, modifier = Modifier.alignByBaseline())
    Spacer(Modifier.weight(1f))
    SummaryText(day(r.date), colors, Modifier.alignByBaseline())
}

@Composable
private fun PicturedChange(change: Change, colors: CouiPageColors) = Group(colors = colors) {
    Column(Modifier.padding(PICTURE_EDGE)) { pictureOf(change.title.orEmpty())?.invoke(colors) }
    Column(
        Modifier.fillMaxWidth().padding(
            start = CouiPageDefaults.rowPadding, end = CouiPageDefaults.rowPadding, top = 4.dp, bottom = 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TitleText(tr(change.title.orEmpty()), colors)
        SummaryText(tr(change.text), colors)
    }
}

/** Changes in words alone, a row each. */
@Composable
private fun Changes(changes: List<Change>, colors: CouiPageColors) = Group(colors = colors) {
    changes.forEachIndexed { i, change ->
        if (i > 0) Divider()
        if (change.title != null) Note(tr(change.title), tr(change.text), colors) else Note(tr(change.text), colors)
    }
}

/**
 * Every release so far, newest first and each laid out as in What's new, opened from About. It reads
 * the changelog the app carries, so each new version adds itself on top. Lazy: the pictures are
 * widgets being drawn, and there are many.
 */
@Composable
internal fun ChangelogPage(state: LazyListState, content: PaddingValues, inner: PaddingValues, colors: CouiPageColors) {
    val ctx = LocalContext.current
    val releases = remember { WhatsNew.all(ctx).map { it to it.parts() } }
    LazyColumn(
        modifier = Modifier.fillMaxSize().consumeWindowInsets(inner),
        state = state,
        contentPadding = PaddingValues(top = content.calculateTopPadding(), bottom = content.calculateBottomPadding() + BOTTOM_CLEARANCE),
        overscrollEffect = rememberCouiOverscrollEffect(),
    ) {
        releases.forEachIndexed { i, (r, parts) ->
            item(key = r.version, contentType = "heading") {
                Column(Modifier.padding(top = if (i == 0) 0.dp else 24.dp)) { ReleaseHeading(r, colors) }
            }
            items(parts.first, key = { "${r.version} ${it.title}" }, contentType = { "picture" }) { PicturedChange(it, colors) }
            if (parts.second.isNotEmpty()) item(key = "${r.version} rest", contentType = "rest") { Changes(parts.second, colors) }
        }
    }
}

internal fun day(iso: String) =
    runCatching { LocalDate.parse(iso).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Lang.locale)) }.getOrDefault(iso)
