package com.widgetlab.app.ui

import android.provider.Settings
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.GlassVariation
import com.widgetlab.app.engine.WidgetLook
import com.widgetlab.app.engine.data.BatteryData
import com.widgetlab.app.engine.data.BoardJson
import com.widgetlab.app.engine.data.ClockCity
import com.widgetlab.app.engine.data.ClockData
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.model.WidgetDesign
import com.widgetlab.app.engine.render.LAUNCHER_BLUR_CORNER_DP
import com.widgetlab.app.widget.WidgetSizes
import com.widgetlab.app.update.WhatsNew
import kotlinx.coroutines.delay
import com.itos.coui.text.Text as CouiText
import com.widgetlab.app.engine.PerLanguage
import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.trAbout

/**
 * The picture that goes with a change in What's new and on the Changelog page, found by the bold words the change begins
 * with in CHANGELOG.md, or null where there is none. They are the widgets themselves, drawn as
 * the app draws them everywhere, so they are in the chosen look and in the phone's light or dark.
 */
internal fun pictureOf(change: String): (@Composable (CouiPageColors) -> Unit)? = when (change) {
    "Six Battery styles" -> { c -> StylesPicture(c) }
    "Earbuds and watch in Battery" -> { c -> DevicesPicture(c) }
    "Every size from 2×1 to 4×2" -> { c -> SizesPicture(c) }
    "Clearer one-row widgets" -> { c -> OneRowPicture(c) }
    "Changelog in About" -> { c -> ChangelogPicture(c) }
    "Text that is easier to read" -> { c -> TextPicture(c) }
    else -> olderPictureOf(change)
}

private val EDGE = 16.dp

/** The wallpaper the widgets stand on. The words beside it say it all, so it is not read aloud. */
@Composable
internal fun Stage(edge: Dp = EDGE, foot: Dp = edge, content: @Composable BoxScope.() -> Unit) = Box(
    Modifier
        .fillMaxWidth()
        .clip(CouiShape(20.dp, 3f))
        .wallpaperBehind()
        .padding(start = edge, end = edge, top = edge, bottom = foot)
        .clearAndSetSemantics { },
    content = content,
)

/** A widget as wide as [modifier] makes it. */
@Composable
internal fun Tile(
    design: WidgetDesign, columns: Int, rows: Int, values: Map<String, String>, colors: CouiPageColors, modifier: Modifier,
    look: WidgetLook? = null, glass: GlassVariation? = null,
) {
    val ctx = LocalContext.current
    val size = remember(columns, rows) { sizeOf(ctx, columns, rows) }
    WidgetOnField(
        design, values, size, look ?: remember { AppSettings.look(ctx) }, glass ?: remember { AppSettings.variation(ctx) },
        size.widthDp, colors.card.toArgb(), modifier, onWallpaper = true,
    )
}

internal fun sizeOf(ctx: android.content.Context, columns: Int, rows: Int) =
    WidgetSizes.folderBox(ctx, columns, rows).let { (w, h, _) -> WidgetSizes.GridSize(columns, rows, w, h) }

@Composable
private fun StylesPicture(colors: CouiPageColors) = Stage {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (row in Presets.batteryStyles.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for ((_, design) in row) Tile(design, 2, 2, BatteryData.sampleValues, colors, Modifier.weight(1f))
        }
    }
}

@Composable
private fun DevicesPicture(colors: CouiPageColors) = Stage {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Tile(Presets.battery, 2, 2, ALONE, colors, Modifier.weight(1f))
        Icon(
            imageVector = CouiIcons.Filled.Next, contentDescription = null, tint = Color.White,
            modifier = Modifier.padding(horizontal = 10.dp).size(20.dp),
        )
        Tile(Presets.battery, 2, 2, BatteryData.sampleValues, colors, Modifier.weight(1f))
    }
}

