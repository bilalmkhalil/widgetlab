package com.widgetlab.app.widget

import com.widgetlab.app.engine.tr
import android.app.PendingIntent
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.os.SystemClock
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import android.view.ViewConfiguration
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import com.widgetlab.app.R
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.data.BoardJson
import com.widgetlab.app.engine.data.MusicData
import com.widgetlab.app.engine.data.MusicProvider
import com.widgetlab.app.engine.render.BoardPainter
import com.widgetlab.app.engine.render.ConicLight
import com.widgetlab.app.engine.render.MusicGlyphs
import com.widgetlab.app.engine.render.MusicInk
import com.widgetlab.app.engine.render.MusicLayout
import com.widgetlab.app.engine.render.MusicLight
import com.widgetlab.app.engine.render.MusicPainter
import com.widgetlab.app.engine.render.MusicSlide
import com.widgetlab.app.engine.render.SlideHold
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * The moving parts of the Music widget: everything but its still picture is a view of its own, so
 * that the phone moves it as it moves ColorOS's music alert.
 *
 * A widget can only be handed new views, never told to animate. But a layout may carry an
 * animation that plays once, when the launcher first makes it, and a stable id decides whether
 * the launcher makes a child anew or goes on with the one it has. So each part keeps its id while
 * nothing about it changes, which leaves a running animation alone through the redraw of every
 * second, and takes a new id and the layout that leads from the old to the new when something does.
 * The layouts come from tools/gen_music_views.py.
 */
internal object MusicViews {
    /** What one part shows now, what it came from and which layout leads there. */
    private class Part<T>(val now: T, val before: T?, val layout: Int, val id: Int)

    private data class Words(val title: String, val artist: String, val idle: Boolean)

    /** What a widget was last sent. */
    private class Shown(
        val size: String,
        val data: MusicData,
        val at: Long,
        val edge: Part<Pair<Boolean, Int>>,
        val cover: Part<String>,
        val words: Part<Words>,
        val bar: Part<Float>,
        /** The light that spreads from a cover that turns over; 0 for none. */
        val burst: Int,
        /** When the last animation among these began; 0 when none is left to put away. */
        val moved: Long,
        /** The bar's list, by its stable id; 0 without one. */
        val list: Int,
        val glow: Bitmap?,
    ) {
        @Volatile var slide: Slide? = null
        /** How the launcher's own switch stands, at the sizes that have one. */
        @Volatile var switch = data.playing
        /** The song the launcher was last sent whole for, at the sizes with a switch. */
        @Volatile var named = "${data.title}\n${data.artist}"
        /** When to look again at what was put off, by the phone's clock; 0 for never. */
        @Volatile var later = 0L
    }

    /** The bar the launcher runs by itself (see [MusicSlide]): where it was at [time], and [of] what. */
    private class Slide(
        val of: String, val at: Float, val time: Long, val playing: Boolean,
        /** The clock's second then. The drawing counts by whole ones, so this does too, or the two drift apart with every tap. */
        val second: Long = System.currentTimeMillis() / 1000L,
        /** What the drawing had been told when it was made, see [MusicSlide.word]. */
        @Volatile var heard: Int = 0,
    ) {
        fun by() = (at + if (playing) (System.currentTimeMillis() / 1000L - second).toFloat() else 0f).coerceAtLeast(min(at, 0f))
    }

    /**
     * What to send for a song: [full] makes everything but the rows of the bar's list, which [rows]
     * adds to the widget's outermost views: a launcher that makes its views in the background, as
     * ColorOS's does, takes them from nowhere else. [tick], if that is enough, is only what a second changes.
     * [still] when there is nothing to send at all: the launcher counts by itself.
     */
    class Live(val full: () -> RemoteViews, val rows: RemoteViews.() -> Unit, val tick: (RemoteViews.() -> Unit)?, val still: Boolean = false)

    private val shown = ConcurrentHashMap<Int, Shown>()

    /** Never one from before this process started, which the launcher may still have. */
    private var ids = (SystemClock.elapsedRealtime() and 0x3FFFFFFF).toInt()
    @Synchronized private fun id() = ++ids

    fun forget(id: Int) {
        shown.remove(id)
        MusicDrag.forget(id)
        MusicFeed.forget(id)
        redo.remove(id)
        skips.remove(id)
        begun.remove(id)
        songs.remove(id)
    }

    /** In how many ms widget [id] wants another look without anything new: to put an ended animation away. */
    fun due(id: Int): Long? = later(id) ?: shown[id]?.moved?.takeIf { it > 0L }?.let {
        val gone = SystemClock.elapsedRealtime() - it
        if (gone < GLIDED) GLIDED + 50 - gone else (SETTLED + 200 - gone).coerceAtLeast(50)
    }

    private fun later(id: Int) = shown[id]?.later?.takeIf { it > 0L }?.let { (it - SystemClock.elapsedRealtime()).coerceAtLeast(20L) }
    /** Whether that was all [due] was about: then it is only looked at, and sent if there is something to send. */
    @Synchronized fun look(id: Int): Boolean = (shown[id]?.later ?: 0L).let { it > 0L }.also { if (it) doubts++ }

    /** Play was tapped in widget [id], at a size with a switch, which the launcher has turned to [on] by itself. */
    fun switched(id: Int, on: Boolean) {
        shown[id]?.switch = on
        overtaken(id)
    }

    /** A finger let go of widget [id]'s bar at [part] of the song. The launcher shows it there already. */
    fun placed(id: Int, part: Float) {
        val s = shown[id] ?: return
        s.slide = s.slide?.let { Slide(it.of, part * s.data.length, SystemClock.elapsedRealtime(), it.playing, heard = MusicFeed.word(id)) }
        overtaken(id)
    }

    /** Play or Pause was tapped in widget [id]'s drawing, which shows it already. */
    fun turned(id: Int, on: Boolean) {
        val s = shown[id] ?: return
        val now = SystemClock.elapsedRealtime()
        s.slide = s.slide?.let { Slide(it.of, it.by(), now, on, heard = MusicFeed.word(id)) }
        overtaken(id)
    }

    /** Next or Back was: the bar has gone to the start, and counts from there once the song has had the time to begin. */
    fun skipped(id: Int) {
        val s = shown[id] ?: return
        skips[id] = SystemClock.elapsedRealtime()
        s.slide = s.slide?.let { Slide(it.of, -heard, SystemClock.elapsedRealtime(), it.playing || MusicProvider.startsOnSkip, heard = MusicFeed.word(id)) }
        overtaken(id)
    }

