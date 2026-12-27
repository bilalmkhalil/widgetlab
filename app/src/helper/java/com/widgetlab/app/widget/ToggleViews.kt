package com.widgetlab.app.widget

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.Vibrator
import android.util.Log
import android.util.TypedValue
import android.view.ViewConfiguration
import android.widget.RemoteViews
import com.widgetlab.app.R
import com.widgetlab.app.engine.data.BoardJson
import com.widgetlab.app.engine.data.TogglesData
import com.widgetlab.app.engine.data.TogglesProvider
import com.widgetlab.app.engine.render.BoardPainter
import com.widgetlab.app.engine.render.ResolvedPalette
import com.widgetlab.app.engine.render.SlideHold
import com.widgetlab.app.engine.render.ToggleLayout
import com.widgetlab.app.engine.render.ToggleSlide
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The Toggles widget's 4x2, which the launcher draws by itself (see [ToggleSlide]). It is sent once
 * and then only told what changes, by the way the Music widget is told (see [MusicFeed]), which the
 * launcher does not hold back: one number at a time, for how loud things are or for the switches.
 */
@SuppressLint("NewApi") // [own] says no before Android 17
internal object ToggleViews {
    /** What the drawing on widget [id] shows, as far as is known here. */
    private class Widget {
        var key = ""
        var long = 0
        var word = 0
        var shows: TogglesData? = null
        /** The number of the views last sent, and of the last that were seen up. */
        var sent = 0
        var landed = 0
        var landedAt = 0L
        var toldAt = 0L
        /** Told something that the launcher has not come for yet. */
        var waits = false
        /** Nobody came for it: the Home screen is not up, most likely. Then it is sent whole, once things are quiet. */
        var deaf = false
        /** When the finger on it last passed by somewhere; 0 when there is none. */
        var slidAt = 0L
        var missed = false
        var stamp = 0
    }

    private val widgets = ConcurrentHashMap<Int, Widget>()
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var numbers = 0

    /** This long after it was told something the launcher should have come for it. */
    private const val SILENT = 700L
    /** And this long after it did, the drawing has it, and can be told the next thing. */
    private const val TAKES = 60L

    /** Whether a Toggles widget this large is drawn by the launcher. */
    fun own(w: Float, h: Float, oneRow: Boolean) =
        SlideHold.works && !oneRow && ToggleLayout.sliders(w / h * BoardPainter.TWO, BoardPainter.TWO).isNotEmpty()

    fun data(values: Map<String, String>): TogglesData? = values["toggles.data"]?.let {
        runCatching { BoardJson.decodeFromString(TogglesData.serializer(), it) }.getOrNull()
    }

    fun forget(id: Int) { widgets.remove(id) }

    /** Changes when widget [id] has to be sent whole though nothing about it is new. */
    fun stamp(id: Int) = widgets[id]?.stamp ?: 0

    private fun sliding(w: Widget) = w.slidAt > 0L && SystemClock.elapsedRealtime() - w.slidAt < 10_000L

