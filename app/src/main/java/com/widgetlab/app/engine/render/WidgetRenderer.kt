package com.widgetlab.app.engine.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.graphics.ColorUtils
import com.widgetlab.app.engine.GlassSpec
import com.widgetlab.app.engine.model.Element
import com.widgetlab.app.engine.model.FontStyle
import com.widgetlab.app.engine.model.GraphicKind
import com.widgetlab.app.engine.model.HAlign
import com.widgetlab.app.engine.model.Palette
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.model.SizeClass
import com.widgetlab.app.engine.model.VAlign
import com.widgetlab.app.engine.model.WidgetDesign
import com.widgetlab.app.R
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.phrase
import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.data.BatteryHistory
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

object WidgetRenderer {

    /**
     * What to draw. On the home screen the main moon of a moon design is drawn by the launcher
     * (a turning surface with the phase shadow on top, see [mainMoon]): [BASE] is everything but
     * that moon's disc (its glow stays). [LOCATE] draws nothing and only finds it.
     */
    enum class Pass { ALL, BASE, LOCATE }

    /**
     * How large content is drawn, of what its layout was made for. Within limits, so text looks
     * the same size across widgets; but a row lower than [LOW_ROW] (small app icons) has no room
     * for that, and is a smaller picture of one that high.
     */
    private fun contentScale(size: SizeClass, widthDp: Float, heightDp: Float) =
        min(widthDp / size.refW, heightDp / size.refH).coerceIn(0.78f * min(1f, heightDp / LOW_ROW), 1.35f)

    /** The least height content fits at the least scale, in dp. One row on a Reno 15 is 54.9. */
    private const val LOW_ROW = 54.8f

    /** Where the main moon is in [design] drawn at [widthDp]x[heightDp]: its square in dp, and its phase. */
    class MoonSpot(val rect: RectF, val phase: Float)

    /** The main moon of [design] at this size (see [Pass]), or null if it shows none. */
    fun mainMoon(context: Context, design: WidgetDesign, widthDp: Float, heightDp: Float, values: Map<String, String>): MoonSpot? {
        val d = context.resources.displayMetrics.density
        val layout = design.layoutFor(SizeClass.of(widthDp, heightDp))
        val scale = contentScale(layout.size, widthDp, heightDp)
        val cd = d * scale
        val pad = (layout.padding ?: design.padding) * cd
        val w = widthDp * d
        val h = heightDp * d
        val engine = LayoutEngine(
            cd, values, resolvePalette(context, design.palette, true), context, Pass.LOCATE, w, h,
        )
        engine.draw(layout.root, Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ALPHA_8)), pad, pad, w - 2 * pad, h - 2 * pad)
        val r = engine.mainMoon ?: return null
        return MoonSpot(RectF(r.left / d, r.top / d, r.right / d, r.bottom / d), engine.mainPhase)
    }

    /**
     * Draws [design] as a bitmap of [widthDp]x[heightDp] at [renderDensity] px per dp.
     * Use the real display density for the home screen; a smaller one for thumbnails.
     * [tile]: draw the solid tile. Home screen widgets leave it out: the layout draws it (or
     * the launcher's live blur shows there), so it always fills the launcher's box exactly.
     * [dark]: colours for the dark tile (the default) or the light one.
     * [blur]: the widget sits on the launcher's live blur; text, greys and accent then follow
     * the wallpaper (see [WallpaperAccent.blur]) so they read on whatever it shows.
     * [tileColor]: the tile in place of the design's own (the Pure look: black or white).
     * [glass]: the glass material to lay over the launcher's live blur, and the lit line on the
     * outline that comes with it (see [ContourGlow]). Null leaves the backdrop alone and draws no
     * line, which is what the opaque looks want — those sit on a tile with an edge of its own.
     */
    fun render(
        context: Context,
        design: WidgetDesign,
        widthDp: Float,
        heightDp: Float,
        renderDensity: Float,
        values: Map<String, String>,
        tile: Boolean = true,
        dark: Boolean = true,
        blur: Boolean = false,
        pass: Pass = Pass.ALL,
        tileColor: Int? = null,
        glass: GlassSpec? = null,
        onLight: Boolean = false,
        blurCorner: Float = LAUNCHER_BLUR_CORNER_DP,
    ): Bitmap {
        val w = max(1, (widthDp * renderDensity).roundToInt())
        val h = max(1, (heightDp * renderDensity).roundToInt())
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val d = renderDensity
        val rect = RectF(0f, 0f, w.toFloat(), h.toFloat())
        // On Live Blur the launcher's blur is the shape, and the bitmap has to be drawn on the
        // same corner: wider and the corners show untinted blur, tighter and the content stops
        // short of the blur's edge. See [LAUNCHER_BLUR_CORNER_DP] for which corner that is.
        val cornerDp = if (glass != null) {
            blurCorner
        } else {
            design.cornerRadius ?: systemCornerRadiusDp(context)
        }
        val radius = min(cornerDp * d, min(w, h) / 2f)

        // 1. The solid tile (in-app previews only).
        val night = dark
        if (tile) {
            canvas.drawColor(tileColor ?: if (night) parseColor(design.solid, Color.BLACK) else parseColor(design.solidLight, Color.WHITE))
        }

        // 1b. The glass material, between the launcher's blur and the content.
        if (glass != null) GlassMaterial.draw(canvas, rect, radius, glass, d)

        // 2. Content: pick the layout for this size, then scale it to fill the space.
        val layout = design.layoutFor(SizeClass.of(widthDp, heightDp))
        // Kept in a narrow range so text looks the same size across all widgets.
        // Grids differ between phones and launcher settings (4x6, 5x6, ...), so content scales
        // with the real size, within limits that keep text readable.
        val scale = contentScale(layout.size, widthDp, heightDp)
        val cd = d * scale
        val palette = if (blur) blurPalette(context, design.palette, glass, onLight) else {
            resolvePalette(context, if (night) design.palette else design.lightPalette, night)
        }
        val pad = (layout.padding ?: design.padding) * cd
        val engine = LayoutEngine(cd, values, palette, context, pass, w.toFloat(), h.toFloat(), onBlur = blur, cornerPx = radius)
        engine.draw(layout.root, canvas, pad, pad, w - 2 * pad, h - 2 * pad)

        // 2b. The lit line on the outline, over the content: it is about 2 dp wide and content
        // keeps clear of the edge, but a full-bleed graphic would swallow a line drawn under it.
        // Not where a design paints its own solid sky (an in-app preview on the white card):
        // there the line would only show as a white outline round it.
        // Nor on the Music widget, whose outline is lit by the song's own colour, while there is a song.
        val ownLine = design.id == Presets.MUSIC_ID && values["music.data"]?.let { "\"ask\":{" in it || "\"idle\":true" in it } == false
        if (!ownLine && !(onLight && com.widgetlab.app.engine.model.paintsOwnTile(design))) {
            glass?.edge?.let { ContourGlow.draw(canvas, rect, radius, it, d) }
        }

        // 3. Round the corners (anti-aliased) by erasing everything outside the outline. The
        // outline is the launcher's own smooth corner, not a circular arc -- see [OplusSmooth].
        val outside = Path().apply {
            OplusSmooth.addSmoothRoundRect(this, rect, radius)
            fillType = Path.FillType.INVERSE_EVEN_ODD
        }
        canvas.drawPath(outside, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
        })
        return bmp
    }

    /**
     * Colours on live blur. The glass shows the wallpaper, so the text tone, greys and accent
     * come from it. On the Home screen that backdrop is the wallpaper, which this ROM keeps
     * dark behind a blurred widget, so the text is white with a dark halo and only the accent
     * follows the wallpaper's own colour. A design's own accent (not "auto") is kept.
     *
     * [onLight] turns that around for an in-app preview, where the widget sits on a white card
     * rather than on a wallpaper: white on white is invisible, so the tones flip to ColorOS's
     * own primary ink and the halo lightens. The glass tint and the contour glow are unchanged,
     * which is the point of showing the preview at all.
     */
    private fun blurPalette(
        ctx: Context,
        p: Palette,
        glass: GlassSpec? = null,
        onLight: Boolean = false,
    ): ResolvedPalette {
        // The glass sits between the content and whatever shows through, so the accent is
        // worked out on the tinted backdrop rather than the bare one.
        val look = WallpaperAccent.blur(ctx, glass?.averageTint() ?: 0)
        val accent = if (p.accent == "auto") look.accent else parseColor(p.accent, look.accent)
        return if (onLight) {
            ResolvedPalette(
                fg = ON_LIGHT_INK,
                fg2 = 0x99000000.toInt(),
                // A wallpaper accent picked to read on dark glass is usually too pale on white,
                // so it is darkened until it carries against the card.
                accent = darkenForLight(accent),
                track = 0x1F000000,
                dark = false,
                card = 0x14000000,
                halo = 0x59FFFFFF,
            )
        } else {
            ResolvedPalette(
                fg = Color.WHITE,
                fg2 = 0xD9FFFFFF.toInt(),
                accent = accent,
                track = 0x47FFFFFF,
                dark = true,
                card = 0x24FFFFFF,
                halo = 0x66000000,
            )
        }
    }

    /** ColorOS's primary ink in light mode, measured off this ROM's own Settings page. */
    private const val ON_LIGHT_INK = 0xFF191919.toInt()

    /**
     * Pull a colour down until it carries against white.
     *
     * A wallpaper accent picked for dark glass is typically a pale tint -- nearly white, but at
     * full saturation, because that is all a tint is. Dropping only its lightness takes it
     * straight to the pure hue, so a soft pink comes back as fire-engine red. Saturation has to
     * come down with it to keep the colour the same colour at a readable weight.
     */
    private fun darkenForLight(color: Int): Int {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(color, hsl)
        hsl[1] = min(hsl[1], 0.52f)
        hsl[2] = min(hsl[2], 0.52f)
        return ColorUtils.HSLToColor(hsl)
    }

    /** The colours [design]'s content is drawn in on the Home screen, see [render]. */
    internal fun palette(ctx: Context, design: WidgetDesign, dark: Boolean, blur: Boolean, glass: GlassSpec?): ResolvedPalette =
        if (blur) blurPalette(ctx, design.palette, glass) else resolvePalette(ctx, if (dark) design.palette else design.lightPalette, dark)

    /** The colours a board is drawn in, for the debug build's export to the design canvas. */
    internal fun boardPalette(ctx: Context, designId: String, mode: String): ResolvedPalette {
        val design = com.widgetlab.app.engine.model.Presets.find(designId)!!
        return when (mode) {
            "blur" -> blurPalette(ctx, design.palette)
            "light" -> resolvePalette(ctx, design.lightPalette, false)
            else -> resolvePalette(ctx, design.palette, true)
        }
    }

    private fun resolvePalette(ctx: Context, p: Palette, dark: Boolean): ResolvedPalette {
        val auto = WallpaperAccent.accent(ctx, dark)
        return ResolvedPalette(
            fg = parseColor(p.fg, if (dark) Color.WHITE else Color.BLACK),
            fg2 = parseColor(p.fg2, if (dark) 0x8CFFFFFF.toInt() else 0x99000000.toInt()),
            accent = if (p.accent == "auto") auto else parseColor(p.accent, auto),
            track = parseColor(p.track, if (dark) 0x26FFFFFF else 0x1F000000),
            dark = dark,
        )
    }
}

/**
 * The corner the ColorOS launcher rounds a widget's live blur with, in dp. No app can read it, so
 * it is measured off a Home screen shot on a Reno 15 (ColorOS 17). Only used when a material
 * covers the whole widget.
 *
 * **20, not 6, and only because of the app's package name.** `getBlurTargetView` clips the blurred
 * view with an outline of its own, and `CardBackgroundBlurManager` rounds the blur drawable off a
 * tag set beside it. Both take `mBlurBgRadius`, which is normally
 * `i6.w(launcher, iconSize, 1, 1, false)` — the app-icon corner, span forced to 1x1, about 6 dp.
 * When `isQuickSearchWidget()` holds it is `getCornerRadius()` instead, which is
 * `i6.w(launcher, iconSize, 2, 2, false)`: the span-2x2 branch, the same call a 2x2 folder makes,
 * and 20 dp by the launcher's count (22 for our path, below). The app takes that branch by being named `com.heytap.quicksearchbox` (see
 * build.gradle.kts). Put the applicationId back and this has to go back to 6.
 *
 * The launcher calls that corner 20 dp, but its squircle and the one [OplusSmooth] draws at the
 * same number do not lie on each other: at 20 dp a tinted material (Frosted, Smoked, Obsidian,
 * Folder) showed 2-4 px of tint outside the blur round every corner. Matched on device on
 * 2026-12-15 by comparing screenshots row by row over a black wallpaper: 20 bleeds outside, 24
 * leaves an untinted sliver inside, 22 lies on the launcher's edge. Do not fit a circle to the
 * launcher's own shapes — they are smooth squircles, and a circle fit put the folder at 27 dp.
 */
const val LAUNCHER_BLUR_CORNER_DP = 22f

/** Corner radius the launcher uses for its own widgets (Android 12+), in dp. */
fun systemCornerRadiusDp(context: Context): Float {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return 22f
    val px = runCatching {
        context.resources.getDimension(android.R.dimen.system_app_widget_background_radius)
    }.getOrDefault(0f)
    val dp = px / context.resources.displayMetrics.density
    return if (dp > 0f) dp.coerceAtMost(36f) else 22f
}

