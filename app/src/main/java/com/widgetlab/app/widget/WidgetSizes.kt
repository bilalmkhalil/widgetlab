package com.widgetlab.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.util.DisplayMetrics
import android.util.SizeF
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Where ColorOS's launcher draws a widget (OxygenOS and realme UI have the same one), on any phone
 * and in any Home screen layout.
 *
 * **Across there is nothing to work out.** The launcher pads the view a widget is in, so that it
 * reaches from the edge of the first app icon to the edge of the last, and whatever fills that view
 * is exactly as wide as what is seen of it. (It lays most widgets out larger and cuts them, but its
 * `app_widget_optimize_disable_rus_list` spares everything of com.heytap.quicksearchbox, which is
 * what the helper is called.) So `widget_box` fills the width, and can't be cut at the sides.
 *
 * **Down it does not say where to stop**: it leaves the widget its whole cells, where a folder of the
 * same span ends above the names of the apps. And a picture has to be drawn at the size it will have.
 * With cells of `cw` x `ch` px and icons of `icon` px a widget of c x r cells is
 *
 *     (c - 1) * cw + icon   wide, and   (r - 1) * ch + icon   tall.
 *
 * How large a cell is depends on the screen, the layout chosen (4x6, 4x7, 5x6, ...) and the text size
 * of the apps' names, and how large an icon is on the owner's setting. Nobody tells a widget any of
 * it. What it is told is a size in dp, which the launcher works out from the same numbers, so they can
 * be had back from it: see [fit]. All of this is read from ColorOS 17's launcher (`WidgetSizes`,
 * `CellLayoutParam`, `SizeSpacingConfig`, `OplusAppWidgetUtils.getPaddingHorForAlignWithIcon`) and
 * fits what was measured on three phones:
 *
 * |                              | cell      | icon | 2x2       | 4x2        |
 * |------------------------------|-----------|------|-----------|------------|
 * | Reno 15, 1256 px, 4x6        | 286 x 314 | 192  | 478 x 506 | 1050 x 506 |
 * | Find X9 Pro at 1080 px, 4x7  | 246 x 246 | 180  | 426 x 426 | 918 x 426  |
 * | OnePlus 12, 1440 px, 4x6     | 328 x 368 | 240  | 568 x 608 | 1224 x 608 |
 *
 * A folder of two columns is a few px wider than that. A widget with live blur can't have it: the
 * launcher pads those by the icons (`isNeedBlurBgAndAlignWidget` in `onMeasure`), and the class
 * name that brings the blur is what turns that on. A negative margin only gets its corners cut.
 */
object WidgetSizes {
    /** Fallback when the launcher doesn't report a size: roughly a 2x2 widget. */
    val DEFAULT = 160f to 160f

    data class Box(
        /** The box `widget_box` is to have, in dp. Its width is only what is expected: it fills what there is. */
        val size: Pair<Float, Float>,
        /** What to draw the bitmap at, in dp. The same, so nothing is ever scaled. */
        val render: Pair<Float, Float>,
        /** How far below the top of what the launcher leaves the widget the box sits, in px. */
        val topPx: Float,
        /** The corner the launcher rounds the live blur with, of what it is with a Reno 15's icons. */
        val corner: Float,
        /** The span this came out as; 0 by 0 when it isn't known. */
        val span: Pair<Int, Int>,
    )

    /** A Home screen layout, in px: its cells, its icons and what an app's name takes under one. [d] is one of the launcher's own dp. */
    internal class Grid(val d: Float, val columns: Int, val cellW: Float, val cellH: Float, val icon: Float, val name: Float) {
        /** How far below its cell's top an icon stands, and a widget with it. */
        val top: Float get() = (cellH - icon - name) * if (columns == 5 && name > 0f) 0.6f else 0.5f
        fun width(c: Int) = (c - 1) * cellW + icon
        fun height(r: Int) = (r - 1) * cellH + icon
    }

    internal class Fit(val grid: Grid, val columns: Int, val rows: Int, /** How unlikely it is: 0 is a layout to the px. */ val cost: Float)

    /** The launcher's dp in px. It goes by the screen's width, whatever display size the owner has set. */
    internal fun launcherDensity(widthPx: Int, own: Float) = when {
        widthPx == 1080 -> 3f
        widthPx in 1081..1439 -> 3.5f
        widthPx == 1440 -> 4f
        else -> own
    }

    /** As Android has a dimension of the launcher's in px. */
    private fun px(dp: Float, d: Float) = if (dp < 0f) -(-dp * d + 0.5f).toInt() else (dp * d + 0.5f).toInt()

