package com.widgetlab.app.engine.model

import com.widgetlab.app.engine.model.Element.Column
import com.widgetlab.app.engine.model.Element.Graphic
import com.widgetlab.app.engine.model.Element.Icon
import com.widgetlab.app.engine.model.Element.Row
import com.widgetlab.app.engine.model.Element.Spacer
import com.widgetlab.app.engine.model.Element.Text
import com.widgetlab.app.engine.phrase

/**
 * The WidgetLab widgets, in the style of the "Dark Mode" set in the Community X Figma file
 * (by Divan, node 1972:2): dark tiles, white bold type, grey secondary text and one accent
 * (taken from the wallpaper). Every widget opens with the same header (an accent icon and a
 * grey label) and shows its data in a shape that fits it: the sun crossing the sky for the day,
 * a dot per day for the month, and gauges for the system. Those that are one drawing from edge
 * to edge are at the end ([board]).
 *
 * The ids of Battery, Storage and Memory still carry their first designs' names, so widgets already on
 * the home screen keep their design.
 *
 * Every design has its own layout per size: MINI (2x1), STRIP (4x1), SQUARE (2x2, the `root`)
 * and WIDE (4x2). The launcher lets a widget grow to 4x2 and no further (widget_frosted_info.xml),
 * so there is nothing taller. Each is drawn at its [SizeClass] reference size and scales with
 * the real cell size, so it fits 4x6, 5x6 and other grids.
 */
object Presets {
    const val DEFAULT_ID = "battery_zones"

    // ---------------------------------------------------------------- helpers

    private fun label(text: String, size: Float = 11f) = Text(text, size = size, color = "@fg2", font = FontStyle.MEDIUM)

    /** The line every widget starts with: an accent icon, a grey label and maybe a grey note on the right. */
    private fun header(icon: String, text: String, size: Float = 11f, trailing: String? = null) = Row(
        spacing = size * 0.45f,
        children = listOfNotNull(
            Icon(icon, size = size * 1.25f, color = "@accent"),
            label(text, size),
            trailing?.let { Spacer(weight = 1f) },
            trailing?.let { Text(it, size = size, color = "@fg2", font = FontStyle.MEDIUM) },
        ),
    )

    /** "icon  name ........ value", for spec lists. */
    private fun spec(icon: String, name: String, value: String, size: Float = 12.5f) = Row(
        spacing = 10f,
        children = listOf(
            Icon(icon, size = size * 1.2f, color = "@fg2"),
            Text(name, size = size, color = "@fg2", weight = 1f),
            Text(value, size = size, bold = true),
        ),
    )

    /** Big number with a small unit after it, sharing the bottom line. */
    private fun figure(value: String, unit: String, size: Float, unitSize: Float = size * 0.34f) = Row(
        spacing = 3f,
        align = VAlign.BOTTOM,
        children = listOf(
            Text(value, size = size, bold = true, letterSpacing = -0.03f),
            Column(
                valign = VAlign.BOTTOM,
                children = listOf(
                    Text(unit, size = unitSize, bold = true),
                    Spacer(size = size * 0.1f),
                ),
            ),
        ),
    )

    /** "Label ........ value" line. */
    private fun detail(name: String, value: String) = Row(
        children = listOf(
            Text(name, size = 12f, color = "@fg2", weight = 1f),
            Text(value, size = 12f, bold = true),
        ),
    )

    /** A small stat: value over its name. */
    private fun stat(name: String, value: String) = Column(
        weight = 1f, spacing = 1f,
        children = listOf(
            Text(value, size = 14f, bold = true),
            Text(name, size = 10.5f, color = "@fg2"),
        ),
    )

    private fun sized(size: SizeClass, root: Element, padding: Float? = null) = SizedLayout(size, root, padding)

    // ---------------------------------------------------------------- battery

    private const val LEVEL = "{battery.level}"
    private const val CHARGING = "{battery.charging}"

