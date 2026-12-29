package com.widgetlab.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.widgetlab.app.engine.GlassVariation
import com.widgetlab.app.engine.WidgetLook
import com.widgetlab.app.engine.data.BoardJson
import com.widgetlab.app.engine.data.CountdownData
import com.widgetlab.app.engine.data.HoursData
import com.widgetlab.app.engine.data.NextEvent
import com.widgetlab.app.engine.data.NextUpData
import com.widgetlab.app.engine.data.SpeedData
import com.widgetlab.app.engine.data.StepsData
import com.widgetlab.app.engine.data.ToggleItem
import com.widgetlab.app.engine.data.TogglesData
import com.widgetlab.app.engine.data.UsageData
import com.widgetlab.app.engine.model.Presets
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlin.math.sin
import com.itos.coui.text.Text as CouiText
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.PerLanguage
import com.widgetlab.app.engine.capital
import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.trAbout
import com.widgetlab.app.engine.trCount

/**
 * The pictures of the releases before 0.7.6, for the Changelog page. They show the widgets as they
 * are drawn today, not as each release drew them.
 */
internal fun olderPictureOf(change: String): (@Composable (CouiPageColors) -> Unit)? = when (change) {
    "What's new after an update" -> { c -> SheetPicture(c) }
    "Permissions, one at a time" -> { c -> PermissionsPicture(c) }

    "Eight new widgets" -> { c ->
        Stage {
            Wall(
                6,
                listOf(
                    listOf(Piece("hours"), Piece("countdown"), Piece("next_up")),
                    listOf(Piece("data_usage"), Piece("steps"), Piece("net_speed")),
                    listOf(Piece("toggles"), Piece("world_clock", 4)),
                ),
                c,
            )
        }
    }
    "Toggles at one tap" -> { c -> TogglesPicture(c) }
    "Canvas view" -> { c -> CanvasPicture(c) }
    "Slider view" -> { c -> SliderPicture(c) }
    "A page for every widget" -> { c -> WidgetPagePicture(c) }
    "Add to Home screen" -> { c -> PopUpPicture(c) }
    "Two sizes, 2×2 and 4×2" -> { c ->
        Stage { Wall(4, listOf(listOf(Piece("data_usage", 4)), listOf(Piece("data_usage"), Piece("month_dots"))), c) }
    }
    "An app of its own" -> { c -> OwnAppPicture(c) }
    "Updates itself" -> { c -> NotificationPicture(c) }
    "ColorOS controls throughout" -> { c -> ControlsPicture(c) }

    "Today, as a dial" -> { c -> Stage { Wall(4, listOf(listOf(Piece("day_arc", 4))), c) } }
    "Battery, over the last day" -> { c -> Stage { Wall(4, listOf(listOf(Piece("battery_zones", 4))), c) } }
    "System, redrawn" -> { c ->
        Stage { Wall(4, listOf(listOf(Piece("system_stats", 4)), listOf(Piece("system_stats", 4, 1))), c) }
    }
    "Live Blur on a wallpaper" -> { c -> MaterialsPicture(c) }
    "Only sizes that fit" -> { c ->
        Stage { Wall(4, listOf(listOf(Piece("storage_ruler", 2, 1), Piece("moon_phase", 2, 1)), listOf(Piece("storage_ruler", 4))), c) }
    }

    "The first nine widgets" -> { c ->
        Stage {
            Wall(
                6,
                listOf(
                    listOf(Piece("system_stats"), Piece("cpu_cores"), Piece("moon_phase")),
                    listOf(Piece("battery_zones"), Piece("memory_ticks"), Piece("storage_ruler")),
                    listOf(Piece("day_arc"), Piece("month_dots"), Piece("phone_info")),
                ),
                c,
            )
        }
    }
    "Real live blur" -> { c ->
        Stage { Wall(4, listOf(listOf(Piece("moon_phase", 4, look = WidgetLook.LIVE_BLUR, glass = GlassVariation.FROSTED))), c) }
    }
    "Three looks" -> { c -> LooksPicture(c) }
    else -> null
}

