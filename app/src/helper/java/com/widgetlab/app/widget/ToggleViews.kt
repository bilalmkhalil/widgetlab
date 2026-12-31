package com.widgetlab.app.widget

import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.Lang
import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.Vibrator
import android.util.TypedValue
import android.view.View
import android.view.ViewConfiguration
import android.widget.RemoteViews
import com.widgetlab.app.R
import com.widgetlab.app.engine.data.BoardJson
import com.widgetlab.app.engine.data.TogglesData
import com.widgetlab.app.engine.data.TogglesProvider
import com.widgetlab.app.engine.render.BoardPainter
import com.widgetlab.app.engine.render.ResolvedPalette
import com.widgetlab.app.engine.render.SlideHold
import com.widgetlab.app.engine.render.ToggleColors
import com.widgetlab.app.engine.render.ToggleLayout
import com.widgetlab.app.engine.render.TogglePress
import com.widgetlab.app.engine.render.ToggleSlide
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max

/**
 * The Toggles widget, which the launcher draws by itself: the round buttons (see [TogglePress]) and,
 * on the 4x2, two sliders (see [ToggleSlide]). It is sent once and then only told what changes, by
 * the way the Music widget is told (see [MusicFeed]), which the launcher does not hold back: one
 * number at a time, how loud things are for the sliders and what is on for the buttons.
 */
@SuppressLint("NewApi") // [own] says no before Android 17
internal object ToggleViews {
    /** One of the two drawings of a widget, and what is known of what it was told. */
    private class Line(val view: Int, val what: String, val none: Int) {
        var word = 0
        /** Turns with every word, so that the same thing said twice is heard twice. */
        var again = false
        /** The number of the views last sent, and of the last that were seen up. */
        var sent = 0
        var landed = 0
        var landedAt = 0L
        var toldAt = 0L
        /** Told something that the launcher has not come for yet. */
        var waits = false
        /** Nobody came for it: the Home screen is not up, most likely. Then it is sent whole, once things are quiet. */
        var deaf = false
    }

    private class Loud(val media: Float, val ring: Float)

    /** What the drawings on widget [id] show, as far as is known here. */
    private class Widget {
        var key = ""
        /** How long the sliders' drawing is, in px; 0 where there is none. */
        var long = 0
        val sliders = Line(R.id.slide_flag, "t", ToggleSlide.NONE)
        val buttons = Line(R.id.press_flag, "p", TogglePress.NONE)
        var loud: Loud? = null
        var on: Map<String, Int>? = null
        /** The buttons are told how things are though they should know: they may have it otherwise. */
        var sure = false
        /** When the finger on a slider last passed by somewhere; 0 when there is none. */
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

    /** Whether the launcher draws the Toggles widget. */
    val own get() = SlideHold.works

    fun data(values: Map<String, String>): TogglesData? = values["toggles.data"]?.let {
        runCatching { BoardJson.decodeFromString(TogglesData.serializer(), it) }.getOrNull()
    }

    fun forget(id: Int) { widgets.remove(id) }

    /** Changes when widget [id] has to be sent whole though nothing about it is new. */
    fun stamp(id: Int) = widgets[id]?.stamp ?: 0

    /** What about [d] a drawing can't be told. */
    fun fixed(ctx: Context, d: TogglesData) =
        "${d.names} ${d.pair} ${d.colorful} ${d.accent} ${d.canSilence} ${TogglesProvider.canSwitchBluetooth(ctx)} ${d.items.firstOrNull { it.key == "torch" }?.state == tr("No flash")} ${Lang.code}"

    private fun sliding(w: Widget) = w.slidAt > 0L && SystemClock.elapsedRealtime() - w.slidAt < 10_000L