    private fun cell(height: Float, width: Float? = null, weight: Float? = null) =
        Graphic(GraphicKind.BATTERY, LEVEL, flag = CHARGING, height = height, width = width, weight = weight)

    /**
     * The day's battery as a row of bars: one bar a stretch the phone spent in one state, its
     * width the time that stretch took and its brightness how hard the battery was working
     * over it. The stretches spent on the charger are the same bars drawn hollow.
     *
     * Every size draws this same thing, so the widget does not change its mind about what it
     * is when you resize it. The one-row sizes have room for the level and the bars and
     * nothing else, and there the drawing drops its caption and its hour axis rather than
     * shrink them past reading -- see `drawDrainRibbon`.
     *
     * Nothing above 4x2 is offered. That is as large as the launcher will let any widget here
     * be resized, so a taller tile is a size you could pick in the app and never place.
     */
    private val batteryRibbon = Graphic(
        GraphicKind.DRAIN_RIBBON,
        value = "{battery.timeline}",
        flag = "{battery.unplug_epoch}",
        // The big figure is the level, the same number every other widget and the status bar
        // show. It used to be the amount spent, which read as a wrong battery percentage --
        // what was spent is the second caption line, where it cannot be mistaken for the level.
        center = "$LEVEL%",
        // What the tile is for: how long it has left, and where the day went. The level alone
        // is already in the status bar, so the widget has to earn its space with the two
        // figures the status bar does not carry.
        centerSub = "{battery.left}|{battery.screen_on}",
        // What is connected to the phone; it joins the drawing while it is.
        labels = "{battery.board}",
        height = 200f,
    )

    val battery = WidgetDesign(
        id = "battery_zones",
        name = phrase("Battery"),
        description = phrase("Your battery over the last day. Earbuds and a watch join in while they are connected."),
        root = batteryRibbon,
        layouts = listOf(
            sized(SizeClass.MINI, padding = 10f, root = batteryRibbon),
            sized(SizeClass.STRIP, padding = 11f, root = batteryRibbon),
            sized(SizeClass.SQUARE, padding = 13f, root = batteryRibbon),
            sized(SizeClass.WIDE, padding = 14f, root = batteryRibbon),
        ),
    )

    /** The two designs with buttons on them. */
    const val TOGGLES_ID = "toggles"
    const val MUSIC_ID = "music"
    const val WEATHER_CLOCK_TWO_ID = "weather_clock_two"

    // ---------------------------------------------------------------- today (sky dial)

    private fun skyDial(size: SizeClass, flag: String) = sized(
        size, padding = 0f,
        root = Column(
            spacing = 0f,
            children = listOf(Graphic(GraphicKind.SKY_DIAL, "{sky.pos}", total = "1", flag = flag, weight = 1f)),
        ),
    )

    val today = WidgetDesign(
        id = "day_arc",
        name = phrase("Today"),
        description = phrase("The day as a dial. The sun or moon crosses it, over the weather, humidity and air quality."),
        padding = 0f,
        root = Column(
            spacing = 0f,
            children = listOf(Graphic(GraphicKind.SKY_DIAL, "{sky.pos}", total = "1", flag = "square", weight = 1f)),
        ),
        layouts = listOf(
            skyDial(SizeClass.SQUARE, "square"),
            skyDial(SizeClass.WIDE, "wide"),
            skyDial(SizeClass.STRIP, "strip"),
            skyDial(SizeClass.MINI, "mini"),
        ),
    )

    // ---------------------------------------------------------------- system

    /** [rim] is the whole of it cut to fit a quarter of a 2x2's rim. */
    private class Meter(val icon: String, val name: String, val value: String, val detail: String, val rim: String)

    private val meters = listOf(
        Meter("{system.load_icon}", "{system.load_name}", "{system.load}", "{battery.temp_short} \u00b7 {thermal.status}", "{system.load_name} {system.load}% \u00b7 {battery.temp_short}"),
        Meter("memory", phrase("RAM"), "{ram.used_pct}", phrase("{ram.used} of {ram.total}"), phrase("RAM {ram.used_pct}% · {ram.used}")),
        Meter("storage", phrase("Storage"), "{storage.used_pct}", phrase("{storage.used} of {storage.total}"), phrase("Storage {storage.used_pct}% · {storage.used}")),
        Meter("battery", phrase("Battery"), "{battery.level}", "{battery.left}", phrase("Battery {battery.level}% · {battery.left_short}")),
    )

