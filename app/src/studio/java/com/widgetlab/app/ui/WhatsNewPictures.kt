package com.widgetlab.app.ui

import androidx.compose.foundation.shape.CircleShape
import com.itos.coui.switch.Switch
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.radiobutton.RadioButton
import com.widgetlab.app.engine.Lang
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
import com.widgetlab.app.engine.data.ClocksData
import com.widgetlab.app.engine.data.ClocksProvider
import com.widgetlab.app.engine.data.MusicData
import com.widgetlab.app.engine.data.PhoneProvider
import com.widgetlab.app.engine.data.SpeedData
import com.widgetlab.app.engine.data.StepsData
import com.widgetlab.app.engine.data.MemoryData
import com.widgetlab.app.engine.data.MonthData
import com.widgetlab.app.engine.data.StorageData
import com.widgetlab.app.engine.data.TogglesData
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.render.WallpaperPalette
import com.widgetlab.app.engine.model.WidgetDesign
import com.widgetlab.app.engine.render.BoardPainter
import com.widgetlab.app.engine.render.LAUNCHER_BLUR_CORNER_DP
import com.widgetlab.app.engine.render.ToggleColors
import com.widgetlab.app.engine.render.ToggleLayout
import com.widgetlab.app.engine.render.WidgetRenderer
import com.widgetlab.app.widget.WidgetSizes
import com.widgetlab.app.update.WhatsNew
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt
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
    "Happy New Year" -> { c -> NewYearPicture(c) }
    "A sky behind the page" -> { c -> SkyBehindPicture(c) }

    "Colours that match your icons" -> { c -> IconColoursPicture(c) }
    "Five palettes from your wallpaper" -> { c -> PalettesPicture(c) }

    "Calendars in Month" -> { c -> CalendarsPicture(c) }

    "WidgetLab in Polish" -> { c -> LanguagePicture(c) }

    "Your own phone" -> { c -> PhonePicture(c) }
    "The colour you have" -> { c -> PhoneColoursPicture(c) }
    "Storage in three styles" -> { c -> ThreeStylesPicture(Presets.storageStyles, StorageData.sampleValues, c) }
    "What fills your storage" -> { c -> StorageKindsPicture(c) }
    "Memory in three styles" -> { c -> ThreeStylesPicture(Presets.memoryStyles, MemoryData.sampleValues, c) }
    "Your month and its events" -> { c -> MonthPicture(c) }
    "Month on a flip calendar" -> { c -> FlipPicture(c) }
    "Tap for the weather or the calendar" -> { c -> TapsPicture(c) }
    "Steps in three styles" -> { c -> ThreeStylesPicture(Presets.stepsStyles, StepsData.sampleValues, c) }
    "Days in a row" -> { c -> StreakPicture(c) }
    "Network speed in six styles" -> { c -> SpeedStylesPicture(c) }

    "City clock" -> { c -> CitiesPicture(c) }
    "Clock in five styles" -> { c -> ClocksPicture(c) }
    "Weather clock" -> { c -> WeatherClocksPicture(c) }
    "Hands that move" -> { c -> HandsPicture(c) }

    "Buttons that press" -> { c -> PressPicture(c) }
    "Icons from the control center" -> { c -> IconsPicture(c) }
    "Accent or multicolour" -> { c -> ColoursPicture(c) }

    "Music widget" -> { c -> MusicPicture(c) }
    "A bar you can slide" -> { c -> BarPicture(c) }
    "Music at every size" -> { c -> MusicSizesPicture(c) }
    "Shows where it plays" -> { c -> WherePicture(c) }
    "Colours from the cover" -> { c -> CoversPicture(c) }
    "Volume sliders in Toggles" -> { c -> SlidersPicture(c) }
    "Toggles with lit edges" -> { c -> LitTogglesPicture(c) }
    "Notification access" -> { c -> AccessPicture(c) }

    "Six Battery styles" -> { c -> StylesPicture(c) }
    "Earbuds and watch in Battery" -> { c -> DevicesPicture(c) }
    "Every size from 2×1 to 4×2" -> { c -> SizesPicture(c) }
    "Clearer one-row widgets" -> { c -> OneRowPicture(c) }
    "Changelog in About" -> { c -> ChangelogPicture(c) }
    "Text that is easier to read" -> { c -> TextPicture(c) }
    else -> olderPictureOf(change)
}