    /**
     * Views made before this tap are still on their way to the screen: ColorOS's launcher holds them
     * back for a second and a half. They would turn what was tapped back to what it was, so they are
     * followed at once by others, whose place they lose.
     */
    private fun overtaken(id: Int) { if (MusicFeed.works && MusicFeed.flying(id)) anew(id) }
    private val redo = ConcurrentHashMap.newKeySet<Int>()

    /** Widget [id] is to be sent whole, whatever it shows. */
    fun anew(id: Int) {
        redo.add(id)
        synchronized(this) { doubts++ }
    }

    /** The widgets whose switch the launcher may have turned to something that isn't so. */
    private val doubted = ConcurrentHashMap.newKeySet<Int>()
    /** Part of what a widget is drawn from: another one, and it is drawn again. */
    val stamp get() = MusicDrag.stamp + doubts
    @Volatile private var doubts = 0

    /** Play was tapped: whatever comes of it, tell the launcher how the switch stands. */
    @Synchronized fun unsure() {
        doubted.addAll(shown.keys)
        doubts++
    }

    fun data(values: Map<String, String>): MusicData? = values["music.data"]?.let {
        runCatching { BoardJson.decodeFromString(MusicData.serializer(), it) }.getOrNull()
    }?.takeIf { it.ask == null }

    /** Light and dark, which the launcher tells apart by itself; on live blur both are the same. */
    private fun inks(ctx: Context, d: MusicData, blur: Boolean): Pair<MusicInk, MusicInk> {
        if (blur) return MusicInk(true, false, d.colors).let { it to it }
        fun ink(dark: Boolean) = MusicInk(false, !dark, d.colors, AppSettings.tones(ctx, AppSettings.look(ctx), dark))
        return ink(false) to ink(true)
    }

    /** Draws the pictures [of] would, for a look that is not chosen yet. Nothing on the Home screen hears of it. */
    fun ahead(ctx: Context, id: Int, d: MusicData, w: Float, h: Float, oneRow: Boolean, blur: Boolean, cornerDp: Float, look: String) {
        if (!MusicFeed.works) return
        val k = h / if (oneRow) BoardPainter.ONE else BoardPainter.TWO
        val at = MusicLayout(w / k, two = !oneRow, d)
        val px = k * ctx.resources.displayMetrics.density
        val (lit, dark) = inks(ctx, d, blur)
        val own = SlideHold.works && at.bar && d.length > 0
        MusicFeed.ahead(ctx, MusicFeed.Place(at, px, cornerDp / k, blur, lit, dark, look), d, total = own)
        if (!own) return
        val now = SystemClock.elapsedRealtime()
        val clock = System.currentTimeMillis()
        val time = if (d.playing && d.since != 0L) (now - d.since) / 1000f else d.at.toFloat()
        val s = Slide("${d.title} ${d.artist} ${d.length} ${d.colors}", time - if (d.playing) clock % 1000L / 1000f - 0.5f else 0f, now, d.playing, clock / 1000L)
        val word = MusicFeed.word(id)
        val name = bar(id, "$w $h $look", s.of, d.playing, word)
        // It goes by the clock, so one made a while ago is as right as one made now.
        if (Ahead.kept<Bar>(name)?.let { abs(it.slide.by() - time) < 0.9f && now - it.slide.time < 10 * 60_000L } == true) return
        fun drawing(ink: MusicInk) = drawing(ctx, at, d, ink, px, null, d.playing, cornerDp / k, s, word)
        val b = Bar(s, drawing(lit), if (lit === dark) null else drawing(dark))
        Ahead.keep(name, b.lit.size + (b.dark?.size ?: 0).toLong(), b)
    }

    /** The launcher's own bar for a look that is not chosen yet, and where it has the song. */
    private class Bar(val slide: Slide, val lit: ByteArray, val dark: ByteArray?)
    private fun bar(id: Int, size: String, of: String, playing: Boolean, word: Int) = "bar $id $size $of $playing $word $heard ${MusicProvider.startsOnSkip}"

    private fun drawing(ctx: Context, at: MusicLayout, d: MusicData, ink: MusicInk, px: Float, from: Float?, shone: Boolean, corner: Float, s: Slide, word: Int) = MusicSlide.of(
        at, d, ink, px, from, shone, ViewConfiguration.get(ctx).scaledTouchSlop.toFloat(), ctx.resources.displayMetrics.density, corner, heard, MusicProvider.startsOnSkip, s.at,
        ((s.second + java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 1000L) % 3600L).toInt(), word,
    )