/** A widget in a [Wall]: which one, the cells it takes, and its look where that isn't the chosen one. */
private class Piece(
    val id: String, val columns: Int = 2, val rows: Int = 2,
    val look: WidgetLook? = null, val glass: GlassVariation? = null, val ticked: Boolean = false,
)

/** Widgets on a grid [columns] cells wide, with the launcher's own gaps between them. */
@Composable
private fun Wall(columns: Int, rows: List<List<Piece>>, colors: CouiPageColors, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val designs = remember { Presets.all.associateBy { it.id } }
    val two = remember { sizeOf(ctx, 2, 2) }
    val pitch = remember { (sizeOf(ctx, 4, 2).widthDp - two.widthDp) / 2 }
    val gapX = 2 * pitch - two.widthDp
    val gapY = two.heightDp - 2 * sizeOf(ctx, 2, 1).heightDp
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val scale = maxWidth.value / (columns * pitch - gapX)
        Column(verticalArrangement = Arrangement.spacedBy((gapY * scale).dp)) {
            for (row in rows) Row(horizontalArrangement = Arrangement.spacedBy((gapX * scale).dp)) {
                for (p in row) Box {
                    Tile(
                        designs.getValue(p.id), p.columns, p.rows, READINGS, colors,
                        Modifier.width((sizeOf(ctx, p.columns, p.rows).widthDp * scale).dp), p.look, p.glass,
                    )
                    if (p.ticked) Tick(Modifier.align(Alignment.TopEnd).offset(8.dp, (-8).dp))
                }
            }
        }
    }
}

@Composable
private fun Tick(modifier: Modifier) = Box(modifier.size(20.dp).background(brandBlue(), CouiCapsuleShape), contentAlignment = Alignment.Center) {
    Canvas(Modifier.size(10.dp)) {
        val stroke = 2.dp.toPx()
        val low = Offset(size.width * 0.38f, size.height * 0.84f)
        drawLine(Color.White, Offset(0f, size.height * 0.5f), low, stroke, StrokeCap.Round)
        drawLine(Color.White, low, Offset(size.width, size.height * 0.16f), stroke, StrokeCap.Round)
    }
}

@Composable
private fun AppIcon(size: Dp, corner: Dp) {
    val ctx = LocalContext.current
    val icon = remember {
        runCatching {
            val d = ctx.packageManager.getApplicationIcon(ctx.packageName)
            Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888).also {
                // The whole square: an adaptive icon would come in the phone's own mask, a second shape in this one.
                val c = android.graphics.Canvas(it)
                if (d is android.graphics.drawable.AdaptiveIconDrawable) {
                    for (layer in listOf(d.background, d.foreground)) layer?.run { setBounds(-48, -48, 240, 240); draw(c) }
                } else {
                    d.setBounds(0, 0, 192, 192)
                    d.draw(c)
                }
            }.asImageBitmap()
        }.getOrNull()
    }
    Box(Modifier.size(size).clip(RoundedCornerShape(corner)).background(brandBlue())) {
        if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.matchParentSize())
    }
}

/** A button as it looks, with nothing behind it to press. */
@Composable
private fun Label(text: String, fill: Color, ink: Color, modifier: Modifier = Modifier) = Box(
    modifier.background(fill, CouiCapsuleShape).padding(horizontal = 16.dp, vertical = 9.dp), contentAlignment = Alignment.Center,
) { CouiText(text = text, kind = CouiTextKind.Chip, color = ink, maxLines = 1) }