    /**
     * What to add to widget [id]'s outermost views to show [d], [wDp] by [hDp] large, [oneRow] of
     * cells or two; null if it is up already, by [key], or a finger is on it, which would lose hold.
     * [palettes] are for light and dark.
     */
    fun of(ctx: Context, id: Int, d: TogglesData, wDp: Float, hDp: Float, oneRow: Boolean, key: String, mayRest: Boolean, blur: Boolean, palettes: Pair<ResolvedPalette, ResolvedPalette?>): (RemoteViews.() -> Unit)? {
        val w = widgets.getOrPut(id, ::Widget)
        val full = "$key ${fixed(ctx, d)} ${w.stamp}"
        val high = if (oneRow) BoardPainter.ONE else BoardPainter.TWO
        val px = hDp / high * ctx.resources.displayMetrics.density
        val wide = wDp / hDp * high
        val slides = ToggleLayout.sliders(wide, high).isNotEmpty()
        val n: Int
        synchronized(this) {
            if (sliding(w)) return null.also { w.missed = true }
            if (mayRest && w.key == full) return null
            w.key = full
            w.long = if (slides) (wide * px).toInt() else 0
            w.loud = loud(d)
            w.on = on(d)
            w.sure = false
            n = ++numbers
            for (l in listOf(w.sliders, w.buttons)) {
                l.waits = false
                l.sent = n
            }
        }
        val taps = TogglePress.KEYS.mapIndexed { i, k -> TogglePress.ACTION + i to ToggleTaps.press(ctx, id, k, d.canSilence) }
        val made = drawings(ctx, d, wDp, hDp, oneRow, key, blur, palettes, w.buttons.word, w.sliders.word)
        return {
            val u = TypedValue.COMPLEX_UNIT_PX
            removeAllViews(R.id.widget_music)
            addStableView(R.id.widget_music, RemoteViews(ctx.packageName, R.layout.toggles_live).apply {
                if (slides) {
                    val zone = ToggleSlide.zone(wide, high)
                    setViewVisibility(R.id.toggles_slide, View.VISIBLE)
                    setViewLayoutWidth(R.id.toggles_slide, zone.width() * px, u)
                    setViewLayoutHeight(R.id.toggles_slide, zone.height() * px, u)
                    setViewLayoutMargin(R.id.toggles_slide, RemoteViews.MARGIN_LEFT, zone.left * px, u)
                    setViewLayoutMargin(R.id.toggles_slide, RemoteViews.MARGIN_TOP, zone.top * px, u)
                }
            }, 2)
            SlideHold.press(
                ctx, this, R.id.toggles_press, made.buttons, made.buttonsDark, (wide * px).toInt(), (high * px).toInt(),
                taps, MusicFeed.address(ctx, id, n, w.buttons.what), TogglePress.NONE,
            )
            if (slides) {
                val zone = ToggleSlide.zone(wide, high)
                SlideHold.fill(
                    ctx, this, R.id.toggles_slide, made.sliders!!, made.slidersDark, (wide * px).toInt(), (high * px).toInt(),
                    -zone.left * px, -zone.top * px, emptyList(), ToggleSlide.ACTION, ToggleTaps.slide(ctx, id), MusicFeed.address(ctx, id, n, w.sliders.what), ToggleSlide.NONE,
                )
            }
        }
    }

    private class Drawings(val buttons: ByteArray, val buttonsDark: ByteArray?, val sliders: ByteArray?, val slidersDark: ByteArray?)

    /** Draws what [of] would send, for a look that is not chosen yet. */
    fun ahead(ctx: Context, id: Int, d: TogglesData, wDp: Float, hDp: Float, oneRow: Boolean, key: String, blur: Boolean, palettes: Pair<ResolvedPalette, ResolvedPalette?>) {
        val w = widgets[id] ?: return
        drawings(ctx, d, wDp, hDp, oneRow, key, blur, palettes, w.buttons.word, w.sliders.word)
    }