internal fun parseColor(s: String, fallback: Int): Int =
    try { Color.parseColor(s) } catch (_: IllegalArgumentException) { fallback }

/**
 * Resolved colours. [dark]: the surface is dark (light content). [halo]: a soft glow of this
 * colour behind text and icons (0 = none; used on live blur).
 */
/**
 * Four steps along one colour's own hue, for a dial's wedges: far enough apart to tell at a
 * glance, close enough to stay one family, and derived from the accent rather than hard-coded,
 * so the widget keeps whatever accent it is wearing.
 *
 * Amber and yellow already mean "watch out" on a dial, so no wedge may drift into them and
 * claim something nothing measured. Which way the hue steps is therefore decided by where the
 * last wedge would land, not fixed: climbing suits a blue accent, which ends in violet, but
 * from the red this app ships with it would run orange, amber, yellow-green -- a severity
 * scale nobody asked for -- so red steps down into pink and violet instead. A green accent
 * climbs, into teal, for the same reason: dropping would take it through amber.
 *
 * An accent that is itself amber or gold has no way out: every direction either stays in the
 * band or runs into red, and both read as a scale. That one holds its hue and separates the
 * wedges by lightness alone, so four golds read as four readings rather than as a ranking.
 */
internal fun wedgeColor(base: Int, i: Int): Int {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(base, hsl)
    val inBand = hsl[0] >= AMBER_FROM && hsl[0] <= AMBER_TO
    val last = (hsl[0] + 3 * WEDGE_STEP) % 360f
    val dir = if (inBand || (last >= AMBER_FROM && last <= AMBER_TO)) {
        if (inBand) 0f else -1f
    } else 1f
    hsl[0] = (hsl[0] + dir * i * WEDGE_STEP + 360f) % 360f
    hsl[2] = (hsl[2] + i * if (inBand) 0.085f else 0.03f).coerceIn(0.30f, 0.82f)
    return ColorUtils.HSLToColor(hsl)
}

private const val WEDGE_STEP = 18f
private const val AMBER_FROM = 20f
private const val AMBER_TO = 80f

/** The same colour, lifted or dropped in lightness and kept inside what still reads as itself. */
internal fun shiftL(color: Int, dl: Float): Int {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color, hsl)
    hsl[2] = (hsl[2] + dl).coerceIn(0.26f, 0.80f)
    return ColorUtils.HSLToColor(hsl)
}

internal class ResolvedPalette(
    val fg: Int,
    val fg2: Int,
    val accent: Int,
    val track: Int,
    val dark: Boolean = true,
    val card: Int = ColorUtils.setAlphaComponent(fg, if (dark) 0x1A else 0x0F),
    val halo: Int = 0,
) {
    fun resolve(s: String): Int = when (s) {
        "@fg" -> fg
        "@fg2" -> fg2
        "@accent" -> accent
        "@track" -> track
        "@card" -> card
        // "@wedge0".."@wedge3": the dial's own colours, so a legend printed beside it out of
        // ordinary text and icons carries the same four as the wedges. They follow the accent,
        // which is what a dial left on its default colour uses as its base.
        else -> if (s.startsWith("@wedge")) wedgeColor(accent, s.removePrefix("@wedge").toIntOrNull() ?: 0)
        else parseColor(s, fg)
    }
}

/** A tiny flexbox-like layout: columns, rows, weights and alignment. All sizes in px. */
/** The value of the moon that is today's (the others show a week away, or the next full moon). */
private const val MAIN_PHASE = "{moon.phase}"

