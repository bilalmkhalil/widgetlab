package com.widgetlab.app.widget

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.res.ColorStateList
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.content.Intent
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.widgetlab.app.R
import com.widgetlab.app.engine.data.MusicProvider
import com.widgetlab.app.engine.render.MusicInk
import com.widgetlab.app.engine.render.MusicPainter
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The bar of the Music widget under a sliding finger.
 *
 * A widget hears of taps, never of a finger that moves, and the launcher takes a sideways one to
 * turn its page. A list is the exception to both: the launcher leaves a finger alone that has begun
 * to scroll one, and the list makes each row as it comes into view. So the bar is a list on its
 * side. The launcher itself keeps it under the finger, at once; the helper learns how far it went
 * from the pictures the new rows ask for ([MusicDragProvider]), shows the time, and once the finger
 * rests, takes the song there.
 *
 * Filling a list is slow: on the phone each row takes the launcher some 5 to 10 ms, during which
 * the Home screen stands still. So at rest it holds one row, as long as the bar and drawn like it.
 * [SIDE] short rows wait on either side, and are only made when a finger brings them in.
 *
 * From the top, which is the left: the short rows for what can come in from the left, the bar, and
 * the short rows to its right. The played part ends a bar's length from the top, so scrolled by s,
 * the song is at 1 - s.
 *
 * A finger that turns back brings the bar's own row in again, which says nothing. So once it seems
 * to rest, every row is given a new picture to ask for, and those in view tell where it really is.
 */
internal object MusicDrag {
    const val AUTHORITY = "com.widgetlab.helper.music"
    private const val SIDE = 40
    /** This long without a new row, and the finger has come to rest. */
    private const val REST = 240L
    /** How long to wait for one more answer, once the first came. */
    private const val ANSWERS = 90L
    /** The launcher may hold a widget's update back for a second and a half. */
    private const val NO_ANSWER = 3_000L
    /** After that the bar is laid out anew around the new place, unless the finger goes on. */
    private const val PUT_BACK = 4_000L
    /** So long after the bar is known to rest the light behind its tip comes back. */
    private const val RELIGHT = 160L
    /** Not more often than this is the time shown anew while the finger moves. */
    private const val SHOW = 110L

    val SLICES = intArrayOf(
        R.id.music_slice_0, R.id.music_slice_1, R.id.music_slice_2, R.id.music_slice_3, R.id.music_slice_4,
        R.id.music_slice_5, R.id.music_slice_6, R.id.music_slice_7, R.id.music_slice_8, R.id.music_slice_9,
        R.id.music_slice_10, R.id.music_slice_11, R.id.music_slice_12, R.id.music_slice_13, R.id.music_slice_14,
        R.id.music_slice_15, R.id.music_slice_16, R.id.music_slice_17, R.id.music_slice_18, R.id.music_slice_19,
        R.id.music_slice_20, R.id.music_slice_21, R.id.music_slice_22, R.id.music_slice_23, R.id.music_slice_24,
        R.id.music_slice_25, R.id.music_slice_26, R.id.music_slice_27, R.id.music_slice_28, R.id.music_slice_29,
        R.id.music_slice_30, R.id.music_slice_31, R.id.music_slice_32, R.id.music_slice_33, R.id.music_slice_34,
        R.id.music_slice_35, R.id.music_slice_36, R.id.music_slice_37, R.id.music_slice_38, R.id.music_slice_39,
    )

    /** One list on the Home screen. [gen] is its stable id: another one, and the launcher makes a new list. */
    private class Bar(val gen: Int, val frame: Frame, val song: String) {
        val long get() = frame.long
        /** Where the song was when the rows were made. */
        var part = -1f
        /** The bar is on show. Only then is the list given what lies to its right: it opens at its end. */
        var open = false
        /** How far it is scrolled, in px, and by how much at rest. */
        var at = 0f
        val room get() = (1f - part) * long
        val row get() = long / SIDE.toFloat()
        var active = false
        /** The light behind the tip is out: from when a finger moves the bar until it is known to rest. */
        var dim = false
        /** It was moved, and stands where the finger left it: other rows would not fit it. */
        var moved = false
        /** Goes up when the rows are to say again which of them are in view. */
        var ask = 0
        var waiting = false
        /** The last [ask] the bar's own row was seen with. */
        var known = -1
        var found: Float? = null
        var shown = 0L
        /** Whether the launcher has yet to be sent these rows. */
        var fresh = true
        /** What this bar has to do later. */
        val later = Handler(Looper.getMainLooper())
    }

