package com.widgetlab.app.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.model.WidgetDesign
import com.widgetlab.app.engine.tr
import com.widgetlab.app.helper.WidgetHelper

/** Those worth having beside another, most useful first. */
private val GO_WELL = listOf("battery_zones", "hours", "month_dots", "steps", "countdown", "day_arc", "toggles", "world_clock")

/** Whether two designs are styles of one widget. */
private fun sameWidget(a: String, b: String) = a == b || Presets.stylesOf(a)?.any { it.second.id == b } == true

/**
 * Said once the widget is on the Home screen: the widget itself, with a glow round it, the way to
 * see it there, and two that go well with it.
 */
@Composable
internal fun AddedPage(added: WidgetHelper.Placed, placed: List<WidgetHelper.Placed>, shown: Shown, doing: Doing, onAnother: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val design = remember(added) { Presets.find(added.design) ?: Presets.battery }
    BackHandler(onBack = onClose)
    WallpaperUnderStatusBar()
    val pop = remember { Animatable(0.92f) }
    LaunchedEffect(added) { pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 300f)) }
    Column(Modifier.fillMaxSize().wallpaperBehind()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(top = topInset() + 8.dp, bottom = 40.dp), contentAlignment = Alignment.Center) {
            val size = remember(added) { sizeOf(ctx, added.columns, 2) }
            val high = maxHeight
            val fit = minOf((maxWidth.value - 48) / remember { sizeOf(ctx, 4, 2) }.widthDp, (high.value - 24) / size.heightDp)
            // The two that were there before it, over it where there is room.
            val others = placed.filter { it.id != added.id && it.columns == 2 }.takeLast(2)
            val gap = 12.dp
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
                val small = remember { sizeOf(ctx, 2, 2) }
                if (others.size == 2 && high.value > (size.heightDp + small.heightDp) * fit + 60) Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (p in others) OnWall(Presets.find(p.design) ?: Presets.battery, p.columns, fit, shown)
                }
                val round = cornerAt((size.widthDp * fit).dp, size.widthDp)
                Box(
                    Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                        .drawBehind {
                            // A soft light round it, in rings that fade outwards.
                            for (i in 1..36) {
                                val out = i * 1.dp.toPx()
                                drawRoundRect(
                                    Color.White.copy(alpha = 0.015f), androidx.compose.ui.geometry.Offset(-out, -out),
                                    androidx.compose.ui.geometry.Size(this.size.width + 2 * out, this.size.height + 2 * out), CornerRadius(round.toPx() + 8.dp.toPx() + out),
                                )
                            }
                        }
                        .border(3.dp, Color.White, RoundedCornerShape(round + 8.dp)).padding(8.dp),
                ) { OnWall(design, added.columns, fit, shown) }
            }
        }
        val page = pageColors().background
        Box(Modifier.fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().background(page, RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                    .verticalScroll(rememberScrollState()).padding(top = 44.dp, bottom = bottomInset() + 16.dp),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = TEXT_PAD).semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PartName(tr("{0} is on your Home screen", design.title), align = TextAlign.Center)
                    Reading(tr("Hold it to move or resize it."), align = TextAlign.Center)
                }
                val next = remember(placed, added) {
                    GO_WELL.filter { id -> !sameWidget(id, added.design) && placed.none { sameWidget(id, it.design) } }.take(2)
                }
                if (next.isNotEmpty()) Group(colors = pageColors()) {
                    next.forEachIndexed { i, id ->
                        if (i > 0) Divider()
                        WidgetLine(id, onOpen = { doing.open(id) }) { doing.add(id, 2) }
                    }
                }
                Column(Modifier.padding(start = EDGE_PAD, end = EDGE_PAD, top = 20.dp)) {
                    MainButton(tr("See it")) {
                        onClose()
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                    QuietButton(tr("Add another"), onClick = onAnother)
                }
            }
            Box(
                Modifier.align(Alignment.TopCenter).offset(y = (-38).dp).size(76.dp).clip(CircleShape).background(page).padding(6.dp).background(tones().button, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Glyph(Glyphs.Check, null, Modifier.size(32.dp), tint = Color.White) }
        }
    }
}

/** A widget on the wallpaper at [fit] of its size on the Home screen. */
@Composable
internal fun OnWall(design: WidgetDesign, columns: Int, fit: Float, shown: Shown, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val size = remember(columns) { sizeOf(ctx, columns, 2) }
    WidgetOnField(design, shown.values, size, shown.look, shown.variation, size.widthDp, cardColor().toArgb(), modifier.width((size.widthDp * fit).dp), onWallpaper = true)
}