    /** The readings the dial shows, in the order its wedges run from twelve o\'clock. */
    private val dialValues = meters.joinToString(",") { it.value }

    /** The rim of the 2x2: each quarter says what it is, how full, and what it is out of. */
    private val dialRim = meters.joinToString("|") { it.rim }

    /**
     * Each reading takes a quarter of the face and says its value by how far out it reaches.
     * [labels] names the wedges around the rim; left out, the rim stays bare for the sizes that
     * print the names beside the dial instead. A small dial drops the word under the figure,
     * which would be too small to read.
     */
    private fun dial(labels: String = "", small: Boolean = false) = Graphic(
        GraphicKind.DIAL, dialValues,
        labels = labels,
        center = "{system.load}%", centerSub = if (small) "" else "{system.load_name}",
    )

    /** One reading in the list beside the dial, its icon carrying that wedge\'s own colour. */
    private fun dialRow(i: Int, m: Meter, detail: Boolean) = Column(
        spacing = 1f,
        children = listOfNotNull(
            Row(
                spacing = 7f,
                children = listOf(
                    Icon(m.icon, size = 12f, color = "@wedge$i"),
                    label(m.name, 11f),
                    Spacer(weight = 1f),
                    Text("${m.value}%", size = 13f, bold = true),
                ),
            ),
            if (detail) Text(m.detail, size = 9.5f, color = "@fg2", maxLines = 1) else null,
        ),
    )

    /** One reading in the short sizes: name over the figure, and on a 4x1 what it is out of, all centred on one line. */
    private fun dialCell(i: Int, m: Meter, value: Float, detail: Boolean, name: Float = 9.5f) = Column(
        weight = 1f, spacing = if (detail) 2f else 0f, align = HAlign.CENTER,
        children = listOfNotNull(
            Row(
                spacing = name * 0.4f,
                // A row has no centring of its own; equal give on both sides does it.
                children = listOf(
                    Spacer(weight = 1f),
                    Icon(m.icon, size = name + 0.5f, color = "@wedge$i"),
                    label(m.name, name),
                    Spacer(weight = 1f),
                ),
            ),
            Text("${m.value}%", size = value, bold = true, letterSpacing = -0.03f, align = HAlign.CENTER),
            if (detail) Text(m.detail, size = 8.5f, color = "@fg2", maxLines = 1, align = HAlign.CENTER) else null,
        ),
    )

    val system = WidgetDesign(
        id = "system_stats",
        name = phrase("System"),
        description = phrase("Four readings on one dial. Heat or processor, memory, storage and battery."),
        root = Column(align = HAlign.CENTER, valign = VAlign.CENTER, children = listOf(dial(dialRim))),
        layouts = listOf(
            // Every size wears the same dial. The short ones make it small and set the four
            // readings beside it, in the colours of their quarters.
            sized(
                SizeClass.MINI, padding = 9f,
                root = Row(
                    spacing = 8f,
                    children = listOf(
                        dial(small = true).copy(width = 54f, height = 54f),
                        Column(
                            weight = 1f, spacing = 4f, valign = VAlign.CENTER,
                            children = listOf(
                                Row(spacing = 5f, children = listOf(dialCell(0, meters[0], 11.5f, false, 8f), dialCell(1, meters[1], 11.5f, false, 8f))),
                                Row(spacing = 5f, children = listOf(dialCell(2, meters[2], 11.5f, false, 8f), dialCell(3, meters[3], 11.5f, false, 8f))),
                            ),
                        ),
                    ),
                ),
            ),
            sized(
                SizeClass.STRIP, padding = 10f,
                root = Row(
                    spacing = 12f,
                    children = listOf(
                        dial(small = true).copy(width = 56f, height = 56f),
                        Row(
                            weight = 1f, spacing = 8f, align = VAlign.CENTER,
                            children = meters.mapIndexed { i, m -> dialCell(i, m, 15f, true) },
                        ),
                    ),
                ),
            ),
            sized(SizeClass.SQUARE, padding = 8f, root = Column(align = HAlign.CENTER, valign = VAlign.CENTER, children = listOf(dial(dialRim)))),
            // The largest size: too short to turn a full dial, so the list beside it names the
            // four, each with what it is out of under it.
            sized(
                SizeClass.WIDE, padding = 12f,
                root = Row(
                    spacing = 14f,
                    children = listOf(
                        dial().copy(width = 126f),
                        Column(
                            weight = 1f, spacing = 5f, valign = VAlign.CENTER,
                            children = meters.mapIndexed { i, m -> dialRow(i, m, detail = true) },
                        ),
                    ),
                ),
            ),
        ),
    )

