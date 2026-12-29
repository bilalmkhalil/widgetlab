package com.widgetlab.app.engine.render

import android.app.PendingIntent
import android.content.Context
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import com.widgetlab.app.R
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Puts a [LiveDrawing] into a widget so that a finger can slide on it. The drawing alone would lose
 * the finger: the launcher takes one that goes sideways to turn its page, unless a view tells it
 * not to. Of the views a widget may have, a stack does so as soon as a finger moves along it, and
 * one that has nothing to turn to then leaves the finger to what is in it. So the drawing is the
 * card on top of a stack whose cards are taken away once it shows. A stack stands upright, so it
 * is turned on its side, and the drawing in it is drawn the other way round.
 *
 * A drawing can also be told a number at once, where a launcher holds back whatever else it is sent:
 * it knows how long it is, and what it lies in is shared with a list whose one row is as tall as a
 * picture the launcher fetches. So another picture makes the drawing longer by so many px, off the
 * far end of the tile, and that many is what it was told (see [LiveDrawing.LONG]).
 */
internal object SlideHold {
    /** Before Android 17 the drawings can't feel a finger. */
    val works get() = Build.VERSION.SDK_INT >= 37

    /** The room Android leaves round every card of a stack. */
    private fun edge(ctx: Context) = ceil(4f * ctx.resources.displayMetrics.density).toInt()

    /**
     * How long a drawing is when there is no picture, as many px too long: no number at all. So
     * every number it can be told has to be less.
     */
    private const val NONE = 300

    /** How tall the stack has to be for the drawing to be [long] px and [told] more. */
    private fun stack(ctx: Context, long: Int, told: Int): Int {
        // A card gets nine tenths of the stack, rounded as Android does.
        val want = long + told + 2 * edge(ctx)
        var h = (want / 0.9f).toInt() - 2
        while ((h * 0.9f).roundToInt() < want) h++
        return h
    }

    /** How tall the picture has to be that tells a drawing [long] px long the number [told]. */
    fun flag(ctx: Context, long: Int, told: Int, none: Int = NONE) = stack(ctx, long, none) - stack(ctx, long, told)

    /**
     * Fills [into], a view of the outermost views [on], with drawings [wide] by [tall] px that feel a
     * finger but don't hold on to it: the launcher turns its page with one that goes sideways, and the
     * drawing hears that it is gone. It can be told a number less than [none] in the same way, by the
     * picture at [flag], which is [none] less that number tall. [taps] are what it can call.
     */
    @RequiresApi(37)
    fun press(ctx: Context, on: RemoteViews, into: Int, light: ByteArray, night: ByteArray?, wide: Int, tall: Int, taps: List<Pair<Int, PendingIntent>>, flag: Uri, none: Int) {
        val px = TypedValue.COMPLEX_UNIT_PX
        on.removeAllViews(into)
        on.addView(into, RemoteViews(ctx.packageName, R.layout.press_hold).apply {
            setViewLayoutWidth(R.id.press_hold, wide.toFloat(), px)
            setViewLayoutHeight(R.id.press_hold, (tall + none).toFloat(), px)
            for ((view, b) in listOf(R.id.slide_light to light, R.id.slide_dark to (night ?: light))) {
                addView(view, RemoteViews(RemoteViews.DrawInstructions.Builder(listOf(b)).build()).apply {
                    for ((action, tap) in taps) setOnClickPendingIntent(action, tap)
                })
            }
        })
        on.setRemoteAdapter(R.id.press_flag, row(ctx, flag))
    }

    /**
     * Fills [into], a view of the outermost views [on], with drawings [long] by [tall] px whose
     * corner is at [x],[y] in it; [night] null when there is one for both. A finger is felt as far
     * as [into] reaches, but for what is [free] of it, in px, which is left to the launcher.
     * [flag] is where the picture is fetched that tells it a number, see [flag].
     */
    @RequiresApi(37)
    fun fill(ctx: Context, on: RemoteViews, into: Int, light: ByteArray, night: ByteArray?, long: Int, tall: Int, x: Float, y: Float, free: List<RectF>, action: Int, tap: PendingIntent, flag: Uri? = null, none: Int = NONE) {
        val px = TypedValue.COMPLEX_UNIT_PX
        val p = edge(ctx)
        val w = ceil((tall + 2 * p) / 0.9f).toInt() + 2
        val h = stack(ctx, long, none)
        on.removeAllViews(into)
        on.addView(into, RemoteViews(ctx.packageName, R.layout.slide_stack).apply {
            setViewLayoutWidth(R.id.slide_hold, w.toFloat(), px)
            setViewLayoutHeight(R.id.slide_hold, h.toFloat(), px)
            // Where its middle has to be for the card's corner to be at x, y once it is turned.
            setViewLayoutMargin(R.id.slide_hold, RemoteViews.MARGIN_LEFT, (x - p + h / 2f - w / 2f).roundToInt().toFloat(), px)
            setViewLayoutMargin(R.id.slide_hold, RemoteViews.MARGIN_TOP, (y + p + tall - w / 2f - h / 2f).roundToInt().toFloat(), px)
        })
        for (r in free) on.addView(into, RemoteViews(ctx.packageName, R.layout.slide_free).apply {
            setViewLayoutWidth(R.id.slide_free, r.width(), px)
            setViewLayoutHeight(R.id.slide_free, r.height(), px)
            setViewLayoutMargin(R.id.slide_free, RemoteViews.MARGIN_LEFT, r.left, px)
            setViewLayoutMargin(R.id.slide_free, RemoteViews.MARGIN_TOP, r.top, px)
        })
        fun drawing(b: ByteArray) = RemoteViews(RemoteViews.DrawInstructions.Builder(listOf(b)).build()).apply { setOnClickPendingIntent(action, tap) }
        val card = RemoteViews(ctx.packageName, R.layout.slide_row).apply {
            for ((view, b) in listOf(R.id.slide_light to light, R.id.slide_dark to (night ?: light))) {
                setViewLayoutWidth(view, tall.toFloat(), px)
                addView(view, drawing(b))
            }
        }
        val none = RemoteViews(ctx.packageName, R.layout.slide_none)
        fun cards(vararg v: RemoteViews) = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(2)
            .apply { v.forEachIndexed { i, it -> addItem(i + 1L, it) } }.build()
        on.setRemoteAdapter(R.id.slide_stack, cards(none, none, card))
        // Twice: only the second time does it let go of the first card, which a finger going left would take hold of.
        // ColorOS keeps only one of two calls alike, so the second is put another way: "2 px" is 2.
        on.setDisplayedChild(R.id.slide_stack, 2)
        on.setIntDimen(R.id.slide_stack, "setDisplayedChild", 2f, px)
        on.setRemoteAdapter(R.id.slide_stack, cards())
        if (flag != null) on.setRemoteAdapter(R.id.slide_flag, row(ctx, flag))
    }

    /** The one row of the list that tells a drawing its number. */
    private fun row(ctx: Context, flag: Uri) = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1).addItem(
        1L, RemoteViews(ctx.packageName, R.layout.slide_flag).apply {
            // The list uses its row again, and a picture that has the address already isn't fetched: so another first.
            setImageViewResource(R.id.slide_flag_picture, android.R.color.transparent)
            setImageViewUri(R.id.slide_flag_picture, flag)
        },
    ).build()
}