    /**
     * What to lay over widget [id], [w] by [h] dp large. [look] names everything else the widget
     * is drawn from; when that changes, it is all sent anew.
     */
    fun of(ctx: Context, id: Int, d: MusicData, w: Float, h: Float, oneRow: Boolean, blur: Boolean, cornerDp: Float, look: String): Live {
        val bh = if (oneRow) BoardPainter.ONE else BoardPainter.TWO
        val k = h / bh
        val at = MusicLayout(w / k, two = !oneRow, d)
        val px = k * ctx.resources.displayMetrics.density
        val (lit, dark) = inks(ctx, d, blur)
        val now = SystemClock.elapsedRealtime()
        val size = "$w $h $look"
        val resized = shown[id]?.size != size
        val was = shown[id]?.takeIf { it.size == size }
        // From Android 17 on the launcher runs the bar and its times by itself, and follows a finger at once.
        val own = SlideHold.works && at.bar && d.length > 0
        val glow = if (!own && at.bar && d.playing) glows.of(ConicLight.grown((at.barEnd - at.barX) * d.part, MusicLayout.KIT * at.light), at.light, px) else null
        // A song without an end, a broadcast, has no place to go to.
        val frame = MusicDrag.Frame(px, at.barEnd - at.barX, 2 * ConicLight.HALF * MusicLayout.KIT * at.light)
        val list = if (!own && at.bar && d.length > 0) MusicDrag.list(id, frame, d.part, "${d.title} ${d.artist}") else 0
        // On Android 17 what a song changes is fetched by the launcher, which is then not slowed down (see MusicFeed).
        val fed = MusicFeed.works
        val next = if (fed) step(null, size, d, at, now, true, list, glow, blur) else step(was, size, d, at, now, own || MusicDrag.moved(id), list, glow, blur)
        val again = redo.remove(id)
        // The bar on show is the list itself, which follows a finger at once. Only while the bar
        // glides to another place is it the one drawn here, which the phone can animate.
        val slides = list != 0 && (next.bar.before == null || now - next.moved > GLIDED || MusicDrag.moved(id))
        fun rows() = MusicDrag.rows(ctx, id, d.part, d.playing, glow?.let { glows.upright(it, d.part * frame.long - frame.cap) }, ConicLight.REACH * MusicLayout.KIT * at.light * px, lit, dark)
        // Where the song is, and where the launcher's own bar stands by now.
        val time = if (d.playing && d.since != 0L) (now - d.since) / 1000f else d.at.toFloat()
        val slideOf = "${d.title} ${d.artist} ${d.length} ${d.colors}"
        val before = was?.slide?.takeIf { own }
        val song = "${d.title}\n${d.artist}\n${d.length}"
        val last = songs.put(id, song)
        if (last != song) begun[id] = Begun(now, System.currentTimeMillis() / 1000.0)
        val corner = cornerDp / k
        val place = MusicFeed.Place(at, px, corner, blur, lit, dark, look)
        if (fed) MusicFeed.show(ctx, id, place, d, total = own)
        val apart0 = if (before != null) abs(before.by().coerceIn(0f, d.length.toFloat()) - time) else 0f
        // What happened elsewhere, in the player or on the earbuds, the bar is told right away. What
        // is sent for it all the same comes a second and a half later, and then changes nothing.
        val hint = if (fed && before != null) hint(ctx, id, before, d, last != null && last != song, time, apart0, (at.w * px).toInt(), over = before.by() > was.data.length - 3f) else null
        val slid = hint ?: before
        val stands = slid?.by()?.coerceIn(0f, d.length.toFloat())
        val apart = if (stands != null) abs(stands - time) else 0f
        // Whatever is sent may arrive just after the next tap and show for a moment what was before it.
        // So a second or two apart is put right only once nobody has touched it for a while, and
        // another song's bar follows when its cover has turned.
        val calm = slid == null || now - slid.time > CALM
        val turning = if (fed) MusicFeed.turning(id) else 0L
        // It counts by the minutes of the hour, so it has to hear from here within one.
        val put = own && (again || slid == null || before?.playing != d.playing || turning == 0L && slid.of != slideOf ||
            turning == 0L && slid.heard != MusicFeed.word(id) || turning == 0L && (apart > 2.5f || apart > 1.4f && calm) || now - slid.time > 45 * 60_000L)
        // Without the bar only a name that runs along its line waits to be sent.
        val named = was?.named?.takeIf { fed && !own && turning > 0L } ?: next.named
        val waits = named != next.named
        next.named = named
        next.later = when {
            waits -> now + turning + 20L
            !own || put || slid == null -> 0L
            turning > 0L && (slid.of != slideOf || slid.heard != MusicFeed.word(id) || apart > 1.4f) -> now + turning + 20L
            apart > 1.4f -> slid.time + CALM + 20L
            else -> 0L
        }
        // The launcher counts a stream's time by itself. Once that is a digit longer the bar has to make room.
        if (at.full && d.length == 0 && d.playing && d.since != 0L && next.moved == 0L && next.later == 0L) {
            next.later = d.since + MusicLayout.longer(d.at) * 1000L + 20L
        }
        // And once more when a new song has surely begun.
        begun[id]?.takeIf { fed && own && !it.learnt && now - it.at <= SURE }?.let { b ->
            val then = b.at + SURE + 50L
            next.later = if (next.later > 0L) min(next.later, then) else then
        }
        // Next to nothing apart: it goes on from where it is, or the time would step back a second. Otherwise it is half a second off at most.
        val clock = System.currentTimeMillis()
        // Just skipped to, the player is ahead of what is heard, and what is told the bar is not.
        val fresh = slid != null && slid.playing == d.playing && now - (skips[id] ?: 0L) < FOLLOWS && abs(slid.by() - time) < 2.5f
        val start = slid?.by()?.takeIf { fresh } ?: stands?.takeIf { slid?.playing == d.playing && abs(it - time) < if (hint != null || !d.playing) 1.4f else 0.8f }
            ?: (time - if (d.playing) clock % 1000L / 1000f - 0.5f else 0f)
        val made = if (put && slid == null) Ahead.kept<Bar>(bar(id, size, slideOf, d.playing, MusicFeed.word(id)))?.takeIf { abs(it.slide.by() - time) < 0.9f && now - it.slide.time < 10 * 60_000L } else null
        next.slide = if (made != null) made.slide.run { Slide(of, this.at, this.time, playing, second) } else if (put) Slide(slideOf, start, now, d.playing, clock / 1000L) else slid
        shown[id] = next
        val old = was?.data

        /** The launcher's own bar, into the outermost [on]. */
        fun slide(on: RemoteViews) {
            // What is new comes in from what is up; the same again just stands there.
            val from = if (put && stands != null) (stands / d.length).takeIf { abs(it - d.part) > 0.012f } else null
            val shone = if (put && slid != null) slid.playing else d.playing
            val s = next.slide!!
            val word = MusicFeed.word(id)
            s.heard = word
            fun drawing(ink: MusicInk) = drawing(ctx, at, d, ink, px, from, shone, cornerDp / k, s, word)
            val zone = MusicSlide.zone(at)
            val free = MusicSlide.free(at).map { RectF((it.left - zone.left) * px, (it.top - zone.top) * px, (it.right - zone.left) * px, (it.bottom - zone.top) * px) }
            SlideHold.fill(
                ctx, on, R.id.music_slide, made?.lit ?: drawing(lit), if (made != null) made.dark else if (lit === dark) null else drawing(dark),
                (at.w * px).toInt(), (at.h * px).toInt(), -zone.left * px, -zone.top * px, free,
                MusicSlide.ACTION, Taps.of(ctx, id).getValue("at"), if (fed) MusicFeed.flagOf(ctx, id, (at.w * px).toInt()) else null,
            )
        }

        val edge = if (fed) null else MusicLight.edge(at.w, at.h, corner, px, d.playing).asShared()
        val edgeOld = next.edge.before?.let { MusicLight.edge(at.w, at.h, corner, px, it.first).asShared() }
        /** A cover, or the empty one, which is another on a light tile. */
        fun RemoteViews.cover(view: Int, c: String) {
            val night = covers.of(c, at, px, dark)
            if (c.isNotEmpty() || lit === dark) setImageViewBitmap(view, night)
            else setIcon(view, "setImageIcon", Icon.createWithBitmap(covers.of(c, at, px, lit)), Icon.createWithBitmap(night))
        }
        val halo = blur
        val names = Names(at)
        val taps = Taps.of(ctx, id)
        val opens = if (at.badge > 0f && d.player.isNotEmpty()) MusicProvider.playerApp(ctx)?.let { Taps.open(ctx, id, it) } else null
        fun RemoteViews.tint(view: Int, l: Int, n: Int) = setColorStateList(view, "setImageTintList", ColorStateList.valueOf(l), ColorStateList.valueOf(n))

        fun RemoteViews.place(view: Int, x: Float, y: Float, wide: Float, tall: Float) {
            setViewLayoutWidth(view, wide * k, TypedValue.COMPLEX_UNIT_DIP)
            setViewLayoutHeight(view, tall * k, TypedValue.COMPLEX_UNIT_DIP)
            setViewLayoutMargin(view, RemoteViews.MARGIN_LEFT, x * k, TypedValue.COMPLEX_UNIT_DIP)
            setViewLayoutMargin(view, RemoteViews.MARGIN_TOP, y * k, TypedValue.COMPLEX_UNIT_DIP)
        }

        fun RemoteViews.part(into: Int, layout: Int, id: Int, fill: RemoteViews.() -> Unit) {
            removeAllViews(into)
            addStableView(into, RemoteViews(ctx.packageName, layout).apply(fill), id)
        }

        fun RemoteViews.line(view: Int, s: String, size: Float, base: Float, weight: Int, colors: Pair<Int, Int>) {
            setTextViewText(view, s)
            setTextViewTextSize(view, TypedValue.COMPLEX_UNIT_DIP, size * k)
            setColorInt(view, "setTextColor", colors.first, colors.second)
            setViewLayoutWidth(view, (at.textEnd - at.textX) * k, TypedValue.COMPLEX_UNIT_DIP)
            setViewLayoutMargin(view, RemoteViews.MARGIN_LEFT, at.textX * k, TypedValue.COMPLEX_UNIT_DIP)
            setViewLayoutMargin(view, RemoteViews.MARGIN_TOP, (base - names.above(size, weight)) * k, TypedValue.COMPLEX_UNIT_DIP)
        }

        /** Where the song is: the time, the bar and what lies under a finger. */
        fun RemoteViews.place(changed: Boolean) {
            if (own) return
            if (at.full) {
                // While a song plays the launcher counts the seconds by itself.
                setChronometer(R.id.music_now, if (d.since != 0L) d.since else SystemClock.elapsedRealtime(), null, d.since != 0L)
                if (d.since == 0L) setTextViewText(R.id.music_now, MusicLayout.clock(d.at))
            }
            if (!at.bar) return
            val long = at.barEnd - at.barX
            setViewLayoutMargin(R.id.music_glow_box, RemoteViews.MARGIN_LEFT, (at.barX + long * d.part - long) * k, TypedValue.COMPLEX_UNIT_DIP)
            if (changed && glow != null) {
                setViewLayoutWidth(R.id.music_glow, ConicLight.REACH * MusicLayout.KIT * at.light * k, TypedValue.COMPLEX_UNIT_DIP)
                // As the list has it, so that nothing changes when that takes over from a bar that glided.
                setImageViewBitmap(R.id.music_glow, glows.soft(glow, d.part * frame.long - frame.cap))
            }
            setViewLayoutMargin(R.id.music_fill, RemoteViews.MARGIN_LEFT, (long * d.part - long) * k, TypedValue.COMPLEX_UNIT_DIP)
            setViewLayoutMargin(R.id.music_fill, RemoteViews.MARGIN_RIGHT, (long - long * d.part) * k, TypedValue.COMPLEX_UNIT_DIP)
            setViewLayoutWidth(R.id.music_lit, long * min(d.part, MusicPainter.LIT) * k, TypedValue.COMPLEX_UNIT_DIP)
            setViewVisibility(R.id.music_bar, if (slides) View.INVISIBLE else View.VISIBLE)
            setFloat(R.id.music_drag, "setAlpha", if (slides) 1f else 0f)
        }

        fun full() = RemoteViews(ctx.packageName, R.layout.music_live).apply {
            for (v in intArrayOf(R.id.music_back, R.id.music_front)) setViewVisibility(v, if (fed) View.VISIBLE else View.GONE)
            for (v in intArrayOf(R.id.music_edge, R.id.music_burst, R.id.music_words)) {
                setViewVisibility(v, if (fed) View.GONE else View.VISIBLE)
                if (fed) removeAllViews(v)
            }
            if (!fed) part(R.id.music_edge, next.edge.layout, next.edge.id) {
                setImageViewBitmap(R.id.music_new, edge)
                if (d.idle || !blur) tint(R.id.music_new, 0, 0) else tint(R.id.music_new, lit.glow, dark.glow)
                if (edgeOld != null && old != null && next.edge.layout != R.layout.music_still) {
                    setImageViewBitmap(R.id.music_old, edgeOld)
                    tint(R.id.music_old, next.edge.before!!.second, next.edge.before.second)
                }
            }

            removeAllViews(R.id.music_burst)
            setViewOutlinePreferredRadius(R.id.music_burst, cornerDp, TypedValue.COMPLEX_UNIT_DIP)
            if (!fed && next.burst != 0) {
                addStableView(R.id.music_burst, RemoteViews(ctx.packageName, R.layout.music_burst).apply {
                    val far = at.h * 2.6f
                    val mid = at.pad + at.cover / 2f
                    place(R.id.music_new, mid - far / 2f, mid - far / 2f, far, far)
                    tint(R.id.music_new, lit.touch, dark.touch)
                }, next.burst)
            }

            setViewVisibility(R.id.music_slide, if (own) View.VISIBLE else View.GONE)
            if (own) {
                // What it feels: the bar and the buttons.
                val zone = MusicSlide.zone(at)
                place(R.id.music_slide, zone.left, zone.top, zone.width(), zone.height())
            } else removeAllViews(R.id.music_slide)

            if (own || !at.bar) {
                setViewVisibility(R.id.music_bar, View.GONE)
                removeAllViews(R.id.music_bar)
            } else {
                // As wide as the tile, and as tall as the light behind the bar.
                val tall = 2 * ConicLight.HALF * MusicLayout.KIT * at.light
                val long = at.barEnd - at.barX
                place(R.id.music_bar, 0f, at.barY - tall / 2f, at.w, tall)
                part(R.id.music_bar, next.bar.layout, next.bar.id) {
                    setViewLayoutWidth(R.id.music_glow_box, long * k, TypedValue.COMPLEX_UNIT_DIP)
                    setViewVisibility(R.id.music_glow, if (glow != null) View.VISIBLE else View.GONE)
                    tint(R.id.music_glow, lit.glow, dark.glow)
                    setViewLayoutWidth(R.id.music_track, long * k, TypedValue.COMPLEX_UNIT_DIP)
                    setViewLayoutHeight(R.id.music_track, 8f * k, TypedValue.COMPLEX_UNIT_DIP)
                    setViewLayoutMargin(R.id.music_track, RemoteViews.MARGIN_LEFT, at.barX * k, TypedValue.COMPLEX_UNIT_DIP)
                    setColorStateList(R.id.music_track, "setBackgroundTintList", ColorStateList.valueOf(lit.track), ColorStateList.valueOf(dark.track))
                    tint(R.id.music_done, lit.bar, dark.bar)
                    setViewVisibility(R.id.music_lit, if (d.playing) View.VISIBLE else View.GONE)
                    tint(R.id.music_lit, lit.tip, dark.tip)
                }
            }

            // The launcher goes on with the views it has when a widget is dragged to another size:
            // what one size hides, the next has to show again.
            if (!fed && at.cover > 0f) {
                setViewVisibility(R.id.music_cover, View.VISIBLE)
                place(R.id.music_cover, at.pad, at.pad, at.cover, at.cover)
                part(R.id.music_cover, next.cover.layout, next.cover.id) {
                    cover(R.id.music_new, d.cover)
                    next.cover.before?.let { if (next.cover.layout != R.layout.music_still) cover(R.id.music_old, it) }
                }
            } else {
                setViewVisibility(R.id.music_cover, View.GONE)
                if (fed) removeAllViews(R.id.music_cover)
            }

            val long1 = !at.panel && names.wide(d.title, at.title) > at.textEnd - at.textX
            val swaps = next.words.before != null
            if (!fed) part(R.id.music_words, words(halo, long1, swaps), next.words.id) {
                fun both(w: Words, title: Int, artist: Int) {
                    line(title, w.title, at.title, at.titleY, 500, lit.main to dark.main)
                    if (w.idle) line(artist, w.artist, at.title, at.idleY, 400, lit.idle to dark.idle)
                    else line(artist, w.artist, at.artist, at.artistY, 400, lit.soft to dark.soft)
                }
                both(next.words.now, R.id.music_title, R.id.music_artist)
                next.words.before?.let { both(it, R.id.music_title_old, R.id.music_artist_old) }
            }

            for ((view, s) in listOf(R.id.music_now to MusicLayout.clock(d.at), R.id.music_end to MusicLayout.end(d))) {
                if (own || !at.full) {
                    setViewVisibility(view, View.GONE)
                    continue
                }
                setViewVisibility(view, View.VISIBLE)
                if (view == R.id.music_end) setTextViewText(view, s)
                setTextViewTextSize(view, TypedValue.COMPLEX_UNIT_DIP, at.time * k)
                if (d.idle) setColorInt(view, "setTextColor", lit.idle, dark.idle) else setColorInt(view, "setTextColor", lit.soft, dark.soft)
                setViewLayoutMargin(view, RemoteViews.MARGIN_TOP, (at.timeY - names.above(at.time, 400)) * k, TypedValue.COMPLEX_UNIT_DIP)
                setViewLayoutMargin(view, if (view == R.id.music_now) RemoteViews.MARGIN_LEFT else RemoteViews.MARGIN_RIGHT, at.pad * k, TypedValue.COMPLEX_UNIT_DIP)
            }

            for (b in BUTTONS) {
                val s = if (b.key == "app") at.badge.takeIf { it > 0f && opens != null }?.let { MusicLayout.Spot("app", at.w - at.pad - it / 2f, at.pad + it / 2f, 34f) }
                else if (own && b.key != "out") null else at.buttons.firstOrNull { it.key == b.key }
                if (s == null) {
                    setViewVisibility(b.view, View.GONE)
                    continue
                }
                setViewVisibility(b.view, View.VISIBLE)
                place(b.view, s.x - s.reach, s.y - s.reach, 2 * s.reach, 2 * s.reach)
                setContentDescription(b.view, when (b.key) {
                    "prev" -> tr("Previous song")
                    "next" -> tr("Next song")
                    "app" -> tr("Open the player")
                    else -> tr("Where it plays")
                })
                // With no player open there is nothing for any of them to do.
                val off = d.idle
                setBoolean(b.view, "setEnabled", !off)
                setOnClickPendingIntent(b.view, when { off -> null; b.key == "app" -> opens; else -> taps.getValue(b.key) })
                tint(b.light, lit.touch, dark.touch)
                if (b.icon == 0) continue
                setViewLayoutWidth(b.icon, BOX * s.size * k, TypedValue.COMPLEX_UNIT_DIP)
                setViewLayoutHeight(b.icon, BOX * s.size * k, TypedValue.COMPLEX_UNIT_DIP)
                if (b.key == "out") setImageViewResource(b.icon, when (MusicGlyphs.out(d)) {
                    MusicGlyphs.BUDS -> R.drawable.ic_music_buds
                    MusicGlyphs.PHONES -> R.drawable.ic_music_phones
                    else -> R.drawable.ic_music_out
                })
                if (off) tint(b.icon, lit.off, dark.off) else tint(b.icon, lit.icon, dark.icon)
            }

            // Play: a switch, which the launcher turns over the moment it is tapped.
            setViewVisibility(R.id.music_play, if (own) View.GONE else View.VISIBLE)
            if (!own) at.buttons.first { it.key == "play" }.let { s ->
                place(R.id.music_play, s.x - s.reach, s.y - s.reach, 2 * s.reach, 2 * s.reach)
                // Another icon comes in as Play. Given to a switch that is on, it would be turning to
                // Pause when its colour is set, which stops it there: so off first, and on at the end.
                if (resized) setCompoundButtonChecked(R.id.music_play, false)
                setInt(R.id.music_play, "setBackgroundResource", if (at.panel) R.drawable.music_toggle_box_panel else R.drawable.music_toggle_box)
                setColorStateList(
                    R.id.music_play, "setBackgroundTintList",
                    ColorStateList.valueOf(MusicPainter.onDisc(at, d, lit)), ColorStateList.valueOf(MusicPainter.onDisc(at, d, dark)),
                )
                setColorStateList(R.id.music_play, "setForegroundTintList", ColorStateList.valueOf(lit.touch), ColorStateList.valueOf(dark.touch))
                setContentDescription(R.id.music_play, if (d.playing) tr("Pause") else tr("Play"))
                setBoolean(R.id.music_play, "setEnabled", !d.idle)
                setCompoundButtonChecked(R.id.music_play, d.playing)
                setOnCheckedChangeResponse(R.id.music_play, RemoteViews.RemoteResponse.fromPendingIntent(taps.getValue("play")))
            }

            // The bar's list. A tap on one of its rows goes there, a finger that slides moves it.
            setViewVisibility(R.id.music_drag, if (list != 0) View.VISIBLE else View.GONE)
            removeAllViews(R.id.music_drag_list)
            if (list != 0) {
                val u = TypedValue.COMPLEX_UNIT_PX
                setViewLayoutWidth(R.id.music_drag, frame.long.toFloat(), u)
                setViewLayoutHeight(R.id.music_drag, frame.deep.toFloat(), u)
                setViewLayoutMargin(R.id.music_drag, RemoteViews.MARGIN_LEFT, at.barX * px, u)
                setViewLayoutMargin(R.id.music_drag, RemoteViews.MARGIN_TOP, at.barY * px - frame.deep / 2f, u)
                setViewLayoutHeight(R.id.music_drag_track, frame.thick.toFloat(), u)
                setColorStateList(R.id.music_drag_track, "setBackgroundTintList", ColorStateList.valueOf(lit.track), ColorStateList.valueOf(dark.track))
                setViewLayoutWidth(R.id.music_drag_cap, frame.cap.toFloat(), u)
                setViewLayoutHeight(R.id.music_drag_cap, frame.thick.toFloat(), u)
                fun cap(ink: MusicInk) = ColorUtils.blendARGB(ink.bar, ink.tip or (0xFF shl 24), MusicDrag.litCap(id, frame, d.part, d.playing) * (ink.tip ushr 24) / 255f)
                tint(R.id.music_drag_cap, cap(lit), cap(dark))
                setViewLayoutWidth(R.id.music_drag_list, frame.view.toFloat(), u)
                // A finger is for the bar only as far as fits between what is above it and the buttons
                // below. Beyond that the list is there for the light, and these take the touch.
                val spare = ((frame.deep - (if (at.two) 44f else 30f) * px) / 2f).coerceAtLeast(0f)
                setViewLayoutHeight(R.id.music_drag_above, spare, u)
                setViewLayoutHeight(R.id.music_drag_below, spare, u)
                addStableView(R.id.music_drag_list, RemoteViews(ctx.packageName, R.layout.music_list).apply {
                    setViewLayoutWidth(R.id.music_list, frame.deep.toFloat(), u)
                    setViewLayoutHeight(R.id.music_list, frame.view.toFloat(), u)
                    setPendingIntentTemplate(R.id.music_list, taps.getValue("at"))
                }, list)
            }
            place(changed = true)
        }

        val sure = !doubted.remove(id)
        val alike = if (fed) was != null && !again && d.idle == was.data.idle && (own || d.playing == was.switch) && (own || was.named == next.named) &&
            (at.cover > 0f || d.cover == was.data.cover)
        else was != null && next.edge === was.edge && next.cover === was.cover && next.words === was.words && next.bar === was.bar && next.burst == was.burst
        val room = was != null && MusicLayout(at.w, at.two, was.data).barX == at.barX
        val same = was != null && sure && alike && room && next.list == was.list && (if (fed) own == (was.slide != null) else d.length == was.data.length) && d.out == was.data.out && d.player == was.data.player
        /** The rows of what the launcher fetches, likewise. */
        fun feed(on: RemoteViews) { if (fed) MusicFeed.fill(ctx, on, id, place, d, k, names.above(at.title, 500)) }
        if (own) return Live(::full, { slide(this); feed(this) }, null, still = same && !put)
        if (fed) return Live(::full, { feed(this) }, null, still = same)
        return Live(::full, { if (list != 0) rows()?.let { setRemoteAdapter(R.id.music_list, it) } }, if (!same) null else ({
            place(changed = glow !== was!!.glow)
            if (list != 0 && MusicDrag.outdated(id, d.part)) rows()?.let { setRemoteAdapter(R.id.music_list, it) }
        }))
    }

