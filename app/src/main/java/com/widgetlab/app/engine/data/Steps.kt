package com.widgetlab.app.engine.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.PerLanguage
import com.widgetlab.app.engine.store.BoardOptions
import com.widgetlab.app.engine.tr
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.TextStyle
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Serializable
data class StepsData(
    val ask: Ask? = null,
    val steps: Int = 0,
    val goal: Int = 8_000,
    /** Days in a row the goal was met, today with them once it is. */
    val streak: Int = 0,
    /** The steps of each of the last seven hours, the one that ends now last. */
    val hours: List<Int> = emptyList(),
    /** How long was walked today. */
    val minutes: Int = 0,
    /** The last seven days, today last; -1 for one from before the counting began. */
    val days: List<Int> = emptyList(),
    val letters: List<String> = emptyList(),
    /** The day with the most of them, by its name. */
    val best: String = "",
) {
    /** Worked out from the steps alone, for a stride and a weight in the middle of most people's. */
    val km get() = steps * STRIDE_M / 1000f
    val kcal get() = (steps * KCAL).roundToInt()

    companion object {
        private const val STRIDE_M = 0.75f
        private const val KCAL = 0.04f

        /** A Wednesday at twenty to six. */
        val SAMPLE: StepsData by PerLanguage {
            val week = listOf(4, 5, 6, 7, 1, 2, 3).map { DayOfWeek.of(it) }
            StepsData(
                steps = 6_482, streak = 24, minutes = 62,
                hours = listOf(240, 890, 760, 210, 330, 1_050, 612),
                days = listOf(8_100, 9_100, 8_200, 10_500, 8_000, 9_400, 6_482),
                letters = week.map(StepsProvider::letter), best = StepsProvider.full(week[3]),
            )
        }

        fun values(d: StepsData): Map<String, String> = mapOf(StepsProvider.KEY to BoardJson.encodeToString(serializer(), d))
        val sampleValues: Map<String, String> by PerLanguage { values(SAMPLE) }
    }
}

/**
 * Steps from the phone's own counter. The counter only gives one running total since the phone
 * was switched on, so the days, the hours and the time walked are this app's doing: each reading
 * adds what is new to when it was taken. That is also why the week starts empty.
 */
@SuppressLint("StaticFieldLeak") // the application context, which lives as long as the process
object StepsProvider : DataProvider, SensorEventListener {
    const val KEY = "steps.data"
    override val keys = mapOf(KEY to "Today's steps, the goal, the last hours and the week")

