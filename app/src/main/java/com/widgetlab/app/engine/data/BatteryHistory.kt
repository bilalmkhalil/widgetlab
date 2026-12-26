package com.widgetlab.app.engine.data

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import kotlin.math.abs

/**
 * A rolling day and a half of what the battery did, so a widget can draw the shape of a day
 * instead of only the level right now.
 *
 * Android keeps exactly this history itself, in batterystats, but reading it needs
 * BATTERY_STATS, which is a signature permission no ordinary app is granted. So the app has to
 * watch and remember: [record] is called on the broadcasts [com.widgetlab.app.widget.LiveUpdateService]
 * already listens for -- the minute tick among them -- and each call decides for itself whether
 * there is anything worth writing down.
 *
 * What is stored is deliberately coarse: a minute stamp, the level, and whether the screen was
 * on and the charger in. That is all the drawing needs, it compresses to a few kilobytes a day,
 * and it never leaves the phone.
 */
object BatteryHistory {

    /** One reading. [t] is minutes since the epoch, which is as fine as any of this needs. */
    private data class Sample(val t: Long, val level: Int, val screen: Boolean, val charging: Boolean)

    /**
     * A stretch the phone spent in one state: how long it ran, how fast the battery moved over
     * it, and which way. [rate] has no sign — it is how hard the battery was working, and a
     * phone pulling 20%/h off a charger is working as hard as one losing it — so [charging]
     * is what says whether the stretch put charge in or took it out.
     */
    data class Span(val minutes: Int, val rate: Float, val charging: Boolean)

    /**
     * The window the widget draws: when it begins, what was spent inside it, and the stretches
     * it breaks into. [usedPct] counts only what was spent, so a day that lost 40% and took 30%
     * back reports 40: what the charger gave back is the other thing the ribbon already shows. [spans] is never empty -- a timeline with nothing in it is reported as null
     * instead, so a caller cannot mistake "no history yet" for "a day in which nothing happened".
     */
    data class Timeline(
        val startMs: Long,
        val usedPct: Int,
        val spans: List<Span>,
        /** Minutes of the window the screen was on: where a day's battery usually went. */
        val screenOnMin: Int,
        /**
         * What was spent off the charger and over how many minutes, both counted over the same
         * unplugged stretches, so the one divides by the other into a drain rate. [usedPct]
         * also counts drops while plugged in (heavy use can outrun a charger), which would
         * inflate a rate taken over the unplugged minutes alone.
         */
        val drainPct: Int,
        val drainMin: Int,
        /** The level every half hour of the window; see [BatteryData.levels]. */
        val levels: List<Float> = emptyList(),
        /** When it last came off the charger, in milliseconds, if that was inside the window. */
        val chargedMs: Long? = null,
    )

    private const val PREFS = "battery_history"
    private const val KEY = "log"

    /** A day and a half: enough to still show yesterday evening on a phone charged overnight. */
    private const val KEEP_MIN = 36 * 60
    /** Never write more often than this, however much the battery chatters. */
    private const val MIN_GAP_MIN = 4
    /** Always write at least this often, so a stretch the service slept through is not drawn as one. */
    private const val MAX_GAP_MIN = 15
    /**
     * More bars than this and the ribbon stops being readable, so the shortest get merged away.
     * A whole day across a 4x2 still leaves about 35px a bar at this count.
     */
    private const val MAX_SPANS = 16

    /** How much of the past the ribbon shows. */
    private const val WINDOW_MIN = 24 * 60
    /**
     * A phone does not really drain faster than this. The cap matters because brightness is
     * scaled to the worst stretch of the run: without it a single bad minute -- a level that
     * jumps two points as the gauge recalibrates -- would set the top of the scale and wash
     * every real stretch out to nothing. It doubles as the scale for a run that is still all
     * one stretch, which has no worst of its own to be measured against.
     */
    internal const val MAX_RATE = 30f


    /**
     * Note what the battery is doing, if it is worth noting. Cheap enough for the minute tick:
     * it reads the level, compares it with the last line, and usually writes nothing.
     */
    fun record(ctx: Context) {
        val now = System.currentTimeMillis() / 60_000L
        val level = level(ctx) ?: return
        val charging = charging(ctx)
        val screen = ctx.getSystemService(PowerManager::class.java)?.isInteractive == true

        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val log = parse(sp.getString(KEY, null))
        val last = log.lastOrNull()
        if (last != null) {
            val gap = now - last.t
            if (gap < MIN_GAP_MIN) return
            val same = last.level == level && last.screen == screen && last.charging == charging
            if (same && gap < MAX_GAP_MIN) return
        }
        val kept = (log + Sample(now, level, screen, charging)).filter { now - it.t <= KEEP_MIN }
        sp.edit().putString(KEY, serialise(kept)).apply()
    }

    /**
     * The last day, charger and all.
     *
     * This used to be the run since the last unplug, which threw away everything before it: a
     * phone topped up ten minutes ago would show ten minutes and call that the day. The window
     * is a fixed stretch of wall clock instead, so the tile always holds as much as has been
     * watched, and the hours spent plugged in are part of what it shows rather than the
     * boundary it stops at.
     */
    fun timeline(ctx: Context): Timeline? {
        val all = parse(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))
        if (all.size < 2) return null
        val now = System.currentTimeMillis() / 60_000L
        val window = all.filter { now - it.t <= WINDOW_MIN }.toMutableList()
        if (window.size < 2) return null