    // ---------------------------------------------------------------- moon

    private const val PHASE = "{moon.phase}"

    private fun moonAt(phase: String, size: Float) = Graphic(GraphicKind.MOON, phase, "1000", width = size, height = size)

    /** A small moon for an upcoming full or new moon, with its day under it. */
    private fun moonEvent(n: Int) = Column(
        spacing = 4f, align = HAlign.CENTER, valign = VAlign.CENTER,
        children = listOf(
            moonAt("{moon.ev${n}_phase}", 26f),
            Text("{moon.ev${n}_short}", size = 10.5f, color = "@fg2", align = HAlign.CENTER),
        ),
    )

    /** The moon's real phase, worked out on the phone; see MoonCalc. */
    val moon = WidgetDesign(
        id = "moon_phase",
        name = phrase("Moon phase"),
        description = phrase("Tonight's moon at its real phase. With the next full or new moon, and a day ruler."),
        solid = "#FF1C1C20",
        root = Column(
            spacing = 0f, align = HAlign.CENTER,
            children = listOf(
                Row(
                    spacing = 6f,
                    children = listOf(
                        Text(phrase("Moon phase"), size = 12f, font = FontStyle.MEDIUM),
                        Spacer(weight = 1f),
                        Text("{moon.lit}", size = 12f, color = "@fg2"),
                    ),
                ),
                Spacer(size = 6f),
                Graphic(GraphicKind.MOON_STAGE, PHASE, "1000", flag = "{moon.phase_prev},{moon.phase_next}", weight = 1f),
                Spacer(size = 8f),
                Text("{moon.name}", size = 14f, bold = true, align = HAlign.CENTER),
                Spacer(size = 2f),
                Text("{moon.next} · {moon.next_short}", size = 11f, color = "@fg2", align = HAlign.CENTER),
            ),
        ),
        layouts = listOf(
            sized(
                SizeClass.MINI, padding = 12f,
                root = Row(
                    spacing = 10f,
                    children = listOf(
                        moonAt(PHASE, 52f),
                        Column(
                            weight = 1f, spacing = 2f, valign = VAlign.CENTER,
                            children = listOf(
                                Text("{moon.name}", size = 14f, bold = true, maxLines = 2),
                                Text(phrase("{moon.lit} lit"), size = 11f, color = "@fg2"),
                            ),
                        ),
                    ),
                ),
            ),
            sized(
                SizeClass.STRIP, padding = 12f,
                root = Row(
                    spacing = 12f,
                    children = listOf(
                        moonAt(PHASE, 56f),
                        Column(
                            weight = 1f, spacing = 2f, valign = VAlign.CENTER,
                            children = listOf(
                                Text("{moon.name}", size = 15f, bold = true),
                                Text(phrase("{moon.lit} lit · {moon.age}"), size = 11f, color = "@fg2"),
                            ),
                        ),
                        moonEvent(1),
                        moonEvent(2),
                    ),
                ),
            ),
            sized(
                SizeClass.WIDE, padding = 16f,
                root = Column(
                    spacing = 0f,
                    children = listOf(
                        Row(
                            spacing = 14f, weight = 1f,
                            children = listOf(
                                moonAt(PHASE, 96f),
                                Column(
                                    weight = 1f, spacing = 3f, valign = VAlign.CENTER,
                                    children = listOf(
                                        Text(phrase("Moon phase"), size = 11f, color = "@fg2", font = FontStyle.MEDIUM),
                                        Text("{moon.name}", size = 18f, bold = true, maxLines = 2),
                                        Text(phrase("{moon.lit} lit · {moon.next} {moon.next_short}"), size = 11.5f, color = "@fg2", maxLines = 2),
                                    ),
                                ),
                            ),
                        ),
                        Spacer(size = 8f),
                        Graphic(GraphicKind.DAY_RULER, "{date.day}", height = 34f),
                    ),
                ),
            ),
        ),
    )

