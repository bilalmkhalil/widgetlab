package com.widgetlab.app.widget

import android.annotation.SuppressLint
import android.appwidget.AppWidgetManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.res.Configuration
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LightingColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.PowerManager
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.text.TextPaint
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.widgetlab.app.R
import com.widgetlab.app.engine.data.MusicData
import com.widgetlab.app.engine.data.MusicProvider
import com.widgetlab.app.engine.render.MusicInk
import com.widgetlab.app.engine.render.MusicLayout
import com.widgetlab.app.engine.render.MusicLight
import com.widgetlab.app.engine.render.MusicPainter
import com.widgetlab.app.engine.render.SlideHold
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil

/**
 * Brings another song to the Music widget at the moment it begins.
 *
 * ColorOS's launcher holds back whatever a widget is sent for a second and a half, so its cover and
 * name used to turn that much after the music. It does not hold back Android's other message to a
 * widget, that the data of one of its lists has changed: at that the launcher makes the list's rows
 * anew from the views it has, and a picture in there that is given by its address is fetched again.
 * So what a song changes lies in two such lists of one row each, [BACK] behind the bar and [FRONT]
 * before it, all of it pictures that are asked for here ([MusicFeedProvider]). The row holds each part
 * three times: as it stands, and the old and the new of it with the animation that leads from one to
 * the other. Which of them are to be seen is decided by which get a picture and which a clear dot.
 */
internal object MusicFeed {
    const val AUTHORITY = "com.widgetlab.helper.feed"
    private val BACK = R.id.music_back
    private val FRONT = R.id.music_front

    /** Wherever the bar's own drawing is, as that leaves the song's length to this. */
    val works get() = SlideHold.works

    /** After this long a change has been seen or never will be. */
    private const val FRESH = 1_200L
    /** Sent whole, and not held back, the launcher may make a row again just after an animation began: so early it may begin once more. */
    private const val AGAIN = 120L
    /** This long after word of a change the launcher should have asked. */
    private const val SILENT = 2_000L

    /** What all pictures of a widget are drawn for. */
    class Place(val at: MusicLayout, val px: Float, val corner: Float, val halo: Boolean, val lit: MusicInk, val dark: MusicInk, val look: String)

    /** One part: what it shows, what it showed, and whether the way from one to the other was seen. */
    private class Part {
        var key = ""
        var now: File? = null
        /** The words without a long name and the length, which the widget has itself once it has caught up. */
        var settled: File? = null
        var before: File? = null
        var at = 0L
        var played = 0
        var moves = false
        /** [still]: it is the same in another look, which is no reason to turn it over. */
        fun turn(key: String, now: File?, settled: File? = now, still: Boolean = false) {
            before = if (still || this.key.isEmpty()) null else this.now
            this.key = key
            this.now = now
            this.settled = settled
            calm = false
            at = SystemClock.elapsedRealtime()
            played = 0
        }
        /** Whether it was last fetched as [settled]. */
        var calm = false
    }

    private class Widget {
        /** The last [MusicSlide.word] its bar was told. */
        var word = 0
        var long = 0
        val cover = Part()
        val words = Part()
        val edge = Part()
        var burst: File? = null
        var burstAt = 0L
        var song = ""
        /** What the views last sent were made for, by their number, and which of them were last seen up. */
        var sent = 0
        val made = LinkedHashMap<Int, String>()
        var sentAt = 0L
        var landed = 0
        var told = 0L
        var asked = 0L
        /** It did not ask when it was told, so there is most likely no Home screen on show. */
        var deaf = false
        var look = ""
        /** The song it shows, and whether that plays: all but the look. */
        var shows = ""
    }

    private val widgets = ConcurrentHashMap<Int, Widget>()
    private val main = Handler(Looper.getMainLooper())
    private var numbers = 0
    private val gate = Any()
    private lateinit var token: String
    @Volatile private var dir: File? = null
    /** A clear dot, and a clear line longer than any name's place, which pushes a long one out of it. */
    private lateinit var dot: File
    private lateinit var push: File

    /** Set by the debug build's stand-in for a Home screen, which Android does not pass anything on to. */
    @Volatile internal var tell: ((id: Int, view: Int) -> Unit)? = null