/** One widget going through all its sizes in a frame like the launcher's, over the cells it can take. */
@Composable
private fun SizesPicture(colors: CouiPageColors) = Stage {
    val ctx = LocalContext.current
    val sizes = remember { listOf(3 to 1, 4 to 1, 4 to 2, 3 to 2, 2 to 2, 2 to 1).map { (c, r) -> sizeOf(ctx, c, r) } }
    // With animations switched off on the phone it stays at the first.
    val still = remember { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    var at by remember { mutableIntStateOf(0) }
    LaunchedEffect(still) {
        while (!still) {
            delay(1_800)
            at = (at + 1) % sizes.size
        }
    }
    val design = remember { Presets.batteryStyles.first { it.first == "Day ring" }.second }
    val blue = brandBlue()
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val whole = remember { sizeOf(ctx, 4, 2) }
            val scale = maxWidth.value / whole.widthDp
            val corner = (LAUNCHER_BLUR_CORNER_DP * scale).dp
            val cell = sizeOf(ctx, 1, 1)
            val gapX = (whole.widthDp - 4 * cell.widthDp) / 3
            val gapY = whole.heightDp - 2 * cell.heightDp
            Column(verticalArrangement = Arrangement.spacedBy((gapY * scale).dp)) {
                repeat(2) {
                    Row(horizontalArrangement = Arrangement.spacedBy((gapX * scale).dp)) {
                        repeat(4) {
                            Box(
                                Modifier
                                    .size((cell.widthDp * scale).dp, (cell.heightDp * scale).dp)
                                    .background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp)),
                            )
                        }
                    }
                }
            }
            Crossfade(at, animationSpec = tween(260), label = "size") { i ->
                Tile(design, sizes[i].columns, sizes[i].rows, BatteryData.sampleValues, colors, Modifier.width((sizes[i].widthDp * scale).dp))
            }
            val glide = spring<androidx.compose.ui.unit.Dp>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
            val w by animateDpAsState((sizes[at].widthDp * scale).dp, glide, label = "w")
            val h by animateDpAsState((sizes[at].heightDp * scale).dp, glide, label = "h")
            Box(
                Modifier
                    .offset(-FRAME, -FRAME)
                    .size(w + FRAME * 2, h + FRAME * 2)
                    .border(2.dp, blue, RoundedCornerShape(corner + FRAME)),
            )
            // The handles to drag it by.
            for ((x, y) in listOf(w + FRAME - 1.dp to h / 2, w / 2 to h + FRAME - 1.dp)) Box(
                Modifier.offset(x - KNOB / 2, y - KNOB / 2).size(KNOB)
                    .background(Color.White, CouiCapsuleShape).border(2.dp, blue, CouiCapsuleShape),
            )
        }
        Box(Modifier.background(Color.Black.copy(alpha = 0.42f), CouiCapsuleShape).padding(horizontal = 12.dp, vertical = 4.dp)) {
            CouiText(text = "${sizes[at].columns}×${sizes[at].rows}", kind = CouiTextKind.Chip, color = Color.White)
        }
    }
}

private val FRAME = 4.dp
private val KNOB = 12.dp

/** In the Solid look whatever the chosen one, as this one is about the words. */
@Composable
private fun OneRowPicture(colors: CouiPageColors) = Stage {
    val all = remember { Presets.all.associateBy { it.id } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(all.getValue("memory_ticks"), 2, 1, ONE_ROW, colors, Modifier.weight(1f), WidgetLook.SOLID)
            Tile(all.getValue("day_arc"), 2, 1, ONE_ROW, colors, Modifier.weight(1f), WidgetLook.SOLID)
        }
        Tile(all.getValue("world_clock"), 4, 1, ONE_ROW, colors, Modifier.fillMaxWidth(), WidgetLook.SOLID)
        Tile(Presets.battery, 4, 1, BatteryData.sampleValues, colors, Modifier.fillMaxWidth(), WidgetLook.SOLID)
    }
}