    /** The two or four drawings, all at once: they take the most of all there is to draw. */
    private fun drawings(ctx: Context, d: TogglesData, wDp: Float, hDp: Float, oneRow: Boolean, key: String, blur: Boolean, palettes: Pair<ResolvedPalette, ResolvedPalette?>, buttonsHeard: Int, slidersHeard: Int): Drawings {
        val high = if (oneRow) BoardPainter.ONE else BoardPainter.TWO
        val px = hDp / high * ctx.resources.displayMetrics.density
        val wide = wDp / hDp * high
        val slides = ToggleLayout.sliders(wide, high).isNotEmpty()
        val am = ctx.getSystemService(AudioManager::class.java)
        @Suppress("DEPRECATION")
        val buzzes = ctx.getSystemService(Vibrator::class.java)?.hasVibrator() == true
        val asks = setOfNotNull("sound".takeIf { !d.canSilence }, "bt".takeIf { !TogglesProvider.canSwitchBluetooth(ctx) })
        val dead = setOfNotNull("torch".takeIf { d.items.any { it.key == "torch" && it.state == tr("No flash") } })
        fun paint(p: ResolvedPalette) = { c: android.graphics.Canvas -> BoardPainter(c, wide, high, p, blur, oneRow).also { it.toggleColors = ToggleColors(d) } }
        fun buttons(p: ResolvedPalette) = TogglePress.of(d, wide, high, px, buzzes, asks, dead, buttonsHeard, !p.dark && !blur, paint(p))
        fun sliders(p: ResolvedPalette) = ToggleSlide.of(
            d, wide, px, ViewConfiguration.get(ctx).scaledTouchSlop.toFloat(),
            max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)), max(1, am.getStreamMaxVolume(AudioManager.STREAM_RING)), slidersHeard, paint(p),
        )
        val (lit, dark) = palettes
        // Everything that is in them.
        val all = "toggles $key $d $wDp $hDp $oneRow $buzzes $asks $dead"
        val jobs = listOf<() -> ByteArray?>(
            { Ahead.bytes("$all b $buttonsHeard lit") { buttons(lit) } },
            { dark?.let { Ahead.bytes("$all b $buttonsHeard dark") { buttons(it) } } },
            { if (slides) Ahead.bytes("$all s $slidersHeard lit") { sliders(lit) } else null },
            { if (slides && dark != null) Ahead.bytes("$all s $slidersHeard dark") { sliders(dark) } else null },
        )
        val made = arrayOfNulls<ByteArray>(jobs.size)
        java.util.stream.IntStream.range(0, jobs.size).parallel().forEach { made[it] = jobs[it]() }
        return Drawings(made[0]!!, made[1], made[2], made[3])
    }

    // ---------------------------------------------------------------- a finger on it

    /** The drawing on widget [id] has turned button [key] to [value], and so it is done. */
    fun pressed(id: Int, key: String, value: Int) {
        val w = widgets[id] ?: return
        synchronized(this) {
            w.on = w.on?.plus(key to value)
            w.sure = true
        }
    }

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
                w.loud = w.loud?.run { if (media) Loud(part, ring) else Loud(this.media, part) }
                if (ended && w.missed) {
                    w.missed = false
                    w.stamp++
                    whole(ctx, id, 600L)
                }
            }
        }
        // With the ringtone all the way down the Sound button shows it, while the finger is still there.
        if (!media) sync(ctx)
        // By then the phone has settled on something, and what it has is told to all of them.
        if (ended) main.postDelayed({ sync(ctx) }, 250L)
        return done || !ended
    }

    // ---------------------------------------------------------------- what changes elsewhere

    /** Tells every drawing how things are now, if it shows them otherwise. */
    fun sync(ctx: Context) {
        if (widgets.isEmpty()) return
        val app = ctx.applicationContext
        val d = TogglesProvider.data(app)
        // Told of every step on the way, the slider would go back over what the finger did.
        val moving = TogglesProvider.onItsWay
        if (moving) main.postDelayed({ sync(app) }, 100L)
        for ((id, w) in widgets) {
            next(app, id, w, on(d))
            if (!moving) next(app, id, w, loud(d))
        }
    }

    private fun loud(d: TogglesData) = Loud(d.media, if ((on(d)["sound"] ?: 0) > 0) 0f else d.ring)
    private fun on(d: TogglesData) = d.items.associate { it.key to it.value }

    @Synchronized
    private fun next(ctx: Context, id: Int, w: Widget, d: Loud) {
        val shows = w.loud ?: return
        val l = w.sliders
        // It is looked at again once this is over.
        if (w.long == 0 || sliding(w) || l.waits) return
        fun Loud.word(again: Boolean) = ToggleSlide.levels(media, ring, again)
        if (shows.word(false) == d.word(false)) return
        l.again = !l.again
        l.word = d.word(l.again)
        w.loud = d
        say(ctx, id, w, l)
    }

    @Synchronized
    private fun next(ctx: Context, id: Int, w: Widget, on: Map<String, Int>) {
        val shows = w.on ?: return
        val l = w.buttons
        if (l.waits || !w.sure && TogglePress.switches(shows, false) == TogglePress.switches(on, false)) return
        w.sure = false
        l.again = !l.again
        l.word = TogglePress.switches(on, l.again)
        w.on = on
        say(ctx, id, w, l)
    }

    private fun say(ctx: Context, id: Int, w: Widget, l: Line) {
        if (l.deaf) {
            w.stamp++
            return whole(ctx, id, 500L)
        }
        l.waits = true
        l.toldAt = SystemClock.elapsedRealtime()
        val at = l.toldAt
        val said = MusicFeed.said(ctx, id, l.view)
        main.postDelayed({
            val silent = synchronized(this) { (l.waits && l.toldAt == at).also { if (it) { l.waits = false; l.deaf = true; w.stamp++ } } }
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

    /** Whether the views last sent to widget [id] are the ones on the Home screen. */
    fun up(id: Int) = widgets[id]?.let { w -> listOf(w.buttons, w.sliders).any { it.sent != 0 && it.landed >= it.sent } } == true

    /** Whether [what] is fetched for one of the drawings here. */
    fun knows(what: String) = what == "t" || what == "p"

    /** The picture that tells the drawing [what] of widget [id] its number, for views number [n]; null for none. Called while the launcher waits. */
    fun flag(ctx: Context, id: Int, n: Int, what: String): File? {
        val w = widgets[id]
        val l = w?.run { if (what == sliders.what) sliders else buttons }
        val app = ctx.applicationContext
        // Left from a helper that is gone.
        if (l == null || l.sent == 0) return null.also { whole(app, id, 0L) }
        return synchronized(this) {
            val now = SystemClock.elapsedRealtime()
            l.deaf = false
            when {
                n > l.landed -> { l.landed = n; l.landedAt = now }
                // Asked out of the blue: a launcher that starts anew, with views from who knows when.
                !l.waits && now - l.toldAt > 3_000L && now - l.landedAt > 3_000L -> {
                    l.landedAt = now
                    w.stamp++
                    whole(app, id, 0L)
                }
            }
            if (l.waits) {
                l.waits = false
                main.postDelayed({ sync(app) }, TAKES)
            }
            if (l === w.sliders) MusicFeed.flag(ctx, w.long, l.word, l.none) else MusicFeed.flag(ctx, l.none - l.word)
        }
    }
}
