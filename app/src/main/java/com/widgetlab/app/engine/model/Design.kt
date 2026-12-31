package com.widgetlab.app.engine.model

import com.widgetlab.app.engine.tr
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * A widget design is pure data: a solid tile colour, a colour palette and a tree of elements.
 * The renderer turns it into a bitmap; data providers fill in the `{placeholders}`.
 * With live blur on, the tile colour is left out and the launcher's blur shows instead.
 * With live blur off, the tile follows the phone's light or dark mode ([solidLight] /
 * [lightPalette] in light mode).
 */
@Serializable
data class WidgetDesign(
    val id: String,
    val name: String,
    val description: String = "",
    /** Tile colour when live blur is off and the phone is in dark mode. */
    val solid: String = "#FF1C1C1C",
    /** Tile colour when live blur is off and the phone is in light mode. */
    val solidLight: String = "#FFF4F4F7",
    /** Colours on the dark tile (and on live blur). */
    val palette: Palette = Palette(),
    /** Colours on the light tile. */
    val lightPalette: Palette = Palette.LIGHT,
    /** Inner padding in dp. */
    val padding: Float = 14f,
    /** Corner radius in dp. Null = match the launcher's own widget corners. */
    val cornerRadius: Float? = null,
    /** Default layout, used when no [layouts] entry fits (treated as [SizeClass.SQUARE]). */
    val root: Element,
    /** Extra layouts for other widget sizes. */
    val layouts: List<SizedLayout> = emptyList(),
) {
    /** [name] and [description] in the chosen language. */
    val title: String get() = tr(name)
    val about: String get() = tr(description)

    /** Picks the best layout for a size class, falling back to similar ones. */
    fun layoutFor(size: SizeClass): SizedLayout {
        for (c in listOf(size) + size.fallbacks()) {
            layouts.firstOrNull { it.size == c }?.let { return it }
        }
        return SizedLayout(SizeClass.SQUARE, root)
    }
}

@Serializable
data class SizedLayout(
    val size: SizeClass,
    val root: Element,
    val padding: Float? = null,
)

/**
 * Widget size buckets, by the real size in dp. [refW]x[refH] is the size a layout is designed
 * at; content scales from there.
 */
enum class SizeClass(val refW: Float, val refH: Float) {
    /** 2x1, 1x1 */
    MINI(160f, 76f),
    /** 4x1, 3x1 */
    STRIP(340f, 76f),
    /** 2x2, 3x2 */
    SQUARE(160f, 160f),
    /** 4x2 */
    WIDE(340f, 160f),
    /**
     * 2x3, 3x3, 2x4, 3x4: too narrow for a row of anything, but tall enough to read down.
     * [refH] is three rows rather than four, because the scale floor will not shrink a layout
     * built to four rows far enough to fit three.
     */
    TALL(160f, 300f),
    /** 4x3: as wide as [LARGE] but a row shorter, which is the whole difference. */
    PANEL(340f, 250f),
    /** 4x4 */
    LARGE(340f, 340f);

    fun fallbacks(): List<SizeClass> = when (this) {
        MINI -> listOf(SQUARE)
        STRIP -> listOf(WIDE, SQUARE)
        SQUARE -> emptyList()
        WIDE -> listOf(SQUARE)
        // Each of these was read as the class under it before being split out, so that is where
        // a design with nothing of its own at this size still lands, and nothing moves for it.
        TALL -> listOf(SQUARE)
        PANEL -> listOf(WIDE, SQUARE)
        LARGE -> listOf(SQUARE)
    }

    companion object {
        fun of(widthDp: Float, heightDp: Float): SizeClass {
            val narrow = widthDp < 230f
            // One row is as tall as an app icon, 62 dp at most. Two are 110 dp and more, the least
            // being ColorOS's 5x9 layout with small icons.
            val short = heightDp < 90f
            // Three rows and four are both taller than a card, but only four leaves room for a
            // layout built to the full height, so the two are not run together.
            val threeRows = heightDp >= 200f
            val fourRows = heightDp >= 250f
            return when {
                narrow && short -> MINI
                narrow && threeRows -> TALL
                narrow -> SQUARE
                short -> STRIP
                fourRows -> LARGE
                threeRows -> PANEL
                else -> WIDE
            }
        }
    }
}

/**
 * Colours are "#AARRGGBB" / "#RRGGBB" strings. Elements refer to these slots with
 * "@fg", "@fg2", "@accent", "@track" and "@card" (a faint panel made from [fg]). The defaults follow the Figma dark set: white text,
 * soft grey secondary text and faint tracks. The greys are see-through white so they read the
 * same on the solid tile and on live blur. The accent is [Brand.BLUE] unless the design names
 * another; "auto" comes from the wallpaper's colours, which no design asks for any more.
 */