private val EDGE = 16.dp

/** The show on the first days of January, at the turn of the year. */
@Composable
private fun NewYearPicture(colors: CouiPageColors) = SkyPicture(SkyFrame.at(SHOW_STILL, HourSky.by(LocalTime.NOON)), emptyList(), colors)

/** The sky as it is pulled out later, with fireworks in it. */
@Composable
private fun SkyBehindPicture(colors: CouiPageColors) = SkyPicture(
    SkyFrame.of(HourSky(HourSky.MIDDAY_COLOURS, Body.SUN, 0.58f)), listOf(Firework(165f, 3f, 30f, -0.34f * Firework.LIFE), Firework(380f, 43f, 32f, -0.46f * Firework.LIFE)), colors,
)

@Composable
private fun SkyPicture(frame: SkyFrame, sent: List<Firework>, colors: CouiPageColors) {
    val painter = rememberSky(LocalDate.of(2027, 1, 1))
    // The page is seen slipping down at its foot.
    Canvas(Modifier.fillMaxWidth().aspectRatio(390f / 300f).clip(CouiShape(20.dp, 3f)).clearAndSetSemantics { }) {
        val unit = size.width / 390f
        drawIntoCanvas { painter.draw(it.nativeCanvas, unit, 390f, 310f, 0f, frame, sent) }
        drawRoundRect(colors.background, Offset(0f, SKY_OPEN * unit), Size(size.width, 80f * unit), CornerRadius(PAGE_CORNER * unit))
    }
}

/** The choice, and the same clock in either language: its words are written out, as only one of the two is the app's. */
@Composable
private fun LanguagePicture(colors: CouiPageColors) = Stage {
    val design = remember { Presets.clockStyles.first { it.first == "Weather" }.second }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.fillMaxWidth().background(colors.card, CouiShape(16.dp, 3f))) {
            for (code in listOf("en", "pl")) {
                Row(Modifier.fillMaxWidth().padding(horizontal = CouiPageDefaults.rowPadding, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { TitleText(Lang.nameOf(code), colors) }
                    RadioButton(selected = code == "pl")
                }
                if (code == "en") Divider()
            }
        }
        for ((day, date, sky) in listOf(Triple("Wed", "Aug 14", "Cloudy"), Triple("śr.", "14 sie", "Chmury"))) {
            val values = remember(day) {
                val d = ClocksData.SAMPLE.copy(weekday = day, date = date, dateLong = date, sky = ClocksData.SAMPLE.sky?.copy(word = sky))
                mapOf(ClocksProvider.KEY to BoardJson.encodeToString(ClocksData.serializer(), d))
            }
            Tile(design, 4, 1, values, colors, Modifier.fillMaxWidth())
        }
    }
}

/** The Phone widget with the picture of this very phone, or the drawing while there is none. */
@Composable
private fun PhonePicture(colors: CouiPageColors) = Stage {
    val ctx = LocalContext.current
    val values by produceState(phoneSample("")) {
        // Right after an update it is still on its way.
        repeat(20) {
            val photo = withContext(Dispatchers.IO) { com.widgetlab.app.engine.data.PhonePicture.stamp(ctx.applicationContext) }
            if (photo.isNotEmpty()) {
                value = phoneSample(photo)
                return@produceState
            }
            delay(1_000L)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile(Presets.phone, 4, 2, values, colors, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Tile(Presets.phone, 2, 2, values, colors, Modifier.weight(1f))
            Tile(Presets.phone, 2, 1, values, colors, Modifier.weight(1f))
        }
    }
}

/** The first style wide, the other two under it. */
@Composable
private fun ThreeStylesPicture(styles: List<Pair<String, WidgetDesign>>, values: Map<String, String>, colors: CouiPageColors) = Stage {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile(styles[0].second, 4, 2, values, colors, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for ((_, design) in styles.drop(1)) Tile(design, 2, 2, values, colors, Modifier.weight(1f))
        }
    }
}

