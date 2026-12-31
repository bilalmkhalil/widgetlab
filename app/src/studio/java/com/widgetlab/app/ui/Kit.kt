package com.widgetlab.app.ui

import com.itos.coui.layout.Group
import com.itos.coui.effect.couiButtonFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.remember
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.chip.Chip
import com.itos.coui.chip.CouiChipDefaults
import com.itos.coui.icon.Icon
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Item
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.sheet.CouiSheetDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiTheme
import com.widgetlab.app.engine.tr
import com.itos.coui.button.Button as CouiButton

/*
 * What every page is put together from: the colours, the four sizes of text, and COUI's buttons,
 * chips and rows in the shapes these pages use them in. The measures are those of the "New" boards
 * on the WidgetLab canvas: 16 at the sides, text 8 further in, buttons 44 high and the one main
 * button of a page 56.
 */

/** The colours beside [pageColors] that the pages need, for light and for dark. */
internal class Tones(
    val ink: Color, val sub: Color,
    /** Tracks, dividers and quiet buttons, and the part of a switch that is on. */
    val fill: Color, val seg: Color,
    /** Blue words and rings, the blue of a full button, and the calm blue behind either. */
    val blue: Color, val button: Color, val tint: Color,
    val green: Color, val greenBg: Color, val amber: Color, val amberBg: Color,
)

private val LIGHT = Tones(
    Color(0xFF191919), Color(0xFF5E5E64), Color(0xFFE4E5E8), Color(0xFFFFFFFF),
    Color(0xFF1A62D6), Color(0xFF1A62D6), Color(0xFFE3ECFB),
    Color(0xFF1B7A3D), Color(0xFFE0F2E6), Color(0xFFA84300), Color(0xFFFCE9DC),
)
private val DARK = Tones(
    Color(0xFFE9E9E9), Color(0xFFA3A3AA), Color(0xFF2C2C2E), Color(0xFF48484C),
    Color(0xFF5A98FF), Color(0xFF1A62D6), Color(0xFF16263F),
    Color(0xFF5FCB85), Color(0xFF14301D), Color(0xFFFFA465), Color(0xFF36230F),
)

@Composable
internal fun tones(): Tones = if (CouiTheme.isDark) DARK else LIGHT

/** A page's sides. */
internal val EDGE_PAD = 16.dp
/** Text stands this much further in than the cards, over their round corners. */
internal val TEXT_PAD = 24.dp

// ---------------------------------------------------------------- text

/**
 * The app's text: 28 a page's name, 17 what a part of it is called and the main button, 14 what is
 * read and pressed, 12 the small line under it. Two weights.
 */
@Composable
internal fun Words(
    text: String, size: Int, modifier: Modifier = Modifier, color: Color = tones().ink, bold: Boolean = false,
    align: TextAlign = TextAlign.Start, maxLines: Int = Int.MAX_VALUE, minLines: Int = 1,
) = BasicText(
    text = text, modifier = modifier,
    style = rememberCouiTextStyle(if (bold) CouiTextKind.SheetTitle else CouiTextKind.ItemValue).copy(
        color = color, fontSize = size.sp,
        lineHeight = when (size) { 12 -> 16; 14 -> 20; 17 -> 24; else -> 34 }.sp,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        letterSpacing = if (size == 28) (-0.01).em else 0.em,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        lineBreak = EVEN_LINES, textAlign = align,
    ),
    overflow = TextOverflow.Ellipsis, maxLines = maxLines, minLines = minLines,
)

@Composable
internal fun PageName(text: String, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) =
    Words(text, 28, modifier.semantics { heading() }, bold = true, align = align, maxLines = 2)

@Composable
internal fun PartName(text: String, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) =
    Words(text, 17, modifier.semantics { heading() }, bold = true, align = align)

/** The quiet heading over a card. */
@Composable
internal fun Over(text: String, modifier: Modifier = Modifier) =
    Words(text, 14, modifier.semantics { heading() }, color = tones().sub, bold = true)

@Composable
internal fun Reading(text: String, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start, maxLines: Int = Int.MAX_VALUE) =
    Words(text, 14, modifier, color = tones().sub, align = align, maxLines = maxLines)

// ---------------------------------------------------------------- buttons

@Composable
internal fun Glyph(icon: ImageVector, says: String?, modifier: Modifier = Modifier, tint: Color = tones().ink) =
    Icon(imageVector = icon, contentDescription = says, modifier = modifier, tint = tint)

