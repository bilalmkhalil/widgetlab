package com.widgetlab.app.engine

import android.content.Context
import android.content.res.Configuration
import com.widgetlab.app.R
import com.widgetlab.app.engine.phrase
import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.render.Tones
import com.widgetlab.app.engine.render.WallpaperAccent
import com.widgetlab.app.engine.render.WallpaperPalette
import com.widgetlab.app.engine.trAbout

/**
 * How every widget sits on the home screen. One for all widgets; the design on top is the same.
 * - [LIVE_BLUR]: the launcher's own live folder blur behind it, with the chosen [GlassVariation]
 *   tinted over it; text follows the wallpaper.
 * - [DYNAMIC_COLOR]: the tile and all that is drawn on it in one of the palettes the phone has made
 *   from the wallpaper ([WallpaperPalette]), dark in dark mode and light in light mode.
 * - [SOLID]: pure black in dark mode, pure white in light mode.
 */
enum class WidgetLook(private val english: String, private val brief: String, private val says: String) {
    LIVE_BLUR(phrase("Live Blur"), phrase("Live Blur"), phrase("Blurs your wallpaper live, like Home screen folders")),
    DYNAMIC_COLOR(phrase("Dynamic Color"), phrase("Dynamic"), phrase("The colours your phone makes from your wallpaper, dark or light with the system")),
    SOLID(phrase("Solid"), phrase("Solid"), phrase("Pure black in dark mode, pure white in light mode"));

    val title: String get() = tr(english)
    /** For a chip or a switch, where the whole name does not fit. */
    /** For a tab, where a language may need a shorter word still. */
    val short: String get() = if (this == LIVE_BLUR) trAbout("short", "Live Blur") else tr(brief)
    val summary: String get() = tr(says)
}

/**
 * The lit line on a widget's edge — see `ContourGlow`, which draws it.
 *
 * These are the ColorOS launcher's own numbers for a Home screen folder, read off
 * `GlassDrawable.createForFolder`: one hairline stroke carrying a vertical gradient that is bright
 * at the top and bottom and nearly gone through the middle. A widget wearing them sits next to a
 * folder as the same kind of object.
 */
data class EdgeGlow(
    /**
     * The gradient's colours, top to bottom, with their own alpha.
     *
     * The folder's run for two cells and wider, which is every size a widget can take:
     * `launcher_glass_board_color_dark_1/2/3` = `#64ffffff`, `#32ffffff`, `#0affffff`, bright at
     * both ends and barely there in the middle.
     */
    val colors: IntArray = FOLDER_WIDE_COLORS,
    /** Where each of [colors] lands down the widget's height, 0 at the top. */
    val stops: FloatArray = FOLDER_WIDE_STOPS,
    /** The line's width in dp: `launcher_glass_board_size`, a hairline. */
    val widthDp: Float = 0.8f,
) {
    // A data class over arrays: equals/hashCode compare the references, which is what the glass
    // materials need (they share these constants) but would be wrong for arrays built per call.
    override fun equals(other: Any?): Boolean =
        this === other || (other is EdgeGlow &&
            colors.contentEquals(other.colors) &&
            stops.contentEquals(other.stops) &&
            widthDp == other.widthDp)

    override fun hashCode(): Int =
        (colors.contentHashCode() * 31 + stops.contentHashCode()) * 31 + widthDp.hashCode()

    companion object {
        /** The folder's gradient at two cells and wider: a tight, bright rim top and bottom. */
        val FOLDER_WIDE_COLORS = intArrayOf(0x64FFFFFF, 0x32FFFFFF, 0x0AFFFFFF, 0x32FFFFFF, 0x64FFFFFF)
        val FOLDER_WIDE_STOPS = floatArrayOf(0.02f, 0.04f, 0.5f, 0.95f, 0.98f)

        /**
         * The folder's gradient at one cell: the same ends, but a long soft fall between them.
         * No widget is this narrow (the gallery starts at two cells), kept for when one is.
         */
        val FOLDER_NARROW_COLORS = intArrayOf(0x64FFFFFF, 0x1EFFFFFF, 0x14FFFFFF, 0x1EFFFFFF, 0x64FFFFFF)
        val FOLDER_NARROW_STOPS = floatArrayOf(0.02f, 0.2f, 0.5f, 0.85f, 0.98f)
    }
}

