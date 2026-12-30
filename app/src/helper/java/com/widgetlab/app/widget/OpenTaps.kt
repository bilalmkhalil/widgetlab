package com.widgetlab.app.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.model.WidgetDesign
import com.widgetlab.app.engine.render.BoardPainter
import com.widgetlab.app.engine.render.ClockPainter
import com.widgetlab.app.engine.render.ResolvedPalette

/**
 * What a tap opens where a widget shows something the phone has an app for: the calendar from
 * Month, and the weather from every place that shows it. Rain and hours and Today are about the
 * weather as a whole, so all of them takes the tap; on a clock only the weather does.
 */
internal object OpenTaps {
    /** ColorOS's weather app, then the one OnePlus phones have outside China. */
    private val WEATHER = listOf("com.coloros.weather2", "net.oneplus.weather")
    /** ColorOS's calendar, the one it has on phones sold elsewhere, and Google's. */
    private val CALENDAR = listOf("com.coloros.calendar", "com.oplus.calendar", "com.google.android.calendar")

    private val ALL_WEATHER = setOf("day_arc", "hours")
    private val MONTH = Presets.monthStyles.map { it.second.id }

    /** What a tap anywhere on the widget opens, or null where it does nothing. */
    fun whole(ctx: Context, design: WidgetDesign): PendingIntent? = when (design.id) {
        in MONTH -> calendar(ctx)
        in ALL_WEATHER -> weather(ctx)
        else -> null
    }

    fun weather(ctx: Context): PendingIntent? = app(ctx, 1, WEATHER, CATEGORY_WEATHER)

    fun calendar(ctx: Context): PendingIntent? = app(ctx, 2, CALENDAR, Intent.CATEGORY_APP_CALENDAR)

    /**
     * The app for [category] that was chosen as the usual one, else the phone maker's own of [makers],
     * else any there is. Null on a phone with none, where a tap then does nothing.
     */
    private fun app(ctx: Context, code: Int, makers: List<String>, category: String): PendingIntent? {
        val pm = ctx.packageManager
        val any = Intent(Intent.ACTION_MAIN).addCategory(category)
        // With more than one and none chosen, Android answers with its own list to choose from.
        val chosen = pm.resolveActivity(any, 0)?.activityInfo?.takeIf { it.packageName != "android" && it.exported }
        val open = chosen?.takeIf { it.packageName !in makers && it.packageName != ctx.packageName }?.let { Intent(any).setClassName(it.packageName, it.name) }
            ?: makers.firstNotNullOfOrNull { pm.getLaunchIntentForPackage(it) }
            ?: chosen?.let { Intent(any).setClassName(it.packageName, it.name) }
            ?: pm.queryIntentActivities(any, 0).firstOrNull { it.activityInfo.exported }?.activityInfo?.let { Intent(any).setClassName(it.packageName, it.name) }
            ?: return null
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return PendingIntent.getActivity(ctx, code, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /**
     * Where a clock [w]x[h] dp shows the weather, in dp, each spot made large enough for a finger.
     * Empty for every other widget, and while there is no weather yet.
     */
    fun skies(design: WidgetDesign, values: Map<String, String>, w: Float, h: Float, oneRow: Boolean, palette: ResolvedPalette, blur: Boolean): List<RectF> {
        val kind = ClockViews.kind(design) ?: return emptyList()
        val data = ClockViews.data(values) ?: return emptyList()
        // Drawn once more on nothing: where the weather ends up is only known by drawing it.
        val clock = ClockPainter(BoardPainter(Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ALPHA_8)), w, h, palette, blur, oneRow), data, kind)
        runCatching { clock.draw(hands = false) }
        val u = h / if (oneRow) BoardPainter.ONE else BoardPainter.TWO
        return clock.skies.map { s ->
            fun grow(from: Float, to: Float, end: Float): Pair<Float, Float> {
                val more = maxOf(8f, (FINGER - (to - from)) / 2f)
                return maxOf(0f, from - more) to minOf(end, to + more)
            }
            val (l, r) = grow(s.left * u, s.right * u, w)
            val (t, b) = grow(s.top * u, s.bottom * u, h)
            RectF(l, t, r, b)
        }
    }

    private const val FINGER = 48f
    /** Intent.CATEGORY_APP_WEATHER, which has a name since Android 13. */
    private const val CATEGORY_WEATHER = "android.intent.category.APP_WEATHER"
}
