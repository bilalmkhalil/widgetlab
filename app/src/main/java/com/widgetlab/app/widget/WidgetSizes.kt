package com.widgetlab.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.util.SizeF
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Where ColorOS's launcher draws a widget, on any phone and in any Home screen layout.
 *
 * It gives a widget the rectangle a large folder of that span has, which is not the whole of its
 * cells: it reaches from the edge of the first app icon to the edge of the last. With cells of
 * `cw` x `ch` px and icons of `icon` px a widget of c x r cells is drawn
 *
 *     (c - 1) * cw + icon   wide, and   (r - 1) * ch + icon   tall.
 *
 * How large a cell is depends on the screen, on the layout chosen (4x6, 4x7, 5x6, ...), and how
 * large an icon is on the owner's own setting. Nobody tells a widget any of it. What it is told is
 * a size in dp, which the launcher works out from the same numbers, so they can be had back from
 * it: see [fit]. All of this is read from ColorOS 17's launcher (`WidgetSizes`, `CellLayoutParam`,
 * `SizeSpacingConfig`, `OplusAppWidgetUtils.getPaddingHorForAlignWithIcon`) and fits what was
 * measured on two phones:
 *
 * |                              | cell      | icon | 2x2       | 4x2        |
 * |------------------------------|-----------|------|-----------|------------|
 * | Reno 15, 1256 px, 4x6        | 286 x 314 | 192  | 478 x 506 | 1050 x 506 |
 * | Find X9 Pro at 1080 px, 4x7  | 246 x 246 | 179  | 425 x 425 | 917 x 425  |
 *
 * A folder of two columns is a few px wider than that. A widget with live blur can't have it: the
 * launcher pads those by the icons (`isNeedBlurBgAndAlignWidget` in `onMeasure`), and the class
 * name that brings the blur is what turns that on. A negative margin only gets its corners cut.
 */
object WidgetSizes {
    /** Fallback when the launcher doesn't report a size: roughly a 2x2 widget. */
    val DEFAULT = 160f to 160f

    data class Box(
        /** The box to put `widget_box` at, in dp. */
        val size: Pair<Float, Float>,
        /** What to draw the bitmap at, in dp. The same, so nothing is ever scaled. */
        val render: Pair<Float, Float>,
        /** How far below the top of what the launcher leaves the widget the box sits, in px. */
        val topPx: Float,
        /** The corner the launcher rounds the live blur with, of what it is with a Reno 15's icons. */
        val corner: Float,
        /** Whether the width is only about right. It then fills what there is, and is never cut. */
        val fill: Boolean,
        /** The span this came out as; 0 by 0 when it isn't known. */
        val span: Pair<Int, Int>,
    )

    /** A Home screen layout, in px: its cells and its icons. [d] is one of the launcher's own dp. */
    internal class Grid(val d: Float, val columns: Int, val cellW: Float, val cellH: Float, val icon: Float) {
        /** How far below its cell's top an icon stands, and a widget with it. */
        val top: Float get() {
            val name = (if (columns == 5) NAME_5 else NAME) * d
            // Where a cell has no room for it the names of the apps are off, and icons stand in the middle.
            val named = cellH >= icon + name + 2 * (if (columns == 5) 4 else 7) * d - 2f
            return if (!named) (cellH - icon) / 2f else (cellH - icon - name) * if (columns == 5) 0.6f else 0.5f
        }

        fun width(c: Int) = (c - 1) * cellW + icon
        fun height(r: Int) = (r - 1) * cellH + icon
    }

    internal class Fit(val grid: Grid, val columns: Int, val rows: Int, /** Whether the icons' size came from the report too. */ val sure: Boolean)

    /** The launcher's dp in px. It goes by the screen's width, whatever display size the owner has set. */
    internal fun launcherDensity(widthPx: Int, own: Float) = when {
        widthPx == 1080 -> 3f
        widthPx in 1081..1439 -> 3.5f
        widthPx == 1440 -> 4f
        else -> own
    }

    /** As Android has a dimension of the launcher's in px. */
    private fun px(dp: Float, d: Float) = (dp * d + 0.5f).toInt()

    /** The margins at the sides of the Home screen, in dp, by its columns. 15 is for 5x9 alone. */
    private val MARGINS = listOf(4 to 16f, 5 to 10f, 5 to 15f, 3 to 30f)
    /** How much taller than wide its cells are, in dp: 4x6, 4x7, 4x5 and so on. */
    private fun taller(columns: Int) = when (columns) {
        4 -> floatArrayOf(8f, 0f, 30f)
        5 -> floatArrayOf(25f, 0f, 43f, 8f)
        else -> floatArrayOf(10f, -6f)
    }
    /** What an app's name takes of a cell's height, in dp. */
    private const val NAME = 20f
    private const val NAME_5 = 17f
    /** The least a folder's edge is from its cell's, in dp. */
    private const val LEAST = 6f
    /** What the launcher keeps clear above and below a widget, in dp. */
    private const val CLEAR = 3f
    /** The icons of a Reno 15, which the corner of the live blur was measured with, in dp. */
    private const val ICON = 192 / 3.5f

