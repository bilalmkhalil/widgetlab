package com.widgetlab.app.engine.model

import com.widgetlab.app.engine.model.Element.Bar
import com.widgetlab.app.engine.model.Element.Column
import com.widgetlab.app.engine.model.Element.Graphic
import com.widgetlab.app.engine.model.Element.Icon
import com.widgetlab.app.engine.model.Element.Pill
import com.widgetlab.app.engine.model.Element.Ring
import com.widgetlab.app.engine.model.Element.Row
import com.widgetlab.app.engine.model.Element.Spacer
import com.widgetlab.app.engine.model.Element.Text

/**
 * The WidgetLab widgets, in the style of the "Dark Mode" set in the Community X Figma file
 * (by Divan, node 1972:2): dark tiles, white bold type, grey secondary text and one accent
 * (taken from the wallpaper). Every widget opens with the same header (an accent icon and a
 * grey label) and shows its data in a shape that fits it: a battery cell for the battery, a
 * capacity bar for storage, the sun crossing the sky for the day, a dot per day for the month,
 * ticks for memory, and icons, cards and gauges for the phone and system widgets.
 *
 * The ids of Battery and Storage still carry their first designs' names, so widgets already on
 * the home screen keep their design.
 *
 * Every design has its own layout per size: MINI (2x1), STRIP (4x1), SQUARE (2x2, the `root`),
 * WIDE (4x2) and LARGE (4x4). Each is drawn at its [SizeClass] reference size and scales with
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

    /** A small card: accent icon, value, and its name under it. */
    private fun statCard(icon: String, name: String, value: String, size: Float = 15f) = Column(
        weight = 1f, spacing = 2f, background = "@card", padding = 10f, radius = 14f,
        children = listOf(
            Icon(icon, size = size, color = "@accent"),
            Spacer(size = 4f),
            Text(value, size = size, bold = true),
            Text(name, size = 10.5f, color = "@fg2"),
        ),
    )

    /** "icon  text" on one line, for facts. Give it a [weight] when it sits in a row. */
    private fun fact(icon: String, text: String, size: Float = 11f, weight: Float? = null) = Row(
        spacing = size * 0.55f, weight = weight,
        children = listOf(
            Icon(icon, size = size * 1.2f, color = "@fg2"),
            Text(text, size = size, weight = 1f),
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

    /** Two lines: a quiet first line and a strong second one (like "Golden hour / in 38 min"). */
    private fun headline(first: String, second: String, size: Float, firstStrong: Boolean = false) = Column(
        spacing = 0f,
        children = listOf(
            Text(
                first, size = size,
                color = if (firstStrong) "@fg" else "@fg2",
                bold = firstStrong, font = if (firstStrong) FontStyle.DEFAULT else FontStyle.MEDIUM,
            ),
            Text(second, size = size, bold = true, color = "@accent"),
        ),
    )

    /** One line, two colours: "Sunday 10h 45m left". */
    private fun inline(first: String, second: String, size: Float, firstStrong: Boolean = false) = Row(
        spacing = size * 0.3f,
        align = VAlign.BOTTOM,
        children = listOf(
            Text(first, size = size, color = if (firstStrong) "@fg" else "@fg2", bold = firstStrong,
                font = if (firstStrong) FontStyle.DEFAULT else FontStyle.MEDIUM),
            Text(second, size = size, bold = true, color = "@accent"),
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

    val battery = WidgetDesign(
        id = "battery_zones",
        name = "Battery",
        description = "Charge level in a battery cell, with charging time and temperature",
        root = Column(
            spacing = 0f,
            children = listOf(
                header("battery", "Battery", trailing = "{battery.temp_short}"),
                Spacer(weight = 1f),
                figure(LEVEL, "%", 40f),
                Text("{battery.time}", size = 11f, color = "@fg2", font = FontStyle.MEDIUM),
                Spacer(size = 10f),
                cell(height = 26f),
            ),
        ),
        layouts = listOf(
            sized(
                SizeClass.MINI, padding = 12f,
                root = Row(
                    spacing = 12f,
                    children = listOf(
                        Column(
                            spacing = 2f, weight = 1f, valign = VAlign.CENTER,
                            children = listOf(header("battery", "Battery"), figure(LEVEL, "%", 28f)),
                        ),
                        cell(height = 50f, width = 26f),
                    ),
                ),
            ),
            sized(
                SizeClass.STRIP, padding = 12f,
                root = Row(
                    spacing = 16f,
                    children = listOf(
                        Column(
                            spacing = 2f, valign = VAlign.CENTER,
                            children = listOf(header("battery", "Battery"), figure(LEVEL, "%", 28f)),
                        ),
                        cell(height = 30f, weight = 1f),
                        Column(
                            spacing = 1f, valign = VAlign.CENTER, align = HAlign.END,
                            children = listOf(
                                Text("{battery.temp_short}", size = 15f, bold = true),
                                Text("{battery.time}", size = 10.5f, color = "@fg2"),
                            ),
                        ),
                    ),
                ),
            ),
            sized(
                SizeClass.WIDE,
                root = Column(
                    spacing = 0f,
                    children = listOf(
                        header("battery", "Battery", trailing = "{battery.health} health"),
                        Spacer(weight = 1f),
                        Row(
                            spacing = 12f, align = VAlign.BOTTOM,
                            children = listOf(
                                figure(LEVEL, "%", 50f),
                                Spacer(weight = 1f),
                                Column(
                                    spacing = 1f, align = HAlign.END, valign = VAlign.BOTTOM,
                                    children = listOf(
                                        Text("{battery.time}", size = 13f, bold = true),
                                        Text("{battery.temp} · {battery.voltage}", size = 11f, color = "@fg2"),
                                        Spacer(size = 6f),
                                    ),
                                ),
                            ),
                        ),
                        Spacer(size = 10f),
                        cell(height = 30f),
                    ),
                ),
            ),
            sized(
                SizeClass.LARGE, padding = 18f,
                root = Column(
                    spacing = 0f,
                    children = listOf(
                        // No trailing status here: the line under the figure already says it, and
                        // off the charger both read the same words ("On battery").
                        header("battery", "Battery", 12f),
                        Spacer(size = 10f),
                        figure(LEVEL, "%", 72f),
                        Text("{battery.time}", size = 14f, color = "@fg2", font = FontStyle.MEDIUM),
                        Spacer(size = 14f),
                        cell(height = 54f),
                        Spacer(weight = 1f),
                        Row(
                            spacing = 10f,
                            children = listOf(
                                statCard("thermo", "Temperature", "{battery.temp}"),
                                statCard("bolt", "Voltage", "{battery.voltage}"),
                                statCard("heart", "Health", "{battery.health}"),
                            ),
                        ),
                    ),
                ),
            ),
        ),
    )

    // ---------------------------------------------------------------- today (sunset tile)

    private const val DAY = "{progress.day}"
    private const val FOOT = "{progress.day}% of the day gone"

    val today = WidgetDesign(
        id = "day_arc",
        name = "Today",
        description = "How far through the day you are, as the sun crossing the sky",
        root = Column(
            spacing = 0f,
            children = listOf(
                header("sun", "Today"),
                Spacer(size = 2f),
                headline("{date.weekday}", "{progress.day_left} left", 19f),
                Graphic(GraphicKind.SUN_ARC, DAY, weight = 1f),
                Text(FOOT, size = 10.5f, font = FontStyle.MEDIUM),
            ),
        ),
        layouts = listOf(
            sized(
                SizeClass.MINI, padding = 12f,
                root = Row(
                    spacing = 8f,
                    children = listOf(
                        Column(
                            spacing = 0f, weight = 1f, valign = VAlign.CENTER,
                            children = listOf(
                                label("{date.weekday}"),
                                Text("{progress.day_left}", size = 16f, bold = true, color = "@accent"),
                                Text("left today", size = 10.5f, color = "@fg2"),
                            ),
                        ),
                        Graphic(GraphicKind.SUN_ARC, DAY, width = 62f),
                    ),
                ),
            ),
            sized(
                SizeClass.STRIP, padding = 12f,
                root = Row(
                    spacing = 14f,
                    children = listOf(
                        Column(
                            spacing = 1f, valign = VAlign.CENTER, weight = 1.3f,
                            children = listOf(
                                header("sun", "Today · {date.month_short} {date.day}"),
                                inline("{date.weekday}", "{progress.day_left} left", 18f),
                            ),
                        ),
                        Graphic(GraphicKind.SUN_ARC, DAY, weight = 1f),
                    ),
                ),
            ),
            sized(
                SizeClass.WIDE,
                root = Row(
                    spacing = 16f,
                    children = listOf(
                        Column(
                            spacing = 0f, weight = 1f,
                            children = listOf(
                                header("sun", "Today"),
                                Spacer(size = 2f),
                                headline("{date.weekday}", "{progress.day_left} left", 24f),
                                Spacer(weight = 1f),
                                Text(FOOT, size = 11f, font = FontStyle.MEDIUM),
                            ),
                        ),
                        Graphic(GraphicKind.SUN_ARC, DAY, width = 150f),
                    ),
                ),
            ),
            sized(
                SizeClass.LARGE, padding = 18f,
                root = Column(
                    spacing = 0f,
                    children = listOf(
                        header("sun", "Today", 12f),
                        Spacer(size = 4f),
                        headline("{date.weekday}, {date.month_short} {date.day}", "{progress.day_left} left", 30f),
                        Graphic(GraphicKind.SUN_ARC, DAY, weight = 1f),
                        Spacer(size = 6f),
                        detail("Today", "$DAY% gone"),
                        Spacer(size = 4f),
                        detail("This week", "{progress.week}% gone"),
                        Spacer(size = 4f),
                        detail("This month", "{progress.month}% gone"),
                    ),
                ),
            ),
        ),
    )

    // ---------------------------------------------------------------- month (streak dots tile)

    private const val TODAY_N = "{date.day}"
    private const val DAYS_N = "{date.days_in_month}"

    val month = WidgetDesign(
        id = "month_dots",
        name = "Month",
        description = "Every day of the month as a dot: gone, today, still to come",
        root = Column(
            spacing = 0f,
            children = listOf(
                header("calendar", "{date.month} · day {date.day}"),
                Spacer(size = 2f),
                figure("{progress.month_days_left}", "days left", 36f, unitSize = 12f),
                Spacer(size = 8f),
                Graphic(GraphicKind.DOT_GRID, TODAY_N, total = DAYS_N, weight = 1f),
            ),
        ),
        layouts = listOf(
            sized(
                SizeClass.MINI, padding = 12f,
                root = Row(
                    spacing = 10f,
                    children = listOf(
                        Column(
                            spacing = 0f, weight = 1f, valign = VAlign.CENTER,
                            children = listOf(
                                header("calendar", "{date.month_short} {date.day}"),
                                figure("{progress.month_days_left}", "left", 28f, unitSize = 11f),
                            ),
                        ),
                        Graphic(GraphicKind.DOT_GRID, TODAY_N, total = DAYS_N, width = 66f),
                    ),
                ),
            ),
            sized(
                SizeClass.STRIP, padding = 12f,
                root = Row(
                    spacing = 14f,
                    children = listOf(
                        Column(
                            spacing = 0f, valign = VAlign.CENTER,
                            children = listOf(
                                header("calendar", "{date.month} · day {date.day}"),
                                figure("{progress.month_days_left}", "days left", 28f, unitSize = 11f),
                            ),
                        ),
                        Graphic(GraphicKind.DOT_GRID, TODAY_N, total = DAYS_N, columns = 16, weight = 1f),
                    ),
                ),
            ),
            sized(
                SizeClass.WIDE,
                root = Row(
                    spacing = 18f,
                    children = listOf(
                        Column(
                            spacing = 0f, weight = 1f,
                            children = listOf(
                                header("calendar", "{date.month}"),
                                Spacer(weight = 1f),
                                figure("{progress.month_days_left}", "days left", 48f, unitSize = 13f),
                                Text("Day {date.day} of {date.days_in_month}", size = 11f, color = "@fg2"),
                            ),
                        ),
                        Graphic(GraphicKind.DOT_GRID, TODAY_N, total = DAYS_N, width = 150f),
                    ),
                ),
            ),
            sized(
                SizeClass.LARGE, padding = 18f,
                root = Column(
                    spacing = 0f,
                    children = listOf(
                        header("calendar", "{date.month} {date.year}", 12f),
                        Spacer(size = 4f),
                        figure("{progress.month_days_left}", "days left", 60f, unitSize = 16f),
                        Text("Day {date.day} of {date.days_in_month} · week {date.week}", size = 12f, color = "@fg2"),
                        Spacer(size = 14f),
                        Graphic(GraphicKind.DOT_GRID, TODAY_N, total = DAYS_N, weight = 1f),
                        Spacer(size = 10f),
                        detail("Year", "{progress.year}% gone · {progress.year_days_left} days left"),
                    ),
                ),
            ),
        ),
    )

    // ---------------------------------------------------------------- storage

    private const val USED = "{storage.used_pct}"

    private fun free(size: Float, unitSize: Float) =
        figure("{storage.free_value}", "{storage.free_unit} free", size, unitSize)

    private fun capacity(height: Float) = Graphic(GraphicKind.SEGMENTS, USED, height = height)

    val storage = WidgetDesign(
        id = "storage_ruler",
        name = "Storage",
        description = "Free space, and how full the phone is on a capacity bar",
        root = Column(
            spacing = 0f,
            children = listOf(
                header("storage", "Storage", trailing = "$USED%"),
                Spacer(weight = 1f),
                free(34f, 12f),
                Text("of {storage.total}", size = 11f, color = "@fg2", font = FontStyle.MEDIUM),
                Spacer(size = 10f),
                capacity(12f),
                Spacer(size = 6f),
                Row(
                    children = listOf(
                        Text("{storage.used} used", size = 10.5f, color = "@fg2", weight = 1f),
                        Text("{storage.total}", size = 10.5f, color = "@fg2"),
                    ),
                ),
            ),
        ),
        layouts = listOf(
            sized(
                SizeClass.MINI, padding = 12f,
                root = Row(
                    spacing = 12f,
                    children = listOf(
                        Column(
                            spacing = 2f, weight = 1f, valign = VAlign.CENTER,
                            children = listOf(header("storage", "Storage"), free(24f, 9.5f)),
                        ),
                        Ring(USED, diameter = 40f, thickness = 4.5f, label = "$USED%", labelSize = 10.5f),
                    ),
                ),
            ),
            sized(
                SizeClass.STRIP, padding = 12f,
                root = Row(
                    spacing = 16f,
                    children = listOf(
                        Column(
                            spacing = 2f, valign = VAlign.CENTER,
                            children = listOf(header("storage", "Storage"), free(26f, 10.5f)),
                        ),
                        Column(
                            spacing = 6f, weight = 1f, valign = VAlign.CENTER,
                            children = listOf(
                                capacity(12f),
                                Row(
                                    children = listOf(
                                        Text("{storage.used} used", size = 10.5f, color = "@fg2", weight = 1f),
                                        Text("$USED% of {storage.total}", size = 10.5f, color = "@fg2"),
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            sized(
                SizeClass.WIDE,
                root = Column(
                    spacing = 0f,
                    children = listOf(
                        header("storage", "Storage", trailing = "$USED% used"),
                        Spacer(weight = 1f),
                        Row(
                            spacing = 12f, align = VAlign.BOTTOM,
                            children = listOf(
                                free(46f, 14f),
                                Spacer(weight = 1f),
                                Column(
                                    spacing = 1f, align = HAlign.END, valign = VAlign.BOTTOM,
                                    children = listOf(
                                        Text("{storage.used}", size = 13f, bold = true),
                                        Text("used of {storage.total}", size = 11f, color = "@fg2"),
                                        Spacer(size = 6f),
                                    ),
                                ),
                            ),
                        ),
                        Spacer(size = 10f),
                        capacity(14f),
                    ),
                ),
            ),
            sized(
                SizeClass.LARGE, padding = 18f,
                root = Column(
                    spacing = 0f,
                    children = listOf(
                        header("storage", "Storage", 12f, trailing = "{storage.total}"),
                        Spacer(size = 10f),
                        free(64f, 18f),
                        Text("$USED% of your storage is in use", size = 13f, color = "@fg2", font = FontStyle.MEDIUM),
                        Spacer(size = 16f),
                        capacity(20f),
                        Spacer(weight = 1f),
                        Row(
                            spacing = 10f,
                            children = listOf(
                                statCard("storage", "Used", "{storage.used}"),
                                statCard("layers", "Free", "{storage.free}"),
                                statCard("phone", "Capacity", "{storage.total}"),
                            ),
                        ),
                    ),
                ),
            ),
        ),
    )

    // ---------------------------------------------------------------- memory (plant tile)

    private const val RAM = "{ram.used_pct}"
    private const val RAM_PILL = "{ram.free} free of {ram.total}"

    val memory = WidgetDesign(
        id = "memory_ticks",
        name = "Memory",
        description = "How busy memory is, in a word and a row of ticks",
        root = Column(
            spacing = 0f,
            children = listOf(
                header("memory", "Memory · $RAM% in use"),
                Spacer(size = 2f),
                headline("RAM is", "{ram.state}.", 21f, firstStrong = true),
                Spacer(size = 8f),
                Graphic(GraphicKind.TICKS, RAM, height = 14f),
                Spacer(weight = 1f),
                Pill(RAM_PILL, size = 11f, wide = true),
            ),
        ),
        layouts = listOf(
            sized(
                SizeClass.MINI, padding = 12f,
                root = Column(
                    spacing = 0f, valign = VAlign.CENTER,
                    children = listOf(
                        inline("RAM is", "{ram.state}.", 18f, firstStrong = true),
                        Spacer(size = 6f),
                        Graphic(GraphicKind.TICKS, RAM, height = 14f),
                        Spacer(size = 4f),
                        Text("$RAM% in use · {ram.free} free", size = 10f, color = "@fg2"),
                    ),
                ),
            ),
            sized(
                SizeClass.STRIP, padding = 12f,
                root = Row(
                    spacing = 14f,
                    children = listOf(
                        Column(
                            spacing = 0f, valign = VAlign.CENTER,
                            children = listOf(
                                header("memory", "Memory · $RAM%"),
                                inline("RAM is", "{ram.state}.", 18f, firstStrong = true),
                            ),
                        ),
                        Graphic(GraphicKind.TICKS, RAM, height = 22f, weight = 1f),
                        Column(valign = VAlign.CENTER, children = listOf(Pill("{ram.free} free", size = 10.5f))),
                    ),
                ),
            ),
            sized(
                SizeClass.WIDE,
                root = Row(
                    spacing = 18f,
                    children = listOf(
                        Column(
                            spacing = 0f, weight = 1f,
                            children = listOf(
                                header("memory", "Memory"),
                                Spacer(weight = 1f),
                                headline("RAM is", "{ram.state}.", 28f, firstStrong = true),
                                Text("$RAM% in use", size = 11f, color = "@fg2"),
                            ),
                        ),
                        Column(
                            spacing = 0f, weight = 1f,
                            children = listOf(
                                Spacer(weight = 1f),
                                Graphic(GraphicKind.TICKS, RAM, height = 34f),
                                Spacer(size = 12f),
                                Pill(RAM_PILL, size = 11f, wide = true),
                            ),
                        ),
                    ),
                ),
            ),
            sized(
                SizeClass.LARGE, padding = 18f,
                root = Column(
                    spacing = 0f,
                    children = listOf(
                        header("memory", "Memory", 12f),
                        Spacer(size = 4f),
                        headline("RAM is", "{ram.state}.", 36f, firstStrong = true),
                        Spacer(size = 4f),
                        Text("$RAM% in use", size = 12f, color = "@fg2"),
                        Spacer(size = 12f),
                        Graphic(GraphicKind.TICKS, RAM, height = 40f),
                        Spacer(weight = 1f),
                        detail("Free", "{ram.free}"),
                        Spacer(size = 4f),
                        detail("Total", "{ram.total}"),
                        Spacer(size = 4f),
                        detail("Storage used", "{storage.used_pct}%"),
                        Spacer(size = 12f),
                        Pill(RAM_PILL, size = 12f, wide = true),
                    ),
                ),
            ),
        ),
    )

    // ---------------------------------------------------------------- phone

    private const val NAME = "{device.name}"
    private const val OS = "{device.os} · {device.android}"

    val phone = WidgetDesign(
        id = "phone_info",
        name = "Phone",
        description = "Your phone at a glance: name, system, chip, memory, screen and uptime",
        root = Column(
            spacing = 0f,
            children = listOf(
                header("phone", "{device.brand}"),
                Spacer(size = 6f),
                Text("{device.short_name}", size = 17f, bold = true, maxLines = 2),
                Text("{device.os}", size = 11f, color = "@accent", font = FontStyle.MEDIUM),
                Spacer(weight = 1f),
                fact("cpu", "{device.chip}"),
                Spacer(size = 5f),
                fact("memory", "{ram.total} RAM · {storage.total}"),
                Spacer(size = 5f),
                fact("power", "Up {device.uptime}"),
            ),
        ),
        layouts = listOf(
            sized(
                SizeClass.MINI, padding = 12f,
                root = Row(
                    spacing = 10f,
                    children = listOf(
                        Icon("phone", size = 22f, color = "@accent", chip = true),
                        Column(
                            spacing = 1f, weight = 1f, valign = VAlign.CENTER,
                            children = listOf(
                                Text("{device.short_name}", size = 14f, bold = true),
                                Text("{device.os}", size = 10.5f, color = "@fg2"),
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
                        Icon("phone", size = 22f, color = "@accent", chip = true),
                        Column(
                            spacing = 1f, weight = 1.2f, valign = VAlign.CENTER,
                            children = listOf(
                                Text(NAME, size = 15f, bold = true),
                                Text(OS, size = 10.5f, color = "@fg2"),
                            ),
                        ),
                        Column(
                            spacing = 5f, weight = 1f, valign = VAlign.CENTER,
                            children = listOf(
                                fact("cpu", "{device.chip}", 10.5f),
                                fact("power", "Up {device.uptime}", 10.5f),
                            ),
                        ),
                    ),
                ),
            ),
            sized(
                SizeClass.WIDE,
                root = Column(
                    spacing = 0f,
                    children = listOf(
                        Row(
                            spacing = 10f,
                            children = listOf(
                                Icon("phone", size = 20f, color = "@accent", chip = true),
                                Column(
                                    spacing = 0f, weight = 1f, valign = VAlign.CENTER,
                                    children = listOf(
                                        Text(NAME, size = 17f, bold = true),
                                        Text(OS, size = 11f, color = "@fg2"),
                                    ),
                                ),
                            ),
                        ),
                        Spacer(weight = 1f),
                        Row(
                            spacing = 12f,
                            children = listOf(
                                Column(
                                    spacing = 7f, weight = 1f,
                                    children = listOf(
                                        fact("cpu", "{device.chip}"),
                                        fact("memory", "{ram.total} RAM"),
                                        fact("storage", "{storage.total} storage"),
                                    ),
                                ),
                                Column(
                                    spacing = 7f, weight = 1f,
                                    children = listOf(
                                        fact("display", "{device.refresh} · {device.screen}"),
                                        fact("shield", "Update {device.patch}"),
                                        fact("power", "Up {device.uptime}"),
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            sized(
                SizeClass.LARGE, padding = 18f,
                root = Column(
                    spacing = 0f,
                    children = listOf(
                        Row(
                            spacing = 12f,
                            children = listOf(
                                Icon("phone", size = 24f, color = "@accent", chip = true),
                                Column(
                                    spacing = 1f, weight = 1f, valign = VAlign.CENTER,
                                    children = listOf(
                                        Text(NAME, size = 20f, bold = true),
                                        Text(OS, size = 12f, color = "@fg2"),
                                    ),
                                ),
                            ),
                        ),
                        Spacer(weight = 1f),
                        Column(
                            spacing = 0f, background = "@card", padding = 14f, radius = 16f,
                            children = listOf(
                                spec("phone", "Model", "{device.model_code}"),
                                Spacer(size = 9f),
                                spec("cpu", "Processor", "{device.chip}"),
                                Spacer(size = 9f),
                                spec("memory", "Memory", "{ram.total}"),
                                Spacer(size = 9f),
                                spec("storage", "Storage", "{storage.total}"),
                                Spacer(size = 9f),
                                spec("display", "Display", "{device.refresh}"),
                                Spacer(size = 9f),
                                spec("shield", "Security update", "{device.patch}"),
                                Spacer(size = 9f),
                                spec("{net.icon}", "Network", "{net.operator}"),
                                Spacer(size = 9f),
                                spec("power", "Up for", "{device.uptime}"),
                            ),
                        ),
                    ),
                ),
            ),
        ),
    )

    // ---------------------------------------------------------------- system

    private class Meter(val icon: String, val name: String, val value: String, val detail: String)

    private val meters = listOf(
        Meter("{system.load_icon}", "{system.load_name}", "{system.load}", "{thermal.status}"),
        Meter("memory", "RAM", "{ram.used_pct}", "{ram.used} of {ram.total}"),
        Meter("storage", "Storage", "{storage.used_pct}", "{storage.used} of {storage.total}"),
        Meter("battery", "Battery", "{battery.level}", "{battery.time}"),
    )

    /** The readings the dial shows, in the order its wedges run from twelve o\'clock. */
    private val dialValues = meters.joinToString(",") { it.value }

    /** The rim of the 4x4: each quarter says what it is, how full, and what it is out of. */
    private val dialRim = meters.joinToString("|") { "${it.name} ${it.value}% \u00b7 ${it.detail}" }

    /** On a 2x2 there is no room for words, so each quarter is named by its icon. */
    private val dialIcons = meters.joinToString("|") { it.icon }

    /**
     * Each reading takes a quarter of the face and says its value by how far out it reaches.
     * [labels] names the wedges around the rim; left out, the rim stays bare for the sizes that
     * print the names in a list beside the dial instead.
     */
    private fun dial(labels: String = "", icons: Boolean = false) = Graphic(
        GraphicKind.DIAL, dialValues,
        labels = labels, labelIcons = icons,
        center = "{system.load}%", centerSub = "{system.load_name}",
    )

    /** A dial on its own, centred, as big as the tile allows. */
    private fun dialOnly(labels: String = "", icons: Boolean = false) = Column(
        align = HAlign.CENTER, valign = VAlign.CENTER,
        children = listOf(dial(labels, icons)),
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
            if (detail) Text(m.detail, size = 10f, color = "@fg2") else null,
        ),
    )

    /**
     * The dial with the readings under it, for the narrow tall sizes: too thin to put a list
     * beside the dial, but with height to spare once the dial has taken the width.
     */
    private fun dialOverList(cap: Float, rowGap: Float) = Column(
        spacing = 10f, align = HAlign.CENTER, valign = VAlign.CENTER,
        children = listOf(
            dial().copy(width = cap),
            Column(
                spacing = rowGap,
                children = meters.mapIndexed { i, m -> dialRow(i, m, detail = false) },
            ),
        ),
    )

    /**
     * The dial with the four readings listed beside it, for the sizes too short to turn one.
     * [cap] holds the dial back: left to itself it is as wide as the widget is tall, which on a
     * 4x3 is nearly the whole width and leaves the list a column too narrow to read.
     */
    private fun dialAndList(gap: Float, rowGap: Float, detail: Boolean, cap: Float) = Row(
        spacing = gap,
        children = listOf(
            dial().copy(width = cap),
            Column(
                weight = 1f, spacing = rowGap, valign = VAlign.CENTER,
                children = meters.mapIndexed { i, m -> dialRow(i, m, detail) },
            ),
        ),
    )

    val system = WidgetDesign(
        id = "system_stats",
        name = "System",
        description = "Heat or processor, memory, storage and battery on one dial",
        root = dialOnly(dialIcons, icons = true),
        layouts = listOf(
            // Two rows deep is not enough to turn a dial, so the short sizes keep meters: the
            // leading reading large with its bar running the whole width of the widget.
            sized(
                SizeClass.MINI, padding = 12f,
                root = Column(
                    spacing = 0f, valign = VAlign.CENTER,
                    children = listOf(
                        Row(
                            spacing = 6f, align = VAlign.BOTTOM,
                            children = listOf(
                                Text("{system.load}%", size = 22f, bold = true, color = "@accent", letterSpacing = -0.03f),
                                Text("{system.load_name}", size = 10f, color = "@fg2", font = FontStyle.MEDIUM),
                            ),
                        ),
                        Spacer(size = 7f),
                        Bar("{system.load}", height = 4f, bleed = true),
                        Spacer(size = 7f),
                        Text("{battery.temp_short} \u00b7 {thermal.status}", size = 10f, color = "@fg2"),
                    ),
                ),
            ),
            sized(
                SizeClass.STRIP, padding = 10f,
                root = Row(
                    spacing = 12f,
                    children = meters.mapIndexed { i, m ->
                        Column(
                            weight = 1f, spacing = 3f,
                            children = listOf(
                                Row(
                                    spacing = 5f,
                                    children = listOf(
                                        Icon(m.icon, size = 11f, color = "@wedge$i"),
                                        label(m.name, 10f),
                                    ),
                                ),
                                Text("${m.value}%", size = 17f, bold = true, letterSpacing = -0.03f),
                                Bar(m.value, height = 4f),
                            ),
                        )
                    },
                ),
            ),
            sized(SizeClass.SQUARE, padding = 8f, root = dialOnly(dialIcons, icons = true)),
            sized(SizeClass.WIDE, padding = 12f, root = dialAndList(14f, 8f, detail = false, cap = 126f)),
            sized(SizeClass.TALL, padding = 12f, root = dialOverList(cap = 142f, rowGap = 7f)),
            sized(SizeClass.PANEL, padding = 16f, root = dialAndList(18f, 12f, detail = true, cap = 150f)),
            sized(SizeClass.LARGE, padding = 10f, root = dialOnly(dialRim)),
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
        name = "Moon phase",
        description = "Tonight's moon at its real phase, the next full or new moon and a day ruler",
        solid = "#FF1C1C20",
        root = Column(
            spacing = 0f, align = HAlign.CENTER,
            children = listOf(
                Row(
                    spacing = 6f,
                    children = listOf(
                        Text("Moon phase", size = 12f, font = FontStyle.MEDIUM),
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
                                Text("{moon.lit} lit", size = 11f, color = "@fg2"),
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
                                Text("{moon.lit} lit · {moon.age}", size = 11f, color = "@fg2"),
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
                                        Text("Moon phase", size = 11f, color = "@fg2", font = FontStyle.MEDIUM),
                                        Text("{moon.name}", size = 18f, bold = true, maxLines = 2),
                                        Text("{moon.lit} lit · {moon.next} {moon.next_short}", size = 11.5f, color = "@fg2", maxLines = 2),
                                    ),
                                ),
                            ),
                        ),
                        Spacer(size = 8f),
                        Graphic(GraphicKind.DAY_RULER, "{date.day}", height = 34f),
                    ),
                ),
            ),
            sized(
                SizeClass.LARGE, padding = 18f,
                root = Column(
                    spacing = 0f, align = HAlign.CENTER,
                    children = listOf(
                        Row(
                            spacing = 6f,
                            children = listOf(
                                Text("Moon phase", size = 15f),
                                Spacer(weight = 1f),
                                Text("{moon.clock}", size = 15f, color = "@fg2"),
                            ),
                        ),
                        Spacer(size = 10f),
                        Graphic(GraphicKind.MOON_STAGE, PHASE, "1000", flag = "{moon.phase_prev},{moon.phase_next}", weight = 1f),
                        Spacer(size = 12f),
                        Text("{moon.name}", size = 20f, bold = true, align = HAlign.CENTER),
                        Spacer(size = 3f),
                        Text("{moon.next} · {moon.next_date}", size = 12f, color = "@fg2", align = HAlign.CENTER),
                        Spacer(size = 12f),
                        Graphic(GraphicKind.DAY_RULER, "{date.day}", height = 38f),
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

    /** One core in the 4x4 grid: its ceiling, how busy it is, and its own small line. */
    private fun coreCell(i: Int) = Column(
        weight = 1f, spacing = 2f,
        children = listOf(
            Row(
                children = listOf(
                    Text("{cpu.cap$i}", size = 9f, color = "@fg2"),
                    Spacer(weight = 1f),
                    Text("{cpu.core$i}%", size = 9f, bold = true),
                ),
            ),
            Graphic(GraphicKind.LINE_CHART, "{cpu.hist$i}", height = 13f),
        ),
    )

    /** [count] cores side by side: four across the wide sizes, two down the narrow ones. */
    private fun coreRow(from: Int, count: Int = 4) = Row(
        spacing = 7f,
        children = (from until from + count).map { coreCell(it) },
    )

    val cores = WidgetDesign(
        id = "cpu_cores",
        name = "Cores",
        description = "How hard every core is working, as a live line of the last few minutes",
        solid = "#FF262624",
        solidLight = "#FFFFFFFF",
        palette = Palette(fg = "#FFF5F4ED", fg2 = "#A6A9A8A3", accent = "#FF3380FF", track = "#FF8CA6C4"),
        lightPalette = Palette(fg = "#FF141413", fg2 = "#A65E5D59", accent = "#FF3380FF", track = "#FF64748B"),
        root = Column(
            spacing = 0f,
            children = listOf(
                header("cpu", "Processor"),
                Spacer(size = 3f),
                reading(28f, "of {cpu.core_count} cores", 11f),
                Spacer(weight = 1f),
                load(46f),
                Spacer(size = 7f),
                Text("$CLOCK · up to {cpu.clock_top}", size = 10f, color = "@fg2"),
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
                                Text("{cpu.core_count} cores", size = 11f, color = "@fg2", font = FontStyle.MEDIUM),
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
                        header("cpu", "Processor", trailing = "{cpu.core_count} cores"),
                        Spacer(size = 4f),
                        reading(25f, "of {cpu.core_count} cores · $CLOCK", 11f),
                        Spacer(weight = 1f),
                        load(50f),
                        Spacer(size = 8f),
                        Text(
                            "The line is all {cpu.core_count} cores; behind it is the busiest one.",
                            size = 11f, color = "@fg2",
                        ),
                    ),
                ),
            ),
            sized(
                SizeClass.TALL,
                root = Column(
                    spacing = 0f,
                    children = listOf(
                        header("cpu", "Processor"),
                        Spacer(size = 3f),
                        reading(24f, "of {cpu.core_count} cores", 11f),
                        Spacer(size = 8f),
                        load(48f),
                        Spacer(size = 10f),
                        coreRow(0, 2),
                        Spacer(size = 6f, weight = 1f),
                        coreRow(2, 2),
                        Spacer(size = 6f, weight = 1f),
                        coreRow(4, 2),
                        Spacer(size = 6f, weight = 1f),
                        coreRow(6, 2),
                        Spacer(size = 8f, weight = 1f),
                        Text("$CLOCK · up to {cpu.clock_top}", size = 10f, color = "@fg2"),
                    ),
                ),
            ),
            sized(
                SizeClass.PANEL,
                root = Column(
                    spacing = 0f,
                    children = listOf(
                        header("cpu", "Processor", size = 12f, trailing = "{device.chip}"),
                        Spacer(size = 6f),
                        reading(28f, "of {cpu.core_count} cores · $CLOCK", 12f),
                        Spacer(size = 10f),
                        load(62f),
                        Spacer(size = 12f),
                        coreRow(0),
                        Spacer(size = 8f),
                        coreRow(4),
                        Spacer(weight = 1f),
                        Text(
                            "Real busy time per core, from how long each one stayed out of idle.",
                            size = 11f, color = "@fg2", maxLines = 2,
                        ),
                    ),
                ),
            ),
            sized(
                SizeClass.LARGE,
                root = Column(
                    spacing = 0f,
                    children = listOf(
                        header("cpu", "Processor", size = 13f, trailing = "{device.chip}"),
                        Spacer(size = 12f),
                        reading(34f, "of {cpu.core_count} cores · $CLOCK", 13f),
                        Spacer(size = 12f),
                        load(100f),
                        Spacer(size = 16f),
                        coreRow(0),
                        Spacer(size = 10f),
                        coreRow(4),
                        Spacer(weight = 1f),
                        Text(
                            "Real busy time per core, from how long each one stayed out of idle.",
                            size = 11f, color = "@fg2", maxLines = 2,
                        ),
                        Spacer(size = 9f),
                        Row(
                            spacing = 8f,
                            children = listOf(
                                Pill("{cpu.clusters} per cluster", size = 11f),
                                Pill("up to {cpu.clock_top}", size = 11f),
                            ),
                        ),
                    ),
                ),
            ),
        ),
    )

    val all: List<WidgetDesign> = listOf(battery, today, month, storage, memory, phone, system, cores, moon)
}
