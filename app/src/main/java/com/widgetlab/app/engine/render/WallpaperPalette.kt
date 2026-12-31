package com.widgetlab.app.engine.render

import android.content.Context
import android.graphics.Color
import android.os.Build
import android.provider.Settings
import androidx.core.graphics.ColorUtils
import com.widgetlab.app.engine.model.Brand
import com.widgetlab.app.engine.phrase
import com.widgetlab.app.engine.tr

/**
 * The palettes of Dynamic Color. None is made up here: each is one the phone has made from the
 * wallpaper by itself. [ICONS] is the one ColorOS paints the app icons in, the others are Android's
 * own (system_accent1 to 3 and system_neutral1), which the phone's apps wear.
 */
enum class WallpaperPalette(private val english: String, private val says: String) {
    ICONS(phrase("Icons"), phrase("The same colours as your app icons")),
    VIVID(phrase("Vivid"), phrase("The main colour of your wallpaper, at its strongest")),
    SOFT(phrase("Soft"), phrase("The main colour, toned down")),
    CONTRAST(phrase("Contrast"), phrase("The colour your phone picked to go with the main one")),
    NEUTRAL(phrase("Neutral"), phrase("Almost grey, with the main colour on it"));

    val title: String get() = tr(english)
    val summary: String get() = tr(says)

    /** Its colours for a [dark] tile or a light one. */
    fun tones(ctx: Context, dark: Boolean): Tones {
        val from = Source(ctx)
        val key = "$name $dark ${from.key}"
        synchronized(made) { made[key] }?.let { return it }
        return make(from, dark).also { synchronized(made) { made[key] = it } }
    }

    private fun make(s: Source, dark: Boolean): Tones = when (this) {
        ICONS -> s.icons.let { i ->
            val ink = if (dark) i.darkInk else i.lightInk
            Tones(
                dark, tile = if (dark) i.darkTile else i.lightTile, accent = ink,
                fg = toned(ink, if (dark) 96f else 10f, 24f), onAccent = if (dark) toned(ink, 12f) else Color.WHITE, second = s.accent(3, 600),
            )
        }
        VIVID -> of(s, dark, 1, if (dark) 700 else 200, second = 3)
        SOFT -> of(s, dark, 2, if (dark) 800 else 100, second = 3)
        CONTRAST -> of(s, dark, 3, if (dark) 700 else 200, second = 1)
        NEUTRAL -> Tones(
            dark, tile = s.neutral(if (dark) 900 else 50), accent = s.accent(1, if (dark) 200 else 600),
            fg = s.neutral(if (dark) 50 else 900), onAccent = if (dark) s.accent(1, 900) else Color.WHITE, second = s.accent(3, 600),
        )
    }

    private fun of(s: Source, dark: Boolean, n: Int, tile: Int, second: Int) = Tones(
        dark, tile = s.accent(n, tile),
        // Two steps darker on a tile that is a step darker itself.
        accent = s.accent(n, if (dark) 200 else if (tile == 200) 700 else 600),
        fg = s.accent(n, if (dark) 50 else 900), onAccent = if (dark) s.accent(n, 900) else Color.WHITE, second = s.accent(second, 600),
    )

    /** The four colours of an app icon: what is drawn and what it stands on, by day and by night. */
    private class Icon(val lightInk: Int, val lightTile: Int, val darkInk: Int, val darkTile: Int)

    /** What the phone has made of the wallpaper. */
    private class Source(private val ctx: Context) {
        private val said = pretend ?: runCatching { Settings.System.getString(ctx.contentResolver, SETTING) }.getOrNull()
        /** The style, the wallpaper's colour, then the icon and its ground, by day and by night. */
        private val five = said?.split(',')?.drop(1)?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size >= 5 }?.map { it or (0xFF shl 24) }

        fun accent(n: Int, tone: Int): Int = system("system_accent${n}_$tone") ?: own(tone, if (n == 1) 0f else 20f * n, if (n == 1) 48f else 18f)
        fun neutral(tone: Int): Int = system("system_neutral1_$tone") ?: own(tone, 0f, 5f)

        private fun system(name: String): Int? = pretended[name] ?: if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) null else runCatching {
            ctx.getColor(android.R.color::class.java.getField(name).getInt(null))
        }.getOrNull()

        /** Before Android 12 there are no such colours, only the wallpaper's own. */
        private fun own(tone: Int, turned: Float, chroma: Float): Int {
            val hct = FloatArray(3)
            ColorUtils.colorToM3HCT(WallpaperAccent.tones(ctx).firstOrNull() ?: parseColor(Brand.BLUE, 0), hct)
            return ColorUtils.M3HCTToColor((hct[0] + turned) % 360f, chroma, if (tone == 50) 95f else 100f - tone / 10f)
        }

        /** Where ColorOS names none, the ones Android's own launcher takes. */
        val icons = five?.let { Icon(it[1], it[2], it[3], it[4]) } ?: Icon(accent(1, 700), accent(1, 100), accent(1, 200), accent(2, 800))

        val key = "$said ${accent(1, 600)} ${accent(2, 600)} ${accent(3, 600)} ${neutral(600)}"
    }

    companion object {
        /** Where ColorOS writes down what it paints the app icons in. */
        const val SETTING = "icon_material_style_and_seed_color"

        /** Debug builds: what the phone would write there, for a simulator that has none. */
        @Volatile var pretend: String? = null

        /** Debug builds: another phone's palettes, by the names Android gives their colours. */
        @Volatile var pretended: Map<String, Int> = emptyMap()

        private val made = object : LinkedHashMap<String, Tones>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Tones>) = size > 24
        }

        /** Whether this phone says what its app icons are painted in, for the helper's diary. */
        fun iconsKnown(ctx: Context) = runCatching { Settings.System.getString(ctx.contentResolver, SETTING) }.getOrNull()?.split(',')?.size == 6
    }
}