internal class LayoutEngine(
    private val d: Float,
    private val values: Map<String, String>,
    private val palette: ResolvedPalette,
    private val context: Context,
    private val pass: WidgetRenderer.Pass = WidgetRenderer.Pass.ALL,
    /** The whole widget in px. Only a bleeding graphic looks past its own box at these. */
    private val canvasW: Float = 0f,
    private val canvasH: Float = 0f,
    /** On the launcher's live blur: a drawing that paints its own background tints it instead. */
    private val onBlur: Boolean = false,
    /** The tile's corner in px, so a drawing with its own background can keep inside it. */
    private val cornerPx: Float = 0f,
) {
    /**
     * The tile's own corner radius in px: the system widget background radius, which on this
     * ROM is the radius the launcher gives a Home screen folder. Shapes drawn inside the tile
     * take the same radius, so a widget reads as one object rather than as a box with
     * differently-rounded things sitting in it.
     */
    private val tileRadius: Float by lazy {
        context.resources.getDimension(R.dimen.widget_corner)
    }

    private data class Sz(val w: Float, val h: Float)

    /** The main moon's square in px, once drawn (see [WidgetRenderer.Pass]). */
    var mainMoon: RectF? = null
        private set
    var mainPhase = 0f
        private set

    /** A design's text in the chosen language, with the values in it. A dial's rim holds several, each on its own. */
    private fun resolve(t: String) = TEMPLATE.replace(if ('|' in t) t.split('|').joinToString("|") { tr(it) } else tr(t)) {
        values[it.groupValues[1]] ?: "--"
    }
    private fun number(t: String) = resolve(t).toFloatOrNull()
    private fun progress(t: String) = ((number(t) ?: 0f) / 100f).coerceIn(0f, 1f)

    /** Containers (and drawings, and wide pills) take the parent's full cross size. */
    private fun Element.isContainer() = this is Element.Column || this is Element.Row ||
        this is Element.Graphic || (this is Element.Pill && wide)
    private fun colWeight(e: Element) = e.weight?.takeIf { it > 0f }
    private fun rowWeight(e: Element) = e.weight?.takeIf { it > 0f } ?: if (e is Element.Bar) 1f else null

    // ---------- measuring ----------

    private fun measure(e: Element, maxW: Float, maxH: Float): Sz = when (e) {
        is Element.Text -> measureText(e, maxW)
        is Element.Pill -> measurePill(e, maxW)
        // A dial is square by nature, so beside a list it asks only for as much width as it
        // has height to be tall, instead of the whole row the way every other drawing does.
        is Element.Graphic -> if (e.kind == GraphicKind.DIAL) {
            // Square by nature, and [Element.Graphic.width] caps it rather than setting it, so
            // a dial with something under it can be told to leave that room.
            min(e.width?.times(d) ?: Float.MAX_VALUE, min(maxW, maxH)).coerceAtLeast(0f).let { Sz(it, it) }
        } else {
            Sz(e.width?.let { min(it * d, maxW) } ?: maxW, min(e.height * d, maxH))
        }
        is Element.Ring -> min(e.diameter * d, min(maxW, maxH)).coerceAtLeast(0f).let { Sz(it, it) }
        is Element.Icon -> min(iconBox(e), min(maxW, maxH)).coerceAtLeast(0f).let { Sz(it, it) }
        is Element.Bar -> Sz(maxW, e.height * d)
        is Element.Spacer -> Sz(e.size * d, e.size * d)
        is Element.Column -> measureColumn(e, maxW, maxH)
        is Element.Row -> measureRow(e, maxW, maxH)
    }

    private fun measureColumn(c: Element.Column, maxW: Float, maxH: Float): Sz {
        if (c.padding > 0f) {
            val p = c.padding * d
            val inner = measureColumn(c.copy(padding = 0f), max(0f, maxW - 2 * p), max(0f, maxH - 2 * p))
            return Sz(min(inner.w + 2 * p, maxW), min(inner.h + 2 * p, maxH))
        }
        var h = c.spacing * d * max(0, c.children.size - 1)
        var w = 0f
        for (ch in c.children) {
            if (colWeight(ch) != null) {
                if (ch !is Element.Spacer) w = max(w, measure(ch, maxW, maxH).w)
                continue
            }
            val m = measure(ch, maxW, max(0f, maxH - h))
            h += m.h
            if (ch !is Element.Spacer) w = max(w, m.w)
        }
        return Sz(min(w, maxW), min(h, maxH))
    }

    private fun measureRow(r: Element.Row, maxW: Float, maxH: Float): Sz {
        var used = r.spacing * d * max(0, r.children.size - 1)
        var h = 0f
        val weighted = r.children.filter { rowWeight(it) != null }
        for (ch in r.children) {
            if (rowWeight(ch) != null) continue
            val m = measure(ch, max(0f, maxW - used), maxH)
            used += m.w
            if (ch !is Element.Spacer) h = max(h, m.h)
        }
        val total = weighted.sumOf { rowWeight(it)!!.toDouble() }.toFloat()
        val remaining = max(0f, maxW - used)
        for (ch in weighted) {
            if (ch is Element.Spacer) continue
            h = max(h, measure(ch, remaining * rowWeight(ch)!! / total, maxH).h)
        }
        return Sz(if (weighted.isNotEmpty()) maxW else min(used, maxW), min(h, maxH))
    }

    // ---------- drawing ----------

    fun draw(e: Element, c: Canvas, x: Float, y: Float, w: Float, h: Float) {
        if (w <= 0f || h <= 0f) return
        val moon = e is Element.Graphic && (e.kind == GraphicKind.MOON || e.kind == GraphicKind.MOON_STAGE)
        if (pass == WidgetRenderer.Pass.LOCATE && !moon && e !is Element.Column && e !is Element.Row) return
        when (e) {
            is Element.Text -> drawText(e, c, x, y, w)
            is Element.Pill -> drawPill(e, c, x, y, w, h)
            is Element.Graphic -> drawGraphic(e, c, x, y, w, h)
            is Element.Ring -> drawRing(e, c, x, y, w, h)
            is Element.Icon -> drawIcon(e, c, x, y, w, h)
            is Element.Bar -> drawBar(e, c, x, y, w, h)
            is Element.Spacer -> Unit
            is Element.Column -> drawColumn(e, c, x, y, w, h)
            is Element.Row -> drawRow(e, c, x, y, w, h)
        }
    }

    private fun drawColumn(col: Element.Column, c: Canvas, x0: Float, y0: Float, w0: Float, h0: Float) {
        if (pass != WidgetRenderer.Pass.LOCATE) col.background?.let { bg ->
            val r = col.radius * d
            c.drawRoundRect(RectF(x0, y0, x0 + w0, y0 + h0), r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.resolve(bg) })
        }
        val p = col.padding * d
        val x = x0 + p
        val y = y0 + p
        val w = w0 - 2 * p
        val h = h0 - 2 * p
        if (w <= 0f || h <= 0f) return
        val n = col.children.size
        val sp = col.spacing * d
        val sizes = arrayOfNulls<Sz>(n)
        var fixed = sp * max(0, n - 1)
        var totalWeight = 0f
        col.children.forEachIndexed { i, ch ->
            val wt = colWeight(ch)
            if (wt != null) {
                totalWeight += wt
                // A weighted spacer keeps its own size as a floor and shares out only what is
                // left over on top of it. That lets one layout sit tight on a widget that barely
                // fits it and open up on a taller one, instead of collapsing to nothing.
                if (ch is Element.Spacer) fixed += ch.size * d
            } else {
                measure(ch, w, max(0f, h - fixed)).also { sizes[i] = it; fixed += it.h }
            }
        }
        val remaining = max(0f, h - fixed)
        var cy = y + if (totalWeight > 0f) 0f else when (col.valign) {
            VAlign.TOP -> 0f
            VAlign.CENTER -> remaining / 2f
            VAlign.BOTTOM -> remaining
        }
        col.children.forEachIndexed { i, ch ->
            val chH = sizes[i]?.h
                ?: ((if (ch is Element.Spacer) ch.size * d else 0f)
                    + remaining * colWeight(ch)!! / totalWeight)
            val chW = when {
                ch.isContainer() || ch is Element.Bar -> w
                sizes[i] != null -> min(sizes[i]!!.w, w)
                else -> min(measure(ch, w, chH).w, w)
            }
            val cx = x + when (col.align) {
                HAlign.START -> 0f
                HAlign.CENTER -> (w - chW) / 2f
                HAlign.END -> w - chW
            }
            draw(ch, c, cx, cy, chW, chH)
            cy += chH + sp
        }
    }

    private fun drawRow(row: Element.Row, c: Canvas, x: Float, y: Float, w: Float, h: Float) {
        val n = row.children.size
        val sp = row.spacing * d
        val sizes = arrayOfNulls<Sz>(n)
        var fixed = sp * max(0, n - 1)
        var totalWeight = 0f
        row.children.forEachIndexed { i, ch ->
            val wt = rowWeight(ch)
            if (wt != null) totalWeight += wt
            else measure(ch, max(0f, w - fixed), h).also { sizes[i] = it; fixed += it.w }
        }
        val remaining = max(0f, w - fixed)
        var cx = x
        row.children.forEachIndexed { i, ch ->
            val chW = sizes[i]?.w ?: (remaining * rowWeight(ch)!! / totalWeight)
            val chH = if (ch.isContainer()) h else min((sizes[i] ?: measure(ch, chW, h)).h, h)
            val cy = y + when (row.align) {
                VAlign.TOP -> 0f
                VAlign.CENTER -> (h - chH) / 2f
                VAlign.BOTTOM -> h - chH
            }
            draw(ch, c, cx, cy, chW, chH)
            cx += chW + sp
        }
    }

    // ---------- text ----------

    private fun paintFor(t: Element.Text) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = t.size * d
        color = palette.resolve(t.color)
        typeface = typeface(t.font, t.bold)
        letterSpacing = t.letterSpacing
        halo(this)
    }

    /** The palette's halo behind whatever [p] draws, scaled with the text size. */
    private fun halo(p: Paint) {
        if (palette.halo != 0) p.setShadowLayer(HALO_DP * d, 0f, 0f, palette.halo)
    }

    private fun layoutFor(t: Element.Text, text: String, paint: TextPaint, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, max(1, width))
            .setMaxLines(max(1, t.maxLines))
            .setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(false)
            .setLineSpacing(0f, 0.92f)
            .setAlignment(
                when (t.align) {
                    HAlign.START -> Layout.Alignment.ALIGN_NORMAL
                    HAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
                    HAlign.END -> Layout.Alignment.ALIGN_OPPOSITE
                }
            )
            .build()

    private fun measureText(t: Element.Text, maxW: Float): Sz {
        val text = resolve(t.text)
        val paint = paintFor(t)
        val natural = t.width?.let { it * d }
            ?: (text.split('\n').maxOf { paint.measureText(it) } + 2f * d)
        val w = min(ceil(natural), maxW).coerceAtLeast(1f)
        val layout = layoutFor(t, text, paint, w.toInt())
        return Sz(w, layout.height.toFloat())
    }

    private fun drawText(t: Element.Text, c: Canvas, x: Float, y: Float, w: Float) {
        val text = resolve(t.text)
        val layout = layoutFor(t, text, paintFor(t), w.toInt())
        c.save()
        c.translate(x, y)
        layout.draw(c)
        c.restore()
    }

    // ---------- pill ----------

    private fun pillPaint(p: Element.Pill) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = p.size * d
        color = if (p.textColor == "auto") WallpaperAccent.onColor(palette.resolve(p.color)) else palette.resolve(p.textColor)
        typeface = typeface(FontStyle.MEDIUM, bold = false)
    }

    private fun measurePill(p: Element.Pill, maxW: Float): Sz {
        val tp = pillPaint(p)
        val fm = tp.fontMetrics
        val h = (fm.descent - fm.ascent) + p.size * d * (if (p.wide) 1.3f else 0.75f)
        val w = if (p.wide) maxW else min(maxW, tp.measureText(resolve(p.text)) + p.size * d * 1.8f)
        return Sz(w, h)
    }

    private fun drawPill(p: Element.Pill, c: Canvas, x: Float, y: Float, w: Float, h: Float) {
        val m = measurePill(p, w)
        val ph = min(h, m.h)
        val top = y + (h - ph) / 2f
        val r = RectF(x, top, x + w, top + ph)
        c.drawRoundRect(r, ph / 2f, ph / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.resolve(p.color) })
        val tp = pillPaint(p).apply { textAlign = Paint.Align.CENTER }
        val text = TextUtils.ellipsize(resolve(p.text), tp, w - p.size * d, TextUtils.TruncateAt.END).toString()
        val fm = tp.fontMetrics
        c.drawText(text, r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2f, tp)
    }

    // ---------- graphics ----------

    private fun drawGraphic(g: Element.Graphic, c: Canvas, x: Float, y: Float, w: Float, h: Float) {
        val total = number(g.total)?.takeIf { it > 0f } ?: 100f
        val value = number(g.value) ?: 0f
        val frac = (value / total).coerceIn(0f, 1f)
        when (g.kind) {
            GraphicKind.BATTERY -> {
                val bh = min(h, g.height * d)
                drawBattery(c, x, y + (h - bh) / 2f, w, bh, frac, resolve(g.flag) == "1")
            }
            GraphicKind.SUN_ARC -> drawSunArc(c, x, y, w, h, frac)
            GraphicKind.DOT_GRID -> drawDotGrid(c, x, y, w, h, value.roundToInt(), total.roundToInt(), g.columns)
            GraphicKind.SEGMENTS -> {
                val sh = min(h, g.height * d)
                drawSegments(c, x, y + (h - sh) / 2f, w, sh, frac)
            }
            GraphicKind.TICKS -> drawTicks(c, x, y, w, h, frac)
            GraphicKind.MOON -> {
                val s = min(w, h)
                drawMoon(c, x + (w - s) / 2f, y + (h - s) / 2f, s, value / total, glow = true, main = g.value == MAIN_PHASE)
            }
            GraphicKind.MOON_STAGE -> drawMoonStage(c, x, y, w, h, value / total, resolve(g.flag), total)
            GraphicKind.DAY_RULER -> drawDayRuler(c, x, y, w, h)
            GraphicKind.CORE_BARS -> drawCoreBars(c, x, y, w, h, resolve(g.value), total)
            GraphicKind.DIAL -> drawDial(g, c, x, y, w, h, total)
            GraphicKind.DRAIN_RIBBON -> {
                val board = resolve(g.labels)
                // From edge to edge, with the padding of its own drawing rather than this one's.
                if (canvasW > 0f && BatteryPainter.hasDevices(board)) {
                    BoardPainter(c, canvasW, canvasH, palette, onBlur, oneRow = h < 90f * d).draw(GraphicKind.BATTERY_RIBBON, board)
                } else drawDrainRibbon(g, c, x, y, w, h)
            }
            GraphicKind.SKY_DIAL -> drawSkyDial(g, c, x, y, w, h)
            GraphicKind.HOURS, GraphicKind.COUNTDOWN, GraphicKind.NEXT_UP, GraphicKind.DATA_USAGE,
            GraphicKind.NET_SPEED, GraphicKind.STEPS, GraphicKind.WORLD_CLOCK, GraphicKind.TOGGLES, GraphicKind.MUSIC,
            GraphicKind.BATTERY_RIBBON, GraphicKind.BATTERY_SKYLINE, GraphicKind.BATTERY_RING, GraphicKind.BATTERY_BANDS,
            GraphicKind.BATTERY_UNTIL, GraphicKind.BATTERY_FIGURES,
            GraphicKind.CITY_CLOCK, GraphicKind.CLOCK_MARKS, GraphicKind.CLOCK_ROMAN, GraphicKind.CLOCK_DIGITS,
            GraphicKind.CLOCK_ALARM, GraphicKind.WEATHER_CLOCK, GraphicKind.WEATHER_CLOCK_TWO, GraphicKind.WEATHER_CLOCK_SKY -> {
                c.save()
                c.translate(x, y)
                BoardPainter(
                    c, w, h, palette, onBlur, oneRow = g.flag == "row", cornerPx = cornerPx, still = pass == WidgetRenderer.Pass.BASE,
                ).draw(g.kind, resolve(g.value))
                c.restore()
            }
            GraphicKind.LINE_CHART -> {
                // Bleeding reaches for the widget's own edges rather than this box's, but stops
                // short on the right so the dot on the newest reading is a whole dot. Measuring
                // is untouched, so nothing laid out around the chart moves when it bleeds.
                val bx = if (g.bleed && canvasW > 0f) 0f else x
                val bw = if (g.bleed && canvasW > 0f) canvasW else w
                // Only the fill is let past the bottom. Growing the box instead would restate
                // every reading against a taller scale, dropping the line onto the widget's
                // edge where the corners cut it -- a chart that bleeds, saying something else.
                val fillBottom = if (g.bleedBottom && canvasH > 0f) canvasH else y + h
                drawLineChart(
                    c, bx, y, bw, h, resolve(g.value), resolve(g.flag), total,
                    palette.resolve(g.color), palette.resolve(g.color2), fillBottom,
                )
            }
        }
    }

    /**
     * One bar per core, side by side, each filled from the bottom to its own reading.
     *
     * A core sitting at its floor would otherwise draw as nothing at all, which reads as a
     * missing core rather than an idle one, so every bar keeps a square cap's worth of accent at
     * the bottom. Bars are sized to fill the width exactly whatever the core count, so a 6-core
     * phone and a 12-core one both come out even.
     */
    private fun drawCoreBars(c: Canvas, x: Float, y: Float, w: Float, h: Float, csv: String, total: Float) {
        val vals = csv.split(',').mapNotNull { it.trim().toFloatOrNull() }
        if (vals.isEmpty()) return
        val gap = (w * 0.028f).coerceAtLeast(1.5f * d)
        val bw = (w - gap * (vals.size - 1)) / vals.size
        if (bw <= 0f) return
        val r = min(bw / 2f, 3.5f * d)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for ((i, v) in vals.withIndex()) {
            val left = x + i * (bw + gap)
            p.color = palette.track
            c.drawRoundRect(RectF(left, y, left + bw, y + h), r, r, p)
            val frac = (v / total).coerceIn(0f, 1f)
            val lit = max(h * frac, min(bw, h))
            p.color = palette.accent
            c.drawRoundRect(RectF(left, y + h - lit, left + bw, y + h), r, r, p)
        }
    }

    /**
     * A reading per sample, oldest on the left, as one smooth line with the area under it fading
     * away. [behind] is drawn first and without a dot, so a second series reads as the envelope
     * the first one moves inside rather than as a rival line.
     */
    private fun drawLineChart(
        c: Canvas, x: Float, y: Float, w: Float, h: Float,
        csv: String, behindCsv: String, total: Float, lineColor: Int, behindColor: Int,
        /** Where the area under the line closes: the box's own foot, or the widget's. */
        fillBottom: Float,
    ) {
        val main = series(csv)
        if (main.size < 2) return
        val behind = series(behindCsv)
        if (behind.size >= 2) {
            drawSeries(c, behind, x, y, w, h, total, behindColor, 1.2f * d, 0x5E, fillBottom)
        }
        drawSeries(c, main, x, y, w, h, total, lineColor, 2f * d, 0x6E, fillBottom)
    }

    /**
     * Real readings flip about between one sample and the next, and a curve drawn through them
     * traces every flip faithfully -- which reads as noise rather than as load. One pass of a
     * weighted average settles that while leaving the peaks where they are. The newest reading
     * keeps most of its own weight, so the dot still lands on what the widget says in words.
     */
    private fun series(csv: String): List<Float> {
        val raw = csv.split(',').mapNotNull { it.trim().toFloatOrNull() }
        if (raw.size < 3) return raw
        return List(raw.size) { i ->
            val before = raw[max(0, i - 1)]
            val after = raw[min(raw.size - 1, i + 1)]
            (before + 2f * raw[i] + after) / 4f
        }
    }

    private fun drawSeries(
        c: Canvas, vals: List<Float>, x: Float, y: Float, w: Float, h: Float, total: Float,
        color: Int, stroke: Float, fillAlpha: Int, fillBottom: Float,
    ) {
        val n = vals.size
        // The stroke is centred on the line, so full scale sits half a stroke inside the box.
        val inset = stroke / 2f
        val span = (h - inset * 2).coerceAtLeast(1f)
        val px = FloatArray(n) { x + w * it / (n - 1f) }
        val py = FloatArray(n) { y + h - inset - (vals[it] / total).coerceIn(0f, 1f) * span }

        // Catmull-Rom through every sample, written as the cubics a Path understands. Tension is
        // held below 1 and the control points are kept inside the box, so a spike rounds over
        // instead of overshooting into whatever is drawn above.
        val line = Path().apply {
            moveTo(px[0], py[0])
            for (i in 0 until n - 1) {
                val x0 = px[max(0, i - 1)]; val y0 = py[max(0, i - 1)]
                val x3 = px[min(n - 1, i + 2)]; val y3 = py[min(n - 1, i + 2)]
                cubicTo(
                    px[i] + (px[i + 1] - x0) / 6f * CURVE,
                    (py[i] + (py[i + 1] - y0) / 6f * CURVE).coerceIn(y, y + h),
                    px[i + 1] - (x3 - px[i]) / 6f * CURVE,
                    (py[i + 1] - (y3 - py[i]) / 6f * CURVE).coerceIn(y, y + h),
                    px[i + 1], py[i + 1],
                )
            }
        }
        val area = Path(line).apply {
            lineTo(x + w, fillBottom)
            lineTo(x, fillBottom)
            close()
        }
        c.drawPath(area, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, y, 0f, fillBottom,
                ColorUtils.setAlphaComponent(color, fillAlpha),
                ColorUtils.setAlphaComponent(color, 0),
                Shader.TileMode.CLAMP,
            )
        })
        c.drawPath(line, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            this.color = color
        })
    }

    // ---------- moon ----------

    /**
     * The moon in an [s]-px square at ([x], [y]), lit for [phase] (0 new, 0.25 first quarter,
     * 0.5 full, 0.75 last quarter; lit from the right while waxing, as seen from the north).
     * The real surface lit as a sphere (see [MoonGlobe]), with a soft glow behind it on dark tiles.
     */
    private fun drawMoon(c: Canvas, x: Float, y: Float, s: Float, phase: Float, glow: Boolean, main: Boolean = false) {
        val cx = x + s / 2f
        val cy = y + s / 2f
        val r = s * 0.48f
        if (main && mainMoon == null) {
            mainMoon = RectF(cx - r, cy - r, cx + r, cy + r)
            mainPhase = phase
        }
        if (pass == WidgetRenderer.Pass.LOCATE) return
        if (glow && palette.dark) {
            val gr = r * 1.5f
            c.drawCircle(cx, cy, gr, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(cx, cy, gr, intArrayOf(0x24EBEBE1, 0x0FEBEBE1, 0x00EBEBE1), floatArrayOf(0.6f, 0.8f, 1f), Shader.TileMode.CLAMP)
            })
        }
        if (main && pass == WidgetRenderer.Pass.BASE) return
        val px = (r * 2f).roundToInt()
        val bmp = MoonGlobe.bitmap(context, px, phase.toDouble())
        c.drawBitmap(bmp, null, RectF(cx - r, cy - r, cx + r, cy + r), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    }

    /** The moon in the middle, with the phases in [sides] ("before,after") dimmed either side of it. */
    private fun drawMoonStage(c: Canvas, x: Float, y: Float, w: Float, h: Float, phase: Float, sides: String, total: Float) {
        // Tall boxes have height to spare: a bigger moon, with less of the neighbours showing.
        val m = min(h, w * if (h > w * 0.9f) 0.7f else 0.5f)
        val cx = x + w / 2f
        val cy = y + h / 2f
        val parts = sides.split(',').mapNotNull { it.trim().toFloatOrNull() }
        if (parts.size == 2 && w >= m * 1.5f) {
            val side = m * 0.66f
            val off = m / 2f + 14f * d + side / 2f
            for ((i, sp) in parts.withIndex()) {
                val sx = cx + (if (i == 0) -off else off) - side / 2f
                val bounds = RectF(sx - 1f, cy - side / 2f - 1f, sx + side + 1f, cy + side / 2f + 1f)
                c.saveLayerAlpha(bounds, 0x6B)
                drawMoon(c, sx, cy - side / 2f, side, sp / total, glow = false)
                c.restore()
            }
        }
        drawMoon(c, cx - m / 2f, cy - m / 2f, m, phase, glow = true, main = true)
    }

    /**
     * A day ruler like a dial: one tick per day (4 dp apart), the month names, a dot on every
     * full moon (filled) and new moon (open), and today under the marker in the middle. It fades
     * out towards both ends.
     */
    private fun drawDayRuler(c: Canvas, x: Float, y: Float, w: Float, h: Float) {
        val now = System.currentTimeMillis()
        val ppd = 4f * d
        val cx = x + w / 2f
        val half = w / 2f
        val textSize = min(10.5f * d, h * 0.32f)
        val baseline = y + h - 1.5f * d
        val tickTop = y + min(8f * d, h * 0.24f)
        val tickBottom = baseline - textSize - 3f * d
        fun fade(px: Float) = ((1f - kotlin.math.abs(px - cx) / half) / 0.36f).coerceIn(0f, 1f)
        fun alpha(color: Int, f: Float) = ColorUtils.setAlphaComponent(color, (android.graphics.Color.alpha(color) * f).roundToInt())

        val zone = java.time.ZoneId.systemDefault()
        val today = java.time.LocalDate.now(zone)
        val midnight = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayFrac = ((now - midnight) / DAY_MS).toFloat()
        val n = (half / ppd).toInt() + 1
        val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = max(1f, 0.9f * d) }
        val tickColor = ColorUtils.setAlphaComponent(palette.fg, 0x45)
        for (k in -n..n) {
            val tx = cx + (k - dayFrac) * ppd
            if (tx < x || tx > x + w) continue
            val first = today.plusDays(k.toLong()).dayOfMonth == 1
            tick.color = alpha(if (first) ColorUtils.setAlphaComponent(palette.fg, 0x80) else tickColor, fade(tx))
            c.drawLine(tx, if (first) tickTop - 2f * d else tickTop, tx, tickBottom, tick)
        }

        val label = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.textSize = textSize
            typeface = typeface(FontStyle.DEFAULT, bold = false)
            textAlign = Paint.Align.CENTER
            halo(this)
        }
        for (k in -2..2) {
            val mid = today.withDayOfMonth(15).plusMonths(k.toLong())
            val ms = mid.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            val px = cx + ((ms - now) / DAY_MS).toFloat() * ppd
            if (kotlin.math.abs(px - cx) > half - 12f * d) continue
            label.color = alpha(palette.fg2, fade(px))
            val name = mid.month.getDisplayName(java.time.format.TextStyle.SHORT_STANDALONE, Lang.locale)
            c.drawText(name, px, baseline, label)
        }

        val span = (half / ppd * DAY_MS).toLong() + 86_400_000L
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = max(1f, 1.1f * d) }
        val dr = 2.3f * d
        val dy = tickTop - dr - 2.5f * d
        for (e in com.widgetlab.app.engine.data.MoonCalc.events(now - span, now + span)) {
            val full = e.kind == com.widgetlab.app.engine.data.MoonCalc.Kind.FULL
            if (!full && e.kind != com.widgetlab.app.engine.data.MoonCalc.Kind.NEW) continue
            val px = cx + ((e.atMs - now) / DAY_MS).toFloat() * ppd
            val f = fade(px)
            if (f <= 0f || kotlin.math.abs(px - cx) < 6f * d) continue
            dot.color = alpha(palette.fg, f * 0.85f)
            dot.style = if (full) Paint.Style.FILL else Paint.Style.STROKE
            c.drawCircle(px, dy, if (full) dr else dr - dot.strokeWidth / 2f, dot)
        }

        // Today: a small triangle and a line that fades downwards.
        val tri = Path().apply {
            moveTo(cx - 5f * d, max(y, dy - dr))
            lineTo(cx + 5f * d, max(y, dy - dr))
            lineTo(cx, max(y, dy - dr) + 7f * d)
            close()
        }
        c.drawPath(tri, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.fg })
        val lineBottom = tickBottom + 4f * d
        c.drawRect(cx - d, tickTop - 2f * d, cx + d, lineBottom, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(
                0f, tickTop, 0f, lineBottom, palette.fg, ColorUtils.setAlphaComponent(palette.fg, 0), Shader.TileMode.CLAMP,
            )
        })
    }

    /**
     * A battery cell: a soft body filled to [frac] from the left (from the bottom when standing
     * up), a small cap, and a bolt while [charging]. Red when low and not charging.
     */
    private fun drawBattery(c: Canvas, x: Float, y: Float, w: Float, h: Float, frac: Float, charging: Boolean) {
        val upright = h > w * 1.15f
        val thick = if (upright) w else h
        val capT = max(2f * d, thick * 0.09f)
        val capL = thick * 0.42f
        val gap = thick * 0.06f
        val body = if (upright) RectF(x, y + capT + gap, x + w, y + h) else RectF(x, y, x + w - capT - gap, y + h)
        val cap = if (upright) {
            RectF(x + (w - capL) / 2f, y, x + (w + capL) / 2f, y + capT)
        } else {
            RectF(x + w - capT, y + (h - capL) / 2f, x + w, y + (h + capL) / 2f)
        }
        val r = thick * 0.3f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawRoundRect(body, r, r, paint.apply { color = palette.track })
        c.drawRoundRect(cap, capT / 2f, capT / 2f, paint)

        val inset = max(2f * d, thick * 0.11f)
        val inner = RectF(body.left + inset, body.top + inset, body.right - inset, body.bottom - inset)
        if (frac > 0f && inner.width() > 0f && inner.height() > 0f) {
            val ir = max(0f, r - inset)
            val fill = if (upright) {
                RectF(inner.left, inner.bottom - max(ir * 2f, inner.height() * frac), inner.right, inner.bottom)
            } else {
                RectF(inner.left, inner.top, inner.left + max(ir * 2f, inner.width() * frac), inner.bottom)
            }
            val low = frac <= 0.15f && !charging
            c.drawRoundRect(fill, ir, ir, paint.apply { color = if (low) LOW_RED else palette.accent })
        }
        if (charging) {
            val s = thick * 0.62f
            Icons.draw(c, "bolt", body.centerX() - s / 2f, body.centerY() - s / 2f, s, palette.fg, 2.4f)
        }
    }

    /** Dotted arc over a horizon, with the sun at [frac] along it and a darker band below. */
    private fun drawSunArc(c: Canvas, x: Float, y: Float, w: Float, h: Float, frac: Float) {
        val horizon = y + h * 0.80f
        val cx = x + w / 2f
        val rx = w * 0.44f
        val ry = h * 0.72f
        // Darker band under the horizon, across the drawing only.
        c.drawRect(RectF(x, horizon, x + w, y + h), Paint().apply { color = if (palette.dark) 0x2E000000 else 0x0D000000 })
        c.drawLine(x, horizon, x + w, horizon, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.track
            strokeWidth = max(1f, 0.8f * d)
        })
        val dots = 17
        val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until dots) {
            val t = i / (dots - 1f)
            val a = Math.PI * (1.0 - t)
            val px = cx + (cos(a) * rx).toFloat()
            val py = horizon - (sin(a) * ry).toFloat()
            dot.color = if (t <= frac) ColorUtils.setAlphaComponent(palette.fg, 0x99) else palette.track
            c.drawCircle(px, py, 1.3f * d, dot)
        }
        val a = Math.PI * (1.0 - frac)
        val sx = cx + (cos(a) * rx).toFloat()
        val sy = horizon - (sin(a) * ry).toFloat()
        val glow = 16f * d
        c.drawCircle(sx, sy, glow, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                sx, sy, glow,
                intArrayOf(ColorUtils.setAlphaComponent(palette.accent, 0x70), ColorUtils.setAlphaComponent(palette.accent, 0)),
                null, Shader.TileMode.CLAMP,
            )
        })
        c.drawCircle(sx, sy, 5.5f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.accent })
    }

    /** One dot per item, [columns] to a row: past ones lit, the current one white, the rest faint. */
    private fun drawDotGrid(c: Canvas, x: Float, y: Float, w: Float, h: Float, current: Int, total: Int, columns: Int) {
        val cols = if (columns <= 0) max(1, total) else columns
        val rows = max(1, ceil(total / cols.toFloat()).toInt())
        val cell = min(w / cols, h / rows)
        val r = cell * 0.36f
        val gx = x + (w - cell * cols) / 2f
        val gy = y + (h - cell * rows) / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until total) {
            val day = i + 1
            p.color = when {
                day < current -> palette.accent
                day == current -> palette.fg
                else -> palette.track
            }
            c.drawCircle(gx + (i % cols + 0.5f) * cell, gy + (i / cols + 0.5f) * cell, r, p)
        }
    }

    /** A capacity bar in small blocks, lit up to [frac]. */
    private fun drawSegments(c: Canvas, x: Float, y: Float, w: Float, h: Float, frac: Float) {
        val gap = 2.5f * d
        val target = max(6f * d, h * 0.7f)
        val n = max(4, ((w + gap) / (target + gap)).toInt())
        val sw = (w - gap * (n - 1)) / n
        val r = min(sw, h) * 0.32f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        // Whole blocks only (a cut block looks chipped); anything above zero lights one.
        val filled = if (frac <= 0f) 0 else (frac * n).roundToInt().coerceIn(1, n)
        for (i in 0 until n) {
            val left = x + i * (sw + gap)
            paint.color = if (i < filled) palette.accent else palette.track
            c.drawRoundRect(RectF(left, y, left + sw, y + h), r, r, paint)
        }
    }

    /** A row of thin upright ticks, lit up to [frac]. */
    private fun drawTicks(c: Canvas, x: Float, y: Float, w: Float, h: Float, frac: Float) {
        val tw = 2.6f * d
        val n = max(4, (w / (tw * 2.2f)).toInt())
        val step = (w - tw) / (n - 1)
        val lit = (frac * n).roundToInt()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until n) {
            p.color = if (i < lit) palette.accent else palette.track
            val left = x + i * step
            c.drawRoundRect(RectF(left, y, left + tw, y + h), tw / 2f, tw / 2f, p)
        }
    }

    private fun drawRing(r: Element.Ring, c: Canvas, x: Float, y: Float, w: Float, h: Float) {
        val s = min(w, h)
        val stroke = min(r.thickness * d, s / 4f)
        val cx = x + w / 2f
        val cy = y + h / 2f
        val rad = s / 2f - stroke / 2f
        val oval = RectF(cx - rad, cy - rad, cx + rad, cy + rad)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
        }
        c.drawArc(oval, 0f, 360f, false, p.apply { color = palette.resolve(r.track) })
        val prog = progress(r.progress)
        if (prog > 0f) c.drawArc(oval, -90f, 360f * prog, false, p.apply { color = palette.resolve(r.color) })

        r.icon?.let { name ->
            val s = (rad * 2f - stroke) * 0.5f
            Icons.draw(c, resolve(name), cx - s / 2f, cy - s / 2f, s, palette.fg, halo = palette.halo, haloRadius = HALO_DP * d)
        }
        r.label?.let { label ->
            val text = resolve(label)
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = r.labelSize * d
                color = palette.fg
                typeface = typeface(FontStyle.DEFAULT, bold = true)
                textAlign = Paint.Align.CENTER
                halo(this)
            }
            val maxText = (rad * 2f - stroke) * 0.86f
            while (tp.measureText(text) > maxText && tp.textSize > 6f * d) tp.textSize -= d
            val fm = tp.fontMetrics
            c.drawText(text, cx, cy - (fm.ascent + fm.descent) / 2f, tp)
        }
    }

    private fun iconBox(i: Element.Icon) = i.size * d * (if (i.chip) 1.8f else 1f)

    private fun drawIcon(i: Element.Icon, c: Canvas, x: Float, y: Float, w: Float, h: Float) {
        val box = min(iconBox(i), min(w, h))
        val left = x + (w - box) / 2f
        val top = y + (h - box) / 2f
        val color = palette.resolve(i.color)
        if (i.chip) {
            val r = box * 0.3f
            c.drawRoundRect(RectF(left, top, left + box, top + box), r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = ColorUtils.setAlphaComponent(color, if (palette.dark) 0x33 else 0x26)
            })
            val s = box / 1.8f
            Icons.draw(c, resolve(i.name), left + (box - s) / 2f, top + (box - s) / 2f, s, color)
        } else {
            Icons.draw(c, resolve(i.name), left, top, box, color, halo = palette.halo, haloRadius = HALO_DP * d)
        }
    }

    private fun drawBar(b: Element.Bar, c: Canvas, x: Float, y: Float, w: Float, h: Float) {
        // Bleeding reaches for the widget's own edges rather than this box's. Measuring is
        // untouched, so nothing laid out around the bar moves when it bleeds.
        val bleeding = b.bleed && canvasW > 0f
        val bx = if (bleeding) 0f else x
        val bw = if (bleeding) canvasW else w
        val bh = min(h, b.height * d)
        val top = y + (h - bh) / 2f
        // A bar that runs off both edges has no ends left to round.
        val r = if (bleeding) 0f else bh / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawRoundRect(RectF(bx, top, bx + bw, top + bh), r, r, p.apply { color = palette.resolve(b.track) })
        val prog = progress(b.progress)
        if (prog > 0f) {
            val fw = max(bh, bw * prog)
            c.drawRoundRect(RectF(bx, top, bx + fw, top + bh), r, r, p.apply { color = palette.resolve(b.color) })
        }
    }

    /**
     * Join neighbouring stretches until there are at most [maxBars] of them, shortest pair
     * first, so what gets lost is always the least of what there is to lose. Only stretches on
     * the same side of the charger are ever joined: averaging a climb with a fall would make a
     * bar that did neither.
     */
    private fun fitBars(
        spans: List<Triple<Float, Float, Boolean>>, maxBars: Int,
    ): List<Triple<Float, Float, Boolean>> {
        if (spans.size <= maxBars) return spans
        val out = spans.toMutableList()
        while (out.size > maxBars) {
            var at = -1
            var shortest = Float.MAX_VALUE
            for (i in 0 until out.size - 1) {
                if (out[i].third != out[i + 1].third) continue
                val m = out[i].first + out[i + 1].first
                if (m < shortest) {
                    shortest = m
                    at = i
                }
            }
            if (at < 0) break
            val a = out[at]
            val b = out[at + 1]
            val mins = a.first + b.first
            // Time-weighted, so a long calm stretch is not dragged up by a short sharp one.
            out[at] = Triple(mins, (a.first * a.second + b.first * b.second) / mins, a.third)
            out.removeAt(at + 1)
        }
        return out
    }

    /**
     * The last day as a ribbon of upright bars, with the heading and the badge that
     * belong to it; see [GraphicKind.DRAIN_RIBBON] for what a bar means.
     *
     * The proportions are fractions of the tile's own height rather than dp, so the same
     * drawing holds its shape at any size the launcher hands over.
     */
    private fun drawDrainRibbon(
        g: Element.Graphic, c: Canvas, x: Float, y: Float, w: Float, h: Float,
    ) {
        // minutes:rate, and a third field saying whether the phone was on the charger.
        var spans = resolve(g.value).split(',').mapNotNull { part ->
            val f = part.split(':')
            if (f.size < 2) return@mapNotNull null
            val m = f[0].trim().toFloatOrNull() ?: return@mapNotNull null
            val r = f[1].trim().toFloatOrNull() ?: return@mapNotNull null
            if (m > 0f) Triple(m, max(0f, r), f.getOrNull(2)?.trim() == "1") else null
        }
        val startMs = resolve(g.flag).trim().toLongOrNull() ?: 0L
        val totalMin = spans.sumOf { it.first.toDouble() }.toFloat()

        // A one-row tile is about a third the height of a two-row one, and the same drawing
        // cannot be shrunk into it: the caption and the scale would come out at four or five
        // dp, which is a smudge rather than a word. At that height it keeps what still reads
        // -- the level, the window beside it, and the bars -- and drops the rest.
        val compact = h < 90f * d

        // Every size here is a fraction of the tile and nothing is pinned to dp, so the whole
        // drawing scales as one piece and the preview in the app is the widget on the Home
        // screen. The fractions for the two small text sizes are deliberately generous: the
        // ones this started with put the caption under 6 dp on a 4x2, which is legible only if
        // you already know what it says.
        val heroSize = h * (if (compact) 0.42f else 0.145f)
        val capSize = h * (if (compact) 0.30f else 0.074f)
        val axisSize = if (compact) h * 0.070f else h * 0.070f

        fun text(size: Float, color: Int, bold: Boolean) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = typeface(FontStyle.DEFAULT, bold)
            halo(this)
        }

        // Nothing worth drawing yet. A phone ten minutes off the charger has no run in it to
        // read, and the few samples it does have merge into one stretch, which is not a ribbon
        // at all: with nothing to be compared against it is drawn at full strength across the
        // whole tile, and a solid slab looks like a drawing that failed rather than like a day.
        // Saying the day is still filling in is both truer and better looking.
        if (spans.isEmpty() || startMs <= 0L || totalMin < RIBBON_MIN_MINUTES) {
            val p = text(if (compact) capSize else capSize * 1.25f, palette.fg2, false).apply { textAlign = Paint.Align.CENTER }
            val words = tr("The day fills in as it goes")
            val wide = p.measureText(words)
            // Half the padding on each side is the least it keeps.
            if (wide > w * 1.1f) p.textSize *= w * 1.1f / wide
            val fm = p.fontMetrics
            c.drawText(words, x + w / 2f, y + h / 2f - (fm.ascent + fm.descent) / 2f, p)
            return
        }

        // ---- heading: the figure, the window, and the caption between them ----
        // The figure's capital top lands exactly on the padding edge, not its line box, which
        // would leave a gap wider than the one down the left.
        val heroPaint = text(heroSize, palette.fg, true)
        val hfm = heroPaint.fontMetrics
        val cap = -hfm.ascent * 0.72f
        val heroBase = y + cap
        // Where the heading's ink ends, which is what the gap above the drawing is measured
        // from. Lines count to their baselines: a line box carries air under the letters that
        // the eye does not see as part of them, and counting it made that gap read wider than
        // every other one in the tile.
        var inkBottom = heroBase

        var hx = x
        val hero = resolve(g.center).takeIf { it != "--" }.orEmpty()
        if (hero.isNotEmpty()) {
            c.drawText(hero, hx, heroBase, heroPaint)
            hx += heroPaint.measureText(hero) + h * 0.038f
        }

        // What the bars cover, top right. It outranks the caption: at every size it shows
        // whenever it clears the figure, and the caption takes whatever room is left. On a
        // two-column tile that means the caption goes -- the figure and the window together
        // answer "how full, and since when", where a squeezed half-caption answered nothing.
        val start = Instant.ofEpochMilli(startMs).atZone(ZoneId.systemDefault())
        // Named by what it covers: a phone watched for less than a day says how far back it
        // actually goes rather than claiming one it has not seen.
        val windowLabel = if (totalMin >= 23 * 60f) tr("Last 24 hours")
        else tr("Since {0}", CLOCK.format(start).lowercase(Locale.ROOT))
        val lp = text(capSize, palette.fg2, false).apply { textAlign = Paint.Align.RIGHT }
        val lw = lp.measureText(windowLabel)
        val showWindow = hx + w * 0.04f + lw <= x + w
        val labelLeft = if (showWindow) x + w - lw else x + w

        var capRight = hx
        var firstCapBase = Float.NaN
        val caption = if (compact) "" else resolve(g.centerSub).takeIf { it != "--" }.orEmpty()
        if (caption.isNotEmpty()) {
            val lines = caption.split('|')
            val room = (if (showWindow) labelLeft - w * 0.04f else x + w) - hx
            // The caption does not get shorter to suit a narrow tile. Rather than run into the
            // window it is set down far enough to fit, to 0.78 at the very most, and a line that
            // still does not fit is left out rather than clipped.
            val nominal = text(capSize, palette.fg2, false)
            val widest = lines.maxOf { nominal.measureText(it) }
            val fitted = if (widest <= room) capSize else capSize * room / widest
            val size = max(fitted, capSize * CAPTION_SQUEEZE)
            val p = text(size, palette.fg2, false)
            // Both lines together sit centred on the figure beside them.
            var ty = heroBase - cap / 2f + size * 0.19f
            for (line in lines) {
                if (room <= 0f || p.measureText(line) > room) continue
                c.drawText(line, hx, ty, p)
                if (firstCapBase.isNaN()) firstCapBase = ty
                capRight = max(capRight, hx + p.measureText(line))
                inkBottom = max(inkBottom, ty)
                ty += size * 1.18f
            }
        }
        if (showWindow) {
            // Beside a caption it reads along the caption's first line. Alone on the row -- a
            // one-row tile, or a two-column one whose caption has gone -- it centres on the
            // figure's capitals instead of hanging off their top.
            val base = if (!firstCapBase.isNaN()) firstCapBase
            else heroBase - cap / 2f - lp.fontMetrics.ascent * 0.36f
            c.drawText(windowLabel, x + w, base, lp)
            inkBottom = max(inkBottom, base)
        }

        // ---- where the drawing goes ----
        // Every gap inside the tile is one padding wide, the same one that runs round its edge:
        // the drawing starts one padding under the heading's ink and, on a two-row tile, ends
        // one padding above the scale's. These used to be fractions of the height that looked
        // about right when the tile still had an icon and a row of clock hours in it; with both
        // gone they were describing a layout that no longer existed, and the gap above the
        // drawing came out half as wide again as the padding. The tile's own edge is the canvas
        // edge, so the padding is just how far in the drawing starts.
        val inset = min(x, y)
        val swatchH = axisSize * 0.78f
        val ribbonTop = inkBottom + inset
        val ribbonBottom = if (compact) y + h else y + h - swatchH - inset
        val ribbonH = max(ribbonBottom - ribbonTop, h * 0.15f)

        // ---- the bars ----
        val gap = w * 0.0114f
        // A day holds more stretches than a narrow tile has room for. Rather than draw them
        // all as slivers, neighbours join up until every bar is wide enough to be seen -- the
        // shortest pair first, so the merge costs the least detail it can.
        spans = fitBars(spans, max(3, ((w + gap) / (h * 0.07f + gap)).toInt()))
        val barSpan = w - gap * (spans.size - 1)
        if (totalMin <= 0f || barSpan <= 0f) return
        // Scaled to the hardest stretch off the charger, so a calm day is not drawn as a hard
        // one. Charging is left out of the scale on purpose: this phone puts charge back
        // several times faster than any use takes it out, and letting a ten-minute top-up set
        // the top would wash every real stretch of the day down to the floor.
        //
        // With nothing to compare against -- one stretch, or a day that was all charger -- the
        // scale falls back to the cap on what a phone can really move, so a quiet hour comes
        // out faint and a hard one bright instead of a lone stretch coming out solid.
        val drained = spans.filter { !it.third }
        val peak = if (drained.size >= 2) max(drained.maxOf { it.second }, 0.01f) else BatteryHistory.MAX_RATE
        val top = shiftL(palette.accent, 0.07f)
        val bot = shiftL(palette.accent, -0.05f)

        val widths = FloatArray(spans.size)
        var acc = 0f
        for (i in spans.indices) {
            // The last bar takes what is left rather than its own rounded share, so the ribbon
            // ends exactly on the edge instead of a fraction of a pixel over or under it.
            widths[i] = if (i == spans.size - 1) barSpan - acc else barSpan * spans[i].first / totalMin
            acc += widths[i]
        }
        // Rounded concentrically with the tile. A shape sitting inside a rounded corner keeps
        // its curves parallel to it when its own radius is the tile's radius less the distance
        // between them; give it the tile's radius outright and a wide bar turns into an oval,
        // which is a different shape rather than a consistent one. On this ROM the tile is 84px
        // and the ribbon is inset by its padding, which leaves the bars about 40.
        // The tile's own edge is the canvas edge, so how far in the drawing sits is just x and y.
        val nested = max(tileRadius - min(x, y), ribbonH * 0.08f)

        val bp = Paint(Paint.ANTI_ALIAS_FLAG)
        // A stretch on the charger is the same bar drawn hollow: same place, same width, same
        // colour, so the ribbon still reads as one row of bars, but the eye separates filled
        // from outlined instantly and nothing has to be colour-coded to say which is which.
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            // A floor of one physical pixel, so a hollow bar on a small tile is still a line.
            strokeWidth = max(1f, h * 0.014f)
            color = palette.accent
        }
        var bx = x
        for (i in spans.indices) {
            val bw = widths[i]
            // As far as the bar has room for: a narrow one ends up a capsule, which is the
            // roundest it can be and still the same family of shape.
            val r = min(nested, min(bw, ribbonH) / 2f)
            val alpha = ((RIBBON_FLOOR + (1f - RIBBON_FLOOR) * (spans[i].second / peak)) * 255f)
                .toInt().coerceIn(0, 255)
            if (spans[i].third) {
                val half = edge.strokeWidth / 2f
                bp.shader = LinearGradient(0f, ribbonTop, 0f, ribbonTop + ribbonH, top, bot, Shader.TileMode.CLAMP)
                bp.alpha = (alpha * 0.22f).toInt().coerceIn(0, 255)
                c.drawRoundRect(bx, ribbonTop, bx + bw, ribbonTop + ribbonH, r, r, bp)
                edge.alpha = alpha
                c.drawRoundRect(
                    bx + half, ribbonTop + half, bx + bw - half, ribbonTop + ribbonH - half,
                    max(r - half, 0f), max(r - half, 0f), edge,
                )
            } else {
                bp.shader = LinearGradient(0f, ribbonTop, 0f, ribbonTop + ribbonH, top, bot, Shader.TileMode.CLAMP)
                bp.alpha = alpha
                c.drawRoundRect(bx, ribbonTop, bx + bw, ribbonTop + ribbonH, r, r, bp)
            }
            bx += bw + gap
        }
        bp.shader = null

        if (compact) return

        // ---- the scale across the bottom ----
        // What the brightness means, in the very ink the bars are drawn with: five even steps
        // from the floor to full. It replaces a row of clock hours, which said when a stretch
        // happened -- something the bars already say by their order -- while nothing on the
        // tile said what their brightness meant, so the drawing read as a shape rather than as
        // information. The row sits with its underside on the padding, like the figure's
        // capitals up top.
        run {
            val base = y + h
            val sp = text(axisSize, palette.fg2, false)
            val less = tr("Less")
            val more = tr("More")
            val moreW = sp.measureText(more)
            c.drawText(less, x, base, sp)
            c.drawText(more, x + w - moreW, base, sp)
            val side = w * 0.028f
            val left = x + sp.measureText(less) + side
            val right = x + w - moreW - side
            val step = w * 0.010f
            val sw = (right - left - step * 4f) / 5f
            if (sw > 0f) {
                val st = base - swatchH
                bp.shader = LinearGradient(0f, st, 0f, base, top, bot, Shader.TileMode.CLAMP)
                for (i in 0 until 5) {
                    bp.alpha = ((RIBBON_FLOOR + (1f - RIBBON_FLOOR) * i / 4f) * 255f).toInt().coerceIn(0, 255)
                    val sx = left + i * (sw + step)
                    c.drawRoundRect(sx, st, sx + sw, base, swatchH / 2f, swatchH / 2f, bp)
                }
                bp.shader = null
            }
        }

        // ---- the badge over the stretch that cost the most ----
        // The longest of the hard stretches, not simply the longest: the broad flat hours of
        // standby are what the ribbon already shows at a glance, and pointing at them would
        // spend the one label on the least surprising thing in the picture.
        // Only stretches off the charger are candidates: the badge says what cost you the most,
        // and a top-up costs nothing.
        val spent = spans.indices.filter { !spans[it].third }
        val heavy = spent.filter { spans[it].second >= peak * 0.6f }
        val pick = (heavy.ifEmpty { spent }).maxByOrNull { spans[it].first } ?: return
        var centre = x
        for (i in 0 until pick) centre += widths[i] + gap
        centre += widths[pick] / 2f

        // White on a pale accent is unreadable, so the badge takes the dark ink instead, the
        // same way the dial's disc does.
        val ink = if (ColorUtils.calculateLuminance(palette.accent) > 0.5) ON_LIGHT else Color.WHITE
        val pp = text(h * 0.052f, ink, true).apply { textAlign = Paint.Align.CENTER }
        val label = duration(spans[pick].first.toInt())
        val padH = h * 0.052f
        val padV = h * 0.028f
        val tw = pp.measureText(label)
        val pw = tw + padH * 2f
        val fm = pp.fontMetrics
        val ph = (fm.descent - fm.ascent) + padV * 2f
        // Kept clear of the caption on its left and the tile's edge on its right; it may slide
        // along, but the tail still has to land on the bar it is talking about, so if it cannot
        // reach that bar it is not drawn at all rather than left pointing at the wrong one.
        val lo = capRight + w * 0.03f + pw / 2f
        val hi = min(x + w, labelLeft - w * 0.02f) - pw / 2f
        // On a narrow tile the badge may be wider than the room left beside the caption, which
        // leaves no position at all. coerceIn would throw on that empty range, so the two
        // bounds are applied by hand and the badge is simply dropped when they cross.
        val cx = min(max(centre, lo), hi)
        val tail = h * 0.024f
        if (lo <= hi && cx - pw / 2f >= capRight && abs(cx - centre) <= widths[pick] / 2f) {
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.accent }
            val rect = RectF(cx - pw / 2f, y, cx + pw / 2f, y + ph)
            c.drawRoundRect(rect, ph / 2f, ph / 2f, fill)
            val point = Path().apply {
                moveTo(cx - tail, y + ph)
                lineTo(cx + tail, y + ph)
                lineTo(cx, y + ph + tail)
                close()
            }
            c.drawPath(point, fill)
            c.drawText(label, cx, y + padV - fm.ascent, pp)
        }
    }

    /**
     * The Today widget: the day as a dial. See [GraphicKind.SKY_DIAL]. Laid out the way the
     * design board lays it out: every gap down the tile is one padding, text is placed by its
     * ink (cap tops and baselines measured from the font), and every size is a fraction of the
     * tile so the drawing scales as one piece.
     */
    private fun drawSkyDial(g: Element.Graphic, c: Canvas, x0: Float, y0: Float, w: Float, h: Float) {
        val mode = g.flag
        val twoRows = mode == "square" || mode == "wide"
        val pad = h * (if (twoRows) 0.087f else 0.10f)
        val ih = h - 2 * pad
        val px = max(1f, d * 0.5f)
        fun v(k: String) = values[k]
        val ok = v("weather.state") == "ok"
        val dim = 0xC2FFFFFF.toInt()

        // ---- the colour of the hour, eased between two parts of the day ----
        val tone = (v("sky.tone") ?: "midday|midday|0").split('|')
        val tA = SKY_TONES[tone.getOrNull(0)] ?: SKY_TONES.getValue("midday")
        val tB = SKY_TONES[tone.getOrNull(1)] ?: tA
        val tt = tone.getOrNull(2)?.toFloatOrNull()?.coerceIn(0f, 1f) ?: 0f
        fun mix(i: Int) = ColorUtils.blendARGB(tA[i], tB[i], tt)
        val top = mix(0)
        val bot = mix(1)
        val bgW = if (canvasW > 0f) canvasW else x0 + w
        val bgH = if (canvasH > 0f) canvasH else y0 + h
        // On Live Blur the hour's colour is a tint over the launcher's blur rather than a slab
        // that hides it: strong enough that the tile still reads as morning, midday or night,
        // thin enough that the wallpaper moves behind it.
        // An in-app Live Blur preview sits on the white card, where clear glass and white
        // text would vanish, so there the sky is drawn in full, as on the opaque looks.
        val tint = if (onBlur && palette.dark) SKY_BLUR_ALPHA else 255
        // Everything this drawing paints runs to the tile's outline, edge to edge, whatever the
        // material. A material's lit line is drawn after the content (see render), so the band
        // running under it does not hide it.
        c.save()
        c.clipPath(Path().apply {
            OplusSmooth.addSmoothRoundRect(this, RectF(0f, 0f, bgW, bgH), cornerPx)
        })
        c.drawRect(0f, 0f, bgW, bgH, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, bgH,
                ColorUtils.setAlphaComponent(top, tint), ColorUtils.setAlphaComponent(bot, tint),
                Shader.TileMode.CLAMP,
            )
        })
        c.save()
        c.translate(x0, y0)

        fun paint(size: Float, weight: Int, color: Int = Color.WHITE) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = PhoneFonts.sans(weight)
        }
        val capBounds = android.graphics.Rect()
        fun cap(p: Paint): Float { p.getTextBounds("H", 0, 1, capBounds); return capBounds.height().toFloat() }

        // ---- the heading: the temperature, and beside it two lines set by its ink ----
        val phase = v("sky.phase") ?: phrase("Today")
        val phaseWord = tr(phase)
        val skyWord = when {
            ok -> v("weather.sky") ?: ""
            v("weather.state") == "permission" -> tr("No location")
            else -> tr("Updating")
        }
        val weekday = v("date.weekday") ?: ""
        val (lineA, lineB) = when (mode) {
            // The 2x2 keeps one word beside the figure: the sky, on its centre line.
            "square" -> skyWord to ""
            "wide" -> skyWord to weekday
            // The 4x1 stacks three lines (sky, hour, day); the 2x1 has figures, not lines.
            "strip" -> skyWord to phaseWord
            else -> "" to ""
        }
        val lineC = if (mode == "strip") weekday else ""
        // One row: the figure fills most of the row's height, and the side lines are sized to
        // what sits beside them (the 4x1 has the figures to its right, the 2x1 nothing).
        var hs = ih * (if (twoRows) 0.30f else 0.9f)
        // Two columns have room for one figure beside the temperature, three for both.
        val miniFigs = listOf(
            ((if (ok) v("weather.humidity") else null) ?: "--") to tr("Humidity"),
            ((if (ok) v("weather.aqi") else null) ?: "--") to tr("Air"),
        ).take(if (w < h * 3.2f) 1 else 2)
        if (mode == "mini") {
            // Where the row is short of room (2x1), the figure gives way rather than the figures
            // beside it: they keep their readable size, and the temperature takes what is left.
            val e0 = pad + (ih - hs * 0.72f) / 2f
            val figW = miniFigs.sumOf { max(paint(ih * MINI_NUM, 500).measureText(it.first), paint(ih * MINI_LABEL, 400).measureText(it.second)).toDouble() }.toFloat()
            val t = ((if (ok) v("weather.temp") else null) ?: "--") + "°"
            val heroAt = paint(hs, 300).apply { letterSpacing = -0.03f }.measureText(t) + paint(hs * 0.36f, 500).measureText("C") + hs * 0.02f
            val room = w - 2f * e0 - 2f * miniFigs.size * e0 * 0.66f - figW
            if (heroAt > room) hs = max(ih * 0.55f, hs * room / heroAt)
        }
        if (mode == "square" && ok) {
            // The word for the sky is longer in some languages. Where it would be cut, the
            // figure gives way a little.
            val t = (v("weather.temp") ?: "--") + "°"
            val heroAt = paint(hs, 300).apply { letterSpacing = -0.03f }.measureText(t) + paint(hs * 0.36f, 500).measureText("C") + hs * 0.02f
            val room = w - 3f * pad - paint(ih * 0.135f * 0.61f, 600).measureText(skyWord)
            if (heroAt > room) hs = max(hs * 0.8f, hs * room / heroAt)
        }
        var ds = ih * when (mode) { "square" -> 0.135f; "wide" -> 0.10f; "strip" -> 0.22f; else -> 0.15f }
        val heroP = paint(hs, 300).apply { letterSpacing = -0.03f }
        val unitP = paint(hs * 0.36f, 500)
        val temp = (if (ok) v("weather.temp") else null) ?: "--"
        // With nothing fetched yet the figure is a plain dash, without a degree or unit to float.
        val heroText = if (ok) "$temp°" else "--"
        val heroCap = cap(heroP)
        val headTop = if (twoRows) pad else pad + (ih - heroCap) / 2f
        val heroBase = headTop + heroCap
        // One row keeps one margin all round: the gap above the capitals and below the
        // baseline is also the gap at the left and right edges. A 4x1 puts the sun or moon,
        // as tall as the capitals, in front of the figure.
        // A 2x1 whose figure gave way keeps the margin the full-size figure would have had.
        val edgeE = if (mode == "mini") min(headTop, pad + (ih - cap(paint(ih * 0.9f, 300))) / 2f) else headTop
        val orbR = if (mode == "strip") heroCap / 2f else 0f
        val heroX = when (mode) { "square", "wide" -> pad; "strip" -> edgeE + 2f * orbR + edgeE; else -> edgeE }
        c.drawText(heroText, heroX, heroBase, heroP)
        val heroW = heroP.measureText(heroText)
        val unit = if (ok) v("weather.unit") ?: "C" else ""
        c.drawText(unit, heroX + heroW + hs * 0.02f, heroBase, unitP)
        val heroEnd = heroX + heroW + hs * 0.02f + unitP.measureText(unit)
        // One row: the gap after the C is a full padding, the same as round the edge.
        val sideX = heroEnd + if (twoRows) pad else edgeE

        // The forecast across the top right of the 4x2 takes the room the side lines could
        // otherwise run into, so they are fitted against it.
        val colW = ih * 0.36f
        // On the 4x1 the figures take only the room they need -- their words plus one padding
        // either side of each line -- so the side lines keep the rest rather than a fixed share.
        fun stripFigs(air: String) = listOf(
            ((if (ok) v("weather.humidity") else null) ?: "--") to tr("Humidity"),
            ((if (ok) v("weather.aqi") else null) ?: "--") to air,
        )
        fun figStart(figs: List<Pair<String, String>>): Float {
            val vP = paint(ih * STRIP_NUM, 500); val lP = paint(ih * STRIP_LABEL, 400)
            val need = figs.sumOf { max(vP.measureText(it.first), lP.measureText(it.second)).toDouble() }.toFloat() + 2f * figs.size * pad
            return w - edgeE - need
        }
        val airLong = if (ok) tr("Air · {0}", v("weather.aqi_label") ?: "") else tr("Air")
        // Three lines share the figure's height: first capitals to last baseline, each line
        // 1.35 of its size below the one before.
        if (lineC.isNotEmpty()) ds = heroCap / (2f * 1.35f + cap(paint(100f, 600)) / 100f)
        // In a language with longer words the air quality is left to its number, and then to
        // nothing at all, before the side lines are set too small to read.
        val sideNeed = maxOf(paint(ds, 600).measureText(lineA), paint(ds, 500).measureText(lineB), paint(ds, 500).measureText(lineC)) * 0.7f
        val stripFigs = listOf(stripFigs(airLong), stripFigs(tr("Air"))).firstOrNull { figStart(it) - pad - sideX >= sideNeed }
            ?: stripFigs(airLong).take(1)
        val figStart = if (mode == "strip") figStart(stripFigs) else 0f
        val sideRight = if (mode == "wide") w - pad - colW * 3f - pad
        else if (mode == "strip") figStart - pad else w - pad
        var aP = paint(ds, 600)
        var bP = paint(ds, 500, dim)
        var cP = paint(ds, 500, dim)
        val widest = maxOf(aP.measureText(lineA), bP.measureText(lineB), cP.measureText(lineC))
        if (sideX + widest > sideRight && widest > 0f) {
            // A hair under, so rounding does not leave it a fraction too long and cut it.
            ds *= ((sideRight - sideX) / widest * 0.985f).coerceIn(0.6f, 1f)
            aP = paint(ds, 600); bP = paint(ds, 500, dim); cP = paint(ds, 500, dim)
        }
        fun side(t: String, p: TextPaint, base: Float) {
            if (t.isEmpty()) return
            c.drawText(TextUtils.ellipsize(t, p, max(0f, sideRight - sideX), TextUtils.TruncateAt.END).toString(), sideX, base, p)
        }
        val baseA = if (lineB.isEmpty() && lineC.isEmpty()) headTop + heroCap / 2f + cap(aP) / 2f
        else headTop + cap(aP)
        side(lineA, aP, baseA)
        if (lineC.isNotEmpty()) {
            // The middle line sits exactly halfway, so both gaps are the same.
            side(lineB, bP, (baseA + heroBase) / 2f)
            side(lineC, cP, heroBase)
        } else side(lineB, bP, heroBase)
        val sideEnd = sideX + min(sideRight - sideX, maxOf(aP.measureText(lineA), bP.measureText(lineB), cP.measureText(lineC)))

        // ---- the figures: value over label, hairlines between, every gap the same ----
        // [centreY]: the group sits on that line instead of on [base0]. [even]: the space from
        // [fx0] to the first line is one more equal gap, so the group sits centred between
        // what comes before it and the edge.
        fun figures(
            list: List<Pair<String, String>>, fx0: Float, fx1: Float, base0: Float, ns: Float, ls: Float,
            lead: Boolean, fixedGap: Float, centreY: Float? = null, even: Boolean = false,
        ): Float {
            val vP = paint(ns, 500).apply { letterSpacing = -0.01f }
            val lP = paint(ls, 400, dim)
            val groupH = cap(vP) + ls * 0.55f + cap(lP)
            val base = if (centreY != null) centreY + groupH / 2f else base0
            val vBase = base - cap(lP) - ls * 0.55f
            val topY = vBase - cap(vP)
            val widths = list.map { max(vP.measureText(it.first), lP.measureText(it.second)) }
            val rules = list.size - 1 + if (lead) 1 else 0
            val items = list.size + rules
            val sum = widths.sum()
            val avail = fx1 - fx0
            val gap = if (fixedGap > 0f) fixedGap
            else if (even) max(0f, (avail - sum) / items)
            else if (items > 1) max(0f, (avail - sum) / (items - 1)) else 0f
            var cx = if (fixedGap > 0f) fx0 + (avail - (sum + gap * (items - 1))) / 2f
            else if (even) fx0 + gap else fx0
            val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x47FFFFFF; strokeWidth = px }
            fun drawRule() { c.drawLine(cx, topY, cx, base, rule); cx += gap }
            if (lead) drawRule()
            list.forEachIndexed { i, (value, label) ->
                if (i > 0) drawRule()
                val mid = cx + widths[i] / 2f
                c.drawText(value, mid - vP.measureText(value) / 2f, vBase, vP)
                c.drawText(label, mid - lP.measureText(label) / 2f, base, lP)
                cx += widths[i] + gap
            }
            return topY
        }
        fun fig(k: String) = (if (ok) v(k) else null) ?: "--"

        // The sun or the moon itself, with its light: on the band, and on its own in a 4x1.
        fun drawBody(kx: Float, ky: Float, kr: Float) {
        val moon = v("sky.body") == "moon"
        val morning = phase == "Morning"
        val knob = if (moon) 0xFFEEF0FF.toInt() else if (morning) 0xFFFFE7A3.toInt() else 0xFFFFF0B8.toInt()
        val edge = if (moon) 0xFFBFC4EE.toInt() else if (morning) 0xFFFFC24D.toInt() else 0xFFFFCF5C.toInt()
        // The glow is light, not paint. Real light around a bright disc drops fast just
        // off its edge and then trails away for a long way, so the falloff is a bright
        // corona (inverse-square from the rim) over a wide faint halo (exponential), pulled
        // down to exactly nothing at the outer edge. Its colour cools as it spreads: warm
        // white at the rim of the sun going to amber, silver-white at the moon going to a
        // pale blue. It is laid on with SCREEN, so it brightens what is behind it the way
        // light does instead of covering it with a flat yellow film.
        val glowR = kr * (if (moon) 3.2f else 4.0f)
        val peak = if (moon) 170f else 235f
        val near = if (moon) 0xFFF4F6FF.toInt() else 0xFFFFF4D6.toInt()
        val far = if (moon) 0xFFB8C6FF.toInt() else 0xFFFFB84D.toInt()
        val reach = glowR / kr - 1f
        fun light(xr: Float): Float = 0.5f / ((1f + 2.2f * xr) * (1f + 2.2f * xr)) + 0.5f * kotlin.math.exp(-0.85f * xr)
        val atEdge = light(reach)
        val stops = 28
        val inner = kr / glowR
        val glowCols = IntArray(stops + 2)
        val glowPos = FloatArray(stops + 2)
        glowCols[0] = ColorUtils.setAlphaComponent(near, peak.roundToInt()); glowPos[0] = 0f
        for (i in 0..stops) {
            val f = i / stops.toFloat()
            val xr = f * reach
            val k = ((light(xr) - atEdge) / (1f - atEdge)).coerceIn(0f, 1f)
            val col = ColorUtils.blendARGB(near, far, kotlin.math.sqrt(f))
            glowCols[i + 1] = ColorUtils.setAlphaComponent(col, (peak * k).roundToInt())
            glowPos[i + 1] = inner + f * (1f - inner)
        }
        c.drawCircle(kx, ky, glowR, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(kx, ky, glowR, glowCols, glowPos, Shader.TileMode.CLAMP)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        })
        c.drawCircle(kx, ky, kr, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                kx - 0.24f * kr, ky - 0.36f * kr, 1.5f * kr,
                intArrayOf(Color.WHITE, knob, edge), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP,
            )
            setShadowLayer(kr * 0.12f, 0f, kr * 0.12f, 0x2E000000)
        })
        if (moon) {
            c.save()
            c.clipPath(Path().apply { addCircle(kx, ky, kr, Path.Direction.CW) })
            c.drawCircle(kx + 0.55f * kr, ky - 0.22f * kr, kr, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorUtils.setAlphaComponent(top, 158)
            })
            val crater = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x295A5F9E }
            c.drawCircle(kx - 0.38f * kr, ky - 0.12f * kr, 0.2f * kr, crater)
            c.drawCircle(kx - 0.05f * kr, ky + 0.42f * kr, 0.14f * kr, crater)
            c.drawCircle(kx - 0.5f * kr, ky + 0.36f * kr, 0.1f * kr, crater)
            c.restore()
        }
        c.drawCircle(kx, ky, kr, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = px; color = if (moon) 0x99FFFFFF.toInt() else 0xCCFFFFFF.toInt()
        })
        }

        if (!twoRows) {
            if (mode == "strip") {
                // Centred on the figure's middle, and evenly between the lines and the edge.
                figures(
                    stripFigs, sideEnd, w - edgeE, heroBase, ih * STRIP_NUM, ih * STRIP_LABEL,
                    lead = true, fixedGap = 0f, centreY = headTop + heroCap / 2f, even = true,
                )
                drawBody(edgeE + orbR, h / 2f, orbR)
            } else {
                // 2x1 and 3x1: no lines, the figures straight after the C, one padding on,
                // sharing what is left -- shrunk to fit where the room is short.
                val list = miniFigs
                val room = w - edgeE - heroEnd
                var ns = ih * MINI_NUM
                var ls = ih * MINI_LABEL
                // Shrunk only as far as needed to leave the gaps (two a figure) at least two thirds of a padding.
                val need = list.sumOf { max(paint(ns, 500).measureText(it.first), paint(ls, 400).measureText(it.second)).toDouble() }.toFloat()
                // Floored like the other squeezes here: on a tile so narrow that even this much
                // will not fit, the figures are left out rather than drawn at no size at all.
                val k = min(1f, (room - 2f * list.size * edgeE * 0.66f) / need)
                if (k >= MINI_MIN_SCALE) {
                    ns *= k; ls *= k
                    figures(
                        list, heroEnd, w - edgeE, heroBase, ns, ls,
                        lead = true, fixedGap = 0f, centreY = headTop + heroCap / 2f, even = true,
                    )
                }
            }
            c.restore()
            c.restore()
            return
        }

        val ns = ih * 0.092f
        val ls = ih * 0.060f
        val figs = mutableListOf(
            fig("weather.humidity") to tr("Humidity"),
            fig("weather.aqi") to airLong,
            fig("weather.high") to tr("High"),
        )
        if (mode == "wide") figs += fig("weather.low") to tr("Low")
        // Words that would run into each other: the air quality is left to its number.
        val figWords = paint(ls, 400).let { p -> figs.sumOf { p.measureText(it.second).toDouble() }.toFloat() }
        if (figWords + (figs.size - 1) * pad * 0.5f > w - 2f * pad) figs[1] = fig("weather.aqi") to tr("Air")
        val figTop = figures(figs, pad, w - pad, pad + ih, ns, ls, lead = false, fixedGap = if (mode == "wide") pad * 1.5f else 0f)

        // ---- the forecast, 4x2 only: the part of the day you are in is lit ----
        if (mode == "wide") {
            val fl = ih * 0.072f
            val fs = ih * 0.12f
            val parts = listOf(phrase("Morning") to "weather.morning", phrase("Midday") to "weather.midday", phrase("Night") to "weather.night")
            parts.forEachIndexed { i, (part, key) ->
                val label = tr(part)
                val cx = w - pad - colW * (2.5f - i)
                val on = part == phase
                val col = if (on) Color.WHITE else 0x8CFFFFFF.toInt()
                val lP = paint(fl, if (on) 600 else 400, col)
                val vP = paint(fs, if (on) 500 else 400, col)
                val value = fig(key)
                c.drawText(label, cx - lP.measureText(label) / 2f, pad + cap(lP), lP)
                c.drawText(value, cx - vP.measureText(value) / 2f, heroBase, vP)
            }
        }

        // ---- the pill: the part of the day ----
        val ps = ih * 0.058f
        val ph = ps * 2.1f
        val pillTop = figTop - pad - ph
        val pP = paint(ps, 600)
        val icon = ps * 1.15f
        val pGap = ps * 0.38f
        val pPad = ps * 0.8f
        val pillW = pPad * 2 + icon + pGap + pP.measureText(phaseWord)
        val pl = w / 2f - pillW / 2f
        val pill = RectF(pl, pillTop, pl + pillW, pillTop + ph)
        c.drawRoundRect(pill, ph / 2f, ph / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x29FFFFFF })
        c.drawRoundRect(pill, ph / 2f, ph / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = px; color = 0x4DFFFFFF
        })
        drawSkyIcon(c, phase, pl + pPad, pillTop + (ph - icon) / 2f, icon)
        c.drawText(phaseWord, pl + pPad + icon + pGap, pillTop + ph / 2f + cap(pP) / 2f, pP)

        // ---- the band: the crown of a wide ring, one padding under the heading and over the pill ----
        val crown = heroBase + pad
        val inner = pillTop - pad
        val thick = inner - crown
        if (thick > 0f) {
            val half = w / 2f
            val ri = w * 1.3f
            val ro = ri + thick
            val rm = ri + thick / 2f
            val cy = crown + ro
            c.drawCircle(half, cy, ri, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x0FFFFFFF })
            c.drawCircle(half, cy, rm, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = thick
                shader = LinearGradient(
                    0f, 0f, w, 0f,
                    intArrayOf(0x75FFFFFF, 0x42FFFFFF, 0x42FFFFFF, 0x75FFFFFF),
                    floatArrayOf(0f, 0.22f, 0.78f, 1f), Shader.TileMode.CLAMP,
                )
            })
            c.drawCircle(half, cy, ro, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = px; color = 0x52FFFFFF
            })
            // Ticks spaced evenly along the arc rather than by angle, so every size reads alike.
            val step = (thick * 0.9f) / rm
            val span = kotlin.math.acos(max(-1f, -half / rm))
            val k = ((span - Math.PI.toFloat() / 2f) / step).toInt()
            val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = thick * 0.09f; strokeCap = Paint.Cap.ROUND
            }
            for (i in -k..k) {
                val t = Math.PI.toFloat() / 2f + i * step
                val r0 = rm - thick * 0.22f
                val r2 = rm + thick * 0.22f
                tick.color = if (i == 0) 0x80FFFFFF.toInt() else 0x42FFFFFF
                c.drawLine(half + cos(t) * r0, cy - sin(t) * r0, half + cos(t) * r2, cy - sin(t) * r2, tick)
            }

            // The sun or the moon, riding the middle of the band, one padding in from the sides.
            val pos = (v("sky.pos")?.toFloatOrNull() ?: 0.5f).coerceIn(0f, 1f)
            val kr = thick * 0.46f
            val lim = kotlin.math.acos(((pad + kr - half) / rm).coerceIn(-1f, 1f))
            val a = lim - pos * (2 * lim - Math.PI.toFloat())
            val kx = half + cos(a) * rm
            val ky = cy - sin(a) * rm
            drawBody(kx, ky, kr)
        }
        c.restore()
        c.restore()
    }

    /** The pill's line icon for the part of the day, in a [s]-px square at [x],[y]. */
    private fun drawSkyIcon(c: Canvas, phase: String, x: Float, y: Float, s: Float) {
        val u = s / 24f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 2f * u; strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND; color = Color.WHITE
        }
        fun px(v: Float) = x + v * u
        fun py(v: Float) = y + v * u
        when (phase) {
            "Night" -> {
                // A crescent: the outer circle with a second one cut out of its upper right.
                val path = Path().apply {
                    addCircle(px(11.5f), py(12.5f), 8f * u, Path.Direction.CW)
                    op(Path().apply { addCircle(px(16f), py(8.5f), 6.8f * u, Path.Direction.CW) }, Path.Op.DIFFERENCE)
                }
                c.drawPath(path, p)
            }
            "Morning" -> {
                // The sun half over the horizon, an arrow rising from it.
                c.drawArc(RectF(px(4f), py(10f), px(20f), py(26f)), 180f, 180f, false, p)
                c.drawLine(px(2f), py(21f), px(22f), py(21f), p)
                c.drawLine(px(12f), py(3f), px(12f), py(8f), p)
                c.drawLine(px(8.5f), py(6.5f), px(12f), py(3f), p)
                c.drawLine(px(15.5f), py(6.5f), px(12f), py(3f), p)
            }
            else -> {
                c.drawCircle(px(12f), py(12f), 4.5f * u, p)
                for (i in 0 until 8) {
                    val a = (i * 45f) * Math.PI.toFloat() / 180f
                    c.drawLine(px(12f + cos(a) * 8f), py(12f + sin(a) * 8f), px(12f + cos(a) * 10f), py(12f + sin(a) * 10f), p)
                }
            }
        }
    }

    /** "1h 45min", "45min": the badge has room for one of these and no more. */
    private fun duration(minutes: Int): String {
        val hrs = minutes / 60
        val mins = minutes % 60
        return when {
            hrs <= 0 -> tr("{0}min", mins)
            mins == 0 -> tr("{0}h", hrs)
            else -> tr("{0}h {1}min", hrs, mins)
        }
    }

    /**
     * Each reading owns an equal wedge and says its value by how far out it reaches; the rest of
     * its quarter stays as a faint track, so what is left is as readable as what is used. Angle
     * means nothing but which reading it is. Radii are fractions of the dial, so one set of
     * numbers holds from the small dial of a 2x1 up to a 2x2.
     */
    private fun drawDial(
        g: Element.Graphic, c: Canvas, x: Float, y: Float, w: Float, h: Float, total: Float,
    ) {
        val vals = resolve(g.value).split(',').mapNotNull { it.trim().toFloatOrNull() }
        if (vals.isEmpty() || total <= 0f) return
        val s = min(w, h)
        if (s < 40f * d) return
        val cx = x + w / 2f
        val cy = y + h / 2f
        val rr = s / 2f
        val rc = rr * 0.31f                       // the disc in the middle
        val r0 = rr * 0.37f                       // where every wedge starts
        val r1 = rr * 0.74f                       // where a reading at full scale reaches
        val rLabel = rr * 0.857f
        val rTick = rr * 0.99f
        val sweep = 360f / vals.size
        val gap = min(6f, sweep * 0.08f)

        // The bezel. Sixty of them, four long: a dial's frame, not a second scale -- the rings
        // below are the scale.
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
        for (i in 0 until 60) {
            val a = (i * 6f - 90f) * DEG
            val quarter = i % 15 == 0
            val len = if (quarter) rr * 0.062f else rr * 0.035f
            tp.strokeWidth = if (quarter) max(1.2f * d, rr * 0.0071f) else max(0.7f * d, rr * 0.0039f)
            tp.color = ColorUtils.setAlphaComponent(palette.fg, if (quarter) 0xA8 else 0x57)
            c.drawLine(
                cx + rTick * cos(a), cy + rTick * sin(a),
                cx + (rTick - len) * cos(a), cy + (rTick - len) * sin(a), tp,
            )
        }

        fun sector(inner: Float, outer: Float, startDeg: Float, sweepDeg: Float): Path {
            val path = Path()
            path.arcTo(RectF(cx - outer, cy - outer, cx + outer, cy + outer), startDeg, sweepDeg, true)
            path.arcTo(RectF(cx - inner, cy - inner, cx + inner, cy + inner), startDeg + sweepDeg, -sweepDeg, false)
            path.close()
            return path
        }

        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in vals.indices) {
            p.color = ColorUtils.setAlphaComponent(palette.fg, 0x12)
            c.drawPath(sector(r0, r1, i * sweep - 90f + gap / 2f, sweep - gap), p)
        }

        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(0.7f * d, rr * 0.0035f)
            color = ColorUtils.setAlphaComponent(palette.fg, 0x29)
            pathEffect = DashPathEffect(
                floatArrayOf(max(1f * d, rr * 0.0053f), max(2.6f * d, rr * 0.0177f)), 0f,
            )
        }
        for (k in RING_STOPS) c.drawCircle(cx, cy, r0 + k * (r1 - r0), ring)

        val base = palette.resolve(g.color)
        val labels = resolve(g.labels).split('|').map { it.trim() }
        for ((i, v) in vals.withIndex()) {
            val frac = (v / total).coerceIn(0f, 1f)
            // A reading of nothing still needs a sliver, or the wedge disappears and the dial
            // looks like it has three readings rather than a fourth one sitting at zero.
            val rv = max(r0 + 1.5f * d, r0 + frac * (r1 - r0))
            p.color = if (frac >= 0.8f) WARN_AMBER else wedgeColor(base, i)
            c.drawPath(sector(r0, rv, i * sweep - 90f + gap / 2f, sweep - gap), p)
        }

        val mid = { i: Int -> i * sweep + sweep / 2f }
        if (labels.any { it.isNotEmpty() }) for (i in vals.indices) {
            val text = labels.getOrNull(i).orEmpty()
            if (text.isEmpty()) continue
            if (g.labelIcons) {
                val box = rr * 0.155f
                val a = (mid(i) - 90f) * DEG
                Icons.draw(
                    c, text, cx + rLabel * cos(a) - box / 2f, cy + rLabel * sin(a) - box / 2f,
                    box, palette.fg2, halo = palette.halo, haloRadius = HALO_DP * d,
                )
            } else {
                val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    // As big as the band between the wedges and the bezel holds; a 2x2 is the
                    // only size with words on its rim, and at less than this they were unreadable.
                    textSize = rr * 0.115f
                    color = palette.fg2
                    typeface = typeface(FontStyle.DEFAULT, bold = true)
                    textAlign = Paint.Align.CENTER
                    halo(this)
                }
                val a0 = i * sweep + 2f - 90f
                val a1 = (i + 1) * sweep - 2f - 90f
                val arcLen = rLabel * (a1 - a0) * DEG
                while (paint.measureText(text) > arcLen && paint.textSize > 6.5f * d) paint.textSize -= 0.5f * d
                // Running clockwise along the bottom of a circle puts the letters upside down,
                // so the lower wedges get their path drawn the other way round instead.
                val flip = mid(i) > 90f && mid(i) < 270f
                val path = Path()
                val oval = RectF(cx - rLabel, cy - rLabel, cx + rLabel, cy + rLabel)
                if (flip) path.arcTo(oval, a1, -(a1 - a0), true) else path.arcTo(oval, a0, a1 - a0, true)
                val fm = paint.fontMetrics
                c.drawTextOnPath(text, path, 0f, -(fm.ascent + fm.descent) / 2f, paint)
            }
        }

        p.color = base
        c.drawCircle(cx, cy, rc, p)
        val big = resolve(g.center)
        if (big.isEmpty() || big == "--") return
        val on = if (ColorUtils.calculateLuminance(base) > 0.5) ON_LIGHT else Color.WHITE
        val sub = resolve(g.centerSub).takeIf { it.isNotEmpty() && it != "--" }
        val bigPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = rc * 0.62f
            color = on
            typeface = typeface(FontStyle.DEFAULT, bold = true)
            textAlign = Paint.Align.CENTER
        }
        while (bigPaint.measureText(big) > rc * 1.55f && bigPaint.textSize > 7f * d) bigPaint.textSize -= 0.5f * d
        val subSize = rc * 0.21f
        val block = bigPaint.textSize + (if (sub != null) 3f * d + subSize else 0f)
        c.drawText(big, cx, cy - block / 2f + bigPaint.textSize * 0.76f, bigPaint)
        if (sub != null) {
            val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = subSize
                color = ColorUtils.setAlphaComponent(on, 0xD1)
                typeface = typeface(FontStyle.DEFAULT, bold = false)
                textAlign = Paint.Align.CENTER
            }
            c.drawText(sub, cx, cy - block / 2f + bigPaint.textSize + 3f * d + subSize * 0.78f, subPaint)
        }
    }

    companion object {
        private const val DEG = 0.017453292f
        /** A full disk or a warm phone is worth noticing, so: amber, not red. */
        private const val WARN_AMBER = 0xFFD98C2B.toInt()
        /** Below this the 2x1 sky dial's figures would be too small to read, so they are left out. */
        private const val MINI_MIN_SCALE = 0.6f
        /** Text on a light accent disc. */
        private const val ON_LIGHT = 0xFF141413.toInt()
        private val RING_STOPS = listOf(0.25f, 0.5f, 0.75f)
        private const val LOW_RED = 0xFFFF453A.toInt()
        private const val DAY_MS = 86_400_000.0
        private const val HALO_DP = 2.5f

        /**
         * How dim the quietest bar of a drain ribbon may get. Standby is the floor, not
         * nothing: below this it stops reading as a stretch of the day and starts reading as a
         * gap in the ribbon. At 0.34 the quietest bar holds about 1.6:1 against a dark card and
         * 1.8:1 against a white one, and the brightest is still well over twice it.
         */
        private const val RIBBON_FLOOR = 0.34f

        /** As far down as the caption will be set to fit a narrow tile before a line is cut. */
        private const val CAPTION_SQUEEZE = 0.78f

        /**
         * Under this there is genuinely nothing recorded yet, and the tile says so. It is low
         * because BatteryHistory already passes over a run too short to have a shape: by the
         * time the drawing sees one this brief, it is all the phone has.
         */
        private const val RIBBON_MIN_MINUTES = 10f

        /** 7:20am, for the moment a battery run began. */
        private val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mma", Locale.US)
        /** Catmull-Rom tension. Below 1 so a spike rounds over rather than overshooting. */
        private const val CURVE = 0.78f
        /** How much of the Today tile's sky shows over the live blur, out of 255. */
        /** One-row figure sizes, as shares of the row's inner height: number, then label. */
        private const val STRIP_NUM = 0.38f
        private const val STRIP_LABEL = 0.25f
        private const val MINI_NUM = 0.42f
        private const val MINI_LABEL = 0.25f
        private const val SKY_BLUR_ALPHA = 0
        /** The Today tile's sky, top and bottom of the gradient, for each part of the day. */
        private val SKY_TONES = mapOf(
            "morning" to intArrayOf(0xFFEE6B3B.toInt(), 0xFFF6AA4C.toInt()),
            "midday" to intArrayOf(0xFF2F78FF.toInt(), 0xFF35A8FF.toInt()),
            "night" to intArrayOf(0xFF16194A.toInt(), 0xFF363C93.toInt()),
        )
        private val TEMPLATE = Regex("\\{([a-zA-Z0-9_.]+)\\}")
        private val typefaces = HashMap<String, Typeface>()

        fun typeface(f: FontStyle, bold: Boolean): Typeface = synchronized(typefaces) {
            val family = when (f) {
                FontStyle.DEFAULT -> "sans-serif"
                FontStyle.MEDIUM -> "sans-serif-medium"
                FontStyle.LIGHT -> "sans-serif-light"
                FontStyle.CONDENSED -> "sans-serif-condensed"
                FontStyle.SERIF -> "serif"
                FontStyle.MONO -> "monospace"
            }
            typefaces.getOrPut("$family/$bold") {
                Typeface.create(family, if (bold) Typeface.BOLD else Typeface.NORMAL)
            }
        }
    }
}
