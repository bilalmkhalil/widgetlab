package com.widgetlab.app.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.sheet.BottomSheet
import com.itos.coui.sheet.CouiSheetButton
import com.itos.coui.sheet.CouiSheetDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.theme.CouiTheme
import com.widgetlab.app.update.WhatsNew
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import com.itos.coui.text.Text as CouiText

/** Taller than any phone: the sheet stops by itself just under the status bar. */
internal val FULL_SHEET = 2000.dp

/**
 * The changelog, over the whole screen, the first time WidgetLab opens after an update. A swipe
 * down, Back or Done puts it away, and it stays away until the next update. True while it is up.
 */
@Composable
internal fun whatsNewSheet(): Boolean {
    val ctx = LocalContext.current
    // Survives a turn of the screen, though the version is marked as seen the moment this shows.
    val visible = rememberSaveable { mutableStateOf(WhatsNew.due(ctx).isNotEmpty()) }
    val releases = remember { WhatsNew.due(ctx) }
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
        titleContent = { CouiText(text = "What's new", kind = CouiTextKind.SheetTitle) },
        trailingButton = CouiSheetButton(label = "Done", onClick = { visible.value = false }),
    ) {
        for (r in releases) {
            Group(title = listOf("Version ${r.version}", day(r.date)).filter { it.isNotEmpty() }.joinToString(" · "), colors = colors) {
                r.changes.forEachIndexed { i, change ->
                    if (i > 0) Divider()
                    Item { CouiText(text = change, kind = CouiTextKind.ItemSummary, color = colors.title) }
                }
            }
        }
        Spacer(Modifier.height(BOTTOM_CLEARANCE))
    }
    return visible.value
}

private fun day(iso: String) =
    runCatching { LocalDate.parse(iso).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)) }.getOrDefault(iso)