/** The sheet coming up over the Home screen. */
@Composable
private fun SheetPicture(colors: CouiPageColors) = Stage(foot = 0.dp) {
    Column(
        Modifier.fillMaxWidth().padding(top = 20.dp)
            .background(colors.background, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).padding(horizontal = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.padding(top = 10.dp, bottom = 12.dp).size(32.dp, 4.dp).background(colors.summary.copy(alpha = 0.35f), CouiCapsuleShape))
        CouiText(text = tr("What's new"), kind = CouiTextKind.SheetTitle, color = colors.title)
        Box(
            Modifier.padding(top = 14.dp).fillMaxWidth()
                .background(colors.card, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 14.dp),
        ) {
            Box(Modifier.fillMaxWidth().clip(CouiShape(14.dp, 3f)).wallpaperBehind().padding(12.dp)) {
                Wall(6, listOf(listOf(Piece("hours"), Piece("toggles"), Piece("steps"))), colors)
            }
        }
    }
}

/** The widgets that had to ask, each allowed. */
@Composable
private fun PermissionsPicture(colors: CouiPageColors) = Stage {
    Wall(
        4,
        listOf(
            listOf(Piece("hours", 2, 1, ticked = true), Piece("next_up", 2, 1, ticked = true)),
            listOf(Piece("steps", 2, 1, ticked = true), Piece("toggles", 2, 1, ticked = true)),
        ),
        colors,
    )
}

@Composable
private fun TogglesPicture(colors: CouiPageColors) = Stage {
    val toggles = remember { Presets.all.first { it.id == "toggles" } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Tile(toggles, 2, 2, READINGS + toggles(0, 0, 1), colors, Modifier.weight(1f))
        Icon(
            imageVector = CouiIcons.Filled.Next, contentDescription = null, tint = Color.White,
            modifier = Modifier.padding(horizontal = 10.dp).size(20.dp),
        )
        Tile(toggles, 2, 2, READINGS, colors, Modifier.weight(1f))
    }
}

/** A window on a board that goes on past every side of it. */
@Composable
private fun CanvasPicture(colors: CouiPageColors) = Stage(edge = 0.dp, foot = 0.dp) {
    Box(Modifier.fillMaxWidth().height(250.dp)) {
        Box(Modifier.matchParentSize().wrapContentSize(Alignment.Center, unbounded = true)) {
            Wall(
                8,
                listOf(
                    listOf(Piece("steps"), Piece("month_dots", 4), Piece("net_speed")),
                    listOf(Piece("world_clock", 4), Piece("day_arc"), Piece("cpu_cores")),
                    listOf(Piece("moon_phase"), Piece("countdown"), Piece("battery_zones", 4)),
                ),
                colors, Modifier.requiredWidth(560.dp),
            )
        }
    }
}

@Composable
private fun SliderPicture(colors: CouiPageColors) = Stage {
    val designs = remember { Presets.all.associateBy { it.id } }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Tile(designs.getValue("moon_phase"), 2, 2, READINGS, colors, Modifier.weight(0.62f).alpha(0.6f))
            Tile(designs.getValue("day_arc"), 2, 2, READINGS, colors, Modifier.weight(1.2f))
            Tile(designs.getValue("countdown"), 2, 2, READINGS, colors, Modifier.weight(0.62f).alpha(0.6f))
        }
        Row(
            Modifier.background(Color.Black.copy(alpha = 0.32f), CouiCapsuleShape).padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            repeat(3) { Box(Modifier.size(6.dp).background(Color.White.copy(alpha = if (it == 1) 1f else 0.45f), CouiCapsuleShape)) }
        }
    }
}

/** A widget's page: the widget, and the switch that tries the looks on it. */
@Composable
private fun WidgetPagePicture(colors: CouiPageColors) = Stage {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Wall(4, listOf(listOf(Piece("world_clock", 4))), colors)
        Row(Modifier.background(Color.Black.copy(alpha = 0.42f), CouiCapsuleShape).padding(3.dp)) {
            Label(tr("Live Blur"), Color.White, Color.Black)
            Label(tr("Dynamic"), Color.Transparent, Color.White)
            Label(tr("Solid"), Color.Transparent, Color.White)
        }
    }
}