/** The new styles of Network speed, the head-up display wide and the other four under it. */
@Composable
private fun SpeedStylesPicture(colors: CouiPageColors) = Stage {
    val styles = Presets.speedStyles.drop(1).map { it.second }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile(styles[0], 4, 2, SpeedData.sampleValues, colors, Modifier.fillMaxWidth())
        for (row in styles.drop(1).chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (design in row) Tile(design, 2, 2, SpeedData.sampleValues, colors, Modifier.weight(1f))
        }
    }
}

/** The same widget without Usage access and with it. */
@Composable
private fun StorageKindsPicture(colors: CouiPageColors) = Stage {
    val before = remember { StorageData.values(StorageData.SAMPLE.copy(parts = emptyList())) }
    val design = Presets.storageStyles[1].second
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile(design, 4, 1, before, colors, Modifier.fillMaxWidth())
        Tile(design, 4, 2, StorageData.sampleValues, colors, Modifier.fillMaxWidth())
    }
}

@Composable
private fun MonthPicture(colors: CouiPageColors) = Stage {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile(Presets.month, 4, 2, MonthData.sampleValues, colors, Modifier.fillMaxWidth())
        Tile(Presets.month, 4, 1, MonthData.sampleValues, colors, Modifier.fillMaxWidth())
    }
}

/** Shifts on every day, switched off: their dots stay, and the list is the other events'. */
@Composable
private fun CalendarsPicture(colors: CouiPageColors) = Stage {
    val values = remember {
        val shift = 0xFF8E24AA.toInt()
        val d = MonthData.SAMPLE
        MonthData.values(d.copy(marks = (1..d.days).associateWith { d.marks[it] ?: shift }, unlisted = true))
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.fillMaxWidth().background(colors.card, CouiShape(16.dp, 3f))) {
            for ((name, color, on) in listOf(Triple(tr("Personal"), 0xFF3F8CFF, true), Triple(tr("Work shifts"), 0xFF8E24AA, false))) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = CouiPageDefaults.rowPadding, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(12.dp).background(Color(color), CircleShape))
                    Box(Modifier.weight(1f)) { TitleText(name, colors) }
                    Switch(checked = on, onCheckedChange = null)
                }
                if (on) Divider()
            }
        }
        Tile(Presets.month, 4, 2, values, colors, Modifier.fillMaxWidth())
    }
}

/** Month in its second style. */
@Composable
private fun FlipPicture(colors: CouiPageColors) = Stage {
    val flip = Presets.monthStyles[1].second
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile(flip, 4, 2, MonthData.sampleValues, colors, Modifier.fillMaxWidth())
        Tile(flip, 4, 1, MonthData.sampleValues, colors, Modifier.fillMaxWidth())
    }
}

/** Widgets that open an app: the weather's and the calendar's. */
@Composable
private fun TapsPicture(colors: CouiPageColors) = Stage {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile(Presets.weatherClockStyles[0].second, 2, 2, ClocksData.sampleValues, colors, Modifier.weight(1f))
        Tile(Presets.month, 2, 2, MonthData.sampleValues, colors, Modifier.weight(1f))
    }
}

@Composable
private fun StreakPicture(colors: CouiPageColors) = Stage {
    val met = remember { StepsData.values(StepsData.SAMPLE.copy(steps = 8_240, streak = 25, minutes = 79)) }
    Tile(Presets.stepsStyles[0].second, 4, 1, met, colors, Modifier.fillMaxWidth())
}