    private fun ready(ctx: Context): File = dir ?: synchronized(gate) {
        dir?.let { return it }
        // Kept: the launcher goes on asking for the same addresses when the helper has started anew.
        val kept = ctx.getSharedPreferences("music", Context.MODE_PRIVATE)
        token = kept.getString("feed", null) ?: UUID.randomUUID().toString().also { kept.edit().putString("feed", it).apply() }
        val to = File(ctx.cacheDir, "feed").also { it.mkdirs() }
        // The pictures of a helper before this one.
        to.listFiles()?.forEach { it.delete() }
        fun clear(name: String, wide: Int) = File(to, name).also { f ->
            f.outputStream().use { Bitmap.createBitmap(wide, 1, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        dot = clear("dot.png", 1)
        push = clear("push.png", 2_400)
        to.also { dir = it }
    }

    /** For how many ms more widget [id]'s new cover or words are on their way in. Sent whole in the middle of that, it would be cut off. */
    fun turning(id: Int): Long = widgets[id]?.let { w ->
        val last = maxOf(w.cover.takeIf { it.before != null }?.at ?: 0L, w.words.takeIf { it.before != null }?.at ?: 0L)
        (last + TURN - SystemClock.elapsedRealtime()).coerceIn(0L, TURN)
    } ?: 0L
    private const val TURN = 600L

    fun forget(id: Int) { widgets.remove(id) }

    /** What widget [id]'s bar was last told; one that is drawn now has it in it. */
    fun word(id: Int) = widgets[id]?.word ?: 0

    /** Tells widget [id]'s bar, [long] px long, a [MusicSlide.word], which it has at once. False if it can't be. */
    fun tell(ctx: Context, id: Int, long: Int, word: Int): Boolean {
        val w = widgets[id] ?: return false
        if (w.sent == 0 || w.word == word || tell == null && Build.VERSION.SDK_INT != 37) return false
        flag(ctx, long, word)
        synchronized(this) {
            w.word = word
            w.long = long
        }
        // Should this not come through, the bar is drawn anew anyway, only later.
        return tell?.let { it(id, R.id.slide_flag); true } ?: (can(ctx) && runCatching { say(ctx, id, R.id.slide_flag) }.isSuccess)
    }

    /** Where the bar of the views that are being made fetches what it is told. Call [fill] first. */
    fun flagOf(ctx: Context, id: Int, long: Int): Uri {
        ready(ctx)
        val w = synchronized(this) { widgets.getOrPut(id, ::Widget).also { it.long = long } }
        flag(ctx, long, w.word)
        return Uri.parse("content://$AUTHORITY/$token/$id/0/f")
    }

    /** The picture that says [word], see [SlideHold.flag]: nothing but its height counts. */
    fun flag(ctx: Context, long: Int, word: Int, none: Int? = null): File {
        return flag(ctx, if (none == null) SlideHold.flag(ctx, long, word) else SlideHold.flag(ctx, long, word, none))
    }

    /** A picture [tall] px tall. */
    fun flag(ctx: Context, tall: Int): File {
        return File(ready(ctx), "flag$tall.png").also { f ->
            if (!f.exists()) f.outputStream().use { Bitmap.createBitmap(1, tall, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** Where the launcher fetches [what] for widget [id], from the views that are number [n]. */
    fun address(ctx: Context, id: Int, n: Int, what: String): Uri {
        ready(ctx)
        return Uri.parse("content://$AUTHORITY/$token/$id/$n/$what")
    }

    /** Has the launcher fetch the rows of [view] of widget [id] anew. False if it can't be told. */
    fun said(ctx: Context, id: Int, view: Int): Boolean =
        tell?.let { it(id, view); true } ?: (can(ctx) && runCatching { say(ctx, id, view) }.isSuccess)

    /**
     * Whether word of a change may be sent at all. Android keeps it for a launcher that is off the
     * screen, and ColorOS's then trips over it: that widget and all after it lose what they missed.
     * With the screen off it surely is.
     */
    private fun can(ctx: Context) = tell != null || ctx.getSystemService(PowerManager::class.java)?.isInteractive != false

    /** Whether the views last sent to widget [id] are the ones on the Home screen. */
    @Synchronized
    fun up(id: Int) = widgets[id]?.let { it.sent != 0 && it.landed >= it.sent } == true

    /** Views sent to widget [id] are not up yet, so a tap in between is not in them. */
    @Synchronized
    fun flying(id: Int) = widgets[id]?.let { it.landed < it.sent && SystemClock.elapsedRealtime() - it.sentAt < 3_000L } == true

    /**
     * Shows [d] in widget [id], at once if that is another song than before. [total] adds the song's
     * length, for the sizes that have it at the end of the bar.
     */
    fun show(ctx: Context, id: Int, p: Place, d: MusicData, total: Boolean) {
        ready(ctx)
        val ink = if (p.lit !== p.dark && !night(ctx)) p.lit else p.dark
        val at = p.at
        val base = "${p.look} ${at.w} ${p.px} ${ink === p.dark}"
        val w = synchronized(this) { widgets.getOrPut(id, ::Widget) }
        val song = song(d)
        val words = "$base $song ${d.idle} $total"
        val cover = "$base ${d.cover.hashCode()} ${d.cover.length}"
        // Only live blur has light along the edge.
        val dim = d.idle || !ink.lit
        val edge = "$base ${if (ink.lit) d.playing else false} ${if (dim) 0 else ink.glow}"
        // With another look the widget is sent whole, and brings its pictures with it.
        val whole = w.look != p.look
        val same = "${d.idle} ${d.playing} ${d.cover.hashCode()}\n$song"
        val still = whole && w.shows == same
        w.shows = same
        w.look = p.look
        // Drawn before anyone hears of it: the launcher stands still while it waits for a picture.
        if (w.cover.key != cover || w.words.key != words) {
            val c = if (at.cover > 0f) file(ctx, "c $cover") { MusicViews.coverOf(d.cover, at, p.px, ink) } else null
            val long = long(at, d, p.px)
            val all = file(ctx, "w $words $total") { words(p, ink, d, name = true, total) }
            // Once the widget has caught up, its bar has the length and lets it go with a finger.
            val calm = if (!long && !total) all else file(ctx, "v $words $total") { words(p, ink, d, name = !long, total = false) }
            synchronized(this) {
                if (w.cover.key != cover) {
                    val turns = !still && w.cover.key.isNotEmpty() && at.cover > 0f
                    w.cover.turn(cover, c, still = still)
                    if (turns) {
                        w.burst = file(ctx, "burst ${ink.touch}") { burst(ink.touch) }
                        w.burstAt = SystemClock.elapsedRealtime()
                    }
                }
                if (w.words.key != words) w.words.turn(words, all, calm, still)
                w.song = song
            }
            if (!whole) {
                changed(ctx, id, w, FRONT)
                if (w.burstAt > 0L && w.edge.key == edge) changed(ctx, id, w, BACK)
            }
        }
        if (w.edge.key != edge) {
            val e = if (dim) null else file(ctx, "e $edge") { light(p, ink, d.playing) }
            synchronized(this) { w.edge.turn(edge, e, still = still) }
            if (!whole) changed(ctx, id, w, BACK)
        }
    }

    /** Draws what [show] would need for [d] at [p], and shows it nowhere. By the same names, see there. */
    fun ahead(ctx: Context, p: Place, d: MusicData, total: Boolean) {
        ready(ctx)
        val ink = if (p.lit !== p.dark && !night(ctx)) p.lit else p.dark
        val base = "${p.look} ${p.at.w} ${p.px} ${ink === p.dark}"
        val words = "$base ${song(d)} ${d.idle} $total"
        val long = long(p.at, d, p.px)
        if (p.at.cover > 0f) file(ctx, "c $base ${d.cover.hashCode()} ${d.cover.length}") { MusicViews.coverOf(d.cover, p.at, p.px, ink) }
        if (p.at.cover > 0f) file(ctx, "burst ${ink.touch}") { burst(ink.touch) }
        file(ctx, "w $words $total") { words(p, ink, d, name = true, total) }
        if (long || total) file(ctx, "v $words $total") { words(p, ink, d, name = !long, total = false) }
        if (!d.idle && ink.lit) file(ctx, "e $base ${d.playing} ${ink.glow}") { light(p, ink, d.playing) }
    }

    private fun song(d: MusicData) = "${d.title}\n${d.artist}\n${d.length}"

    /** Whether the name needs more than its line. On the 2x2 it is cut short, as on the control panel. */
    private fun long(at: MusicLayout, d: MusicData, px: Float) =
        !at.panel && !d.idle && type(at.title * px, 500, 0).measureText(d.title) > (at.textEnd - at.textX) * px

    /** The rows of both lists, into the outermost [on], for the views that show [d]. */
    @SuppressLint("NewApi")
    fun fill(ctx: Context, on: RemoteViews, id: Int, p: Place, d: MusicData, k: Float, above: Float) {
        ready(ctx)
        val n = synchronized(this) {
            val w = widgets.getOrPut(id, ::Widget)
            w.sent = ++numbers
            w.sentAt = SystemClock.elapsedRealtime()
            w.made[w.sent] = song(d)
            while (w.made.size > 6) w.made.remove(w.made.keys.first())
            w.sent
        }
        fun uri(what: String) = Uri.parse("content://$AUTHORITY/$token/$id/$n/$what")
        val at = p.at
        val dp = TypedValue.COMPLEX_UNIT_DIP
        val px = TypedValue.COMPLEX_UNIT_PX
        fun RemoteViews.three(part: String, s: Int, o: Int, nw: Int) {
            setImageViewUri(s, uri("${part}s"))
            setImageViewUri(o, uri("${part}o"))
            setImageViewUri(nw, uri("${part}n"))
        }
        fun RemoteViews.place(view: Int, x: Float, y: Float, wide: Float, tall: Float, unit: Int) {
            setViewLayoutWidth(view, wide, unit)
            setViewLayoutHeight(view, tall, unit)
            setViewLayoutMargin(view, RemoteViews.MARGIN_LEFT, x, unit)
            setViewLayoutMargin(view, RemoteViews.MARGIN_TOP, y, unit)
        }
        fun row(r: RemoteViews) = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1).addItem(1L, r).build()
        on.setRemoteAdapter(BACK, row(RemoteViews(ctx.packageName, R.layout.music_feed_back).apply {
            three("e", R.id.music_feed_es, R.id.music_feed_eo, R.id.music_feed_en)
            setViewOutlinePreferredRadius(R.id.music_feed_burst, p.corner * k, dp)
            val far = at.h * 2.6f
            val mid = at.pad + at.cover / 2f
            place(R.id.music_feed_b, (mid - far / 2f) * k, (mid - far / 2f) * k, far * k, far * k, dp)
            setImageViewUri(R.id.music_feed_b, uri("b"))
        }))
        on.setRemoteAdapter(FRONT, row(RemoteViews(ctx.packageName, if (p.halo) R.layout.music_feed_front_halo else R.layout.music_feed_front).apply {
            three("c", R.id.music_feed_cs, R.id.music_feed_co, R.id.music_feed_cn)
            if (at.cover > 0f) place(R.id.music_feed_cover, at.pad * k, at.pad * k, at.cover * k, at.cover * k, dp)
            else setViewVisibility(R.id.music_feed_cover, View.GONE)
            val box = area(at, p.px)
            place(R.id.music_feed_words, box.left, box.top, box.width(), box.height(), px)
            three("w", R.id.music_feed_ws, R.id.music_feed_wo, R.id.music_feed_wn)
            if (long(at, d, p.px)) {
                setImageViewUri(R.id.music_feed_push, uri("p"))
                setViewLayoutWidth(R.id.music_feed_long, (at.textEnd - at.textX) * k, dp)
                setViewLayoutMargin(R.id.music_feed_long, RemoteViews.MARGIN_LEFT, at.textX * k, dp)
                setTextViewText(R.id.music_title, d.title)
                setTextViewTextSize(R.id.music_title, dp, at.title * k)
                setColorInt(R.id.music_title, "setTextColor", p.lit.main, p.dark.main)
                setViewLayoutWidth(R.id.music_title, (at.textEnd - at.textX) * k, dp)
                setViewLayoutMargin(R.id.music_title, RemoteViews.MARGIN_TOP, (at.titleY - above) * k, dp)
            } else setViewVisibility(R.id.music_feed_long, View.GONE)
        }))
    }

    // ---------------------------------------------------------------- telling the launcher

    private fun changed(ctx: Context, id: Int, w: Widget, view: Int) {
        // Nothing up yet that could ask.
        if (w.sent == 0) return
        if (w.deaf || !can(ctx)) return again(ctx, id)
        w.told = SystemClock.elapsedRealtime()
        val said = tell?.let { it(id, view); true } ?: runCatching { say(ctx, id, view) }.onFailure { Log.w("WidgetLabMusic", "could not tell the launcher", it) }.isSuccess
        // Should it not have heard, it is sent the widget whole, as before.
        main.postDelayed({
            val silent = synchronized(this) { (widgets[id] === w && w.asked < w.told).also { if (it) w.deaf = true } }
            if (silent) again(ctx, id)
        }, if (said) SILENT else 0L)
    }

    /**
     * Android's own "the data of this widget's list has changed". Its public form, notifyAppWidgetViewDataChanged,
     * asks the app for new views on Android 17 and sends those instead, which the launcher holds back like any others.
     */
    @SuppressLint("PrivateApi")
    @Suppress("DEPRECATION")
    private fun say(ctx: Context, id: Int, view: Int) {
        // The number below is Android 17's. A later one is asked the public way, and gets the widget whole if that brings nothing.
        if (Build.VERSION.SDK_INT != 37) return AppWidgetManager.getInstance(ctx).notifyAppWidgetViewDataChanged(id, view)
        val service = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, Context.APPWIDGET_SERVICE) as IBinder
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken("com.android.internal.appwidget.IAppWidgetService")
            data.writeString(ctx.packageName)
            data.writeIntArray(intArrayOf(id))
            data.writeInt(view)
            service.transact(VIEW_DATA_CHANGED, data, reply, 0)
            reply.readException()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    /** Its number in Android 17. */
    private const val VIEW_DATA_CHANGED = 17

    private fun again(ctx: Context, id: Int) {
        MusicViews.anew(id)
        MusicProvider.onMove?.invoke(ctx.applicationContext)
    }

    // ---------------------------------------------------------------- what the launcher fetches

    /** The picture for [uri], or null for a clear dot. Called while the launcher waits. */
    fun picture(ctx: Context, uri: Uri): File? {
        ready(ctx)
        val p = uri.pathSegments
        if (p.size != 4 || p[0] != token) return null
        val id = p[1].toIntOrNull() ?: return null
        val n = p[2].toIntOrNull() ?: return null
        if (ToggleViews.knows(p[3])) return ToggleViews.flag(ctx, id, n, p[3])
        val w = widgets[id] ?: return null.also { main.post { again(ctx, id) } }
        if (p[3] == "f") return flag(ctx, w.long, w.word)
        return synchronized(this) {
            val time = SystemClock.elapsedRealtime()
            // Asked out of the blue: a launcher that starts anew, with views from who knows when.
            val anew = n <= w.landed && time - w.told > SILENT && time - w.asked > SILENT && time - w.sentAt > SILENT && w.asked > 0L
            if (anew) main.post { again(ctx, id) }
            w.asked = time
            w.deaf = false
            if (n > w.landed) w.landed = n
            val what = p[3]
            if (what == "b") return@synchronized w.burst.takeIf { time - w.burstAt < FRESH }.also { w.burst = null }
            // The views on show are for this very song: they have its name, if long, and its length.
            val calm = w.made[n] == w.song
            if (what == "p") return@synchronized if (calm) null else push
            val part = when (what[0]) { 'c' -> w.cover; 'w' -> w.words; else -> w.edge }
            if (what[1] == 's') {
                val gone = time - part.at
                part.moves = part.before != null && gone < FRESH && (part.played == 0 || part.played != n && gone < AGAIN)
                if (part.moves) part.played = n
                part.calm = calm
            }
            val now = if (part.calm) part.settled else part.now
            when (what[1]) {
                's' -> if (part.moves) null else now
                'o' -> if (part.moves) part.before else null
                else -> if (part.moves) now else null
            }
        }
    }

    fun dot(ctx: Context): File { ready(ctx); return dot }

    // ---------------------------------------------------------------- the pictures

    private val files = object : LinkedHashMap<String, File>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, File>): Boolean {
            if (size <= 40) return false
            eldest.value.delete()
            return true
        }
    }
    private var made = 0

    /** How many pictures were drawn so far. */
    val drawn get() = synchronized(files) { made }

    private fun file(ctx: Context, key: String, draw: () -> Bitmap): File? = synchronized(files) {
        files[key]?.let { return it }
        val f = File(ready(ctx), "${made++}.png")
        f.outputStream().use { draw().compress(Bitmap.CompressFormat.PNG, 100, it) }
        f.also { files[key] = it }
    }

    private fun night(ctx: Context) = ctx.applicationContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private fun type(size: Float, weight: Int, color: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        typeface = Typeface.create(Typeface.DEFAULT, weight, false)
        letterSpacing = MusicPainter.SPACING
        this.color = color
    }

    /** Where the words are, in px: the song's name and artist, and the time at the far end. */
    private fun area(at: MusicLayout, px: Float): RectF {
        val foot = if (at.full) at.timeY + 10f else maxOf(at.artistY, at.idleY) + 12f
        return RectF(((at.textX - 4f) * px).toInt().toFloat(), 0f, ceil(at.w * px), ceil(foot * px))
    }

    private fun words(p: Place, ink: MusicInk, d: MusicData, name: Boolean, total: Boolean): Bitmap {
        val at = p.at
        val px = p.px
        val box = area(at, px)
        val b = Bitmap.createBitmap(box.width().toInt().coerceAtLeast(1), box.height().toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.translate(-box.left, -box.top)
        fun line(s: String, base: Float, size: Float, weight: Int, color: Int) {
            if (s.isEmpty()) return
            // As a text view has it, which the long names are.
            val t = type(size * px, weight, color).apply { if (p.halo) setShadowLayer(6f, 0f, 0f, 0x66000000) }
            val x = at.textX * px
            val end = at.textEnd * px
            if (t.measureText(s) <= end - x) return c.drawText(s, x, base * px, t)
            val area = RectF(box.left, (base - size * 1.3f) * px, end, (base + size * 0.6f) * px)
            c.saveLayer(area, null)
            c.drawText(s, x, base * px, t)
            c.drawRect(area, Paint().apply {
                shader = LinearGradient(end - 34f * px, 0f, end, 0f, Color.BLACK, Color.TRANSPARENT, Shader.TileMode.CLAMP)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            })
            c.restore()
        }
        if (d.idle) line(d.artist, at.idleY, at.title, 400, ink.idle) else {
            if (name) line(d.title, at.titleY, at.title, 500, ink.main)
            line(d.artist, at.artistY, at.artist, 400, ink.soft)
        }
        // Like the time at the other end, which the bar's own drawing has (MusicSlide).
        if (total && at.full) c.drawText(MusicLayout.end(d), (at.w - at.pad) * px, at.timeY * px, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = at.time * px
            typeface = Typeface.create(Typeface.DEFAULT, 400, false)
            textAlign = Paint.Align.RIGHT
            color = ink.soft
        })
        return b
    }

    private fun light(p: Place, ink: MusicInk, playing: Boolean): Bitmap {
        val white = MusicLight.edge(p.at.w, p.at.h, p.corner, p.px, playing)
        return Bitmap.createBitmap(white.width, white.height, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawBitmap(white, 0f, 0f, Paint().apply { colorFilter = LightingColorFilter(ink.glow, 0) })
        }
    }

    /** drawable/music_light in [color]. */
    private fun burst(color: Int) = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).also {
        val rgb = color and 0xFFFFFF
        Canvas(it).drawCircle(100f, 100f, 100f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(100f, 100f, 100f, intArrayOf(rgb or (0x4D shl 24), rgb or (0x26 shl 24), rgb), null, Shader.TileMode.CLAMP)
        })
    }
}

/** Hands the launcher the pictures of [MusicFeed]. It gives nothing to anyone who doesn't know their addresses. */
class MusicFeedProvider : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = "image/png"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val ctx = context!!.applicationContext
        val f = runCatching { MusicFeed.picture(ctx, uri)?.takeIf(File::exists) }.getOrNull() ?: MusicFeed.dot(ctx)
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