    /**
     * Tells widget [id]'s bar, which goes by [s], that [d] was paused, played or skipped to
     * elsewhere, and returns what it goes by from then on; null if there is no such thing to tell.
     */
    private fun hint(ctx: Context, id: Int, s: Slide, d: MusicData, another: Boolean, time: Float, apart: Float, long: Int, over: Boolean): Slide? {
        val now = SystemClock.elapsedRealtime()
        val exact = System.currentTimeMillis() / 1000.0
        val clock = exact.toLong()
        val song = MusicSlide.song(MusicFeed.word(id)).let { if (another) (it + 1) % 3 else it }
        fun tell(to: Slide, anew: Boolean, second: Long) =
            to.takeIf { MusicFeed.tell(ctx, id, long, MusicSlide.word(it.playing, anew, second, song)) }
        // As with a tap on Next, a player that stands still may begin to play with the next song.
        val goes = s.playing || d.playing || MusicProvider.startsOnSkip
        fun begins(second: Long, going: Boolean = goes) = tell(Slide(s.of, if (going) (clock - second).toFloat() else 0f, now, going, clock, s.heard), true, second)

        if (another && time < 5f && apart > 1.4f) {
            skips[id] = now
            // After a song that ran to its end the next is heard as it is announced.
            if (over) begun[id]?.learnt = true
            return begins((exact - time + if (over) 0.0 else settles).roundToLong().coerceIn(clock - 5, clock + 3))
        }
        // The bar on show may still be the last song's, sent back to the start by a word. Whatever else
        // it is told has to say so again, or it would go back to where that song was.
        val word = MusicFeed.word(id)
        val sent = MusicSlide.anew(word) && (s.heard != word || MusicFeed.flying(id))
        val zero = s.second - s.at.roundToInt()
        // Another song, and the bar is where it should be, after a tap on Next, or would have to go to who knows where.
        // Some players name a song in two steps, which comes to this too.
        if (another && sent) return begins(zero, s.playing)
        if (another) return tell(s, false, clock)
        val since = now - (skips[id] ?: 0L)
        // A player often stops for a moment as it goes to the next song: that is not worth a word.
        // Before it has said which song that is, it is told from a pause by standing at the start.
        if (s.playing != d.playing) return if (!d.playing && (since < SKIPS || time < 1.5f && apart > 1.4f)) null
        else if (sent) begins(if (d.playing) (exact - time).roundToLong().coerceIn(clock - 15, clock + 3) else clock, d.playing)
        else if (d.playing) (clock - (time - s.at).roundToInt()).coerceIn(clock - 3, clock).let { tell(Slide(s.of, s.at, now, true, it, s.heard), false, it) }
        // It stops at what it shows, if that is about right: the time never steps back a second.
        else (if (apart < 1.4f) clock else s.second + (time - s.at).roundToInt()).coerceIn(clock - 3, clock).let { tell(Slide(s.of, s.at + (it - s.second).coerceAtLeast(0L), now, false, it, s.heard), false, it) }

        // A song is announced before it is heard, and by how much shows only once it is.
        if (!d.playing || d.since == 0L || since > FOLLOWS || time > 8f) return null
        val b = begun[id] ?: return null
        val sure = now - b.at > SURE
        if (sure && !b.learnt) {
            b.learnt = true
            settles = (settles + (exact - time - b.clock).coerceIn(0.0, 2.5)) / 2
        }
        val due = (exact - time).roundToLong()
        val ahead = due - (s.second - s.at.roundToInt())
        // While it still waits at the start nobody sees it put right; after that only if it is worth a step.
        val waits = clock - s.second + s.at.roundToInt() <= 0
        return if (ahead >= 2 || ahead > 0 && waits || ahead < 0 && sure) begins(due) else null
    }
    /** The song each widget shows, and when it was announced, by the phone's two clocks. */
    private val songs = ConcurrentHashMap<Int, String>()
    private class Begun(val at: Long, val clock: Double, var learnt: Boolean = false)
    private val begun = ConcurrentHashMap<Int, Begun>()
    /** How long after that a song is heard, as the last ones had it, in seconds. */
    @Volatile private var settles = 1.2
    /** And how long after a tap on Next. */
    private val heard get() = MusicProvider.lag + settles.toFloat()
    /** By then it has begun, and the player says rightly where it is. */
    private const val SURE = 2_600L
    /** For so long after a skip its time is looked after. */
    private const val FOLLOWS = 7_000L