/**
 * One glass material laid over the launcher's live blur: a tint (flat or a gradient), a soft
 * glow inside the edge, and the lit contour line on the outline.
 *
 * Colours are Android ARGB (0xAARRGGBB). The mockups are CSS #RRGGBBAA, so the alpha moves
 * from the end to the front.
 *
 * One thing from the mockups is deliberately missing: their `blur()` and `saturate()`, because
 * a widget cannot touch what is behind it — there is no `backdrop-filter`, and only the launcher
 * can reach the wallpaper, so the blur is the launcher's and is the same for every material.
 *
 * Their borders and edge highlights used to be left out too, on the grounds that the launcher
 * lights the outline itself. It does not: the effect is in the drawable behind the blur, but the
 * only params the launcher ever gives it are all zeroes, so the gate never opens (the detail is
 * in `ContourGlow`). [edge] draws that line ourselves, with the numbers the launcher uses for a
 * Home screen folder.
 */
data class GlassSpec(
    /** Flat tint over the blur; ignored when [gradient] is set. */
    val tint: Int = 0,
    /** Gradient tint, top-left to bottom-right at [gradientAngle] degrees. */
    val gradient: IntArray? = null,
    /** Where each [gradient] colour lands, 0..1. Even spacing when null. */
    val gradientStops: FloatArray? = null,
    /** CSS gradient angle in degrees (0 = upward, 140 = down-right, as in the mockups). */
    val gradientAngle: Float = 160f,
    /** Soft glow just inside every edge. */
    val innerGlow: Int = 0,
    /** How far [innerGlow] reaches in from the edge, in dp. */
    val innerGlowDp: Float = 0f,
    /**
     * The folder's lit line on the outline; null draws none.
     *
     * OFF while we check what the launcher draws by itself: under the quicksearch package name it
     * puts a rim on the blur that it does not give an ordinary widget. Put `EdgeGlow()` back to
     * restore ours.
     */
    val edge: EdgeGlow? = null,
) {
    /**
     * One colour standing for the whole tint. The text has to read against the glass, not
     * against the bare blur, so this is what the contrast is worked out on: it is what gives a
     * dark material like Smoked or Obsidian white text even over a pale wallpaper.
     */
    fun averageTint(): Int {
        val g = gradient
        if (g == null || g.isEmpty()) return tint
        var a = 0
        var r = 0
        var gr = 0
        var b = 0
        for (c in g) {
            a += (c ushr 24) and 0xFF
            r += (c ushr 16) and 0xFF
            gr += (c ushr 8) and 0xFF
            b += c and 0xFF
        }
        val n = g.size
        return ((a / n) shl 24) or ((r / n) shl 16) or ((gr / n) shl 8) or (b / n)
    }
}

/**
 * The glass materials, as drawn in the reference set. [summary] names what the mockup specified,
 * including the blur radius it asked for — kept because it says what the material is going for,
 * even though the blur itself can only come from the launcher (see [GlassSpec]).
 */
// Liquid, Satin, Amber and Pearl were dropped on 2026-12-09 at the user's request. A saved
// choice naming one of them falls back to Clear in AppSettings.variation.
/** `oplus_folder_bg_dark`: a folder's fill over a wallpaper that is not bright, by day. */
private const val FOLDER_ON_DARK = 0x66E0E0E0.toInt()

/** `oplus_folder_bg_bright`: a folder's fill over a bright wallpaper, by day. */
private const val FOLDER_ON_BRIGHT = 0x66A6A6A6.toInt()

/** Both of those at night, where the ROM collapses them to one value. */
private const val FOLDER_NIGHT = 0x4C000000.toInt()

enum class GlassVariation(private val english: String, private val says: String, val spec: GlassSpec) {
    CLEAR(phrase("Clear"), phrase("Blur 2 · tint 4%"), GlassSpec(tint = 0x0AFFFFFF)),
    FROSTED(phrase("Frosted"), phrase("Blur 24 · tint 35%"), GlassSpec(tint = 0x59FFFFFF)),
    SMOKED(phrase("Smoked"), phrase("Blur 16 · tint 45%"), GlassSpec(tint = 0x73141413)),
    OBSIDIAN(
        phrase("Obsidian"), phrase("Blur 10 · dark gloss"),
        GlassSpec(
            gradient = intArrayOf(0x29FFFFFF, 0xB80A0A0A.toInt()),
            gradientStops = floatArrayOf(0f, 0.40f),
            gradientAngle = 165f,
        ),
    ),

    /**
     * What ColorOS puts on a Home screen folder, reproduced exactly.
     *
     * A folder is a flat translucent fill clipped to the smooth outline, plus the 0.8 dp lit
     * line -- no gradient wash and no inner glow. The launcher builds it in
     * `GlassDrawable.createForFolder`, filling with `big_folder_bg_dark`/`_bright` (a `<shape>`
     * whose solid is [FOLDER_ON_DARK] / [FOLDER_ON_BRIGHT], [FOLDER_NIGHT] at night) and
     * stroking with `launcher_glass_dark_color_folder_2x_array`, which is what [EdgeGlow]
     * already holds. The fill here is only the default: [specFor] picks the right one.
     */
    FOLDER(phrase("Folder"), phrase("The launcher's own folder material"), GlassSpec(tint = FOLDER_ON_DARK, edge = EdgeGlow()));