    /**
     * How the bar is laid out, in px: [long] by [thick]. Its first bit, a round end, stands still, as
     * what comes in from the left would be cut off straight; the list, [view] long, begins after it.
     * [deep] is how far across it the list goes, for the light behind the tip. The list lies on its
     * side, turned about its middle: were [view] even and [deep] odd, it would lie half a px off,
     * with a hairline between its rows.
     */
    class Frame(px: Float, longUnits: Float, deepUnits: Float) {
        val long = (longUnits * px).roundToInt()
        val round = (4f * px).roundToInt().coerceAtLeast(1)
        val thick = 2 * round
        val cap = round + (long - round) % 2
        val view = long - cap
        val deep = 2 * (deepUnits * px / 2f).roundToInt()
        /** The least that is played: a dot. */
        val least = 2f * round / long
        override fun equals(other: Any?) = other is Frame && other.long == long && other.round == round && other.deep == deep
        override fun hashCode() = long * 31 + deep
    }

    private val bars = ConcurrentHashMap<Int, Bar>()
    private var ids = (SystemClock.elapsedRealtime() and 0x3FFFFFFF).toInt()
    /** Told to the launcher alone, inside the rows: nobody else can move the song through the provider. */
    private val token = UUID.randomUUID().toString()

    /** Goes up whenever a widget has to be drawn again on account of its bar. */
    @Volatile var stamp = 0
        private set

    fun forget(id: Int) { bars.remove(id)?.later?.removeCallbacksAndMessages(null) }

    /** A finger is moving the bar of widget [id]. */
    fun active(id: Int) = bars[id]?.active == true

    /** How much of the light at the tip there is on the round end that stands still, from 0 to 1. */
    fun litCap(id: Int, f: Frame, part: Float, playing: Boolean): Float {
        if (!playing) return 0f
        // A bar that was moved is still as it was made for the place it came from.
        val made = bars[id]?.takeIf { it.moved }?.part ?: part
        return (1f - (max(part, f.least) * f.long - f.cap / 2f) / (min(max(made, f.least), MusicPainter.LIT) * f.long)).coerceIn(0f, 1f)
    }

    /** The bar of widget [id] is where a finger has put it, or on its way there. */
    fun moved(id: Int) = bars[id]?.moved == true

    /**
     * The list of widget [id] for its bar, as it is or a new one. Returns its stable id.
     * One that stands where a finger left it is of no use once the song is elsewhere, or is another.
     */
    @Synchronized
    fun list(id: Int, frame: Frame, part: Float, song: String): Int = (bars[id]?.takeIf { it.frame == frame && (!it.moved || it.song == song && (it.active || it.waiting || abs(place(it) - part) < 0.06f)) } ?: Bar(++ids, frame, song).also { forget(id); bars[id] = it }).gen

    /** Whether widget [id] has to be sent its rows again, with the song at [part]. */
    @Synchronized
    fun outdated(id: Int, part: Float) = bars[id]?.let { it.fresh || it.waiting || !it.moved && abs(it.part - max(part, it.frame.least)) * it.long >= 1f } == true