@Composable
private fun PopUpPicture(colors: CouiPageColors) = Stage {
    Column(
        Modifier.fillMaxWidth().background(colors.card, CouiShape(24.dp, 3f)).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TitleText(tr("Add to Home screen"), colors)
        Box(Modifier.fillMaxWidth().clip(CouiShape(18.dp, 3f)).wallpaperBehind().padding(14.dp)) {
            Wall(4, listOf(listOf(Piece("countdown", 4))), colors)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Label(tr("Cancel"), colors.title.copy(alpha = 0.08f), colors.title, Modifier.weight(1f))
            Label(tr("Add"), brandBlue(), Color.White, Modifier.weight(1f))
        }
    }
}

/** The app's icon on the Home screen, beside a widget. */
@Composable
private fun OwnAppPicture(colors: CouiPageColors) = Stage {
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Wall(2, listOf(listOf(Piece("month_dots"))), colors) }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AppIcon(72.dp, 20.dp)
            CouiText(text = "WidgetLab", kind = CouiTextKind.Chip, color = Color.White)
        }
    }
}

@Composable
private fun NotificationPicture(colors: CouiPageColors) = Stage {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            Modifier.fillMaxWidth().background(colors.card, CouiShape(20.dp, 3f)).padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(40.dp, 12.dp)
            Column {
                TitleText(tr("WidgetLab {0} is out", "0.7.5"), colors)
                SummaryText(tr("Tap to see what's new and update"), colors)
            }
        }
        Wall(4, listOf(listOf(Piece("battery_zones", 4, 1))), colors)
    }
}

/** The floating bar with its round button, over widgets. */
@Composable
private fun ControlsPicture(colors: CouiPageColors) = Stage {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Wall(4, listOf(listOf(Piece("storage_ruler"), Piece("moon_phase"))), colors)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.background(colors.card, CouiCapsuleShape).padding(horizontal = 22.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                Destination("WidgetLab", CouiIcons.Filled.Grid, brandBlue())
                Destination(tr("Settings"), CouiIcons.Outlined.Setting, colors.title)
            }
            Box(Modifier.size(52.dp).background(brandBlue(), CouiCapsuleShape), contentAlignment = Alignment.Center) {
                Icon(imageVector = CouiIcons.Outlined.ListFilter, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
        }
    }
}

@Composable
private fun Destination(name: String, icon: ImageVector, ink: Color) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Icon(imageVector = icon, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
    CouiText(text = name, kind = CouiTextKind.GroupTitle, color = ink)
}

/** The Today widget behind each of the five glasses. */
@Composable
private fun MaterialsPicture(colors: CouiPageColors) = Stage {
    fun glass(v: GlassVariation, columns: Int = 2) = Piece("day_arc", columns, look = WidgetLook.LIVE_BLUR, glass = v)
    Wall(
        6,
        listOf(
            listOf(glass(GlassVariation.CLEAR, 4), glass(GlassVariation.FROSTED)),
            listOf(glass(GlassVariation.SMOKED), glass(GlassVariation.OBSIDIAN), glass(GlassVariation.FOLDER)),
        ),
        colors,
    )
}

@Composable
private fun LooksPicture(colors: CouiPageColors) = Stage {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Wall(6, listOf(WidgetLook.entries.map { Piece("memory_ticks", look = it) }), colors)
        Row {
            for (look in WidgetLook.entries) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                CouiText(text = look.short, kind = CouiTextKind.Chip, color = Color.White, maxLines = 1)
            }
        }
    }
}