    /**
     * The layout and span that a widget said to be [w] x [h] px is in, on a screen [widthPx] wide.
     * Null if there is none.
     *
     * The launcher reports the cells less a folder's margins across, and less [CLEAR] above and
     * below down. A folder's margin is what makes the one of 2x2 as wide as it is tall,
     *
     *     (2 * cw - ch - icon) / 2,   but at least LEAST and at most (cw - icon) / 2,
     *
     * so with the cells known the icon follows from it, except where it is at its least. There the
     * icon is taken to be as large as it comes. Of several layouts that would do, the one that is
     * nearest to one the launcher really has is taken. Tried on a model of the launcher with every
     * layout, icon size and screen width it has: 4x6 and 4x7 always come out right.
     */
    internal fun fit(widthPx: Int, d: Float, w: Float, h: Float): Fit? {
        val least = px(LEAST, d)
        var best: Fit? = null
        var bestCost = Float.MAX_VALUE
        for ((columns, margin) in MARGINS) {
            val usual = if (columns == 5) 50f else 56f
            // An icon, its name and the least room around them, less the icon.
            val beside = if (columns == 5) NAME_5 + 2 * 4f else NAME + 2 * 7f
            val cw = ((widthPx - 2 * px(margin, d)) / columns).toFloat()
            for (c in 2..columns) {
                val side = (c * cw - w) / 2f
                if (side < min(least.toFloat(), (cw - 61f * d) / 2f) - 1.5f) continue
                for (r in 1..4) {
                    val ch = (h + 2 * px(CLEAR, d)) / r
                    val diff = (ch - cw) / d
                    if (diff < -8f || diff > 60f) continue
                    val off = taller(columns).minOf { abs(diff - it) }
                    fun consider(icon: Float, sure: Boolean) {
                        if (icon < 39.5f * d || icon > 61f * d || icon > cw + 1f) return
                        // How much taller the cell is than its icon and name need. It may be that they made it so.
                        val spare = (ch - icon) / d - beside
                        if (spare < -1f && off > 1f) return
                        val cost = min(off, abs(spare)) + 0.02f * abs(icon / d - usual) + (if (sure) 0f else 0.3f) +
                            (if (columns == 3) 1f else 0f) + (if (r > 2) 2f else 0f) +
                            (if (margin != 15f) 0f else if (abs(diff) > 1f && abs(spare) > 1f) 1f else 0.2f)
                        if (cost < MOST && cost < bestCost - 1e-5f) {
                            bestCost = cost
                            best = Fit(Grid(d, columns, cw, ch, icon), c, r, sure)
                        }
                    }
                    if (side >= least - 0.6f && side <= least + 2f) for (icon in floatArrayOf(usual * d, ch - beside * d)) {
                        if (2 * cw - ch - icon <= 2 * least + 3f) consider(icon, false)
                    }
                    consider(if (side < least - 0.6f || ch <= cw + 1f) cw - 2 * side else 2 * cw - ch - 2 * side, true)
                }
            }
        }
        return best
    }
    /** Further off than this it isn't a layout of ColorOS's at all. */
    private const val MOST = 3.5f

    private fun screenWidth(ctx: Context) = ctx.resources.displayMetrics.let { min(it.widthPixels, it.heightPixels) }

    /** The layout most phones have, four columns by six rows, for pictures of a widget that is on no Home screen yet. */
    private fun usual(ctx: Context): Grid {
        val width = screenWidth(ctx)
        val d = launcherDensity(width, ctx.resources.displayMetrics.density)
        val cw = ((width - 2 * px(16f, d)) / 4).toFloat()
        return Grid(d, 4, cw, cw + px(8f, d), (ICON * d).roundToInt().toFloat())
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
        val own = ctx.resources.displayMetrics.density
        val width = screenWidth(ctx)
        val d = launcherDensity(width, own)
        // The report is in the launcher's dp, what is sent to it in the phone's.
        val wPx = w * d
        val hPx = h * d
        val f = fit(width, d, wPx, hPx)
        val bw: Float
        val bh: Float
        val top: Float
        if (f != null) {
            bw = min(f.grid.width(f.columns), wPx)
            bh = min(f.grid.height(f.rows), hPx)
            top = (f.grid.top - px(CLEAR, d)).coerceIn(0f, hPx - bh)
        } else {
            // Another launcher, or a layout not known: all there is, but for a little under it.
            bw = wPx
            bh = (hPx - 12f * d).coerceAtLeast(hPx * 0.8f)
            top = (hPx - bh) / 2f
        }
        val size = bw / own to bh / own
        return Box(size, size, top, (f?.run { grid.icon / d } ?: ICON) / ICON * (d / own), f?.sure != true, (f?.columns ?: 0) to (f?.rows ?: 0))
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
        val o = AppWidgetManager.getInstance(ctx).getAppWidgetOptions(id)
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