/** COUI's button as a circle with one icon in it. */
@Composable
internal fun RoundButton(
    icon: ImageVector, says: String, modifier: Modifier = Modifier,
    fill: Color = pageColors().card, tint: Color = tones().ink, enabled: Boolean = true, onClick: () -> Unit,
) = CouiButton(
    modifier = modifier.size(44.dp),
    onClick = onClick,
    enabled = enabled,
    colors = CouiButtonDefaults.secondaryColors().copy(surface = fill, content = tint, disabledSurface = fill, disabledContent = tint.copy(alpha = 0.35f)),
    contentPadding = PaddingValues(0.dp),
) { Glyph(icon, says, Modifier.size(22.dp), tint = if (enabled) tint else tint.copy(alpha = 0.35f)) }

/** The plus beside a widget, which adds it as it is shown. */
@Composable
internal fun PlusButton(name: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    RoundButton(Glyphs.Plus, tr("Add {0}", name), modifier, tones().tint, tones().blue, onClick = onClick)

/** The one thing a page is for, as wide as the page. */
@Composable
internal fun MainButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) = CouiButton(
    modifier = modifier.fillMaxWidth().height(56.dp),
    onClick = onClick,
    enabled = enabled,
    style = CouiButtonStyle.Primary,
    colors = CouiButtonDefaults.primaryColors(tones().button),
    contentPadding = PaddingValues(horizontal = 16.dp),
) { Words(text, 17, color = Color.White, bold = true, maxLines = 1) }

/** The other way out, under a [MainButton]. */
@Composable
internal fun QuietButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = CouiButton(
    modifier = modifier.fillMaxWidth().height(44.dp),
    onClick = onClick,
    style = CouiButtonStyle.Transparent,
    contentPadding = PaddingValues(horizontal = 16.dp),
) { Words(text, 14, color = tones().blue, bold = true, maxLines = 1) }

/** A short button inside a row or a card. */
@Composable
internal fun PillButton(
    text: String, modifier: Modifier = Modifier, calm: Boolean = false, enabled: Boolean = true, says: String? = null, onClick: () -> Unit,
) {
    val t = tones()
    val ink = if (calm) t.blue else Color.White
    CouiButton(
        modifier = modifier.height(44.dp).then(if (says == null) Modifier else Modifier.semantics { contentDescription = says }),
        onClick = onClick,
        enabled = enabled,
        style = if (calm) CouiButtonStyle.Secondary else CouiButtonStyle.Primary,
        colors = if (calm) CouiButtonDefaults.secondaryColors().copy(surface = t.tint, content = t.blue) else CouiButtonDefaults.primaryColors(t.button),
        contentPadding = PaddingValues(horizontal = 20.dp),
    ) { Words(text, 14, color = ink, bold = true, maxLines = 1) }
}

/** COUI's chip as a choice among several: blue while it is the one. */
@Composable
internal fun ChoiceChip(text: String, on: Boolean, modifier: Modifier = Modifier, count: Int? = null, icon: ImageVector? = null, onClick: () -> Unit) {
    val t = tones()
    val ink = if (on) Color.White else t.ink
    Chip(
        modifier = modifier.height(44.dp).semantics { selected = on },
        onClick = onClick,
        colors = CouiChipDefaults.colors().copy(container = if (on) t.button else pageColors().card, content = ink),
        icon = icon?.let { { Glyph(it, null, Modifier.size(18.dp), tint = if (on) Color.White else t.sub) } },
    ) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Words(text, 14, color = ink, bold = true, maxLines = 1)
            if (count != null) Words(" $count", 14, color = ink, maxLines = 1)
        }
    }
}

/** COUI's segmented switch between the sizes a widget is added at. */
@Composable
internal fun SizeSwitch(four: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val t = tones()
    SegmentedControl(
        modifier = modifier.height(56.dp),
        labels = listOf("2 × 2", "4 × 2"),
        selectedIndex = if (four) 1 else 0,
        onSelected = { onChange(it == 1) },
        containerColor = t.fill,
        indicatorColor = t.seg,
    )
}

// ---------------------------------------------------------------- rows

/** An icon on a calm circle, at the head of a row. */
@Composable
internal fun Disc(icon: ImageVector, fill: Color = tones().tint, tint: Color = tones().blue, size: Dp = 40.dp) =
    Box(Modifier.size(size).background(fill, CircleShape), contentAlignment = Alignment.Center) {
        Glyph(icon, null, Modifier.size(size / 2), tint = tint)
    }

@Composable
internal fun Arrow() = Glyph(Glyphs.Next, null, Modifier.size(18.dp), tint = tones().sub)