    /** The margin at the sides of the Home screen, in dp, for a number of columns. [odd]: how seldom it is that one. */
    private class Margin(val columns: Int, val dp: Float, val odd: Float = 0f, val open: Boolean = false)
    private val MARGINS = listOf(
        Margin(4, 16f), Margin(5, 10f), Margin(5, 15f, 0.35f) /* 5x9 */, Margin(3, 30f, 1f),
        Margin(4, 15.5f, 0.6f), Margin(5, 11.5f, 0.6f), // a foldable, closed
        Margin(4, 12f, 0.6f), Margin(5, 12f, 0.6f), Margin(3, 12f, 1.6f), // Simple mode
        Margin(4, 10f, 0.6f, true), Margin(4, 18f, 0.6f, true), Margin(5, 4f, 0.6f, true), Margin(5, 14f, 0.6f, true), // a foldable, open
    )
    /** How much taller than wide the cells are, in dp, where the names leave it at that: 4x6, 4x7, 4x5 and so on. */
    private fun taller(columns: Int) = when (columns) {
        4 -> floatArrayOf(8f, 0f, 30f)
        5 -> floatArrayOf(25f, 0f, 43f, 8f)
        else -> floatArrayOf(10f, -6f)
    }
    /** What an app's name takes of a cell's height as it comes, in dp. The owner can make it smaller, larger or none. */
    private const val NAME = 20f
    private const val NAME_5 = 17f
    private const val NAME_LEAST = 11.5f
    private const val NAME_MOST = 36f
    /** The least room above an icon and under its name, in dp. */
    private fun around(columns: Int) = if (columns == 5) 4f else 7f
    /** The least a folder's edge is from its cell's, in dp. */
    private const val LEAST = 6f
    /** What the launcher keeps clear above and below a widget, in dp. */
    private const val CLEAR = 3f
    /** The icons of a Reno 15, which the corner of the live blur was measured with, in dp. */
    private const val ICON = 192 / 3.5f

    /**
     * The layout and span that a widget said to be [w] x [h] px is in, on a Home screen [widthPx]
     * wide. Null if nothing comes near.
     *
     * The launcher reports the cells less a folder's margins across, and less [CLEAR] above and
     * below down. A folder's margin is what makes the one of 2x2 as wide as it is tall,
     *
     *     (2 * cw - ch - icon) / 2,   but at least LEAST and at most (cw - icon) / 2,
     *
     * and a cell is as tall as its layout has it, or as its icon and name need where that is more.
     * An icon is a whole number of dp. So every layout, span and icon size is tried, and the one
     * that explains the report best is taken: nothing is ruled out for being a little off, as the
     * text size of the names is anyone's guess. Where a folder's margin is at its least the icon
     * can't be told, and the likeliest is taken; it is then up to 6 dp out, 8 on 4x5.
     *
     * Tried on a model of the launcher with every layout, and the usual icon sizes, name sizes and
     * screen widths (GridCheckReceiver): with four and five columns the span comes out right, but for
     * a few of 5x9's, and nothing is ever taller than what is shown.
     */
    internal fun fit(widthPx: Int, d: Float, w: Float, h: Float, open: Boolean = false): Fit? {
        val least = px(LEAST, d).toFloat()
        val clear = px(CLEAR, d)
        var best: Fit? = null
        for (margin in MARGINS) {
            if (margin.open && !open) continue
            val columns = margin.columns
            val usual = if (columns == 5) 50 else 56
            val few = if (columns == 5) 44 else 48
            val many = if (columns == 5) 56 else if (columns == 4) 60 else 62
            val room0 = 2 * px(around(columns), d)
            val cw = ((widthPx - 2 * px(margin.dp, d)) / columns).toFloat()
            for (c in 2..columns) {
                val side = (c * cw - w) / 2f
                if (side < -1f || side < min(least, (cw - 62f * d) / 2f) - 2f || side > cw / 2f - 18f * d) continue
                for (r in 1..4) {
                    val ch = (h + 2 * clear) / r
                    if (ch < 0.8f * cw || ch > 1.75f * cw) continue
                    val asLaidOut = taller(columns).any { abs(ch - cw - px(it, d)) <= 1.6f }
                    val base = margin.odd + (if (r > 2) 2f else 0f) + (if (abs(ch - ch.roundToInt()) > 0.2f) 1f else 0f)
                    for (dp in 40..62) {
                        val icon = (dp * d).toInt().toFloat()
                        val most = (cw - icon) / 2f
                        val name = ch - room0 - icon
                        if (most < 0f || name < -0.6f * d) continue
                        // What a folder's margin would be with such icons, and how far off that is.
                        val off = abs(side - min(max(least, (2 * cw - ch - icon) / 2f), most))
                        var cost = base + 0.04f * abs(dp - usual) + 0.1f * max(0, max(few - dp, dp - many))
                        if (off > 1.1f) cost += 1f + off / d
                        val named = name >= NAME_LEAST * d
                        cost += when {
                            asLaidOut -> if (named || name < d) 0f else 0.3f
                            name < 0.6f * d -> 0.1f
                            named && name <= NAME_MOST * d -> 0.25f + 0.03f * abs(name / d - 18.5f)
                            else -> 2f
                        }
                        if (cost < (best?.cost ?: Float.MAX_VALUE) - 1e-5f) {
                            // Where the layout has the cells taller than need be, how large the names are doesn't show.
                            val shown = if (!named) 0f else if (asLaidOut) min(name, (if (columns == 5) NAME_5 else NAME) * d) else name
                            best = Fit(Grid(d, columns, cw, ch, icon, shown), c, r, cost)
                        }
                    }
                }
            }
        }
        return best
    }