/** The latest releases on a line, as they pile up on the Changelog page. */
@Composable
private fun ChangelogPicture(colors: CouiPageColors) {
    val ctx = LocalContext.current
    val latest = remember { WhatsNew.all(ctx).take(3) }
    val blue = brandBlue()
    Column(
        Modifier.fillMaxWidth().background(colors.background, CouiShape(20.dp, 3f)).padding(EDGE).clearAndSetSemantics { },
    ) {
        latest.forEachIndexed { i, r ->
            Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(12.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    // The line runs from the first dot on past the last.
                    val line = Modifier.width(2.dp).background(blue.copy(alpha = 0.3f))
                    Box(if (i == 0) line.align(Alignment.BottomCenter).fillMaxHeight(0.5f) else line.fillMaxHeight())
                    Box(Modifier.size(if (i == 0) 12.dp else 8.dp).background(blue, CouiCapsuleShape))
                }
                Box(Modifier.weight(1f).padding(start = 14.dp)) { TitleText(r.version, colors) }
                SummaryText(day(r.date), colors)
            }
        }
    }
}

/** The same row of Settings, as it was and as it is. */
@Composable
private fun TextPicture(colors: CouiPageColors) = Row(
    Modifier.fillMaxWidth().height(IntrinsicSize.Min).clearAndSetSemantics { },
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    val card = Modifier.weight(1f).fillMaxHeight().background(colors.background, CouiShape(20.dp, 3f)).padding(14.dp)
    Column(card) {
        CouiText(text = tr("Before"), kind = CouiTextKind.GroupTitle, color = colors.summary, modifier = Modifier.padding(bottom = 10.dp))
        TitleText(tr("Live Blur"), colors)
        CouiText(
            text = tr("Widgets blur your wallpaper live, like Home screen folders, and move with it."),
            kind = CouiTextKind.ItemSummary, color = colors.summary, modifier = Modifier.padding(top = 2.dp),
        )
    }
    Column(card) {
        CouiText(text = tr("Now"), kind = CouiTextKind.GroupTitle, color = brandBlue(), modifier = Modifier.padding(bottom = 10.dp))
        TitleText(tr("Live Blur"), colors)
        SummaryText(WidgetLook.LIVE_BLUR.summary, colors, Modifier.padding(top = 4.dp))
    }
}

/** A day with nothing connected. */
internal val ALONE by PerLanguage {
    mapOf(
        "battery.board" to BoardJson.encodeToString(BatteryData.serializer(), BatteryData.SAMPLE.copy(devices = emptyList())),
        "battery.level" to "72", "battery.charging" to "0",
        "battery.left" to tr("{0}h {1}m", 15, 50), "battery.left_short" to tr("{0}h", 15), "battery.screen_on" to tr("{0}h {1}m", 4, 10),
        "battery.timeline" to "180:1.20:0,60:9.50:0,240:0.80:0,45:12.00:0,50:55.00:1,150:2.10:0,70:8.40:0,200:1.00:0",
        "battery.unplug_epoch" to "1798160400000",
    )
}

internal val ONE_ROW by PerLanguage {
    mapOf(
        "ram.total" to "12 GB", "ram.used" to "6.8 GB", "ram.free" to "5.2 GB", "ram.used_pct" to "57", "ram.state" to trAbout("memory", "relaxed"),
        "sky.phase" to "Midday", "sky.body" to "sun", "sky.pos" to "0.6200", "sky.tone" to "midday|midday|0",
        "weather.state" to "ok", "weather.temp" to "18", "weather.unit" to "C", "weather.sky" to trAbout("sky", "Sunny"),
        "weather.humidity" to "52%", "weather.aqi" to "45", "weather.aqi_label" to trAbout("air", "Good"),
        "weather.high" to "19°", "weather.low" to "8°",
        "clock.data" to BoardJson.encodeToString(
            ClockData.serializer(),
            ClockData(
                listOf(
                    ClockCity(trAbout("city", "London"), "9:41", "am", tr("Home"), "morning", 0.2f),
                    ClockCity(trAbout("city", "Dubai"), "1:41", "pm", "+4h", "day", 0.65f),
                    ClockCity(trAbout("city", "Tokyo"), "6:41", "pm", "+9h", "night", 0.15f),
                    ClockCity(trAbout("city", "New York"), "4:41", "am", "−5h", "night", 0.8f),
                ),
            ),
        ),
    )
}