    fun hasPermission(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    private fun sensor(ctx: Context): Sensor? =
        ctx.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("steps", Context.MODE_PRIVATE)

    private var app: Context? = null

    /** Starts counting, once access is given. Cheap to ask again. */
    @Synchronized
    private fun listen(ctx: Context) {
        if (app != null) return
        val s = sensor(ctx) ?: return
        val sm = ctx.getSystemService(SensorManager::class.java) ?: return
        if (sm.registerListener(this, s, SensorManager.SENSOR_DELAY_NORMAL, 10_000_000, Handler(Looper.getMainLooper()))) {
            app = ctx.applicationContext
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(event: SensorEvent) {
        val ctx = app ?: return
        val total = event.values[0].toLong()
        val ageMs = (SystemClock.elapsedRealtimeNanos() - event.timestamp) / 1_000_000L
        val at = LocalDateTime.ofInstant(
            Instant.ofEpochMilli(System.currentTimeMillis() - ageMs.coerceIn(0L, 86_400_000L)), ZoneId.systemDefault(),
        )
        add(ctx, total, at)
    }

    @Synchronized
    internal fun add(ctx: Context, total: Long, at: LocalDateTime) {
        val sp = prefs(ctx)
        val last = sp.getLong("total", -1L)
        val fresh = (if (last < 0) 0L else if (total >= last) total - last else total).toInt()
        val date = at.toLocalDate()
        val before = sp.getInt("d_$date", 0)
        val after = before + fresh
        val now = seconds(at)
        // Since the last reading, though never from before this day.
        val from = max(sp.getLong("at", 0L), seconds(date.atStartOfDay())).coerceAtMost(now)
        // A phone asleep hands over a whole walk at once: it took as long as such a walk takes.
        val walked = min(now - from, (fresh * STEP_S).toLong()).toInt()
        val run = streak(sp, date, after, BoardOptions.stepGoal(ctx))
        sp.edit().apply {
            putLong("total", total)
            putLong("at", now)
            putInt("d_$date", after)
            // Days counted before the time was: about as long as so many steps take.
            putInt("m_$date", sp.getInt("m_$date", (before * STEP_S).toInt()) + walked)
            if (fresh > 0) putString("recent", spread(sp, fresh, from, now))
            putInt("streak", run.first)
            putString("streak_day", run.second)
            // A month is more than any size shows.
            val old = date.minusDays(31).toString()
            sp.all.keys.filter { (it.startsWith("d_") || it.startsWith("m_")) && it.drop(2) < old }.forEach { remove(it) }
        }.apply()
    }

    private fun seconds(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toEpochSecond()

    /** The last hours in pieces of ten minutes: which one it is since 1970, and its steps. */
    private fun recent(sp: SharedPreferences): Map<Long, Int> =
        sp.getString("recent", null).orEmpty().split(',').mapNotNull { one ->
            val (at, n) = one.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
            (at.toLongOrNull() ?: return@mapNotNull null) to (n.toIntOrNull() ?: return@mapNotNull null)
        }.toMap()

    /** [fresh] steps shared out evenly over the time they came in, back to [from] or a few hours. */
    private fun spread(sp: SharedPreferences, fresh: Int, from: Long, now: Long): String {
        val all = HashMap(recent(sp))
        val start = max(from, now - LONG_GAP_S)
        val span = (now - start).toFloat()
        var given = 0
        for (piece in start / PIECE_S..now / PIECE_S) {
            val upTo = if (span <= 0f) fresh else (fresh * ((min(now, (piece + 1) * PIECE_S) - start) / span)).roundToInt()
            if (upTo > given) all[piece] = (all[piece] ?: 0) + upTo - given
            given = max(given, upTo)
        }
        val old = now / PIECE_S - PIECES_KEPT
        return all.filterKeys { it > old }.entries.sortedBy { it.key }.joinToString(",") { "${it.key}:${it.value}" }
    }

    /** The steps of each of the last seven hours, the one that ends at [now] last. */
    internal fun hours(ctx: Context, now: LocalDateTime): List<Int> {
        val all = recent(prefs(ctx))
        val end = seconds(now) / PIECE_S
        return (6 downTo 0).map { h -> (0 until 6).sumOf { all[end - h * 6L - it] ?: 0 } }
    }

    /**
     * How many days in a row the goal was met, and the last of them. Kept as a count, so a goal
     * changed later does not undo the days behind it. The first time, it is read from the days kept.
     */
    private fun streak(sp: SharedPreferences, date: LocalDate, steps: Int, goal: Int): Pair<Int, String> {
        val yesterday = date.minusDays(1).toString()
        var n = sp.getInt("streak", 0)
        var last = sp.getString("streak_day", null) ?: run {
            n = generateSequence(date.minusDays(1)) { it.minusDays(1) }.takeWhile { sp.getInt("d_$it", 0) >= goal }.count()
            if (n > 0) yesterday else ""
        }
        if (steps >= goal && last != date.toString()) {
            n = if (last == yesterday) n + 1 else 1
            last = date.toString()
        }
        return n to last
    }

    /** The run that is still going: met today, or up to yesterday with today still open. */
    internal fun running(ctx: Context, date: LocalDate): Int {
        val sp = prefs(ctx)
        val (n, last) = streak(sp, date, sp.getInt("d_$date", 0), BoardOptions.stepGoal(ctx))
        return if (last == date.toString() || last == date.minusDays(1).toString()) n else 0
    }

    internal fun letter(d: DayOfWeek): String = d.getDisplayName(TextStyle.NARROW_STANDALONE, Lang.locale).uppercase(Lang.locale)
    internal fun full(d: DayOfWeek): String = d.getDisplayName(TextStyle.FULL_STANDALONE, Lang.locale)

    override fun collect(context: Context, out: MutableMap<String, String>) {
        if (sensor(context) == null) {
            out.board(KEY, StepsData(ask = Ask(tr("Steps"), tr("No step counter on this phone"))))
            return
        }
        if (!hasPermission(context)) {
            out.board(KEY, StepsData(ask = Ask(tr("Steps"), tr("Allow access in WidgetLab"))))
            return
        }
        listen(context)
        out.board(KEY, read(context, LocalDateTime.now()))
    }

    internal fun read(ctx: Context, now: LocalDateTime): StepsData {
        val sp = prefs(ctx)
        val today = now.toLocalDate()
        val week = (6 downTo 0).map { today.minusDays(it.toLong()) }
        val days = week.map { sp.getInt("d_$it", -1) }
        return StepsData(
            steps = max(0, days.last()),
            goal = BoardOptions.stepGoal(ctx),
            streak = running(ctx, today),
            hours = hours(ctx, now),
            minutes = sp.getInt("m_$today", 0) / 60,
            days = days,
            letters = week.map { letter(it.dayOfWeek) },
            best = full(week[days.indexOf(days.max())].dayOfWeek),
        )
    }

    /** How long a step takes on a walk, at a hundred to the minute. */
    private const val STEP_S = 0.6f
    private const val PIECE_S = 600L
    private const val PIECES_KEPT = 48
    /** Steps handed over after longer than this are taken to be from the end of it. */
    private const val LONG_GAP_S = 3 * 3600L
}