    private fun screenWidth(ctx: Context) = ctx.resources.displayMetrics.let { min(it.widthPixels, it.heightPixels) }

    /** The layout most phones have, four columns by six rows, for pictures of a widget that is on no Home screen yet. */
    private fun usual(ctx: Context): Grid {
        val width = screenWidth(ctx)
        val d = launcherDensity(width, ctx.resources.displayMetrics.density)
        val cw = ((width - 2 * px(16f, d)) / 4).toFloat()
        return Grid(d, 4, cw, cw + px(8f, d), (ICON * d).roundToInt().toFloat(), NAME * d)
    }

    /** The box a [cols]x[rows] widget is drawn in, in dp, in the usual layout. */
    fun folderBox(ctx: Context, cols: Int, rows: Int): Pair<Float, Float> {
        val d = ctx.resources.displayMetrics.density
        return usual(ctx).let { it.width(cols) / d to it.height(rows) / d }
    }

    /**
     * The box for a widget reported as [w]x[h] dp.
     *
     * Whatever comes out, it is never taller than what the launcher shows of a widget, which is
     * just what it reports: a box that is a little small looks right, one that is cut does not.
     * The launcher re-reports on every resize and every other layout, which is when this is asked again.
     */
    fun box(ctx: Context, w: Float, h: Float): Box {
        val m = ctx.resources.displayMetrics
        val own = m.density
        val width = screenWidth(ctx)
        // The report is in the launcher's dp, what is sent to it in the phone's. A foldable's launcher
        // goes by the density the phone was made with; with the right one of the two the report is
        // of whole px.
        val made = DisplayMetrics.DENSITY_DEVICE_STABLE / 160f
        fun split(d: Float) = abs(w * d - (w * d).roundToInt()) + abs(h * d - (h * d).roundToInt())
        val d = listOf(launcherDensity(width, made), made).minByOrNull { if (split(it) < 0.05f) 0f else split(it) }!!
        val wPx = w * d
        val hPx = h * d
        // A foldable's inner screen has two Home screens side by side.
        val open = width > 0.75f * max(m.widthPixels, m.heightPixels)
        val f = listOfNotNull(fit(width, d, wPx, hPx, open), if (open) fit(m.widthPixels / 2, d, wPx, hPx, true) else null).minByOrNull { it.cost }
        val bw: Float
        val bh: Float
        val top: Float
        if (f != null) {
            bw = min(f.grid.width(f.columns), wPx)
            bh = min(f.grid.height(f.rows), hPx)
            top = (f.grid.top - px(CLEAR, d)).coerceIn(0f, hPx - bh)
        } else {
            // Another launcher, or a layout like none that is known: all there is, but for a little under it.
            bw = wPx
            bh = (hPx - 12f * d).coerceAtLeast(hPx * 0.8f)
            top = (hPx - bh) / 2f
        }
        val size = bw / own to bh / own
        return Box(size, size, top, (f?.run { grid.icon / d } ?: ICON) / ICON * (d / own), (f?.columns ?: 0) to (f?.rows ?: 0))
    }

    /** One offerable size in the in-app gallery. */
    data class GridSize(val columns: Int, val rows: Int, val widthDp: Float, val heightDp: Float)

    /**
     * The sizes a widget is added at: 2x2 and 4x2, on any screen. On the Home screen it can then
     * be dragged to anything from 2x1 to 4x2 (widget_frosted_info.xml).
     */
    fun gallery(ctx: Context): List<GridSize> = listOf(2, 4).map { c ->
        folderBox(ctx, c, 2).let { (w, h) -> GridSize(c, 2, w, h) }
    }

    /** Launcher-reported size in dp (portrait: min width x max height). */
    fun sizeDp(ctx: Context, id: Int): Pair<Float, Float> {
        // None for a widget that is gone, on some.
        val o: android.os.Bundle = AppWidgetManager.getInstance(ctx).getAppWidgetOptions(id) ?: return DEFAULT
        val portrait = ctx.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        // To the px, where the others are cut to whole dp. ColorOS gives just the one.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION")
            val all = o.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES).orEmpty().filter { it.width > 0f && it.height > 0f }
            (if (portrait) all.minByOrNull { it.width } else all.maxByOrNull { it.width })?.let { return it.width to it.height }
        }
        val w = o.getInt(if (portrait) AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
        val h = o.getInt(if (portrait) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        return if (w <= 0 || h <= 0) DEFAULT else w.toFloat() to h.toFloat()
    }
}