    /**
     * What to add to widget [id]'s outermost views to show [d], [wDp] by [hDp] large; null if it is
     * up already, by [key], or a finger is on it, which would lose hold. [palettes] are for light and dark.
     */
    fun of(ctx: Context, id: Int, d: TogglesData, wDp: Float, hDp: Float, key: String, mayRest: Boolean, blur: Boolean, palettes: Pair<ResolvedPalette, ResolvedPalette?>): (RemoteViews.() -> Unit)? {
        val w = widgets.getOrPut(id, ::Widget)
        val full = "$key ${w.stamp}"
        val px = hDp / BoardPainter.TWO * ctx.resources.displayMetrics.density
        val wide = wDp / hDp * BoardPainter.TWO
        val n: Int
        synchronized(this) {
            if (sliding(w)) return null.also { w.missed = true }
            if (mayRest && w.key == full) return null
            w.key = full
            w.long = (wide * px).toInt()
            w.shows = d
            w.waits = false
            n = ++numbers
            w.sent = n
        }
        val am = ctx.getSystemService(AudioManager::class.java)
        @Suppress("DEPRECATION")
        val buzzes = ctx.getSystemService(Vibrator::class.java)?.hasVibrator() == true
        fun drawing(p: ResolvedPalette) = ToggleSlide.of(
            d, wide, px, ViewConfiguration.get(ctx).scaledTouchSlop.toFloat(),
            max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)), max(1, am.getStreamMaxVolume(AudioManager.STREAM_RING)), buzzes, w.word,
        ) { BoardPainter(it, wide, BoardPainter.TWO, p, blur, oneRow = false) }
        val (lit, dark) = palettes
        val zone = ToggleSlide.zone(wide, BoardPainter.TWO)
        val flag = MusicFeed.address(ctx, id, n, "t")
        return {
            val u = TypedValue.COMPLEX_UNIT_PX
            removeAllViews(R.id.widget_music)
            addStableView(R.id.widget_music, RemoteViews(ctx.packageName, R.layout.toggles_live).apply {
                setViewLayoutWidth(R.id.toggles_slide, zone.width() * px, u)
                setViewLayoutHeight(R.id.toggles_slide, zone.height() * px, u)
                setViewLayoutMargin(R.id.toggles_slide, RemoteViews.MARGIN_LEFT, zone.left * px, u)
                setViewLayoutMargin(R.id.toggles_slide, RemoteViews.MARGIN_TOP, zone.top * px, u)
            }, 2)
            SlideHold.fill(
                ctx, this, R.id.toggles_slide, drawing(lit), dark?.let(::drawing), (wide * px).toInt(), (BoardPainter.TWO * px).toInt(),
                -zone.left * px, -zone.top * px, emptyList(), ToggleSlide.ACTION, ToggleTaps.slide(ctx, id), flag, ToggleSlide.NONE,
            )
        }
    }

    // ---------------------------------------------------------------- a finger on a slider

    /** What the drawing on widget [id] says of the finger on it, see [ToggleSlide]. False if the phone won't have it. */
    fun slid(ctx: Context, id: Int, told: Int): Boolean {
        val which = told / 10_000
        val part = (told % 10_000) / 1000f
        val media = which == ToggleSlide.MEDIA || which == ToggleSlide.MEDIA_END
        if (!media && which != ToggleSlide.RING && which != ToggleSlide.RING_END || part !in 0f..1f) return true
        val ended = which == ToggleSlide.MEDIA_END || which == ToggleSlide.RING_END
        val done = TogglesProvider.setLoud(ctx, media, part)
        widgets[id]?.let { w ->
            synchronized(this) {
                w.slidAt = if (ended) 0L else SystemClock.elapsedRealtime()
                // It shows that already.
                w.shows = w.shows?.run {
                    if (media) copy(media = part)
                    else copy(ring = part, items = items.map { if (it.key != "sound") it else it.copy(value = if (part > 0f) 0 else it.value.coerceAtLeast(1)) })
                }
                if (ended && w.missed) {
                    w.missed = false
                    w.stamp++
                    whole(ctx, id, 600L)
                }
            }
        }
        // By then the phone has settled on something, and what it has is told to all of them.
        if (ended) main.postDelayed({ sync(ctx) }, 250L)
        return done || !ended
    }

    // ---------------------------------------------------------------- what changes elsewhere

    /** Tells every drawing how things are now, if it shows them otherwise. */
    fun sync(ctx: Context) {
        if (widgets.isEmpty()) return
        val app = ctx.applicationContext
        // Told of every step on the way, the slider would go back over what the finger did.
        if (TogglesProvider.onItsWay) {
            main.postDelayed({ sync(app) }, 100L)
            return
        }
        val d = TogglesProvider.data(app)
        for ((id, w) in widgets) next(app, id, w, d)
    }

    private fun levels(d: TogglesData) =
        ToggleSlide.levels(d.media, if (value(d, "sound") > 0) 0f else d.ring, value(d, "sound") == 2)
    private fun switches(d: TogglesData) = ToggleSlide.switches(value(d, "wifi") > 0, value(d, "bt") > 0, value(d, "torch") > 0)
    private fun value(d: TogglesData, key: String) = d.items.firstOrNull { it.key == key }?.value ?: 0

    @Synchronized
    private fun next(ctx: Context, id: Int, w: Widget, d: TogglesData) {
        val shows = w.shows ?: return
        // It is looked at again once this is over.
        if (sliding(w) || w.waits) return
        val toSwitch = switches(shows) != switches(d)
        val word = when {
            toSwitch -> switches(d)
            levels(shows) != levels(d) -> levels(d)
            else -> return
        }
        w.shows = if (toSwitch) shows.copy(items = d.items.map { i -> if (i.key == "sound") shows.items.first { it.key == "sound" } else i }) else d.copy(items = d.items.map { i -> if (i.key == "sound") i else shows.items.first { it.key == i.key } })
        w.word = word
        if (w.deaf) {
            w.stamp++
            return whole(ctx, id, 500L)
        }
        w.waits = true
        w.toldAt = SystemClock.elapsedRealtime()
        val at = w.toldAt
        val said = MusicFeed.said(ctx, id, R.id.slide_flag)
        main.postDelayed({
            val silent = synchronized(this) { (w.waits && w.toldAt == at).also { if (it) { w.waits = false; w.deaf = true; w.stamp++ } } }
            if (silent) whole(ctx, id, 0L)
        }, if (said) SILENT else 0L)
    }

    private val wholes = ConcurrentHashMap<Int, Runnable>()
    /** Has widget [id] sent whole, [ms] after the last time this was asked for. */
    private fun whole(ctx: Context, id: Int, ms: Long) {
        // The debug build's stand-in for a Home screen looks for itself.
        if (MusicFeed.tell != null) return
        val app = ctx.applicationContext
        val r = Runnable { scope.launch { WidgetUpdater.update(app, intArrayOf(id), force = false) } }
        wholes.put(id, r)?.let(main::removeCallbacks)
        main.postDelayed(r, ms)
    }

    /** The picture that tells the drawing of widget [id] its number, for views number [n]; null for none. Called while the launcher waits. */
    fun flag(ctx: Context, id: Int, n: Int): File? {
        val w = widgets[id]
        val app = ctx.applicationContext
        // Left from a helper that is gone.
        if (w == null || w.sent == 0) return null.also { whole(app, id, 0L) }
        return synchronized(this) {
            val now = SystemClock.elapsedRealtime()
            w.deaf = false
            when {
                n > w.landed -> { w.landed = n; w.landedAt = now }
                // Asked out of the blue: a launcher that starts anew, with views from who knows when.
                !w.waits && now - w.toldAt > 3_000L && now - w.landedAt > 3_000L -> {
                    w.landedAt = now
                    w.stamp++
                    whole(app, id, 0L)
                }
            }
            if (w.waits) {
                w.waits = false
                main.postDelayed({ sync(app) }, TAKES)
            }
            MusicFeed.flag(ctx, w.long, w.word, ToggleSlide.NONE)
        }
    }
}