/** COUI's row as these pages use it: something at its head, a title over a small line, and what it does. */
@Composable
internal fun Line(
    title: String, small: String? = null, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, sides: Dp = 16.dp,
    lead: (@Composable () -> Unit)? = null, tail: (@Composable RowScope.() -> Unit)? = null,
) = Item(
    modifier = modifier.defaultMinSize(minHeight = 60.dp),
    onClick = onClick,
    contentPadding = PaddingValues(horizontal = sides, vertical = 8.dp),
    title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (lead != null) {
                lead()
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Words(title, 14, bold = true)
                if (!small.isNullOrEmpty()) Words(small, 12, color = tones().sub)
            }
            if (tail != null) {
                Spacer(Modifier.width(12.dp))
                tail()
            }
        }
    },
)

/** COUI's card on its own, in any colour, and without the space a [Group] keeps at its sides and above it. */
@Composable
internal fun Card(modifier: Modifier = Modifier, fill: Color = cardColor(), content: @Composable ColumnScope.() -> Unit) = Group(
    modifier.layout { m, c ->
        val side = CouiPageDefaults.horizontalMargin.roundToPx()
        val above = CouiPageDefaults.groupSpacing.roundToPx()
        val p = m.measure(c.copy(minWidth = c.maxWidth + 2 * side, maxWidth = c.maxWidth + 2 * side, minHeight = 0))
        layout(c.maxWidth, p.height - above) { p.place(-side, -above) }
    },
    colors = pageColors().copy(card = fill), content = content,
)

/** A tap on something that is not a button, answered the way COUI answers one on its rows. */
@Composable
internal fun Modifier.tap(label: String, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    return couiButtonFeedback(CouiTheme.isDark, source, true, list = true).clickable(source, null, onClickLabel = label, onClick = onClick)
}

/** The same for one of several to pick from. */
@Composable
internal fun Modifier.choice(on: Boolean, onPick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    return couiButtonFeedback(CouiTheme.isDark, source, true, list = true).selectable(on, source, null, role = Role.RadioButton, onClick = onPick)
}

/** A calm blue card that asks for something: what it is for, and the button that gives it. */
@Composable
internal fun AskCard(title: String, why: String, button: String, modifier: Modifier = Modifier, more: (@Composable ColumnScope.() -> Unit)? = null, onClick: () -> Unit) = Card(modifier, tones().tint) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Words(title, 14, bold = true)
                Words(why, 12)
            }
            PillButton(button, onClick = onClick, says = "$button, $title")
        }
        more?.invoke(this)
    }
}

/** COUI's sheet in the pages' own colours, without its glass: the app's own screens stay opaque. */
@Composable
internal fun sheetColors(surface: Color = pageColors().background) =
    CouiSheetDefaults.colors(CouiTheme.isDark).copy(surface = surface, title = tones().ink)

/** What a sheet is about: a large icon, its title and a sentence. */
@Composable
internal fun SheetHead(icon: ImageVector, title: String, text: String, fill: Color = tones().tint, tint: Color = tones().blue) = Row(
    Modifier.fillMaxWidth().padding(horizontal = TEXT_PAD), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
) {
    Disc(icon, fill, tint, 56.dp)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PartName(title)
        Reading(text)
    }
}

// ---------------------------------------------------------------- places

@Composable
internal fun topInset(): Dp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

@Composable
internal fun bottomInset(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/** The buttons a page ends in, held at its foot while the page scrolls away under them. */
@Composable
internal fun FootBar(modifier: Modifier = Modifier, gap: Dp = 12.dp, content: @Composable ColumnScope.() -> Unit) {
    val page = pageColors().background
    Column(
        modifier.fillMaxWidth()
            .background(Brush.verticalGradient(0f to page.copy(alpha = 0f), 0.16f to page, 1f to page))
            .padding(start = EDGE_PAD, end = EDGE_PAD, top = 24.dp, bottom = bottomInset() + 16.dp),
        verticalArrangement = Arrangement.spacedBy(gap), content = content,
    )
}

/** Keeps every touch, for a page that lies over another. */
internal fun Modifier.swallow() = pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }

/** A ring round a picture, a gap away from it all the way round. The gap is there without the ring, so nothing moves. */
@Composable
internal fun Ringed(on: Boolean, corner: Dp, modifier: Modifier = Modifier, gap: Dp = 2.dp, width: Dp = 2.dp, content: @Composable () -> Unit) =
    Box(modifier.border(width, if (on) tones().blue else Color.Transparent, RoundedCornerShape(corner + gap + width)).padding(gap + width)) { content() }

/** Light status bar icons while the wallpaper is under them, whatever the phone's mode. */
@Composable
internal fun WallpaperUnderStatusBar() {
    val view = LocalView.current
    val dark = CouiTheme.isDark
    DisposableEffect(view, dark) {
        val window = (view.context as? Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        bars?.isAppearanceLightStatusBars = false
        onDispose { bars?.isAppearanceLightStatusBars = !dark }
    }
}

/** What cards, chips and round buttons are filled with. */
@Composable
internal fun cardColor(): Color = pageColors().card