/** Phones in a few colours, the second of them picked. */
@Composable
private fun PhoneColoursPicture(colors: CouiPageColors) = Stage {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        for ((i, c) in listOf(0xFF2F3338, 0xFF5B8DEF, 0xFF6FAE93, 0xFFB79BD8).map { Color(it) }.withIndex()) {
            Box(
                Modifier.border(2.dp, if (i == 1) Color.White else Color.Transparent, RoundedCornerShape(16.dp)).padding(9.dp),
            ) {
                Canvas(Modifier.size(40.dp, 84.dp)) {
                    drawRoundRect(c, cornerRadius = androidx.compose.ui.geometry.CornerRadius(9.dp.toPx()))
                    val s = 18.dp.toPx()
                    drawRoundRect(
                        Color.White.copy(alpha = 0.22f), androidx.compose.ui.geometry.Offset(4.dp.toPx(), 4.dp.toPx()),
                        androidx.compose.ui.geometry.Size(s, s), androidx.compose.ui.geometry.CornerRadius(5.5.dp.toPx()),
                    )
                    for ((x, y) in listOf(0.3f to 0.3f, 0.7f to 0.3f, 0.3f to 0.7f)) {
                        drawCircle(Color.White.copy(alpha = 0.85f), 2.6.dp.toPx(), androidx.compose.ui.geometry.Offset(4.dp.toPx() + s * x, 4.dp.toPx() + s * y))
                    }
                }
            }
        }
    }
}

internal fun phoneSample(photo: String) = mapOf(
    PhoneProvider.KEY to PhoneProvider.of(
        mapOf(
            "device.short_name" to tr("Your phone"), "device.chip" to "Snapdragon", "device.os" to "ColorOS 17",
            "ram.total" to "12 GB", "storage.total" to "256 GB", "device.refresh" to "120 Hz",
        ),
        photo,
    ),
)

