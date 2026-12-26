package com.widgetlab.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.text.rememberCouiTextStyle

/*
 * The app's text, in COUI's own letters and as few sizes as it takes:
 *
 *   40  a page's title                       COUI's top bar
 *   18  a sheet's or a slide's title         SheetTitle, TopBar
 *   16  what a row is, and buttons           [TitleText], Button
 *   14  everything that is read, and values  [SummaryText], ItemValue, Chip
 *   12  a group's heading and small print    GroupTitle, GroupFooter
 *
 * COUI sets the line under a row's title at 13 with its lines close together, which suits a few
 * words. Ours are often sentences, so they are 14 on lines of 20, and broken evenly, without one
 * word left over on the last line. Red is for the word that says something is wrong, never for
 * the sentence that explains it.
 */

/** What a row is, or the first thing to read in a block of text. */
@Composable
internal fun TitleText(text: String, colors: CouiPageColors, enabled: Boolean = true) =
    CouiText(text = text, kind = CouiTextKind.ItemTitle, color = if (enabled) colors.title else colors.disabled)

/** Text to be read: under a row's title, in a pop-up, on a widget's page. */
@Composable
internal fun SummaryText(
    text: String,
    colors: CouiPageColors,
    modifier: Modifier = Modifier,
    color: Color = colors.summary,
    minLines: Int = 1,
    maxLines: Int = Int.MAX_VALUE,
) = BasicText(
    text = text,
    modifier = modifier,
    style = rememberCouiTextStyle(CouiTextKind.ItemValue).copy(
        color = color,
        lineHeight = 20.sp,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
        lineBreak = EVEN_LINES,
    ),
    overflow = TextOverflow.Ellipsis,
    minLines = minLines,
    maxLines = maxLines,
)

private val EVEN_LINES = LineBreak(LineBreak.Strategy.Balanced, LineBreak.Strictness.Default, LineBreak.WordBreak.Default)

/** A line of explanation, as a row of its own. */
@Composable
internal fun Note(text: String, colors: CouiPageColors) = Item { SummaryText(text, colors) }

/** An explanation as a row of its own: what it is about, then the rest. */
@Composable
internal fun Note(title: String, detail: String, colors: CouiPageColors) =
    Item(title = { TitleText(title, colors) }, summary = { SummaryText(detail, colors) })

/** A widget's description: its first sentence says what it is, and the rest how to read it. */
@Composable
internal fun Description(text: String, colors: CouiPageColors) {
    val rest = text.substringAfter(". ", "")
    if (rest.isEmpty()) Item(title = { TitleText(text, colors) })
    else Note(text.substringBefore(". "), rest, colors)
}

/** Several lines, those that begin with a bullet set clear of it so a second line falls under the first. */
@Composable
internal fun Lines(text: String, colors: CouiPageColors) = Column(
    Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    for (line in text.lines().filter { it.isNotBlank() }) {
        if (line.startsWith("• ")) Row {
            SummaryText("•", colors, Modifier.width(14.dp))
            SummaryText(line.drop(2), colors, Modifier.weight(1f))
        } else SummaryText(line, colors)
    }
}