    // ------------------------------------------------------------------- cores

    private const val PCT = "{cpu.avg}%"
    private const val CLOCK = "{cpu.clock}"
    private const val HIST = "{cpu.hist_avg}"
    private const val BUSIEST = "{cpu.hist_busiest}"

    /**
     * The chip's own line, with the busiest core's as the envelope behind it. It runs out to the
     * widget's edges rather than stopping at the padding, and on the sizes with nothing printed
     * under it ([toBottom]) down to the bottom edge too.
     */
    private fun load(height: Float, envelope: Boolean = true, toBottom: Boolean = false) = Graphic(
        GraphicKind.LINE_CHART, HIST,
        flag = if (envelope) BUSIEST else "",
        height = height, bleed = true, bleedBottom = toBottom,
    )

    /** "32%" in the accent, then the clock or a note beside it. */
    private fun reading(size: Float, after: String, afterSize: Float) = Row(
        spacing = size * 0.3f,
        align = VAlign.BOTTOM,
        children = listOf(
            Text(PCT, size = size, bold = true, color = "@accent"),
            Text(after, size = afterSize, color = "@fg2", font = FontStyle.MEDIUM),
        ),
    )

    val cores = WidgetDesign(
        id = "cpu_cores",
        name = phrase("Cores"),
        description = phrase("How hard every core is working. A live line of the last few minutes."),
        solid = "#FF262624",
        solidLight = "#FFFFFFFF",
        // The blue and the tracks are the brand's, named here only because this design wants
        // its own text tones; the accent would be this colour without saying so.
        palette = Palette(fg = "#FFF5F4ED", fg2 = "#A6A9A8A3", accent = Brand.BLUE, track = Brand.TRACK),
        lightPalette = Palette(
            fg = "#FF141413", fg2 = "#A65E5D59", accent = Brand.BLUE_LIGHT, track = Brand.TRACK_LIGHT,
        ),
        root = Column(
            spacing = 0f,
            children = listOf(
                header("cpu", phrase("Processor")),
                Spacer(size = 3f),
                reading(28f, phrase("of {cpu.core_count} cores"), 11f),
                Spacer(weight = 1f),
                load(46f),
                Spacer(size = 7f),
                Text(phrase("$CLOCK · up to {cpu.clock_top}"), size = 10f, color = "@fg2"),
            ),
        ),
        layouts = listOf(
            sized(
                SizeClass.MINI, padding = 12f,
                root = Column(
                    spacing = 0f, valign = VAlign.CENTER,
                    children = listOf(
                        Row(
                            spacing = 5f,
                            align = VAlign.BOTTOM,
                            children = listOf(
                                Text(PCT, size = 18f, bold = true, color = "@accent"),
                                Text(CLOCK, size = 18f, bold = true),
                            ),
                        ),
                        Spacer(size = 7f),
                        load(18f, envelope = false, toBottom = true),
                    ),
                ),
            ),
            sized(
                SizeClass.STRIP, padding = 12f,
                root = Column(
                    spacing = 0f, valign = VAlign.CENTER,
                    children = listOf(
                        Row(
                            spacing = 6f,
                            align = VAlign.BOTTOM,
                            children = listOf(
                                Text(PCT, size = 19f, bold = true, color = "@accent"),
                                Text(CLOCK, size = 19f, bold = true),
                                Spacer(weight = 1f),
                                Text(phrase("{cpu.core_count} cores"), size = 11f, color = "@fg2", font = FontStyle.MEDIUM),
                            ),
                        ),
                        Spacer(size = 7f),
                        load(28f, toBottom = true),
                    ),
                ),
            ),
            sized(
                SizeClass.WIDE,
                root = Column(
                    spacing = 0f,
                    children = listOf(
                        header("cpu", phrase("Processor"), trailing = phrase("{cpu.core_count} cores")),
                        Spacer(size = 4f),
                        reading(25f, phrase("of {cpu.core_count} cores · $CLOCK"), 11f),
                        Spacer(weight = 1f),
                        load(50f),
                        Spacer(size = 8f),
                        Text(
                            phrase("The line is all {cpu.core_count} cores; behind it is the busiest one."),
                            size = 11f, color = "@fg2",
                        ),
                    ),
                ),
            ),
        ),
    )