    /** The rows for a song at [part], in the colours for light and dark, with the light behind the tip, [reach] px long. */
    @Synchronized
    fun rows(ctx: Context, id: Int, part: Float, playing: Boolean, glow: Bitmap?, reach: Float, lit: MusicInk, dark: MusicInk): RemoteViews.RemoteCollectionItems? {
        val b = bars[id] ?: return null
        if (!b.moved || b.part < 0f) {
            b.part = max(part, b.frame.least)
            b.at = b.room
        }
        b.fresh = false
        val f = b.frame
        val thick = f.thick.toFloat()
        // Played, as far as it is in the list; and of that, what can be scrolled away.
        val done = b.part * f.long - f.cap
        val gone = (done - f.round).coerceAtLeast(0f)
        val px = TypedValue.COMPLEX_UNIT_PX
        fun colors(l: Int, d: Int, view: Int, what: String, r: RemoteViews) = r.setColorStateList(view, what, ColorStateList.valueOf(l), ColorStateList.valueOf(d))
        fun mark(what: String) = Uri.parse("content://$AUTHORITY/$token/$id/${b.gen}/${b.ask}/$what")
        val items = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(2)
        // Each starts where the one before ended, in whole px, or they would drift from where they are taken to be.
        fun side(left: Boolean, k: Int) {
            val all = if (left) b.room else gone
            fun edge(i: Int) = min(i * b.row, all).roundToInt()
            items.addItem((if (left) 1_000L else 2_000L) + k, RemoteViews(ctx.packageName, R.layout.music_row).apply {
                setViewLayoutHeight(R.id.music_row_mark, (edge(k + 1) - edge(k)).toFloat(), px)
                setViewLayoutWidth(R.id.music_row_mark, thick, px)
                if (left) colors(lit.bar, dark.bar, R.id.music_row_mark, "setBackgroundTintList", this) else colors(0, 0, R.id.music_row_mark, "setBackgroundTintList", this)
                setImageViewUri(R.id.music_row_mark, mark(if (left) "l$k" else "r$k"))
            })
        }
        // Always as many, though near the end of a song most have no height: given other rows, a list
        // goes on with the one that has the same number as the one it showed.
        for (k in SIDE - 1 downTo 0) side(true, k)
        items.addItem(1L, RemoteViews(ctx.packageName, R.layout.music_row_bar).apply {
            setViewLayoutHeight(R.id.music_row, f.view.toFloat(), px)
            setViewLayoutWidth(R.id.music_row_fill, thick, px)
            setViewLayoutHeight(R.id.music_row_fill, done, px)
            setViewLayoutHeight(R.id.music_row_reach, done, px)
            setViewVisibility(R.id.music_row_glow, if (glow != null) View.VISIBLE else View.GONE)
            setBoolean(R.id.music_row_glow, "setEnabled", !b.dim)
            if (glow != null) {
                setViewLayoutHeight(R.id.music_row_glow, reach, px)
                setImageViewBitmap(R.id.music_row_glow, glow)
                colors(lit.glow, dark.glow, R.id.music_row_glow, "setImageTintList", this)
            }
            colors(lit.bar, dark.bar, R.id.music_row_fill, "setBackgroundTintList", this)
            setViewVisibility(R.id.music_row_lit, if (playing) View.VISIBLE else View.GONE)
            setViewLayoutHeight(R.id.music_row_lit, min(b.part, MusicPainter.LIT) * f.long, px)
            colors(lit.tip, dark.tip, R.id.music_row_lit, "setImageTintList", this)
            setImageViewUri(R.id.music_row_mark, mark("bar"))
            SLICES.forEachIndexed { i, slice -> setOnClickFillInIntent(slice, Intent().putExtra(MusicTaps.PLACE, (f.cap + f.view * (i + 0.5f) / SLICES.size) / f.long)) }
        })
        if (b.open) for (k in 0 until SIDE) side(false, k)
        return items.build()
    }

    /** The launcher made a row of a list: the bar itself, or one that a finger has brought in. */
    fun seen(ctx: Context, uri: Uri) {
        val p = uri.pathSegments
        if (p.size != 5 || p[0] != token) return
        val id = p[1].toIntOrNull() ?: return
        val ask = p[3].toIntOrNull() ?: return
        val what = p[4]
        var show: Float? = null
        synchronized(this) {
            val b = bars[id]?.takeIf { it.gen.toString() == p[2] } ?: return
            if (what == "bar") {
                when {
                    // Made once more though nothing changed: a launcher that starts anew opens the list at its far end.
                    ask <= b.known -> return renew(ctx, id, b)
                    ask == 0 -> {
                        b.known = 0
                        b.open = true
                        b.fresh = true
                        b.later.postDelayed({ again(ctx) }, 30)
                    }
                    else -> {
                        b.known = ask
                        if (b.waiting) answered(ctx, id, b)
                    }
                }
                return
            }
            val k = what.drop(1).toIntOrNull()?.takeIf { it in 0 until SIDE } ?: return
            val left = what[0] == 'l'
            val at = if (left) (b.room - (k + 0.5f) * b.row).coerceAtLeast(0f) else (b.room + (k + 0.5f) * b.row).coerceAtMost((1f - b.frame.least) * b.long)
            if (b.waiting && ask == b.ask) {
                // Of all that are in view, the one furthest out.
                b.found = b.found?.let { if (left) min(it, at) else max(it, at) } ?: at
                return answered(ctx, id, b)
            }
            // A finger brings them in one by one.
            if (!b.moved && k > 6) return renew(ctx, id, b)
            show = moved(ctx, id, b, at)
        }
        show?.let { MusicProvider.hold(ctx, it) }
    }

