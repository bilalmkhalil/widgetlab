package com.widgetlab.app.widget

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.graphics.Rect
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.heytap.quicksearchbox.ui.appwidgets.DesktopSearchWidgetProvider
import com.widgetlab.app.R
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.WidgetLook
import com.widgetlab.app.engine.data.BoardJson
import com.widgetlab.app.engine.data.DataRegistry
import com.widgetlab.app.engine.data.TogglesData
import com.widgetlab.app.engine.model.DesignJson
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.model.paintsOwnTile
import com.widgetlab.app.engine.model.showsLiveData
import com.widgetlab.app.engine.model.SizeClass
import com.widgetlab.app.engine.model.SizedLayout
import com.widgetlab.app.engine.model.WidgetDesign
import com.widgetlab.app.engine.render.BoardPainter
import com.widgetlab.app.engine.render.ToggleLayout
import com.widgetlab.app.engine.render.WallpaperAccent
import com.widgetlab.app.engine.render.WidgetRenderer
import com.widgetlab.app.engine.store.DesignRepository
import com.widgetlab.app.engine.store.WidgetStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The home screen widget. Everything it shows is one bitmap drawn by [WidgetRenderer],
 * so any design is possible. Tapping it refreshes the data.
 * The only widget type is [DesktopSearchWidgetProvider] (see there for why).
 */