/** [c] at another lightness, of the same colour and no more than [most] of it. */
internal fun toned(c: Int, tone: Float, most: Float = 200f): Int {
    val hct = FloatArray(3)
    ColorUtils.colorToM3HCT(c, hct)
    return ColorUtils.M3HCTToColor(hct[0], minOf(hct[1], most), tone)
}

/**
 * One palette on one tile. [accent] is what matters on it, [onAccent] what is drawn on that, and
 * [second] the colour for what has to be told from it.
 */
class Tones(
    val dark: Boolean,
    val tile: Int,
    val fg: Int,
    val accent: Int,
    val onAccent: Int,
    private val second: Int,
) {
    /** The quieter words: still well readable on [tile]. */
    val fg2 = ColorUtils.blendARGB(fg, tile, 0.26f)
    /** What a button that is off, or the part of a bar still to go, is filled with: flat. */
    val quiet = over(accent, if (dark) 0.2f else 0.15f)

    /** [accent] laid thinly over the tile, solid all the same. */
    fun over(c: Int, share: Float) = ColorUtils.blendARGB(tile, c, share)

    private val main = FloatArray(3).also { ColorUtils.colorToM3HCT(accent, it) }
    private val other = FloatArray(3).also { ColorUtils.colorToM3HCT(second, it) }

    /** What stands beside [accent] and is not it: upload beside download. */
    val beside = hct(other, if (dark) 78f else 42f)

    private fun hct(of: FloatArray, tone: Float, most: Float = 200f) = ColorUtils.M3HCTToColor(of[0], minOf(of[1], most), tone)

    /** [n] steps from the one nearest to the tile to the one that stands out the most, of either colour. */
    fun ramp(n: Int, beside: Boolean = false) = IntArray(n) { i ->
        val at = i / (n - 1f).coerceAtLeast(1f)
        hct(if (beside) other else main, if (dark) 54f + 38f * at else 62f - 34f * at)
    }

    /** For what has no colour, between the words and the tile. */
    private val plain = over(fg, 0.5f)

    /** The light round something: on a light tile it has to be lighter than that, or it looks like a shadow. */
    val shine = if (dark) accent else hct(main, 98f)

    /** Six to be told apart, the first four the most. They go with a symbol, which has [onto] on it. */
    val kinds: List<Int> = if (dark) listOf(hct(main, 84f), hct(other, 76f), hct(main, 64f), hct(other, 58f), hct(main, 92f), plain)
    else listOf(hct(main, 36f), hct(other, 46f), hct(main, 54f), hct(other, 62f), hct(main, 26f), plain)

    /** Laid over a grey picture, the moon, for it to be in the palette's colour. The turning one of the Home screen takes no tint. */
    val veil = ColorUtils.setAlphaComponent(hct(main, 52f), 0x66)

    /**
     * A sky, from top to bottom: warm in the second colour in the morning, light by day, and deeper
     * at night. Never so far from the tile that the words on it are lost.
     */
    fun sky(part: String): Pair<Int, Int> = when (part) {
        "morning" -> over(beside, if (dark) 0.26f else 0.24f) to over(beside, 0.1f)
        "night" -> if (dark) ColorUtils.blendARGB(tile, Color.BLACK, 0.42f) to ColorUtils.blendARGB(tile, Color.BLACK, 0.12f) else over(accent, 0.34f) to over(accent, 0.18f)
        else -> over(accent, if (dark) 0.22f else 0.14f) to over(accent, 0.04f)
    }

    /** The same by its [weather] (Open-Meteo's code), in the four steps of [SkyTones]: the worse it is, the greyer and deeper. */
    fun sky(weather: Int, day: Boolean): IntArray {
        val (top, low) = sky(if (day) "day" else "night")
        val dull = when (weather) { in 0..1 -> 0f; 2, 3 -> 0.06f; in 71..77, 85, 86 -> 0.03f; in 95..99 -> 0.2f; else -> 0.13f }
        fun step(c: Int, share: Float) = ColorUtils.blendARGB(c, if (dark) Color.BLACK else fg, dull * share)
        return intArrayOf(step(top, 1f), step(ColorUtils.blendARGB(top, low, 0.4f), 0.8f), step(low, 0.6f), step(ColorUtils.blendARGB(low, beside, 0.16f), 0.4f))
    }

    /** A clock's dial where it is day or night, and what is drawn on it. */
    fun dial(night: Boolean) = if (night) hct(main, 20f, 24f) to hct(main, 95f, 24f) else hct(main, 97f, 12f) to hct(main, 12f, 24f)

    /** A dark thing drawn in shades, every one kept as it was but in this palette's colour. */
    fun chip(shades: List<Int>) = shades.map { c -> FloatArray(3).also { ColorUtils.colorToM3HCT(c, it) }[2].let { hct(main, if (it > 90f) 96f else it + 2f, 36f) } }

    /** Things of a kind that come in colours of their own, as calendars do: one of the palette's for each, the same every time. */
    fun one(of: Int): Int {
        val hct = FloatArray(3)
        ColorUtils.colorToM3HCT(of or (0xFF shl 24), hct)
        return if (hct[1] <= 14f) kinds[5] else kinds[(hct[0] / 60f).toInt().coerceIn(0, 5).let { if (it == 5) 3 else it }]
    }

    /** What is drawn on [c]: white, or as dark as the palette gets. */
    fun onto(c: Int) = if (ColorUtils.calculateContrast(Color.WHITE, c or (0xFF shl 24)) >= 3.0) Color.WHITE else hct(main, 12f)

    override fun toString() = listOf(tile, fg, accent, second).joinToString("-") { Integer.toHexString(it) }
}