@Composable
private fun CitiesPicture(colors: CouiPageColors) = Stage {
    val design = remember { Presets.find("city_clock")!! }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile(design, 4, 2, ClocksData.sampleValues, colors, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Tile(design, 2, 2, ClocksData.sampleValues, colors, Modifier.weight(1f))
            Tile(design, 2, 1, ClocksData.sampleValues, colors, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ClocksPicture(colors: CouiPageColors) = Stage {
    val styles = remember { Presets.clockStyles.map { it.second } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (d in styles.take(3)) Tile(d, 2, 2, ClocksData.sampleValues, colors, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (d in styles.drop(3)) Tile(d, 2, 2, ClocksData.sampleValues, colors, Modifier.weight(1f))
        }
    }
}

@Composable
private fun WeatherClocksPicture(colors: CouiPageColors) = Stage {
    val styles = remember { Presets.weatherClockStyles.map { it.second } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile(styles[1], 4, 2, ClocksData.sampleValues, colors, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (i in listOf(0, 2)) Tile(styles[i], 2, 2, ClocksData.sampleValues, colors, Modifier.weight(1f))
        }
    }
}

/** The clock as it is right now, its second hand moving once a second as it does on the Home screen. */
@Composable
private fun HandsPicture(colors: CouiPageColors) = Stage {
    val ctx = LocalContext.current
    val still = remember { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    var second by remember { mutableIntStateOf(ClocksData.SAMPLE.second.coerceAtLeast(0)) }
    LaunchedEffect(still) {
        while (!still) {
            delay(1_000)
            second = (second + 1) % 60
        }
    }
    val values = remember(second) { mapOf(ClocksProvider.KEY to BoardJson.encodeToString(ClocksData.serializer(), ClocksData.SAMPLE.copy(second = second))) }
    Tile(remember { Presets.clockStyles.first { it.first == "Marks" }.second }, 4, 2, values, colors, Modifier.fillMaxWidth())
}

/** One button after the other pressed, as [TogglePress] has it on the Home screen: it sinks, springs back and changes. */
@Composable
private fun PressPicture(colors: CouiPageColors) = Stage {
    val ctx = LocalContext.current
    val density = LocalDensity.current.density
    val dark = isSystemInDarkTheme()
    val size = remember { sizeOf(ctx, 4, 1) }
    val look = remember { AppSettings.look(ctx) }
    val still = remember { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val on = remember { mutableStateListOf(true, false, false, false) }
    val depth = remember { List(4) { Animatable(0f) } }
    LaunchedEffect(still) {
        var i = 0
        while (!still) {
            delay(700)
            val k = PRESSED[i++ % PRESSED.size]
            depth[k].animateTo(1f, tween(130, easing = FastOutSlowInEasing))
            on[k] = !on[k]
            depth[k].animateTo(0f, tween(470, easing = CubicBezierEasing(0.4f, 0.73f, 0.26f, 1.69f)))
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // The tile alone, and the buttons over it.
        Tile(togglesDesign, 4, 1, remember { mapOf("toggles.data" to BoardJson.encodeToString(TogglesData.serializer(), TogglesData(emptyList()))) }, colors, Modifier.fillMaxWidth(), look)
        val tall = maxWidth.value * size.heightDp / size.widthDp
        val unit = tall / BoardPainter.ONE
        val spots = remember(maxWidth) { toggles(1, 0, 0).let { ToggleLayout.spots(BoardJson.decodeFromString(TogglesData.serializer(), it.second), maxWidth.value / unit, BoardPainter.ONE) } }
        val pictures = remember(maxWidth, dark, look) {
            val blur = look == WidgetLook.LIVE_BLUR
            val pal = WidgetRenderer.palette(ctx, togglesDesign, dark, blur, if (blur) AppSettings.variation(ctx).specFor(ctx) else null, look)
            spots.map { s ->
                List(2) { v ->
                    val px = (s.d * unit * density).roundToInt()
                    Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { b ->
                        val c = android.graphics.Canvas(b)
                        c.scale(px / s.d, px / s.d)
                        BoardPainter(c, maxWidth.value / unit, BoardPainter.ONE, pal, blur, oneRow = true).circle(s.key, if (s.key == "sound") 2 * v else v, s.d / 2f, s.d / 2f, s.d)
                    }.asImageBitmap()
                }
            }
        }
        spots.forEachIndexed { i, s ->
            Crossfade(
                on[i], animationSpec = tween(220), label = "button",
                modifier = Modifier.offset(((s.cx - s.d / 2f) * unit).dp, ((s.cy - s.d / 2f) * unit).dp).size((s.d * unit).dp)
                    .graphicsLayer { (1f - 0.068f * depth[i].value).let { scaleX = it; scaleY = it } },
            ) { Image(pictures[i][if (it) 1 else 0], null, Modifier.fillMaxWidth()) }
        }
    }
}
private val PRESSED = listOf(1, 3, 2, 0, 3, 1, 0, 2)

/** Every shape there is now: ringing and silent, off and on, and the two sliders. */
@Composable
private fun IconsPicture(colors: CouiPageColors) = Stage {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile(togglesDesign, 4, 2, remember { mapOf(toggles(1, 0, 1, 0.7f, 0f)) }, colors, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(togglesDesign, 2, 1, remember { mapOf(toggles(1, 1, 0)) }, colors, Modifier.weight(1f))
            Tile(togglesDesign, 2, 1, remember { mapOf(toggles(0, 0, 0)) }, colors, Modifier.weight(1f))
        }
    }
}

/** The same buttons in the phone's accent, and each in its own colour. */
@Composable
private fun ColoursPicture(colors: CouiPageColors) = Stage {
    val ctx = LocalContext.current
    val accent = remember { ToggleColors.accent(ctx) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile(togglesDesign, 4, 1, remember { mapOf(toggles(1, 1, 1, accent = accent)) }, colors, Modifier.fillMaxWidth())
        Tile(togglesDesign, 4, 1, remember { mapOf(toggles(1, 1, 1, colorful = true)) }, colors, Modifier.fillMaxWidth(), ownColours())
    }
}

/** A widget in the colours of the app icons. */
@Composable
private fun IconColoursPicture(colors: CouiPageColors) = Stage {
    Tile(togglesDesign, 4, 2, remember { mapOf(toggles(1, 1, 0)) }, colors, Modifier.fillMaxWidth(), WidgetLook.DYNAMIC_COLOR, palette = WallpaperPalette.ICONS)
}

/** One widget in the other four palettes. */
@Composable
private fun PalettesPicture(colors: CouiPageColors) = Stage {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (two in WallpaperPalette.entries.drop(1).chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (p in two) Tile(Presets.stepsStyles[0].second, 2, 2, StepsData.sampleValues, colors, Modifier.weight(1f), WidgetLook.DYNAMIC_COLOR, palette = p)
        }
    }
}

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
    look: WidgetLook? = null, glass: GlassVariation? = null, palette: WallpaperPalette? = null,
) {
    val ctx = LocalContext.current
    val size = remember(columns, rows) { sizeOf(ctx, columns, rows) }
    WidgetOnField(
        design, values, size, look ?: remember { AppSettings.look(ctx) }, glass ?: remember { AppSettings.variation(ctx) },
        size.widthDp, colors.card.toArgb(), modifier, onWallpaper = true, palette = palette ?: AppSettings.palette(ctx),
    )
}

/** The look for a picture of a widget's own colours, which Dynamic Color would take away. */
@Composable
private fun ownColours(): WidgetLook {
    val ctx = LocalContext.current
    return remember { AppSettings.look(ctx).takeIf { it != WidgetLook.DYNAMIC_COLOR } ?: WidgetLook.SOLID }
}

internal fun sizeOf(ctx: android.content.Context, columns: Int, rows: Int) =
    WidgetSizes.folderBox(ctx, columns, rows).let { (w, h) -> WidgetSizes.GridSize(columns, rows, w, h) }

/** The new widget playing, a second at a time. */
@Composable
private fun MusicPicture(colors: CouiPageColors) = Stage {
    val ctx = LocalContext.current
    val still = remember { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    var at by remember { mutableIntStateOf(MusicData.SAMPLE_3.at) }
    LaunchedEffect(still) {
        while (!still) {
            delay(1_000)
            at = (at + 1) % MusicData.SAMPLE_3.length
        }
    }
    Tile(Presets.music, 4, 2, remember(at) { MusicData.values(MusicData.SAMPLE_3.copy(at = at)) }, colors, Modifier.fillMaxWidth())
}

/** The bar taken from one place in the song to another. */
@Composable
private fun BarPicture(colors: CouiPageColors) = Stage {
    val ctx = LocalContext.current
    val still = remember { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    var at by remember { mutableIntStateOf(PLACES[0]) }
    LaunchedEffect(still) {
        var i = 0
        while (!still) {
            delay(1_300)
            val from = at
            val to = PLACES[++i % PLACES.size]
            for (k in 1..GLIDE) {
                val left = 1f - k / GLIDE.toFloat()
                at = (to + (from - to) * left * left * left).toInt()
                delay(32)
            }
        }
    }
    Tile(Presets.music, 4, 2, remember(at) { MusicData.values(MusicData.SAMPLE.copy(at = at, out = "phone")) }, colors, Modifier.fillMaxWidth())
}

/** Seconds into the song, one after the other. */
private val PLACES = listOf(146, 40, 182, 96)

/** Playing, with no player open, and one row high. */
@Composable
private fun MusicSizesPicture(colors: CouiPageColors) = Stage {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(Presets.music, 2, 2, remember { MusicData.values(MusicData.SAMPLE_3.copy(out = "phone")) }, colors, Modifier.weight(1f))
            Tile(Presets.music, 2, 2, remember { MusicData.values(MusicData.IDLE) }, colors, Modifier.weight(1f))
        }
        Tile(Presets.music, 3, 1, remember { MusicData.values(MusicData.SAMPLE_2) }, colors, Modifier.fillMaxWidth())
    }
}

/** The same song on the phone's speaker, then in earbuds. */
@Composable
private fun WherePicture(colors: CouiPageColors) = Stage {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Tile(Presets.music, 2, 2, remember { MusicData.values(MusicData.SAMPLE_2.copy(out = "phone")) }, colors, Modifier.weight(1f))
        Icon(
            imageVector = CouiIcons.Filled.Next, contentDescription = null, tint = Color.White,
            modifier = Modifier.padding(horizontal = 10.dp).size(20.dp),
        )
        Tile(Presets.music, 2, 2, remember { MusicData.values(MusicData.SAMPLE_2) }, colors, Modifier.weight(1f))
    }
}

/** The row as the Permissions page has it, once it is allowed. */
@Composable
private fun AccessPicture(colors: CouiPageColors) = Stage {
    Row(
        Modifier.fillMaxWidth().background(colors.card, CouiShape(16.dp, 3f)).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            TitleText(Access.MEDIA.title, colors)
            SummaryText(tr("What is playing, in Music"), colors)
        }
        CouiText(text = tr("Allowed"), kind = CouiTextKind.ItemValue, color = brandBlue())
    }
}

/** The two sliders going from one loudness to the next, and Sound following when there is no ringtone left. */
@Composable
private fun SlidersPicture(colors: CouiPageColors) = Stage {
    val ctx = LocalContext.current
    val still = remember { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    var at by remember { mutableStateOf(LOUD[0]) }
    LaunchedEffect(still) {
        var i = 0
        while (!still) {
            delay(1_500)
            val from = at
            val to = LOUD[++i % LOUD.size]
            for (k in 1..GLIDE) {
                val part = 1f - (1f - k / GLIDE.toFloat()).let { it * it * it }
                at = if (k == GLIDE) to else from.first + (to.first - from.first) * part to from.second + (to.second - from.second) * part
                delay(24)
            }
        }
    }
    Tile(togglesDesign, 4, 2, remember(at) { mapOf(toggles(1, 1, 0, at.first, at.second)) }, colors, Modifier.fillMaxWidth())
}

private val togglesDesign get() = Presets.all.first { it.id == Presets.TOGGLES_ID }
/** How loud media and ringtone are, one after the other. */
private val LOUD = listOf(0.8f to 0.55f, 0.35f to 0.55f, 0.35f to 0f, 0.6f to 0.75f)
private const val GLIDE = 18

@Composable
private fun LitTogglesPicture(colors: CouiPageColors) = Stage {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(togglesDesign, 2, 2, remember { mapOf(toggles(1, 1, 0)) }, colors, Modifier.weight(1f))
            Tile(togglesDesign, 2, 2, remember { mapOf(toggles(0, 1, 1)) }, colors, Modifier.weight(1f))
        }
        Tile(togglesDesign, 4, 1, remember { mapOf(toggles(1, 0, 0)) }, colors, Modifier.fillMaxWidth())
    }
}

/** Three songs, each in its own colour, and the smaller sizes with them. */
@Composable
private fun CoversPicture(colors: CouiPageColors) = Stage {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(Presets.music, 2, 2, remember { MusicData.values(MusicData.SAMPLE) }, colors, Modifier.weight(1f), ownColours())
            Tile(Presets.music, 2, 2, remember { MusicData.values(MusicData.SAMPLE_2) }, colors, Modifier.weight(1f), ownColours())
        }
        Tile(Presets.music, 4, 1, remember { MusicData.values(MusicData.SAMPLE_3) }, colors, Modifier.fillMaxWidth(), ownColours())
    }
}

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
    ) + MemoryData.sampleValues
}