    // ---------------------------------------------------------------- the drawn boards

    /** A design that is one drawing from edge to edge, told only whether it has one row or two. */
    private fun board(id: String, name: String, kind: GraphicKind, value: String, description: String): WidgetDesign {
        fun drawing(flag: String) = Column(
            spacing = 0f, children = listOf(Graphic(kind, value, total = "1", flag = flag, weight = 1f)),
        )
        return WidgetDesign(
            id = id, name = name, description = description, padding = 0f, root = drawing(""),
            layouts = listOf(
                sized(SizeClass.SQUARE, padding = 0f, root = drawing("")),
                sized(SizeClass.WIDE, padding = 0f, root = drawing("")),
                sized(SizeClass.STRIP, padding = 0f, root = drawing("row")),
                sized(SizeClass.MINI, padding = 0f, root = drawing("row")),
            ),
        )
    }

    private fun month(id: String, kind: GraphicKind) = board(
        id, phrase("Month"), kind, "{month.data}",
        phrase("The month and your events. In two styles: a calendar page, or the date on a flip calendar. Tap it to open the calendar."),
    )

    /** The first still has the id of the widget's first design, so that those on a Home screen stay. */
    val monthStyles: List<Pair<String, WidgetDesign>> = listOf(
        phrase("Calendar page") to month("month_dots", GraphicKind.MONTH),
        phrase("Flip calendar") to month("month_flip", GraphicKind.MONTH_FLIP),
    )
    val month = monthStyles[0].second

    private val hours = board(
        "hours", phrase("Rain and hours"), GraphicKind.HOURS, "{hours.data}",
        phrase("The next twelve hours. The line is the temperature, and each bar the chance of rain."),
    )
    private val countdown = board(
        "countdown", phrase("Countdown"), GraphicKind.COUNTDOWN, "{countdown.data}",
        phrase("The days to a date you choose. Each lit tick is one day, and one goes out every night."),
    )
    private val nextUp = board(
        "next_up", phrase("Next up"), GraphicKind.NEXT_UP, "{nextup.data}",
        phrase("Your next event, and how long you have. The gaps in the day are your free time."),
    )
    private val usage = board(
        "data_usage", phrase("Data usage"), GraphicKind.DATA_USAGE, "{usage.data}",
        phrase("Mobile data used this month. If the dots cross the dashed line, you will run out."),
    )
    private fun speed(id: String, kind: GraphicKind) = board(
        id, phrase("Network speed"), kind, "{speed.data}",
        phrase("What your connection is doing now, and over the last minute. In six styles: waves, a head-up display, a terminal, bars, your phone and the world, or trails of light."),
    )