@Serializable
data class Palette(
    val fg: String = "#FFFFFFFF",
    val fg2: String = "#8CFFFFFF",
    /** [Brand.BLUE] unless a design says otherwise; "auto" follows the wallpaper. */
    val accent: String = Brand.BLUE,
    val track: String = "#26FFFFFF",
) {
    companion object {
        /** Dark text and see-through black greys, for the light tile. */
        val LIGHT = Palette(
            fg = "#FF161618", fg2 = "#99000000", accent = Brand.BLUE_LIGHT, track = "#1F000000",
        )
    }
}

enum class HAlign { START, CENTER, END }
enum class VAlign { TOP, CENTER, BOTTOM }
enum class FontStyle { DEFAULT, MEDIUM, LIGHT, CONDENSED, SERIF, MONO }

/** Drawings used by the designs; see [Element.Graphic]. */
enum class GraphicKind {
    /** A battery cell filled to the value, with a bolt while charging ([Element.Graphic.flag]). */
    BATTERY,
    /** A dotted arc with a sun along it at the value, over a horizon and a darker band. */
    SUN_ARC,
    /** The moon at the phase given in thousandths of its cycle (0 new, 500 full), centred. */
    MOON,
    /** The moon at the phase, with the phases a week before and after dimmed on either side. */
    MOON_STAGE,
    /** A ruler with a tick per day, month names, full and new moons, and today in the middle. */
    DAY_RULER,

    /**
     * One upright bar per CPU core, each filled from the bottom. Unlike every other kind here,
     * [Element.Graphic.value] is a comma-separated list rather than a single number -- one
     * reading per core -- and [Element.Graphic.total] scales them all.
     */
    CORE_BARS,

    /**
     * A smooth line over a reading per sample, oldest first, with the area under it fading out.
     * [Element.Graphic.value] is the comma-separated series rather than
     * a single number, [Element.Graphic.total] is full scale, and [Element.Graphic.flag] may hold
     * a second series drawn behind the first -- an envelope, a ceiling, a slower average.
     * [Element.Graphic.color] draws the line, [Element.Graphic.color2] the one behind it.
     */
    LINE_CHART,

    /**
     * The last 24 hours, charger time included (see BatteryHistory.timeline), as a ribbon of
     * upright bars read left to right. Each bar is one stretch the phone spent in one state: how wide it is says how long
     * that stretch ran, how bright it is says how fast the battery went over it. So a thin
     * bright sliver and a broad dim slab can have cost the same, and which stretch did the
     * damage is visible without reading a number.
     *
     * Brightness is scaled to the worst stretch of that run rather than to a fixed rate, so a
     * calm day is not drawn as though it had been a hard one, and it never falls to nothing:
     * the quietest standby still has to read as a stretch of the day rather than as a gap in
     * the ribbon.
     *
     * This kind draws the whole tile, the way [DIAL] draws its whole face, because the badge
     * has to sit beside the heading to leave the bars their height, and only the drawing knows
     * where the bar it points at ended up. [Element.Graphic.value] is the stretches as
     * `minutes:percent-per-hour` separated by commas, [Element.Graphic.flag] is when the run
     * began in milliseconds, [Element.Graphic.center] is the figure at the top,
     * [Element.Graphic.centerSub] the lines beside it separated by `|`, and
     * With no stretches to draw it says so instead,
     * which is what a phone that has only just been watched has to show.
     *
     * [Element.Graphic.labels] is the `battery.board` value. While earbuds or a watch are
     * connected BoardPainter draws the tile from that instead, as [BATTERY_RIBBON].
     */
    DRAIN_RIBBON,

    /**
     * A dial: each reading owns an equal wedge of the face and says its value by how far out it
     * reaches, with the rest of its quarter left as a faint track. Angle carries nothing but
     * which reading it is -- these readings share no whole, so a real pie would be a lie -- and
     * the dotted rings at a quarter, a half and three quarters are the scale.
     *
     * [Element.Graphic.value] is the comma-separated list of readings and [Element.Graphic.total]
     * scales them. [Element.Graphic.labels] names the wedges around the rim,
     * [Element.Graphic.center] and [Element.Graphic.centerSub] fill the disc in the middle.
     * The wedges take four steps along [Element.Graphic.color]'s own hue, so the accent still
     * drives them.
     */
    DIAL,

    /**
     * The Today tile: the day as a dial. A wide band crosses the sky with the sun on it by day
     * and the moon by night, at [Element.Graphic.value] (0 to 1) of the way across, and the
     * whole tile takes the colour of the part of the day. Above it the temperature with the
     * weather and the day beside it; under it the part of the day in a pill and the humidity,
     * air quality and the day's high. Like [DRAIN_RIBBON] it draws the whole tile, including
     * its own background, and reads the `sky.*`, `weather.*` and `date.*` values itself.
     * [Element.Graphic.flag] is the size it lays out for: square, wide, strip or mini.
     */
    SKY_DIAL,

