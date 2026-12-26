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
import android.content.pm.PackageManager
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
                setContentDescription(view, if (debug && boxW != null) "${design.title} @${boxW}x$boxH" else design.title)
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

    /**
     * Ask the launcher to add a widget with [designId], [columns] wide. Returns false if it can't.
     *
     * The pop-up takes its picture, and the launcher the size it adds, from how the widget is
     * declared, and one declaration covers every design. So the manifest holds one per design and
     * size, and the right one is switched on first. It stays on until [endPin]: the launcher reads
     * the size again when it places the widget, which can be a while after the pop-up is answered.
     */
    fun requestPin(ctx: Context, designId: String, columns: Int): Boolean {
        val manager = AppWidgetManager.getInstance(ctx)
        if (!manager.isRequestPinAppWidgetSupported) return false
        // Without its own (a design added since the pictures were made), the usual one still serves.
        if (!declare(ctx, "pin.$designId.$columns")) declare(ctx, null)
        WidgetStore.setPending(ctx, designId)
        val callback = Intent(ctx, PinCallbackReceiver::class.java).putExtra(PinCallbackReceiver.EXTRA_DESIGN, designId)
        val pi = PendingIntent.getBroadcast(
            ctx, designId.hashCode(), callback, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        return manager.requestPinAppWidget(provider(ctx), null, pi)
    }

    /**
     * Back to the usual declaration, so the launcher's own widget list shows that one. Android
     * resets every placed widget for an instant when it changes, so this waits for the screen to
     * be off; [requestPin] does it behind WidgetLab.
     */
    fun endPin(ctx: Context) {
        val since = System.currentTimeMillis() - pins(ctx).getLong("at", 0L)
        if (pins(ctx).contains("at") && since !in 0..PIN_MS) declare(ctx, null)
    }

    private fun pins(ctx: Context) = ctx.getSharedPreferences("pin", Context.MODE_PRIVATE)

    /** Switches the widget to the declaration under [key] in the manifest; null is the usual one. */
    private fun declare(ctx: Context, key: String?): Boolean {
        val there = key == null || ctx.packageManager
            .getReceiverInfo(provider(ctx), PackageManager.GET_META_DATA).metaData?.containsKey(key) == true
        if (!there) return false
        return runCatching {
            AppWidgetManager.getInstance(ctx).updateAppWidgetProviderInfo(provider(ctx), key)
            pins(ctx).edit().run { if (key == null) remove("at") else putLong("at", System.currentTimeMillis()) }.apply()
        }.isSuccess
    }

    /** How long an answered pop-up is given to end in a placed widget. */
    private const val PIN_MS = 5 * 60_000L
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
