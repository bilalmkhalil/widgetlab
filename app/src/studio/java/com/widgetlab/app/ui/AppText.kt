package com.widgetlab.app.ui

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.text.rememberCouiTextStyle

/*
 * The app's text, in COUI's own letters, four sizes and two weights:
 *
 *   28  a page's name                              PageName
 *   17  a part of a page, a sheet's title          PartName
 *   14  what a row is, buttons, all that is read   Words, Reading
 *   12  the line under a row's title, small print  Words
 *
 * All of them are in Kit.kt. The two below are for the pictures in What's new, which show COUI's
 * own rows. Lines are broken evenly, without one word left over on the last one.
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

internal val EVEN_LINES = LineBreak(LineBreak.Strategy.Balanced, LineBreak.Strictness.Default, LineBreak.WordBreak.Default)