        // The window runs up to this minute, not to whenever the last line happened to be
        // written. The level is read live rather than taken from that line, which may be
        // minutes old by now.
        val last = window.last()
        if (now > last.t) window.add(Sample(now, level(ctx) ?: last.level, last.screen, charging(ctx)))

        val spans = merge(segments(window))
        if (spans.isEmpty()) return null
        // Only what was spent. Climbs belong to the charger, and counting them here would let
        // a day of topping up report as a day of heavy use.
        var used = 0
        var screenOn = 0
        var drainPct = 0
        var drainMin = 0
        for (i in 0 until window.size - 1) {
            val drop = (window[i].level - window[i + 1].level).coerceAtLeast(0)
            val min = (window[i + 1].t - window[i].t).toInt()
            used += drop
            if (window[i].screen) screenOn += min
            if (!window[i].charging) {
                drainPct += drop
                drainMin += min
            }
        }
        val off = window.indexOfLast { it.charging }
        return Timeline(
            window.first().t * 60_000L, used, spans, screenOn, drainPct, drainMin,
            levels = BatteryData.smoothed(window.map { (it.t - window.first().t).toFloat() to it.level.toFloat() }),
            chargedMs = if (off in 0 until window.size - 1) window[off + 1].t * 60_000L else null,
        )
    }

    /** A mutable stretch, while the segments are still being gathered and merged. */
    private class Seg(var min: Int, var moved: Int, val screen: Boolean, val charging: Boolean) {
        val rate: Float get() = if (min <= 0) 0f else (moved * 60f / min).coerceAtMost(MAX_RATE)
    }

    /**
     * Every pair of readings is a slice of time; slices either side of the screen going on or
     * off, or the charger going in or coming out, stay apart, and the rest join up. Those are
     * the two things that change what the battery is doing, and a bar is meant to be one thing
     * happening.
     */
    private fun segments(run: List<Sample>): MutableList<Seg> {
        val segs = mutableListOf<Seg>()
        for (i in 0 until run.size - 1) {
            val a = run[i]
            val d = (run[i + 1].t - a.t).toInt()
            if (d <= 0) continue
            // How far the level went, either way: on the charger it climbs, and that is still
            // the battery moving.
            val moved = abs(run[i + 1].level - a.level)
            val last = segs.lastOrNull()
            if (last != null && last.screen == a.screen && last.charging == a.charging) {
                last.min += d
                last.moved += moved
            } else {
                segs.add(Seg(d, moved, a.screen, a.charging))
            }
        }
        return segs
    }

    /**
     * Thin the stretches down to what a ribbon can show. The shortest goes first, into whichever
     * neighbour it is already most like, so the merge changes the picture as little as it can:
     * folding a quiet minute into the quiet hour beside it says the same thing, while folding it
     * into a burst would invent a slower burst that never happened.
     *
     * A stretch is only ever folded into one on the same side of the charger. Averaging a climb
     * with a fall would produce a bar that did neither, and showing charge and drain as one bar
     * is the single thing this drawing must not do.
     */
    private fun merge(segs: MutableList<Seg>): List<Span> {
        while (segs.size > MAX_SPANS) {
            val joinable = segs.indices.filter { i ->
                segs.getOrNull(i - 1)?.charging == segs[i].charging ||
                    segs.getOrNull(i + 1)?.charging == segs[i].charging
            }
            val i = joinable.minByOrNull { segs[it].min } ?: break
            val left = segs.getOrNull(i - 1)?.takeIf { it.charging == segs[i].charging }
            val right = segs.getOrNull(i + 1)?.takeIf { it.charging == segs[i].charging }
            val into = when {
                left == null -> right
                right == null -> left
                abs(left.rate - segs[i].rate) <= abs(right.rate - segs[i].rate) -> left
                else -> right
            } ?: break
            into.min += segs[i].min
            into.moved += segs[i].moved
            segs.removeAt(i)
        }
        return segs.filter { it.min > 0 }.map { Span(it.min, it.rate, it.charging) }
    }

    private fun level(ctx: Context): Int? {
        val bm = ctx.getSystemService(BatteryManager::class.java)
        bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }?.let { return it }
        val i = battery(ctx) ?: return null
        val l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        return if (l >= 0 && s > 0) l * 100 / s else null
    }

    private fun charging(ctx: Context): Boolean {
        val i = battery(ctx) ?: return false
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        return status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL ||
            i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
    }

    private fun battery(ctx: Context): Intent? = ContextCompat.registerReceiver(
        ctx, null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
    )

    private fun parse(s: String?): List<Sample> {
        if (s.isNullOrEmpty()) return emptyList()
        return s.split(';').mapNotNull { row ->
            val p = row.split(',')
            if (p.size != 3) return@mapNotNull null
            val t = p[0].toLongOrNull() ?: return@mapNotNull null
            val lvl = p[1].toIntOrNull() ?: return@mapNotNull null
            val f = p[2].toIntOrNull() ?: return@mapNotNull null
            Sample(t, lvl, f and 1 != 0, f and 2 != 0)
        }
    }

    private fun serialise(log: List<Sample>): String = log.joinToString(";") {
        "${it.t},${it.level},${(if (it.screen) 1 else 0) or (if (it.charging) 2 else 0)}"
    }
}
