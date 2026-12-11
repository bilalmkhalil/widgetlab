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
import com.widgetlab.app.engine.model.SizeClass
import com.widgetlab.app.engine.model.VAlign
import com.widgetlab.app.engine.model.WidgetDesign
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

    /** Where the main moon is in [design] drawn at [widthDp]x[heightDp]: its square in dp, and its phase. */
    class MoonSpot(val rect: RectF, val phase: Float)

    /** The main moon of [design] at this size (see [Pass]), or null if it shows none. */
    fun mainMoon(context: Context, design: WidgetDesign, widthDp: Float, heightDp: Float, values: Map<String, String>): MoonSpot? {
        val d = context.resources.displayMetrics.density
        val layout = design.layoutFor(SizeClass.of(widthDp, heightDp))
        val scale = min(widthDp / layout.size.refW, heightDp / layout.size.refH).coerceIn(0.78f, 1.35f)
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
            LAUNCHER_BLUR_CORNER_DP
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
        val scale = min(widthDp / layout.size.refW, heightDp / layout.size.refH).coerceIn(0.78f, 1.35f)
        val cd = d * scale
        val palette = if (blur) blurPalette(context, design.palette, glass, onLight) else {
            resolvePalette(context, if (night) design.palette else design.lightPalette, night)
        }
        val pad = (layout.padding ?: design.padding) * cd
        val engine = LayoutEngine(cd, values, palette, context, pass, w.toFloat(), h.toFloat())
        engine.draw(layout.root, canvas, pad, pad, w - 2 * pad, h - 2 * pad)

        // 2b. The lit line on the outline, over the content: it is about 2 dp wide and content
        // keeps clear of the edge, but a full-bleed graphic would swallow a line drawn under it.
        glass?.edge?.let { ContourGlow.draw(canvas, rect, radius, it, d) }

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
 * and 20 dp here. The app takes that branch by being named `com.heytap.quicksearchbox` (see
 * build.gradle.kts). Put the applicationId back and this has to go back to 6.
 *
 * Measured by letting the widget render empty so the bare blur showed its own silhouette: the
 * curve settles about 70 px from the corner and a 20 dp round rect tracks it within a pixel or
 * two. Do not fit a circle to the launcher's own shapes — they are smooth squircles, and a circle
 * fit put the folder at 27 dp when it is 20.
 */
const val LAUNCHER_BLUR_CORNER_DP = 20f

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
) {
    private data class Sz(val w: Float, val h: Float)

    /** The main moon's square in px, once drawn (see [WidgetRenderer.Pass]). */
    var mainMoon: RectF? = null
        private set
    var mainPhase = 0f
        private set

    private fun resolve(t: String) = TEMPLATE.replace(t) { values[it.groupValues[1]] ?: "--" }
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
            val name = mid.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())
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
     * Each reading owns an equal wedge and says its value by how far out it reaches; the rest of
     * its quarter stays as a faint track, so what is left is as readable as what is used. Angle
     * means nothing but which reading it is. Radii are fractions of the dial, so one set of
     * numbers holds from a 2x2 up to a 4x4.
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
                    textSize = rr * 0.060f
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
        /** Text on a light accent disc. */
        private const val ON_LIGHT = 0xFF141413.toInt()
        private val RING_STOPS = listOf(0.25f, 0.5f, 0.75f)
        private const val LOW_RED = 0xFFFF453A.toInt()
        private const val DAY_MS = 86_400_000.0
        private const val HALO_DP = 2.5f
        /** Catmull-Rom tension. Below 1 so a spike rounds over rather than overshooting. */
        private const val CURVE = 0.78f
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
