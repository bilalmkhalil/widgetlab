package com.widgetlab.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.theme.CouiTheme
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.PerLanguage
import com.widgetlab.app.engine.WidgetLook
import com.widgetlab.app.engine.data.BatteryData
import com.widgetlab.app.engine.data.ClocksData
import com.widgetlab.app.engine.data.MusicData
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.model.WidgetDesign
import com.widgetlab.app.engine.phrase
import com.widgetlab.app.engine.render.LAUNCHER_BLUR_CORNER_DP
import com.widgetlab.app.engine.render.WidgetRenderer
import com.widgetlab.app.engine.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The widgets by what they are about, in the order the pages go through them. */
internal enum class Shelf(private val chip: String, private val heading: String, val ids: List<String>) {
    WEATHER(phrase("Weather"), phrase("Weather and sky"), listOf("day_arc", "hours", "moon_phase")),
    TIME(
        phrase("Time"), phrase("Time and plans"),
        listOf("clock_weather", "world_clock", "month_dots", "countdown", "city_clock", "weather_clock", "next_up"),
    ),
    PHONE(
        phrase("Phone"), phrase("Your phone"),
        listOf("battery_zones", "storage_ruler", "phone_info", "memory_ticks", "cpu_cores", "net_speed", "system_stats", "data_usage"),
    ),
    EVERYDAY(phrase("Everyday"), phrase("Every day"), listOf("steps", "toggles", "music"));

    val short get() = tr(chip)
    val title get() = tr(heading)
    val designs by lazy { ids.map { id -> Presets.all.first { it.id == id } } }

    companion object {
        /** Every widget, shelf by shelf. One that is on none, being new, comes last rather than nowhere. */
        val all: List<WidgetDesign> by lazy { entries.flatMap { it.designs }.let { on -> on + (Presets.all - on.toSet()) } }

        fun of(shelf: Shelf?) = shelf?.designs ?: all
    }
}

/** What a widget is, in the few words that fit under its name in a row. */
internal fun briefOf(id: String): String = when (Presets.stylesOf(id)?.first()?.second?.id ?: id) {
    "day_arc" -> tr("The sky now, with today's weather")
    "hours" -> tr("When it will rain today")
    "moon_phase" -> tr("Tonight's moon, and the next full or new one")
    "clock_weather" -> tr("A clock with moving hands")
    "world_clock" -> tr("Up to four cities, each under its own sky")
    "month_dots" -> tr("The month and your events")
    "countdown" -> tr("Days to a date you choose")
    "city_clock" -> tr("A dial for each of your cities")
    "weather_clock" -> tr("The time, the date and the weather")
    "next_up" -> tr("Your next event, and how long you have")
    "battery_zones" -> tr("The last 24 hours of charge")
    "storage_ruler" -> tr("What fills your storage, and what is free")
    "phone_info" -> tr("Your own phone, and what is in it")
    "memory_ticks" -> tr("How busy memory is, and how much is free")
    "cpu_cores" -> tr("How hard every core is working")
    "net_speed" -> tr("What your connection is doing now")
    "system_stats" -> tr("Four readings on one dial")
    "data_usage" -> tr("Mobile data used this month")
    "steps" -> tr("Today's steps and how far your goal is")
    "toggles" -> tr("Wi-Fi, Bluetooth, sound and flashlight")
    "music" -> tr("What is playing, with its cover")
    else -> Presets.find(id)?.about?.substringBefore(". ").orEmpty()
}

/** Those that work the moment they are added, with nothing to allow first. */
internal val READY_IDS = listOf("world_clock", "countdown", "battery_zones")

/** The chips for the shelves, with how many are on each. Null is all of them. */
@Composable
internal fun ShelfChips(chosen: Shelf?, modifier: Modifier = Modifier, sides: Dp = EDGE_PAD, onPick: (Shelf?) -> Unit) = Row(
    modifier.selectableGroup().horizontalScroll(rememberScrollState()).padding(horizontal = sides),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    ChoiceChip(tr("All"), chosen == null, count = Presets.all.size) { onPick(null) }
    for (s in Shelf.entries) ChoiceChip(s.short, chosen == s, count = s.ids.size) { onPick(s) }
}

// ---------------------------------------------------------------- small pictures of widgets

/** Made-up readings for every widget and every style, for the small pictures. Nobody's real ones. */
internal val SAMPLES: Map<String, String> by PerLanguage {
    READINGS + BatteryData.sampleValues + ClocksData.sampleValues + MusicData.values(MusicData.SAMPLE_3)
}

/** The pictures drawn so far: the same few come up on page after page. */
private val drawn = object : android.util.LruCache<String, ImageBitmap>(12 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = (value.width * value.height * 4 / 1024).coerceAtLeast(1)
}

/**
 * A widget as a small picture [width] wide, on its own tile: from made-up readings, or from
 * [values] where it stands for one that is on the Home screen. Drawn off the main thread.
 */
@Composable
internal fun Thumb(id: String, width: Dp, modifier: Modifier = Modifier, columns: Int = 2, values: Map<String, String> = SAMPLES) {
    val ctx = LocalContext.current
    val dark = CouiTheme.isDark
    val density = LocalDensity.current.density
    val size = remember(columns) { sizeOf(ctx, columns, 2) }
    val scale = width.value / size.widthDp
    // Its own tile, as a card on the page; in the wallpaper's colour where that is the chosen look.
    val tile = if (AppSettings.look(ctx) == WidgetLook.DYNAMIC_COLOR) AppSettings.tileColor(ctx, WidgetLook.DYNAMIC_COLOR, dark) else null
    val key = "$id $columns ${width.value} $density $dark $tile ${Lang.code} ${if (values === SAMPLES) "" else values.hashCode()}"
    val picture by produceState(drawn.get(key), key) {
        value = drawn.get(key) ?: withContext(Dispatchers.Default) {
            val design = Presets.find(id) ?: Presets.battery
            WidgetRenderer.render(ctx, design, size.widthDp, size.heightDp, density * scale, values, dark = dark, tileColor = tile).asImageBitmap()
        }.also { drawn.put(key, it) }
    }
    Box(modifier.size(width, (size.heightDp * scale).dp)) {
        val p = picture
        if (p == null) Box(Modifier.matchParentSize().background(tones().fill, RoundedCornerShape(cornerAt(width, size.widthDp))))
        else WidgetImage(p, size.widthDp, size.heightDp, scale)
    }
}

/** The corner of a widget drawn [width] wide that is [of] dp wide on the Home screen. */
internal fun cornerAt(width: Dp, of: Float): Dp = (LAUNCHER_BLUR_CORNER_DP * width.value / of).dp

@Composable
internal fun thumbCorner(width: Dp, columns: Int = 2): Dp {
    val ctx = LocalContext.current
    return remember(width, columns) { cornerAt(width, sizeOf(ctx, columns, 2).widthDp) }
}

/** A widget in a row: its picture, its name, a few words, and the plus that adds it. */
@Composable
internal fun WidgetLine(id: String, small: String = briefOf(id), onOpen: () -> Unit, onAdd: () -> Unit) {
    val name = Presets.find(id)?.title.orEmpty()
    Line(name, small, onClick = onOpen, lead = { Thumb(id, 40.dp) }, tail = { PlusButton(name, onClick = onAdd) })
}