    /** When widgets last went to another song. */
    private val skips = ConcurrentHashMap<Int, Long>()
    private const val SKIPS = 2_500L

    /** From what was [was] shown to [d]: which parts change, and how. */
    private fun step(was: Shown?, size: String, d: MusicData, at: MusicLayout, now: Long, held: Boolean, list: Int, glow: Bitmap?, /** On live blur, which alone has light along its edge. */ lit: Boolean): Shown {
        // An empty player has the light every other widget has, not one of its own.
        val edge = d.playing to if (d.idle || !lit) 0 else d.colors.glow
        val names = Words(d.title, d.artist, d.idle)
        if (was == null) return Shown(
            size, d, now, Part(edge, null, R.layout.music_still, id()), Part(d.cover, null, R.layout.music_still, id()), Part(names, null, 0, id()),
            Part(d.part, null, R.layout.music_bar, id()), 0, 0L, list, glow,
        )
        // Ended a while ago: the same once more, standing still. Otherwise a launcher that makes
        // its views anew, after a restart say, would play the last change again.
        val over = was.moved > 0L && now - was.moved > SETTLED
        fun <T> part(p: Part<T>, v: T, still: Int, swap: Int) = when {
            v != p.now -> Part(v, p.now, swap, id())
            over && p.before != null -> Part(v, null, still, id())
            else -> p
        }
        val cover = part(was.cover, d.cover, R.layout.music_still, R.layout.music_flip)
        // Where the bar would be had nothing happened but time.
        val due = was.data.part + if (was.data.playing && d.length > 0) (now - was.at) / 1000f / d.length else 0f
        val jump = d.part - due
        val leap = d.part - was.data.part
        val bar = when {
            held || !at.bar -> was.bar
            abs(jump) * (if (d.length > 0) d.length else 1) > 2.5f && abs(leap) > 0.012f -> Part(d.part, was.data.part, glide(leap), id())
            over && was.bar.before != null -> Part(d.part, null, R.layout.music_bar, id())
            else -> was.bar
        }
        val turned = cover !== was.cover && cover.before != null && at.cover > 0f
        val next = Shown(
            size, d, now,
            part(was.edge, edge, R.layout.music_still, R.layout.music_light_swap), cover, part(was.words, names, 0, 1),
            bar, burst = if (turned) id() else if (over) 0 else was.burst, moved = 0L, list, glow,
        )
        val moves = listOf(next.edge to was.edge, next.cover to was.cover, next.words to was.words, next.bar to was.bar)
            .any { (a, b) -> a !== b && a.before != null }
        return Shown(
            size, d, now, next.edge, next.cover, next.words, next.bar, next.burst,
            when { moves -> now; over -> 0L; else -> was.moved }, list, glow,
        )
    }