    val title: String get() = tr(english)
    val summary: String get() = tr(says)

    /**
     * The material to draw, resolved for how this device is right now.
     *
     * Only [FOLDER] changes: the launcher chooses a folder's fill from the night mode and from
     * whether the wallpaper under it is bright (`com.android.launcher.wallpaper.z0.f()`). Every
     * other variation is ours and fixed, so it comes back as it was written.
     */
    fun specFor(ctx: Context): GlassSpec {
        if (this != FOLDER) return spec
        val night = ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        val tint = when {
            night -> FOLDER_NIGHT
            WallpaperAccent.isBright(ctx) -> FOLDER_ON_BRIGHT
            else -> FOLDER_ON_DARK
        }
        return spec.copy(tint = tint)
    }
}

/** App-wide switches. */
object AppSettings {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** The look this thread draws in, for the helper to draw one before it is chosen. */
    val trying = ThreadLocal<WidgetLook>()

    /** The look of every widget (Live Blur by default; earlier versions' choices carry over). */
    fun look(ctx: Context): WidgetLook {
        trying.get()?.let { return it }
        val p = prefs(ctx)
        when (p.getString("look", null)) {
            // "GLASS" was a see-through look without the launcher's blur, dropped on 2026-12-08:
            // the live blur does it better, and the material rides on it just the same.
            "LIVE_BLUR", "GLASS" -> return WidgetLook.LIVE_BLUR
            "DYNAMIC_COLOR", "TILE" -> return WidgetLook.DYNAMIC_COLOR
            "SOLID", "PURE" -> return WidgetLook.SOLID
        }
        return if (p.getBoolean("live_blur", true)) WidgetLook.LIVE_BLUR else WidgetLook.SOLID
    }

    fun setLook(ctx: Context, look: WidgetLook) = prefs(ctx).edit().putString("look", look.name).apply()

    fun liveBlur(ctx: Context) = look(ctx) == WidgetLook.LIVE_BLUR

    /**
     * The glass material laid over the live blur. Clear by default: it is the lightest touch, so
     * Live Blur keeps looking the way it did before there were variations.
     */
    fun variation(ctx: Context): GlassVariation {
        val name = prefs(ctx).getString("glass", null) ?: return GlassVariation.CLEAR
        return GlassVariation.entries.firstOrNull { it.name == name } ?: GlassVariation.CLEAR
    }

    fun setVariation(ctx: Context, v: GlassVariation) = prefs(ctx).edit().putString("glass", v.name).apply()

    /** The palette of Dynamic Color. The one of the app icons by default, so the widgets go with them. */
    fun palette(ctx: Context): WallpaperPalette {
        val name = prefs(ctx).getString("palette", null) ?: return WallpaperPalette.ICONS
        return WallpaperPalette.entries.firstOrNull { it.name == name } ?: WallpaperPalette.ICONS
    }

    fun setPalette(ctx: Context, p: WallpaperPalette) = prefs(ctx).edit().putString("palette", p.name).apply()

    /** The palette's colours, or null for a [look] that has none: its content has colours of its own. */
    fun tones(ctx: Context, look: WidgetLook, dark: Boolean, palette: WallpaperPalette = palette(ctx)): Tones? =
        if (look == WidgetLook.DYNAMIC_COLOR) palette.tones(ctx, dark) else null

    /** All a widget's colours come from but for the wallpaper itself, to know a drawing by. */
    fun wears(ctx: Context): String = when (val look = look(ctx)) {
        WidgetLook.LIVE_BLUR -> "$look ${variation(ctx)}"
        WidgetLook.DYNAMIC_COLOR -> "$look ${tones(ctx, look, false)} ${tones(ctx, look, true)}"
        WidgetLook.SOLID -> look.name
    }

    /** The material drawn over the blur for [look], or null when the look is an opaque tile. */
    fun glassSpec(ctx: Context, look: WidgetLook): GlassSpec? =
        if (look == WidgetLook.LIVE_BLUR) variation(ctx).specFor(ctx) else null

    /**
     * The tile behind a widget with [look], in dark or light mode; null for Live Blur (no tile:
     * in-app previews then show the design's own).
     */
    fun tileColor(ctx: Context, look: WidgetLook, dark: Boolean): Int? = when (look) {
        WidgetLook.LIVE_BLUR -> null
        WidgetLook.SOLID -> if (dark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        WidgetLook.DYNAMIC_COLOR -> palette(ctx).tones(ctx, dark).tile
    }
}