    /** The bar of widget [id] is scrolled to [at]. Returns what to show of it now, if anything. */
    private fun moved(ctx: Context, id: Int, b: Bar, at: Float): Float? {
        b.at = at
        b.moved = true
        b.waiting = false
        // The light goes out under the finger (animator/music_held_glow). It is in the bar's own row, where
        // only new rows reach it: sent as the slide begins, when hardly any but that one is in view.
        if (!b.dim) b.fresh = true
        b.dim = true
        b.active = true
        stamp++
        b.later.removeCallbacksAndMessages(null)
        b.later.postDelayed({ rests(ctx, id, b) }, REST)
        val now = SystemClock.elapsedRealtime()
        if (now - b.shown < SHOW) return null
        b.shown = now
        return place(b)
    }

    private fun place(b: Bar) = (1f - b.at / b.long).coerceIn(0f, 1f)

    /** No new row for a while: takes the song there, and asks the list where it stands. */
    private fun rests(ctx: Context, id: Int, b: Bar) {
        val part = synchronized(this) {
            if (bars[id] !== b) return
            b.active = false
            b.waiting = true
            b.found = null
            b.ask++
            b.fresh = true
            stamp++
            b.later.postDelayed({ renew(ctx, id, b) }, NO_ANSWER)
            place(b)
        }
        MusicProvider.seek(ctx, part)
    }

    /** Rows in view are answering; the last of them has it. */
    private fun answered(ctx: Context, id: Int, b: Bar) {
        b.later.removeCallbacksAndMessages(null)
        b.later.postDelayed({
            val show = synchronized(this) {
                if (bars[id] !== b || !b.waiting) return@postDelayed
                b.waiting = false
                // None but the bar itself: it is back where it was.
                val at = b.found ?: b.room
                if (abs(at - b.at) > 1.2f * b.row) moved(ctx, id, b, at) else {
                    b.later.postDelayed({ renew(ctx, id, b) }, PUT_BACK)
                    // Only now does the light come back, made for where the bar stands: one made for where it
                    // stood before would end in a straight line at the bar's start.
                    // And not at once, as a row may answer late that the finger has gone on: that calls this off.
                    b.later.postDelayed({
                        b.dim = false
                        b.fresh = true
                        again(ctx)
                    }, RELIGHT)
                    null
                }
            }
            show?.let { MusicProvider.hold(ctx, it) }
        }, ANSWERS)
    }

    private fun again(ctx: Context) {
        stamp++
        MusicProvider.onMove?.invoke(ctx)
    }

    /** Has the launcher make the list anew, around where the song is now. */
    private fun renew(ctx: Context, id: Int, b: Bar) {
        if (!bars.remove(id, b)) return
        b.later.removeCallbacksAndMessages(null)
        MusicProvider.letGo()
        again(ctx)
    }
}

/** Hands the launcher the picture each row of the bar asks for, a clear dot, and notes which row it was. */
class MusicDragProvider : ContentProvider() {
    private val dot by lazy {
        File(context!!.cacheDir, "dot.png").also { f ->
            f.outputStream().use { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    override fun onCreate() = true
    override fun getType(uri: Uri) = "image/png"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        MusicDrag.seen(context!!.applicationContext, uri)
        return ParcelFileDescriptor.open(dot, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