    /** The layout whose bar comes in from [leap] of its length away, on or back. */
    private fun glide(leap: Float): Int {
        val i = GLIDES.indices.minBy { abs(GLIDES[it] - abs(leap) * 100f) }
        return if (leap > 0f) ON[i] else BACK[i]
    }

    private fun words(halo: Boolean, long: Boolean, swap: Boolean) = when {
        halo && long -> if (swap) R.layout.music_words_halo_long_swap else R.layout.music_words_halo_long
        halo -> if (swap) R.layout.music_words_halo_swap else R.layout.music_words_halo
        long -> if (swap) R.layout.music_words_long_swap else R.layout.music_words_long
        else -> if (swap) R.layout.music_words_swap else R.layout.music_words
    }

    /** How the phone's own font measures, to stand a text view's line where the boards have it. */
    private class Names(at: MusicLayout) {
        private fun paint(size: Float, weight: Int) = TextPaint().apply {
            // Measured large: font measures come in whole px.
            textSize = size * 10f
            typeface = Typeface.create(Typeface.DEFAULT, weight, false)
        }
        private val above = listOf(at.title to 500, at.title to 400, at.artist to 400, at.time to 400).associateWith { (s, w) -> -paint(s, w).fontMetrics.ascent / 10f }
        fun above(size: Float, weight: Int) = above.getValue(size to weight)
        fun wide(s: String, size: Float) = paint(size, 500).apply { letterSpacing = MusicPainter.SPACING }.measureText(s) / 10f
    }

