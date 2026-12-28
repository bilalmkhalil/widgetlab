package com.widgetlab.app.widget

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Icon
import android.os.Build
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import com.widgetlab.app.R
import com.widgetlab.app.engine.data.BoardJson
import com.widgetlab.app.engine.data.ClocksData
import com.widgetlab.app.engine.data.ClocksProvider
import com.widgetlab.app.engine.model.Element
import com.widgetlab.app.engine.model.GraphicKind
import com.widgetlab.app.engine.model.WidgetDesign
import com.widgetlab.app.engine.render.BoardPainter
import com.widgetlab.app.engine.render.ClockHands
import com.widgetlab.app.engine.render.ClockPainter
import com.widgetlab.app.engine.render.Dial
import com.widgetlab.app.engine.render.HandInk
import com.widgetlab.app.engine.render.HandSpec
import com.widgetlab.app.engine.render.ResolvedPalette
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The hands of the clock widgets on the Home screen. Android has a clock view that a launcher can
 * show, and which turns its hands by itself, the second hand too, only while it is in view. So
 * nothing is sent for a hand to move; the widget itself is redrawn once a minute for its digits.
 * Each hand is a small picture, drawn as the previews draw it.
 */
internal object ClockViews {
    /** The clock [design] is drawn as, or null for any other widget. */
    fun kind(design: WidgetDesign): GraphicKind? {
        val g = (design.root as? Element.Column)?.children?.singleOrNull() as? Element.Graphic
        return g?.kind?.takeIf { it in ClockPainter.KINDS }
    }

    fun data(values: Map<String, String>): ClocksData? = values[ClocksProvider.KEY]?.let {
        runCatching { BoardJson.decodeFromString(ClocksData.serializer(), it) }.getOrNull()
    }

    /** Lately made hands: the same few serve every redraw. */
    private val made = object : LinkedHashMap<String, Bitmap>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Bitmap>) = size > 48
    }

    private fun picture(s: HandSpec, ink: HandInk, hand: ClockHands.Hand, u: Float, density: Int): Icon {
        val b = synchronized(made) { made.getOrPut("$s $ink $hand $u $density") { ClockHands.picture(s, ink, hand, u, density).asShared() } }
        return Icon.createWithBitmap(b)
    }

    /**
     * The hands of a widget [w]x[h] dp, to be put into `widget_music`, or null where its style has
     * none. [day] and [night] are its colours in light and dark mode, alike on live blur.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    fun of(ctx: Context, kind: GraphicKind, data: ClocksData, w: Float, h: Float, oneRow: Boolean, blur: Boolean, day: ResolvedPalette, night: ResolvedPalette): (RemoteViews.() -> Unit)? {
        val dm = ctx.resources.displayMetrics
        val u = h * dm.density / if (oneRow) BoardPainter.ONE else BoardPainter.TWO
        fun dials(p: ResolvedPalette): List<Dial> =
            ClockPainter(BoardPainter(Canvas(), w * dm.density, h * dm.density, p, blur, oneRow), data, kind).dials()
        val light = dials(day)
        val dark = dials(night)
        if (light.isEmpty()) return null
        return {
            light.zip(dark).forEachIndexed { i, (a, z) -> addStableView(R.id.widget_music, one(ctx, a, z, u, dm.densityDpi), i + 1) }
        }
    }

    @SuppressLint("NewApi")
    private fun one(ctx: Context, a: Dial, z: Dial, u: Float, density: Int) = RemoteViews(ctx.packageName, R.layout.clock_hands).apply {
        val s = a.spec
        // As large as the hands reach, shadow and all; even, so that its middle is a whole px.
        val half = ceil((max(s.minuteLong, max(s.out, s.back)) + 2 * s.hub) * u).toInt()
        val v = R.id.clock_hands
        setViewLayoutWidth(v, 2f * half, TypedValue.COMPLEX_UNIT_PX)
        setViewLayoutHeight(v, 2f * half, TypedValue.COMPLEX_UNIT_PX)
        setViewLayoutMargin(v, RemoteViews.MARGIN_LEFT, ((a.cx * u).roundToInt() - half).toFloat(), TypedValue.COMPLEX_UNIT_PX)
        setViewLayoutMargin(v, RemoteViews.MARGIN_TOP, ((a.cy * u).roundToInt() - half).toFloat(), TypedValue.COMPLEX_UNIT_PX)
        // The launcher picks by its own light or dark, and picks again when that changes.
        for ((hand, method) in listOf(ClockHands.Hand.HOUR to "setHourHand", ClockHands.Hand.MINUTE to "setMinuteHand", ClockHands.Hand.SECOND to "setSecondHand")) {
            setIcon(v, method, picture(s, a.ink, hand, u, density), picture(z.spec, z.ink, hand, u, density))
        }
        // Said even where it is the phone's own: a view that is used again would keep the last one.
        setString(v, "setTimeZone", a.zone)
    }
}