    /** The first still has the id of the widget's first design, so that those on a Home screen stay. */
    val speedStyles: List<Pair<String, WidgetDesign>> = listOf(
        phrase("Waves") to speed("net_speed", GraphicKind.NET_SPEED),
        phrase("Head-up display") to speed("speed_hud", GraphicKind.SPEED_HUD),
        phrase("Terminal") to speed("speed_terminal", GraphicKind.SPEED_TERMINAL),
        phrase("LCD bars") to speed("speed_lcd", GraphicKind.SPEED_LCD),
        phrase("Phone and world") to speed("speed_world", GraphicKind.SPEED_WORLD),
        phrase("Streaks") to speed("speed_streaks", GraphicKind.SPEED_STREAKS),
    )
    private val worldClock = board(
        "world_clock", phrase("World clock"), GraphicKind.WORLD_CLOCK, "{clock.data}",
        phrase("The time in your cities. Each has its own sky, with the sun or moon where it is now."),
    )
    private val toggles = board(
        TOGGLES_ID, phrase("Toggles"), GraphicKind.TOGGLES, "{toggles.data}",
        phrase("Wi-Fi, Bluetooth, sound and flashlight. Tap a circle to switch it on or off. The 4×2 also has sliders for media and ringtone volume."),
    )

    const val PHONE_ID = "phone_info"

    val phone = board(
        PHONE_ID, phrase("Phone"), GraphicKind.PHONE, "{phone.data}",
        phrase("Your own phone, with its real picture from its maker's site. Beside it are its memory, storage, screen and system."),
    )

    val music = board(
        MUSIC_ID, phrase("Music"), GraphicKind.MUSIC, "{music.data}",
        phrase("What is playing, lit in the colour of its cover. Pause, skip and go back at one tap."),
    )

    /**
     * The other styles of the Battery widget, each a design of its own underneath, so that placing,
     * saving and drawing one work as for any other. Only the choice of style shows them: they are
     * not widgets beside Battery, so they are not in [all].
     */
    private fun batteryStyle(id: String, kind: GraphicKind) =
        board(id, battery.name, kind, "{battery.board}", battery.description)

    /** The Battery widget's styles and their names, in the order they are offered. The first is the usual one. */
    val batteryStyles: List<Pair<String, WidgetDesign>> = listOf(
        phrase("Ribbon") to battery,
        phrase("Skyline") to batteryStyle("battery_skyline", GraphicKind.BATTERY_SKYLINE),
        phrase("Day ring") to batteryStyle("battery_ring", GraphicKind.BATTERY_RING),
        phrase("Bands") to batteryStyle("battery_bands", GraphicKind.BATTERY_BANDS),
        phrase("Until") to batteryStyle("battery_until", GraphicKind.BATTERY_UNTIL),
        phrase("Figures") to batteryStyle("battery_figures", GraphicKind.BATTERY_FIGURES),
    )

    private val cityClock = board(
        "city_clock", phrase("City clock"), GraphicKind.CITY_CLOCK, "{clocks.data}",
        phrase("A dial for each of your cities, its second hand moving. The 4×2 has four, dark where it is night."),
    )

    private val CLOCK_ABOUT = phrase("A clock with moving hands. In five styles: the weather, plain marks, Roman numbers, big digits or your next alarm.")
    private val WEATHER_CLOCK_ABOUT = phrase("The time in tall digits behind moving hands, with the date and the weather. In three styles.")

    private fun clock(id: String, kind: GraphicKind) = board(id, phrase("Clock"), kind, "{clocks.data}", CLOCK_ABOUT)
    private fun weatherClock(id: String, kind: GraphicKind) = board(id, phrase("Weather clock"), kind, "{clocks.data}", WEATHER_CLOCK_ABOUT)

