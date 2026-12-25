package com.widgetlab.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import kotlin.math.roundToInt

object WidgetSizes {
    /** Fallback when the launcher doesn't report a size: roughly a 2x2 widget. */
    val DEFAULT = 160f to 160f

    /**
     * Where the launcher actually draws a widget of [w]x[h] dp (its reported size).
     *
     * ColorOS gives a widget the same rectangle it gives a Home screen folder, and it is not
     * the whole cell. Measured off the live launcher on a Reno 15 (1256 px wide, 4 columns,
     * density 3.5), reading the view tree for every folder on two pages and for OPPO's own 2x2
     * widget, which all agree:
     *
     * | span | cell (the host view) | drawn box | offset in the cell |
     * |------|----------------------|-----------|--------------------|
     * | 2x2  | 572 x 628            | 506 x 506 | +33, +26           |
     * | 2x1  | 572 x 314            | 506 x 192 | +33, +26           |
     * | 1x2  | 286 x 628            | 192 x 506 | +47, +26           |
     *
     * So a cell is [CELL_W] x [CELL_H], and the box inside it is the cell less [CUT_W] across
     * (less [CUT_W_ONE_COL] when the widget is one column wide) and less [CUT_H] down. It is
     * centred horizontally and sits [TOP_PX] from the cell's top -- not centred vertically: the
     * room left under it is the caption's, whether or not a caption is drawn.
     *
     * Note which way round the two width cuts go. They depend on the COLUMN count, not the row
     * count; reading them as a one-row rule is what made our widgets too narrow.
     */
    data class Box(
        /** The box to put `widget_box` at, in dp. */
        val size: Pair<Float, Float>,
        /** What to draw the bitmap at, in dp. The same, so nothing is ever scaled. */
        val render: Pair<Float, Float>,
        /** How far below the cell's top the box sits, in px (a folder's own offset). */
        val topDp: Float,
        /** The span this came out as, for logging and for the in-app gallery. */
        val span: Pair<Int, Int>,
    )

    /**
     * The span the launcher means by a reported size of [w]x[h] dp.
     *
     * The reported size is neither the cell nor the box: it is the box's width, but very nearly
     * the whole cell's height. Rounding to the nearest cell recovers the span from either,
     * because both cuts are far smaller than a cell: a 2x2 here reports 144x173 dp = 504x605.5
     * px, which is 1.76 and 1.93 cells.
     */
    fun spanOf(ctx: Context, w: Float, h: Float): Pair<Int, Int> {
        val d = ctx.resources.displayMetrics.density
        val cols = (w * d / CELL_W).roundToInt().coerceAtLeast(1)
        val rows = (h * d / CELL_H).roundToInt().coerceAtLeast(1)
        return cols to rows
    }

    /**
     * The box a [cols]x[rows] widget is drawn in, in dp, and how far down `widget_frame` it sits.
     *
     * [TOP_PX] is measured from the CELL's top, but our root view is not at the cell's top: the
     * host has already inset it by the system's default widget padding. So the margin is what
     * is left after that, which puts the box exactly where a folder's is.
     */
    fun folderBox(ctx: Context, cols: Int, rows: Int): Triple<Float, Float, Float> {
        val d = ctx.resources.displayMetrics.density
        val cutW = if (cols <= 1) CUT_W_ONE_COL else CUT_W
        return Triple(
            (cols * CELL_W - cutW) / d,
            (rows * CELL_H - CUT_H) / d,
            TOP_PX - FRAME_PAD_TOP,
        )
    }

    /**
     * The box for a widget reported as [w]x[h] dp.
     *
     * One size, not a spread of guesses: the span comes straight out of the reported size and
     * the box straight out of the span, so there is nothing for the launcher to choose between
     * and nothing for it to scale. The launcher re-reports on every resize, which is when this
     * is asked again.
     */
    fun box(ctx: Context, w: Float, h: Float): Box {
        val (cols, rows) = spanOf(ctx, w, h)
        val (bw, bh, top) = folderBox(ctx, cols, rows)
        return Box(bw to bh, bw to bh, top, cols to rows)
    }

    /** One offerable size in the in-app gallery. */
    data class GridSize(val columns: Int, val rows: Int, val widthDp: Float, val heightDp: Float)