open class EngineWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        LiveUpdateService.start(context)
        runAsync { WidgetUpdater.update(context, ids) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        runAsync { WidgetUpdater.update(context, intArrayOf(id)) }
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        ids.forEach {
            WidgetStore.remove(context, it)
            WidgetUpdater.forget(it)
        }
    }

    override fun onEnabled(context: Context) {
        UpdateWorker.schedule(context)
        LiveUpdateService.start(context)
    }

    override fun onDisabled(context: Context) {
        if (WidgetUpdater.ids(context).isEmpty()) {
            UpdateWorker.cancel(context)
            LiveUpdateService.stop(context)
        }
    }

    private fun runAsync(block: suspend () -> Unit) {
        val pending = goAsync()
        scope.launch {
            try { block() } finally { pending.finish() }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}

object WidgetUpdater {
    private fun provider(ctx: Context) = ComponentName(ctx, DesktopSearchWidgetProvider::class.java)

    fun ids(ctx: Context): IntArray = AppWidgetManager.getInstance(ctx).getAppWidgetIds(provider(ctx))

    private var fastKey: String? = null
    private var fastWanted = false

    /**
     * Whether anything on the home screen shows a figure that moves by the second -- today only
     * the CPU. Decided by encoding the designs in use and looking for their keys, so a design of
     * your own that shows the CPU counts too. The answer is cached against the designs in use,
     * because this is asked on every tick and encoding is not free.
     */
    fun wantsFastUpdates(ctx: Context): Boolean {
        val placed = ids(ctx)
        if (placed.isEmpty()) return false
        val designIds = placed.map { WidgetStore.resolve(ctx, it).designId }.distinct().sorted()
        val key = designIds.joinToString(",")
        synchronized(this) {
            if (key == fastKey) return fastWanted
            fastWanted = designIds.any { showsLiveData(DesignRepository.find(ctx, it)) }
            fastKey = key
            return fastWanted
        }
    }

    suspend fun updateAll(ctx: Context, force: Boolean = true) = update(ctx, ids(ctx), force)

    /** What each widget was last drawn from, so unchanged widgets aren't redrawn. */
    private val drawn = ConcurrentHashMap<Int, String>()

    /**
     * Redraws [ids]. With [force] off, a widget whose data, size and look haven't changed since
     * it was last drawn is left alone (the live updates ask every minute).
     */
    suspend fun update(ctx: Context, ids: IntArray, force: Boolean = true) = withContext(Dispatchers.Default) {
        if (ids.isEmpty()) return@withContext
        val app = ctx.applicationContext
        val values = DataRegistry.collect(app)
        val manager = AppWidgetManager.getInstance(app)
        for (id in ids) runCatching {
            val design = DesignRepository.find(app, WidgetStore.resolve(app, id).designId)
            val sig = signature(app, id, design, values)
            if (!force && drawn[id] == sig) return@runCatching
            manager.updateAppWidget(id, buildViews(app, id, design, values))
            if (app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) app.getSharedPreferences("diag", Context.MODE_PRIVATE).edit()
                .putLong("redraws_$id", app.getSharedPreferences("diag", Context.MODE_PRIVATE).getLong("redraws_$id", 0) + 1)
                .putString("options_$id", manager.getAppWidgetOptions(id).let { o ->
                    // A debug-only dump of whatever the launcher put in, of any type, so the untyped get.
                    @Suppress("DEPRECATION")
                    o.keySet().sorted().joinToString("; ") { k -> "$k=${o.get(k)}" }
                }).apply()
            drawn[id] = sig
        }.onFailure {
            // ColorOS drops app log lines; keep the last error where adb can read it (run-as).
            app.getSharedPreferences("diag", Context.MODE_PRIVATE).edit()
                .putString("error_$id", it.stackTraceToString().take(1500)).apply()
        }
    }

    fun forget(id: Int) {
        drawn.remove(id)
    }

    private val keysCache = ConcurrentHashMap<String, List<String>>()

    /**
     * The data keys ({battery.level}, ...) the widget actually shows: those of the layout used
     * at its size. Values only other sizes show (a 4x4's voltage, say) don't cause a redraw.
     */
    private fun keysOf(design: WidgetDesign, size: SizeClass): List<String> = keysCache.getOrPut("${design.id}/$size") {
        val json = DesignJson.encodeToString(SizedLayout.serializer(), design.layoutFor(size))
        Regex("""\{([A-Za-z0-9_.]+)\}""").findAll(json).map { it.groupValues[1] }.distinct().sorted().toList()
    }

    private fun signature(ctx: Context, id: Int, design: WidgetDesign, values: Map<String, String>): String {
        val (w, h) = WidgetSizes.sizeDp(ctx, id)
        val data = keysOf(design, SizeClass.of(w, h)).joinToString("|") { values[it].orEmpty() }
        val look = AppSettings.look(ctx)
        val looks = if (look == WidgetLook.LIVE_BLUR) {
            "$look ${AppSettings.variation(ctx)} ${WallpaperAccent.blur(ctx)}"
        } else {
            "$look ${WallpaperAccent.accent(ctx, true)} ${WallpaperAccent.accent(ctx, false)}"
        }
        return "${design.id} $w $h $looks $data"
    }

    /**
     * The launcher lays the widget out a bit larger than it shows it, and cuts it to a smaller
     * box aligned with the app icons, with straight edges. It doesn't say how big that box is,
     * but when a widget offers layouts for several sizes it picks the biggest that fits the box.
     * So we offer 16 sizes (see [WidgetSizes.box]); each sets `widget_box`, which holds
     * the tile (or live blur) and the content, to exactly its size, centred. The tile's rounded
     * corners then sit inside the box instead of being cut square.
     *
     * Glass: the box holds the view the launcher blurs; the content's colours follow the
     * wallpaper (dark or white text, whichever reads on it). Tile and Pure: the box's background
     * is the solid tile, with two content bitmaps, light and dark; the layout (layout/ or
     * layout-night/) shows the ones matching the phone's mode. All sizes share the same bitmaps.
     *
     * A moon design's main moon is left out of the bitmaps: the launcher draws it, as a surface
     * that turns into place each time the widget comes into view (widget_moon_spin) under the
     * phase shadow sweeping in from full moon (widget_moon_shade), both placed over the moon's spot.
     */
    internal fun buildViews(
        ctx: Context,
        id: Int,
        design: WidgetDesign,
        values: Map<String, String>,
        /** The size the launcher reported. Named only by the debug stand-in for a Home screen. */
        reported: Pair<Float, Float> = WidgetSizes.sizeDp(ctx, id),
    ): RemoteViews {
        val (reportedW, reportedH) = reported
        val box = WidgetSizes.box(ctx, reportedW, reportedH)
        // Content is drawn at the size it will be shown at (the predicted box).
        val (w, h) = box.render
        val d = ctx.resources.displayMetrics.density
        val look = AppSettings.look(ctx)
        // Live Blur alone shows the wallpaper: it takes the chosen glass material and colours
        // its content from what the blur will look like.
        val liveBlur = look == WidgetLook.LIVE_BLUR
        val ownTile = paintsOwnTile(design)
        val glass = AppSettings.glassSpec(ctx, look)
        val inert = inertIntent(ctx, id)
        // Placing views needs Android 12; before that the moon stays in the bitmap, still.
        val spot = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) WidgetRenderer.mainMoon(ctx, design, w, h, values) else null
        val pass = if (spot != null) WidgetRenderer.Pass.BASE else WidgetRenderer.Pass.ALL
        val images: List<Pair<Int, android.graphics.Bitmap>> = if (liveBlur) {
            listOf(R.id.widget_image to WidgetRenderer.render(ctx, design, w, h, d, values, tile = false, blur = true, pass = pass, glass = glass))
        } else {
            listOf(
                R.id.widget_image to WidgetRenderer.render(ctx, design, w, h, d, values, tile = false, dark = false, pass = pass),
                R.id.widget_image_dark to WidgetRenderer.render(ctx, design, w, h, d, values, tile = false, dark = true, pass = pass),
            )
        }
        // Today's shadow animation (one per 1/120 of the cycle, see tools/gen_moon_shades.py).
        val shade = spot?.let { moonShadeLayout(ctx, it.phase) }
        val layout = if (liveBlur) R.layout.widget_root_frosted else R.layout.widget_root_frosted_plain
        val tiles = when {
            liveBlur -> null
            look == WidgetLook.SOLID -> AppSettings.tileColor(ctx, look, false)!! to AppSettings.tileColor(ctx, look, true)!!
            else -> null // Dynamic Color: set from resources below, resolved by the launcher
        }

        val buttons = buttons(ctx, id, design, values, w, h, oneRow = SizeClass.of(w, h).let { it == SizeClass.MINI || it == SizeClass.STRIP })

        val debug = ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        fun views(boxW: Float?, boxH: Float?) = RemoteViews(ctx.packageName, layout).apply {
            if (boxW != null && boxH != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setViewLayoutWidth(R.id.widget_box, boxW, TypedValue.COMPLEX_UNIT_DIP)
                setViewLayoutHeight(R.id.widget_box, boxH, TypedValue.COMPLEX_UNIT_DIP)
                // Not centred in the cell: a folder sits this far below its top, and the rest of
                // the cut stays under it. widget_box's gravity is top|center_horizontal.
                setViewLayoutMargin(R.id.widget_box, RemoteViews.MARGIN_TOP, box.topDp, TypedValue.COMPLEX_UNIT_PX)
            }
            for ((view, bitmap) in images) {
                setImageViewBitmap(view, bitmap)
                // Debug builds name the size the launcher picked, for measuring (uiautomator).
                setContentDescription(view, if (debug && boxW != null) "${design.name} @${boxW}x$boxH" else design.name)
                setOnClickPendingIntent(view, inert)
            }
            for ((i, view) in TAP_VIEWS.withIndex()) {
                val b = buttons.getOrNull(i)
                if (b == null || boxW == null) {
                    setViewVisibility(view, View.GONE)
                    continue
                }
                setViewVisibility(view, View.VISIBLE)
                setViewLayoutWidth(view, b.rect.width(), TypedValue.COMPLEX_UNIT_DIP)
                setViewLayoutHeight(view, b.rect.height(), TypedValue.COMPLEX_UNIT_DIP)
                setViewLayoutMargin(view, RemoteViews.MARGIN_LEFT, b.rect.left, TypedValue.COMPLEX_UNIT_DIP)
                setViewLayoutMargin(view, RemoteViews.MARGIN_TOP, b.rect.top, TypedValue.COMPLEX_UNIT_DIP)
                setContentDescription(view, b.label)
                setOnClickPendingIntent(view, b.tap)
            }
            if (spot != null && shade != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // The bitmap is fitted (centred) into the box; the moon goes where it lands.
                val bw = boxW ?: w
                val bh = boxH ?: h
                val k = min(bw / w, bh / h)
                val left = (bw - w * k) / 2f + spot.rect.left * k
                val top = (bh - h * k) / 2f + spot.rect.top * k
                val size = spot.rect.width() * k
                for (v in intArrayOf(R.id.widget_moon_spin, R.id.widget_moon_shade)) {
                    setViewVisibility(v, View.VISIBLE)
                    setViewLayoutWidth(v, size, TypedValue.COMPLEX_UNIT_DIP)
                    setViewLayoutHeight(v, size, TypedValue.COMPLEX_UNIT_DIP)
                    setViewLayoutMargin(v, RemoteViews.MARGIN_LEFT, left, TypedValue.COMPLEX_UNIT_DIP)
                    setViewLayoutMargin(v, RemoteViews.MARGIN_TOP, top, TypedValue.COMPLEX_UNIT_DIP)
                }
                // A stable id: later updates with the same phase reuse the view, so the sweep
                // plays when the widget comes into view, not on every redraw. The launcher only
                // reuses it after removeAllViews; without that each redraw (every minute, for
                // the clock) stacked another shadow on top until the moon was all black.
                removeAllViews(R.id.widget_moon_shade)
                addStableView(R.id.widget_moon_shade, RemoteViews(ctx.packageName, shade), 1)
                setOnClickPendingIntent(R.id.widget_moon_shade, inert)
            } else {
                setViewVisibility(R.id.widget_moon_spin, View.GONE)
                setViewVisibility(R.id.widget_moon_shade, View.GONE)
                removeAllViews(R.id.widget_moon_shade)
            }
            // The tile colours, light and dark. A design that paints its own sky goes on no
            // tile at all, so its own anti-aliased corner is the only edge there is.
            if (!liveBlur && ownTile && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setColorStateList(
                    R.id.widget_box, "setBackgroundTintList",
                    ColorStateList.valueOf(android.graphics.Color.TRANSPARENT),
                    ColorStateList.valueOf(android.graphics.Color.TRANSPARENT),
                )
            } else if (tiles != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setColorStateList(
                    R.id.widget_box, "setBackgroundTintList",
                    ColorStateList.valueOf(tiles.first),
                    ColorStateList.valueOf(tiles.second),
                )
            } else if (look == WidgetLook.DYNAMIC_COLOR && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Android's wallpaper colours, light or dark (values-v31, values-night-v31).
                setColorStateList(R.id.widget_box, "setBackgroundTintList", R.color.widget_dynamic)
            }
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return views(null, null)
        // Debug measuring mode (see debug/CalibrateReceiver): the tile fills the whole layout.
        if (debug && ctx.getSharedPreferences("diag", Context.MODE_PRIVATE).getBoolean("calibrate", false)) {
            return views(null, null)
        }
        return views(box.size.first, box.size.second)
    }

    private val TAP_VIEWS = intArrayOf(R.id.widget_tap_0, R.id.widget_tap_1, R.id.widget_tap_2, R.id.widget_tap_3)

    /** A button on the widget: where it is in the box, in dp, and what a tap on it does. */
    private class Button(val rect: android.graphics.RectF, val label: String, val tap: PendingIntent)

    /** The Toggles widget's buttons, in the same places the drawing puts them. */
    private fun buttons(
        ctx: Context, id: Int, design: WidgetDesign, values: Map<String, String>, w: Float, h: Float, oneRow: Boolean,
    ): List<Button> {
        if (design.id != Presets.TOGGLES_ID) return emptyList()
        val data = values["toggles.data"]?.let {
            runCatching { BoardJson.decodeFromString(TogglesData.serializer(), it) }.getOrNull()
        } ?: return emptyList()
        val bh = if (oneRow) BoardPainter.ONE else BoardPainter.TWO
        val k = h / bh
        return ToggleLayout.spots(data, w / k, bh).mapNotNull { s ->
            val item = data.items.firstOrNull { it.key == s.key } ?: return@mapNotNull null
            Button(
                android.graphics.RectF(s.x * k, s.y * k, (s.x + s.w) * k, (s.y + s.h) * k),
                "${item.label}, ${item.state}", ToggleTaps.intent(ctx, id, s.key, data.canSilence),
            )
        }
    }

    /** layout/moon_shade_NNN for [phase] (0 new, 0.5 full). */
    @SuppressLint("DiscouragedApi")
    private fun moonShadeLayout(ctx: Context, phase: Float): Int {
        val n = ((((phase % 1f) + 1f) % 1f) * MOON_SHADES).roundToInt() % MOON_SHADES
        return ctx.resources.getIdentifier("moon_shade_%03d".format(n), "layout", ctx.packageName)
            .takeIf { it != 0 } ?: R.layout.moon_shade_060
    }

    private const val MOON_SHADES = 120

    private fun parseTile(s: String, fallback: Int) =
        try { android.graphics.Color.parseColor(s) } catch (_: IllegalArgumentException) { fallback }

    /**
     * A tap on a widget does nothing, on purpose (the Toggles widget's buttons are the exception,
     * and they lie on top of this): a widget is for reading, and a stray tap on
     * the home screen should not throw an activity up. Leaving the handler off is not enough --
     * with no PendingIntent on the view the host opens the app that owns the widget instead,
     * which is the very thing being removed. So the tap is given somewhere to go that goes
     * nowhere: a broadcast inside this package for an action nothing listens for.
     *
     * The design is still changed from the app, or through the launcher's own edit on a
     * long-press, which android:configure keeps pointed at ConfigureActivity.
     */
    private fun inertIntent(ctx: Context, id: Int): PendingIntent {
        val intent = Intent(ACTION_NOOP).setPackage(ctx.packageName)
        return PendingIntent.getBroadcast(
            ctx, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private const val ACTION_NOOP = "com.widgetlab.app.widget.TAP_GOES_NOWHERE"

    /** Ask the launcher to add a widget with [designId]. Returns false if the launcher can't. */
    fun requestPin(ctx: Context, designId: String): Boolean {
        val manager = AppWidgetManager.getInstance(ctx)
        if (!manager.isRequestPinAppWidgetSupported) return false
        WidgetStore.setPending(ctx, designId)
        val callback = Intent(ctx, PinCallbackReceiver::class.java).putExtra(PinCallbackReceiver.EXTRA_DESIGN, designId)
        val pi = PendingIntent.getBroadcast(
            ctx, designId.hashCode(), callback, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        return manager.requestPinAppWidget(provider(ctx), null, pi)
    }
}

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

/** Launcher tells us the id of a widget that was pinned from inside the app. */
class PinCallbackReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val design = intent.getStringExtra(EXTRA_DESIGN) ?: return
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val current = WidgetStore.get(context, id) ?: WidgetStore.resolve(context, id)
        WidgetStore.put(context, id, current.copy(designId = design))
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try { WidgetUpdater.update(context, intArrayOf(id)) } finally { pending.finish() }
        }
    }

    companion object {
        const val EXTRA_DESIGN = "design"
    }
}

/** Refreshes every widget about every 15 minutes (the minimum WorkManager allows). */
class UpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        WallpaperAccent.invalidate() // the wallpaper may have changed while the app wasn't running
        WidgetUpdater.updateAll(applicationContext)
        LiveUpdateService.start(applicationContext) // in case the system stopped it
        return Result.success()
    }

    companion object {
        private const val NAME = "widget-refresh"

        fun schedule(ctx: Context) {
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                NAME, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<UpdateWorker>(15, TimeUnit.MINUTES).build(),
            )
        }

        fun cancel(ctx: Context) {
            WorkManager.getInstance(ctx).cancelUniqueWork(NAME)
        }
    }
}