    fun coverOf(cover: String, at: MusicLayout, px: Float, ink: MusicInk) = covers.of(cover, at, px, ink)

    /** The covers as they are shown, for the last few songs. */
    private object covers {
        private val made = object : LinkedHashMap<String, Bitmap>(8, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>) = size > 8
        }

        @Synchronized
        fun of(cover: String, at: MusicLayout, px: Float, ink: MusicInk): Bitmap {
            val side = ceil(at.cover * px).toInt().coerceAtLeast(1)
            return made.getOrPut("$side ${at.coverR} ${if (cover.isEmpty()) "${ink.empty} ${ink.off}" else ""} $cover") {
                Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also { b ->
                    val c = Canvas(b)
                    c.scale(side / at.cover, side / at.cover)
                    MusicPainter.cover(c, MusicData(cover = cover), RectF(0f, 0f, at.cover, at.cover), at.coverR, ink)
                }.asShared()
            }
        }
    }

    /** The last light behind the bar's tip: past the start of a song it is the same one, second after second. */
    private object glows {
        private var last: Triple<Bitmap, Float, Bitmap>? = null

        @Synchronized
        fun of(grown: Float, size: Float, px: Float): Bitmap? {
            val scale = MusicLayout.KIT * size * px
            val b = ConicLight.light(grown, scale) ?: return null
            last?.let { (from, s, shared) -> if (from === b && s == scale) return shared }
            return b.asShared().also { last = Triple(b, scale, it) }
        }

        private var turned: Triple<Bitmap, Int, Bitmap>? = null
        private var level: Triple<Bitmap, Int, Bitmap>? = null

        /** The same for a list that lies on its side: turned so that it stands right in there. */
        fun upright(b: Bitmap, back: Float) = made(b, back, true)

        /** The same as it is, but for its far end. */
        fun soft(b: Bitmap, back: Float) = if (back >= b.width) b else made(b, back, false)

        /**
         * The list begins [back] px behind the tip. A light that reaches further would be cut off
         * straight, so it fades out towards there.
         */
        @Synchronized
        private fun made(b: Bitmap, back: Float, turn: Boolean): Bitmap {
            val room = if (back >= b.width) b.width else (back / 6f).roundToInt() * 6
            (if (turn) turned else level)?.let { (from, r, to) -> if (from === b && r == room) return to }
            val to = if (turn) Bitmap.createBitmap(b.height, b.width, Bitmap.Config.ARGB_8888) else Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
            val soft = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b
            Canvas(to).apply {
                if (turn) {
                    translate(to.width.toFloat(), 0f)
                    rotate(90f)
                }
                drawBitmap(soft, 0f, 0f, null)
                if (room < b.width) {
                    val start = (b.width - room).toFloat()
                    drawRect(0f, 0f, b.width.toFloat(), b.height.toFloat(), Paint().apply {
                        shader = LinearGradient(start, 0f, start + (room * 0.7f).coerceAtLeast(1f), 0f, Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP)
                        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                    })
                }
            }
            return to.asShared().also { Triple(b, room, it).let { t -> if (turn) turned = t else level = t } }
        }
    }

    /** A widget's taps, kept: asking Android for each of them every second is a lot of asking. */
    private object Taps {
        private val made = ConcurrentHashMap<Int, Map<String, PendingIntent>>()
        fun of(ctx: Context, id: Int) = made.getOrPut(id) { MusicTaps.KEYS.associateWith { MusicTaps.intent(ctx, id, it) } }
        private val opens = ConcurrentHashMap<String, PendingIntent>()
        fun open(ctx: Context, id: Int, player: String): PendingIntent? =
            opens["$id $player"] ?: MusicTaps.open(ctx, id, player)?.also { opens["$id $player"] = it }
    }

    /** The side of an icon's box, in the boards' units. */
    private const val BOX = 48f
    /** After this long every animation has ended. */
    const val SETTLED = 1_800L
    /** After a tap and nothing more for this long, small corrections may be sent. */
    private const val CALM = 4_000L
    /** After this long the bar has come to where it was going, and is one that a finger can move. */
    private const val GLIDED = 700L

    private class Press(val key: String, val view: Int, val icon: Int, val light: Int)
    private val BUTTONS = listOf(
        Press("prev", R.id.music_prev, R.id.music_prev_icon, R.id.music_prev_light), Press("next", R.id.music_next, R.id.music_next_icon, R.id.music_next_light),
        Press("out", R.id.music_out, R.id.music_out_icon, R.id.music_out_light), Press("app", R.id.music_app, 0, R.id.music_app_light),
    )

    /** In % of the bar, as tools/gen_music_views.py has them. */
    private val GLIDES = intArrayOf(2, 4, 7, 11, 16, 22, 30, 40, 50, 60, 70, 80, 90, 100)
    private val ON = intArrayOf(
        R.layout.music_bar_on_2, R.layout.music_bar_on_4, R.layout.music_bar_on_7, R.layout.music_bar_on_11, R.layout.music_bar_on_16,
        R.layout.music_bar_on_22, R.layout.music_bar_on_30, R.layout.music_bar_on_40, R.layout.music_bar_on_50, R.layout.music_bar_on_60,
        R.layout.music_bar_on_70, R.layout.music_bar_on_80, R.layout.music_bar_on_90, R.layout.music_bar_on_100,
    )
    private val BACK = intArrayOf(
        R.layout.music_bar_back_2, R.layout.music_bar_back_4, R.layout.music_bar_back_7, R.layout.music_bar_back_11, R.layout.music_bar_back_16,
        R.layout.music_bar_back_22, R.layout.music_bar_back_30, R.layout.music_bar_back_40, R.layout.music_bar_back_50, R.layout.music_bar_back_60,
        R.layout.music_bar_back_70, R.layout.music_bar_back_80, R.layout.music_bar_back_90, R.layout.music_bar_back_100,
    )
}
