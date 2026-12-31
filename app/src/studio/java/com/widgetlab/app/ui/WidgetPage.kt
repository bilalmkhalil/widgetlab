package com.widgetlab.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.layout.Group
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.scroll.couiVerticalScroll
import com.widgetlab.app.engine.WidgetLook
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.model.WidgetDesign
import com.widgetlab.app.engine.tr
import com.itos.coui.button.Button as CouiButton

/**
 * One widget: on the wallpaper as on the Home screen, what it is, its styles, what it needs from
 * you, and at the foot its size and the button that adds it just as it is shown. The picture stays
 * where it is while the rest scrolls under it, so every option is seen at work.
 */
@Composable
internal fun WidgetPage(chosen: String, onChoose: (String) -> Unit, shown: Shown, resumeTick: Int, doing: Doing, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val design = remember(chosen) { Presets.find(chosen) ?: Presets.battery }
    var four by rememberSaveable { mutableStateOf(true) }
    // The look tried on this page: starts at the one in Settings, and changes only the picture.
    var look by rememberSaveable(shown.look) { mutableStateOf(shown.look) }
    val styles = Presets.stylesOf(chosen)
    // How tall the buttons at the foot are, for the page to end clear of them.
    var foot by remember { mutableIntStateOf(0) }
    WallpaperUnderStatusBar()

    CompositionLocalProvider(LocalWallDrop provides WALL_DROP) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // A screen too low to hold the picture still, as one turned on its side, scrolls it too.
            val held = maxHeight >= 600.dp
            val wall = if (held) (maxHeight * 0.36f).coerceIn(256.dp, 340.dp) else 292.dp
            val picture: @Composable () -> Unit = {
                Box(Modifier.fillMaxWidth().height(wall).clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)).wallpaperBehind()) {
                    BoxWithConstraints(
                        Modifier.fillMaxSize().padding(start = TEXT_PAD, end = TEXT_PAD, top = topInset() + 60.dp, bottom = 20.dp), contentAlignment = Alignment.Center,
                    ) {
                        val room = maxWidth to maxHeight
                        AnimatedContent(
                            four, contentAlignment = Alignment.Center, label = "size",
                            transitionSpec = { (fadeIn(spring()) + scaleIn(spring(dampingRatio = 0.86f), initialScale = 0.9f)) togetherWith fadeOut() using null },
                        ) { wide ->
                            val size = remember(wide) { sizeOf(ctx, if (wide) 4 else 2, 2) }
                            val fit = minOf(room.first.value / size.widthDp, room.second.value / size.heightDp, 1.08f)
                            WidgetOnField(
                                design, shown.values, size, look, shown.variation, size.widthDp, cardColor().toArgb(),
                                Modifier.width((size.widthDp * fit).dp), onWallpaper = true,
                            )
                        }
                    }
                }
            }
            Column(Modifier.fillMaxSize()) {
                if (held) picture()
                Column(Modifier.weight(1f).fillMaxWidth().couiVerticalScroll(rememberScrollState())) {
                    if (!held) picture()
                    Column(Modifier.padding(start = TEXT_PAD, end = TEXT_PAD, top = 20.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        PageName(design.title)
                        Reading(design.about)
                    }
                    if (styles != null) StyleRow(styles, chosen, onChoose)
                    BoardOptionsCard(chosen, resumeTick, pageColors())
                    if (design.id == "day_arc") Group(colors = pageColors()) {
                        Line(tr("Design inspired by"), tr("@visualexplr on X"), onClick = {
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(TODAY_CREDIT_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }, tail = { Arrow() })
                    }
                    Gap(with(LocalDensity.current) { foot.toDp() } + 8.dp)
                }
            }
            FootBar(Modifier.align(Alignment.BottomCenter).onSizeChanged { foot = it.height }) {
                SizeSwitch(four, Modifier.fillMaxWidth()) { four = it }
                MainButton(tr("Add to Home screen")) { doing.add(design.id, if (four) 4 else 2) }
            }
            Row(
                Modifier.fillMaxWidth().padding(start = EDGE_PAD, end = EDGE_PAD, top = topInset() + 4.dp), horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                RoundButton(Glyphs.Back, tr("Back"), onClick = onBack)
                LookPill(look) { look = it }
            }
        }
    }
}

/** Tries the widget in each of the looks: a button that says which, and COUI's menu of all three. */
@Composable
private fun LookPill(look: WidgetLook, onLook: (WidgetLook) -> Unit) = Box {
    var picking by remember { mutableStateOf(false) }
    val t = tones()
    CouiButton(
        modifier = Modifier.height(44.dp),
        onClick = { picking = true },
        colors = CouiButtonDefaults.secondaryColors().copy(surface = cardColor(), content = t.ink),
        contentPadding = PaddingValues(start = 16.dp, end = 12.dp),
    ) {
        Words(tr("Look: {0}", look.title), 14, bold = true, maxLines = 1)
        Glyph(Glyphs.Next, null, Modifier.padding(start = 4.dp).width(18.dp), tint = t.sub)
    }
    Menu(
        expanded = picking,
        onDismissRequest = { picking = false },
        items = WidgetLook.entries.map { CouiMenuItem(value = it, text = it.title, selected = it == look) },
        onItemClick = {
            picking = false
            onLook(it.value)
        },
        showSelectionCheckmark = true,
    )
}

/** The styles of a widget as small pictures in a row. Picking one shows it above, and Add then adds that one. */
@Composable
internal fun StyleRow(styles: List<Pair<String, WidgetDesign>>, chosen: String, onPick: (String) -> Unit) = Column(
    Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
) {
    Over(tr("Style"), Modifier.padding(start = TEXT_PAD))
    Row(Modifier.selectableGroup().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
        for ((name, design) in styles) {
            val on = design.id == chosen
            Column(
                Modifier.clip(RoundedCornerShape(18.dp)).choice(on) { onPick(design.id) }.padding(horizontal = 2.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Ringed(on, thumbCorner(72.dp)) { Thumb(design.id, 72.dp) }
                Words(tr(name), 12, Modifier.width(80.dp), if (on) tones().blue else tones().ink, on, androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2)
            }
        }
    }
}

/** Where the Today widget's sky-dial design came from, credited on its page. */
private const val TODAY_CREDIT_URL = "https://x.com/visualexplr/status/2130292268028641687"