    /**
     * The boards drawn whole by BoardPainter, each from its one JSON value (see Boards.kt) in
     * [Element.Graphic.value]. [Element.Graphic.flag] is "row" at the one-row sizes.
     */
    HOURS, COUNTDOWN, NEXT_UP, DATA_USAGE, NET_SPEED, WORLD_CLOCK, TOGGLES,

    /** The Network speed widget's other styles, drawn the same way by SpeedPainter from `speed.data`. */
    SPEED_HUD, SPEED_TERMINAL, SPEED_LCD, SPEED_WORLD, SPEED_STREAKS,

    /** The song that is playing, drawn the same way by MusicPainter from `music.data`. */
    MUSIC,

    /** The Storage widget's styles, drawn the same way by StoragePainter from `storage.data`. */
    STORAGE_MARKER, STORAGE_HANGING, STORAGE_SCALE,

    /** The Memory widget's styles, drawn the same way by MemoryPainter from `memory.data`. */
    MEMORY_MAP, MEMORY_CIRCUIT, MEMORY_SLOTS,

    /** The Steps widget's styles, drawn the same way by StepsPainter from `steps.data`. */
    STEPS_WALK, STEPS_COLUMNS, STEPS_STAIRS,

    /** The month and its events, drawn the same way by MonthPainter from `month.data`. */
    MONTH, MONTH_FLIP,

    /** The phone itself, drawn the same way by PhonePainter from `phone.data`. */
    PHONE,

    /** The Battery widget's styles, drawn the same way by BatteryPainter from `battery.board`. */
    BATTERY_RIBBON, BATTERY_SKYLINE, BATTERY_RING, BATTERY_BANDS, BATTERY_UNTIL, BATTERY_FIGURES,

    /**
     * The clocks after ColorOS 17's own, drawn the same way by ClockPainter, all from `clocks.data`:
     * the cities' dials, the five styles of Clock, and the three of Weather clock.
     */
    CITY_CLOCK,
    CLOCK_MARKS, CLOCK_ROMAN, CLOCK_DIGITS, CLOCK_ALARM,
    WEATHER_CLOCK, WEATHER_CLOCK_TWO, WEATHER_CLOCK_SKY,
}

@Serializable
sealed interface Element {
    /** Share of leftover space along the parent's main axis. Null = natural size. */
    val weight: Float?

    /**
     * Children top to bottom. With a [background] ("@card" is a soft panel that suits both
     * tiles and live blur) it draws as a rounded card with [padding] dp inside.
     */
    @Serializable
    @SerialName("column")
    data class Column(
        val children: List<Element>,
        val spacing: Float = 4f,
        val align: HAlign = HAlign.START,
        val valign: VAlign = VAlign.TOP,
        val background: String? = null,
        val padding: Float = 0f,
        val radius: Float = 14f,
        override val weight: Float? = null,
    ) : Element

    @Serializable
    @SerialName("row")
    data class Row(
        val children: List<Element>,
        val spacing: Float = 8f,
        val align: VAlign = VAlign.CENTER,
        override val weight: Float? = null,
    ) : Element

    @Serializable
    @SerialName("text")
    data class Text(
        val text: String,
        /** Size in dp. */
        val size: Float = 14f,
        val color: String = "@fg",
        val bold: Boolean = false,
        val font: FontStyle = FontStyle.DEFAULT,
        val maxLines: Int = 1,
        /** Fixed width in dp (useful for aligning labels). */
        val width: Float? = null,
        val align: HAlign = HAlign.START,
        val letterSpacing: Float = 0f,
        override val weight: Float? = null,
    ) : Element

    /** Rounded label or button. [wide] stretches it across the parent. */
    @Serializable
    @SerialName("pill")
    data class Pill(
        val text: String,
        val size: Float = 11f,
        val color: String = "@accent",
        /** "auto": dark or white, whichever reads on the pill's colour. */
        val textColor: String = "auto",
        val wide: Boolean = false,
        override val weight: Float? = null,
    ) : Element