internal fun toggles(
    wifi: Int, bluetooth: Int, torch: Int, media: Float = 0.8f, ring: Float = 0.55f, colorful: Boolean = false, accent: Int = 0,
): Pair<String, String> {
    fun onOff(v: Int) = if (v == 1) tr("On") else tr("Off")
    return "toggles.data" to BoardJson.encodeToString(
        TogglesData.serializer(),
        TogglesData(
            listOf(
                ToggleItem("wifi", "Wi-Fi", onOff(wifi), wifi), ToggleItem("bt", "Bluetooth", onOff(bluetooth), bluetooth),
                ToggleItem("sound", tr("Sound"), if (ring > 0f) tr("Ring") else tr("Vibrate"), if (ring > 0f) 0 else 1), ToggleItem("torch", tr("Flashlight"), onOff(torch), torch),
            ),
            pair = listOf("wifi", "bt"), media = media, ring = ring, colorful = colorful, accent = accent,
        ),
    )
}

/** Made-up readings for every widget. Nobody's real ones. */
private val READINGS: Map<String, String> by PerLanguage {
    // The dates are of a December, and the January after it.
    fun said(pattern: String, month: Int, day: Int) =
        LocalDate.of(if (month == 1) 2027 else 2026, month, day).format(DateTimeFormatter.ofPattern(pattern, Lang.locale))
    fun date(month: Int, day: Int) = said("EEE d MMM", month, day)
    fun days(n: Int) = trCount(n, "{0} day", "{0} days")
    fun <T> board(key: String, s: kotlinx.serialization.KSerializer<T>, v: T) = key to BoardJson.encodeToString(s, v)
    val hours = listOf(tr("Now"), "3pm", "4pm", "5pm", "6pm", "7pm", "8pm", "9pm", "10pm", "11pm", "12am", "1am")
    val used = (0..25).map { 6.2f * it / 25 + 0.25f * sin(it / 2f) * (if (it in 1..24) 1 else 0) }
    val wave = (0 until 60).map { (12 + 11 * sin(it / 3.1) + 5 * sin(it / 1.3)).toFloat().coerceAtLeast(0f) }
    fun load(core: Int) = (0 until 60).joinToString(",") { "${(26 + core * 3 + 16 * sin(it / (3.0 + core * 0.4) + core)).toInt().coerceIn(2, 96)}" }
    ALONE + ONE_ROW + mapOf(
        board("hours.data", HoursData.serializer(), HoursData(null, listOf(18, 18, 17, 16, 15, 15, 14, 13, 13, 12, 12, 11), listOf(5, 15, 55, 80, 90, 75, 45, 15, 5, 5, 0, 0), hours, tr("Rain from {0}", "4pm"), tr("Dry by {0}", "9pm"))),
        board("countdown.data", CountdownData.serializer(), CountdownData("23", trCount(23, "day", "days"), tr("Family trip"), date(1, 17), 23, rows = listOf(listOf(tr("Mum’s birthday"), days(41)), listOf(tr("Passport renewal"), days(96))), under = trCount(23, "day left", "days left"))),
        board(
            "nextup.data", NextUpData.serializer(),
            NextUpData(
                state = "next", big = tr("{0} min", 25), name = tr("Design review"), line = "2:30pm · " + tr("Room 4"), longLine = "2:30 – 3:15pm · " + tr("Room 4"), more = trCount(3, "{0} more today", "{0} more today"), now = 845,
                events = listOf(NextEvent(870, 915, "2:30", tr("Design review")), NextEvent(960, 990, "4:00", tr("Call")), NextEvent(1020, 1080, "5:00", tr("Dentist")), NextEvent(1140, 1200, "7:00", tr("Dinner"))),
                thenWhen = tr("Tomorrow, {0}", "9:00am"), thenAt = "9:00am", thenName = tr("Team breakfast"), thenPlace = tr("Corner Café"),
            ),
        ),
        board("usage.data", UsageData.serializer(), UsageData(value = "6.2", a = tr("of {0}", "10 GB"), b = tr("{0} today", "412 MB"), ra = tr("Heading for {0}", "7.7 GB"), rb = trCount(7, "Resets in {0} day", "Resets in {0} days"), series = used, at = 24.6f, days = 31, limit = 10f, end = 7.7f)),
        board("speed.data", SpeedData.serializer(), SpeedData(true, "24.6", "3.1", downs = wave, ups = wave.reversed().map { it / 8 }, via = tr("{0} · last minute", "Wi-Fi"), total = "1.8 GB " + tr("since midnight"))),
        board("steps.data", StepsData.serializer(), StepsData(value = "6,482", a = tr("{0} to go", "1,518"), b = tr("Goal {0}", "8,000"), days = listOf(7210, 9350, 5120, 8040, 6900, 8610, 6482), letters = listOf(6, 7, 1, 2, 3, 4, 5).map { DayOfWeek.of(it).getDisplayName(TextStyle.NARROW_STANDALONE, Lang.locale).uppercase(Lang.locale) }, average = tr("{0} a day", "7,387"))),
        toggles(1, 1, 0),
        "storage.total" to "256 GB", "storage.used" to "118 GB", "storage.used_pct" to "46", "storage.free_value" to "138", "storage.free_unit" to "GB",
        "device.short_name" to tr("Your phone"), "device.name" to tr("Your phone"), "device.brand" to "OPPO", "device.chip" to "Snapdragon",
        "device.os" to "ColorOS 17", "device.android" to "Android 17", "device.patch" to said("LLL yyyy", 11, 1), "device.refresh" to "120 Hz",
        "device.screen" to "1256 × 2760", "device.uptime" to tr("{0}d {1}h", 3, 4),
        "weather.morning" to "11°", "weather.midday" to "18°", "weather.night" to "9°", "battery.temp_short" to "31°C",
        "progress.month_days_left" to "16", "progress.month_days_word" to trCount(16, "day left", "days left"), "date.day" to "15", "date.days_in_month" to "31", "date.month" to said("LLLL", 12, 15).capital(), "date.month_short" to said("LLL", 12, 15), "date.weekday" to said("cccc", 12, 15).capital(),
        "date.weekday_short" to said("ccc", 12, 15), "date.year" to "2026", "date.day_of_year" to "349", "date.days_in_year" to "365", "date.week" to "51",
        "moon.phase" to "180", "moon.phase_prev" to "944", "moon.phase_next" to "417", "moon.name" to tr("Waxing Crescent"), "moon.name_short" to tr("Crescent"),
        "moon.lit" to "29%", "moon.age" to trCount(5.3, "{0} days", "{0} days", String.format(Lang.locale, "%.1f", 5.3)), "moon.next" to tr("Full Moon"), "moon.next_date" to tr("{0} at {1}", date(12, 24), "1:28"), "moon.next_short" to said("d MMM", 12, 24),
        "moon.other" to tr("New Moon"), "moon.other_short" to said("d MMM", 1, 7), "moon.ev1_phase" to "500", "moon.ev1_short" to said("d MMM", 12, 24), "moon.ev2_phase" to "0", "moon.ev2_short" to said("d MMM", 1, 7),
        "moon.clock" to "9:41",
        "cpu.avg" to "24", "cpu.busiest" to "47", "cpu.usage" to "24", "cpu.clock" to "1.62 GHz", "cpu.clock_top" to "2.80 GHz", "cpu.core_count" to "8", "cpu.clusters" to "4 + 3 + 1",
        "cpu.hist_avg" to load(0), "cpu.hist_busiest" to load(6),
        "system.load" to "24", "system.load_name" to "CPU", "system.load_icon" to "cpu", "thermal.status" to trAbout("phone", "Warm"), "thermal.pct" to "38",
    ) + (0 until 8).flatMap { i ->
        listOf("cpu.core$i" to load(i).substringAfterLast(','), "cpu.cap$i" to (if (i < 4) "1.80" else if (i < 7) "2.40" else "2.80"), "cpu.hist$i" to load(i))
    }
}