    val clockStyles: List<Pair<String, WidgetDesign>> = listOf(
        // Drawn as the Weather clock: ColorOS's own clock with the weather is that one now.
        phrase("Weather") to clock("clock_weather", GraphicKind.WEATHER_CLOCK),
        phrase("Marks") to clock("clock_marks", GraphicKind.CLOCK_MARKS),
        phrase("Roman") to clock("clock_roman", GraphicKind.CLOCK_ROMAN),
        phrase("Digits") to clock("clock_digits", GraphicKind.CLOCK_DIGITS),
        phrase("Alarm") to clock("clock_alarm", GraphicKind.CLOCK_ALARM),
    )
    val weatherClockStyles: List<Pair<String, WidgetDesign>> = listOf(
        phrase("Plain") to weatherClock("weather_clock", GraphicKind.WEATHER_CLOCK),
        phrase("Two cities") to weatherClock(WEATHER_CLOCK_TWO_ID, GraphicKind.WEATHER_CLOCK_TWO),
        phrase("Sky") to weatherClock("weather_clock_sky", GraphicKind.WEATHER_CLOCK_SKY),
    )

    private fun storage(id: String, kind: GraphicKind) = board(
        id, phrase("Storage"), kind, "{storage.data}",
        phrase("What fills your phone, and how much is free. In three styles: a bar with a marker, icons hanging from fine lines, or a scale in GB."),
    )

    /** The first still has the id of the widget's first design, so that those on a Home screen stay. */
    val storageStyles: List<Pair<String, WidgetDesign>> = listOf(
        phrase("Marker") to storage("storage_ruler", GraphicKind.STORAGE_MARKER),
        phrase("Hanging icons") to storage("storage_hanging", GraphicKind.STORAGE_HANGING),
        phrase("Scale") to storage("storage_scale", GraphicKind.STORAGE_SCALE),
    )

    private fun memory(id: String, kind: GraphicKind) = board(
        id, phrase("Memory"), kind, "{memory.data}",
        phrase("How busy memory is, and how much is free. In three styles: a map of its blocks, a chip with its lines, or sticks in their slots."),
    )

    /** The first still has the id of the widget's first design, so that those on a Home screen stay. */
    val memoryStyles: List<Pair<String, WidgetDesign>> = listOf(
        phrase("Memory map") to memory("memory_ticks", GraphicKind.MEMORY_MAP),
        phrase("Circuit") to memory("memory_circuit", GraphicKind.MEMORY_CIRCUIT),
        phrase("Slots") to memory("memory_slots", GraphicKind.MEMORY_SLOTS),
    )

    private fun steps(id: String, kind: GraphicKind) = board(
        id, phrase("Steps"), kind, "{steps.data}",
        phrase("Today's steps and how far your goal is. In three styles: a walk with your last hours, the week in columns, or the week as stairs."),
    )

    /** The first still has the id of the widget's first design, so that those on a Home screen stay. */
    val stepsStyles: List<Pair<String, WidgetDesign>> = listOf(
        phrase("Walk") to steps("steps", GraphicKind.STEPS_WALK),
        phrase("Columns") to steps("steps_columns", GraphicKind.STEPS_COLUMNS),
        phrase("Stairs") to steps("steps_stairs", GraphicKind.STEPS_STAIRS),
    )

    /** The widgets that come in styles, each with the names of its own. The first is the usual one, and the one in [all]. */
    val styled: List<List<Pair<String, WidgetDesign>>> = listOf(batteryStyles, monthStyles, storageStyles, memoryStyles, stepsStyles, speedStyles, clockStyles, weatherClockStyles)

    /** The styles of the widget that [id] is one of, or null for one that has none. */
    fun stylesOf(id: String) = styled.firstOrNull { s -> s.any { it.second.id == id } }

    /** Every design there is, styles too, or null for an [id] that is none of them. */
    fun find(id: String?): WidgetDesign? =
        all.firstOrNull { it.id == id } ?: styled.flatten().firstOrNull { it.second.id == id }?.second

    val all: List<WidgetDesign> = listOf(
        battery, today, music, month, storageStyles[0].second, memoryStyles[0].second, phone, system, cores, moon,
        hours, countdown, nextUp, usage, speedStyles[0].second, worldClock, stepsStyles[0].second, toggles,
        clockStyles[0].second, weatherClockStyles[0].second, cityClock,
    )
}