    /**
     * A drawing ([kind]) driven by [value] out of [total]. Fills the space it gets when it has a
     * weight; otherwise it is [height] dp tall (and [width] dp wide, or as wide as it can).
     */
    @Serializable
    @SerialName("graphic")
    data class Graphic(
        val kind: GraphicKind,
        val value: String,
        val total: String = "100",
        val width: Float? = null,
        val height: Float = 40f,
        /** [GraphicKind.BATTERY]: "1" while charging. [GraphicKind.MOON_STAGE]: "prev,next" phases. */
        val flag: String = "",
        /** [GraphicKind.LINE_CHART] only: the line's colour. */
        val color: String = "@accent",
        /** [GraphicKind.LINE_CHART] only: the colour of the series behind the line. */
        val color2: String = "@track",
        /**
         * [GraphicKind.LINE_CHART] only: draw out to the widget's left and right edges instead
         * of stopping at the padding the text keeps. The corners are rounded after the content
         * is drawn, so the chart is clipped to the outline the same way the tile's background is.
         */
        val bleed: Boolean = false,
        /**
         * [GraphicKind.LINE_CHART] only: close the area under the line on the widget's bottom
         * edge rather than the chart's own foot, so the fill runs off the bottom. The line
         * itself keeps its box, since rescaling it would move the reading rather than bleed it.
         */
        val bleedBottom: Boolean = false,
        /**
         * [GraphicKind.DIAL] only: one entry per wedge separated by "|", written around the rim.
         * Empty leaves the rim bare, which is what the sizes with a list beside the dial want.
         */
        val labels: String = "",
        /** [GraphicKind.DIAL] only: [labels] holds icon names to draw at the rim, not text. */
        val labelIcons: Boolean = false,
        /** [GraphicKind.DIAL] only: the figure on the disc in the middle. */
        val center: String = "",
        /** [GraphicKind.DIAL] only: the small line under [center]. */
        val centerSub: String = "",
        override val weight: Float? = null,
    ) : Element

    /**
     * A line icon from the built-in set (see Icons; [name] may be a `{placeholder}`), [size] dp.
     * [chip] puts it on a soft rounded square of its own colour.
     */
    @Serializable
    @SerialName("icon")
    data class Icon(
        val name: String,
        val size: Float = 16f,
        val color: String = "@fg2",
        val chip: Boolean = false,
        override val weight: Float? = null,
    ) : Element

    /** Circular progress. [progress] resolves to a number 0..100. */
    @Serializable
    @SerialName("ring")
    data class Ring(
        val progress: String,
        val diameter: Float = 64f,
        val thickness: Float = 7f,
        val color: String = "@accent",
        val track: String = "@track",
        val label: String? = null,
        val labelSize: Float = 16f,
        /** An icon in the middle instead of a label. */
        val icon: String? = null,
        override val weight: Float? = null,
    ) : Element

    /** Horizontal progress bar. Fills the available width. */
    @Serializable
    @SerialName("bar")
    data class Bar(
        val progress: String,
        val height: Float = 6f,
        val color: String = "@accent",
        val track: String = "@track",
        /**
         * Run out to the widget's left and right edges instead of stopping at the padding the
         * text keeps. Measuring is untouched, so nothing laid out around the bar moves for it.
         * Keep a bleeding bar clear of the rounded corners: they are cut after the content is
         * drawn, so a bar within a corner's radius of the top or bottom loses its ends.
         */
        val bleed: Boolean = false,
        override val weight: Float? = null,
    ) : Element

    @Serializable
    @SerialName("spacer")
    data class Spacer(
        /** Fixed height, and the floor it keeps when [weight] is set as well. */
        val size: Float = 0f,
        /** Share of whatever room is left over, taken on top of [size]. */
        override val weight: Float? = null,
    ) : Element
}

/** The CPU's keys, but for those that stay as they are: how many cores there are doesn't change. */
private val MOVING_CPU = Regex("""\{cpu\.(?!core_count|clock_top|clusters|cap\d)""")

/**
 * Whether a design shows something that moves by the second: the CPU's own keys (Cores) or the
 * system load (System), Network speed, and Music. Decided by encoding the design and looking for the keys, so a design of
 * your own, or a copy of one of these, counts too. On the Home screen these redraw every second;
 * a preview of one keeps re-reading instead of settling on a single reading.
 */
fun showsLiveData(design: WidgetDesign): Boolean =
    runCatching {
        val json = DesignJson.encodeToString(design)
        MOVING_CPU.containsMatchIn(json) || json.contains("{system.load") || json.contains("{speed.") || json.contains("{music.")
    }.getOrDefault(false)

/**
 * Whether a design paints its own tile, sky and all: Today, World clock and the Weather clock's Sky. Such a
 * design is laid on no tile of the look's own: one underneath would show as a pale rim round
 * the corners, where both outlines are only partly covered.
 */
fun paintsOwnTile(design: WidgetDesign): Boolean =
    runCatching {
        DesignJson.encodeToString(design).let { it.contains("\"SKY_DIAL\"") || it.contains("\"WORLD_CLOCK\"") || it.contains("\"WEATHER_CLOCK_SKY\"") }
    }.getOrDefault(false)

val DesignJson = Json {
    classDiscriminator = "type"
    ignoreUnknownKeys = true
    prettyPrint = true
}