    /**
     * The sizes offered: 2x2 and 4x2, on any screen. One row and three columns are
     * not, by choice; the launcher can still be dragged to 3x2 on the way (widget_frosted_info.xml).
     */
    fun gallery(ctx: Context): List<GridSize> {
        return listOf(2, 4).map { c ->
            val (bw, bh, _) = folderBox(ctx, c, 2)
            GridSize(c, 2, bw, bh)
        }
    }

    /** One grid cell, in px. The host view the launcher gives a widget is a whole number of these. */
    private const val CELL_W = 286f
    private const val CELL_H = 314f

    /**
     * What the host pads us by across, in px, measured off the live launcher: `w7.c(launcher)`,
     * whose real name is `getPaddingHorForAlignWithIcon`. It lines our edges up with the app
     * icons rather than with folders, which is what ColorOS means a blurred widget to do.
     *
     * Three ways past it were tried and all failed, so do not spend time here again:
     *  - a negative margin on `widget_frame` moves the LAYOUT out to the cell but the host still
     *    clips PAINTING to its padding, which slices the rounded corners off;
     *  - `noNeedPadding()` would zero it, but only for stacked and grouped items;
     *  - stacking is refused for us outright ("the widget can't be displayed in a stack"), as the
     *    launcher's `WidgetOptimizeDisableManager` excludes the identity that grants us the blur.
     */
    const val HOST_PAD_H = 47f

    /** The same down the sides: the system's default widget padding, which the host keeps. */
    const val HOST_PAD_V = 11f

    /**
     * How much narrower than its cells our box is, in px: 2 x 47.
     *
     * A folder is cut only 66 (2 x 33), and we cannot have that. The launcher pads a widget
     * from `qb.d`, which reads the folder's own `areaIcon().mBgPadding*` and would give us 33 --
     * but only on the branch we do not take. Our provider is named
     * `com.heytap.quicksearchbox.ui.appwidgets.DesktopSearchWidgetProvider`, which is in the
     * launcher's `need_blur_background_and_align_widget_array`, and that is what gets us the
     * live blur at all. `CustomLauncherAppWidgetHostView.onMeasure` then overrides the padding
     * for exactly those widgets:
     *
     *     if (isNeedBlurBgAndAlignWidget() || isAlignWidget()) {
     *         int iC = w7.c(mLauncher);
     *         mWidgetCornerRect.set(iC, rect.top, iC, rect.bottom);
     *     }
     *
     * `w7.c` comes off the device profile and is 47 here, so the host hands us 572 - 94 = 478
     * for two columns, measured. The blur and a folder's width are the same switch: the ROM's
     * blur list holds exactly one class name, ours, and wearing it is what costs the width. We
     * keep the blur, so the width is 478 and everything else matches a folder exactly.
     */
    private const val CUT_W = 2 * HOST_PAD_H

    /**
     * The same for a one-column widget. `w7.c` takes only the launcher, not the span, so the host
     * pads every widget alike however wide it is -- measured at two columns (572 - 94 = 478) and
     * at four (1144 - 94 = 1050). A folder's own cut does vary by span; ours does not.
     */
    private const val CUT_W_ONE_COL = 2 * HOST_PAD_H


    /**
     * How much shorter than its cells the box is, in px. The same at every row count.
     *
     * Only [TOP_PX] of it is above the box; the rest is under it, which is where the launcher
     * writes a widget's or folder's caption.
     */
    private const val CUT_H = 122f

    /** How far below its cell's top a folder's box starts, in px. */
    private const val TOP_PX = 26f

    /**
     * How far below the cell's top the host has already put `widget_frame`, in px.
     *
     * `AppWidgetHostView.getDefaultPaddingForWidget` does not answer this: asked from our own
     * process it gives a larger number than the host actually applies, which drove the margin to
     * zero and left the widget 10 px high. 11 is measured off the live launcher -- the host is
     * at y=230 and our root at y=241 -- so the margin below is [TOP_PX] less this.
     */
    private const val FRAME_PAD_TOP = 11f

    /** Launcher-reported size in dp (portrait: min width x max height). */
    fun sizeDp(ctx: Context, id: Int): Pair<Float, Float> {
        val o = AppWidgetManager.getInstance(ctx).getAppWidgetOptions(id)
        val portrait = ctx.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        val w = o.getInt(if (portrait) AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
        val h = o.getInt(if (portrait) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        return if (w <= 0 || h <= 0) DEFAULT else w.toFloat() to h.toFloat()
    }
}
