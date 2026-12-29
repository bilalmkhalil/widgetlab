package com.widgetlab.app.engine.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.CalendarContract
import android.text.format.DateFormat
import androidx.core.content.ContextCompat
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.trCount
import com.widgetlab.app.engine.store.BoardOptions
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * What each of the drawn boards shows, as one JSON value per widget (`hours.data`,
 * `countdown.data`, ...). A board is a drawing with many parts, so its reading travels whole
 * instead of as a dozen placeholders; and since a widget is redrawn when a value it shows
 * changes, one value per board is also exactly the right thing to compare.
 */
internal val BoardJson = Json { ignoreUnknownKeys = true; encodeDefaults = false }

/** Said in place of the drawing when there is nothing to draw: no access yet, or no data. */
@Serializable
data class Ask(val title: String, val line: String)

@Serializable
data class HoursData(
    val ask: Ask? = null,
    val temps: List<Int> = emptyList(),
    val rain: List<Int> = emptyList(),
    val labels: List<String> = emptyList(),
    val a: String = "",
    val b: String = "",
)

@Serializable
data class CountdownData(
    val big: String,
    val unit: String,
    val name: String,
    val date: String,
    /** Days to go, for the ticks. */
    val left: Int,
    val today: Boolean = false,
    val rows: List<List<String>> = emptyList(),
    /** [unit] as it reads under the figure where there is no ring to say what is counted: days left. */
    val under: String = "",
)

@Serializable
data class NextEvent(val from: Int, val to: Int, val time: String, val name: String)

@Serializable
data class NextUpData(
    val ask: Ask? = null,
    /** next, now or free. */
    val state: String = "free",
    val big: String = "",
    val name: String = "",
    val line: String = "",
    val longLine: String = "",
    val more: String = "",
    /** Minutes since midnight this morning, as are the events'. */
    val now: Int = 0,
    val is24: Boolean = false,
    /** The first is the one named above. */
    val events: List<NextEvent> = emptyList(),
    val thenWhen: String = "",
    /** The time alone, and empty when tomorrow has nothing. */
    val thenAt: String = "",
    val thenName: String = "",
    val thenPlace: String = "",
)

@Serializable
data class UsageData(
    val ask: Ask? = null,
    val value: String = "0",
    val unit: String = "GB",
    val a: String = "",
    val b: String = "",
    val ra: String = "",
    val rb: String = "",
    /** Used since the reset, in GB: at the reset, at each midnight since, and now. */
    val series: List<Float> = emptyList(),
    /** How far into the period now is, and how long the period is, in days. */
    val at: Float = 0f,
    val days: Int = 30,
    val limit: Float = 0f,
    val end: Float = 0f,
)

@Serializable
data class SpeedData(
    val online: Boolean,
    val down: String,
    val up: String,
    val downUnit: String = "Mbps",
    val upUnit: String = "Mbps",
    val downs: List<Float> = emptyList(),
    val ups: List<Float> = emptyList(),
    val via: String = "",
    val total: String = "",
    val last: String = "",
)

@Serializable
data class StepsData(
    val ask: Ask? = null,
    val value: String = "0",
    val a: String = "",
    val b: String = "",
    val goal: Int = 8_000,
    val goalText: String = "8,000",
    val days: List<Int> = emptyList(),
    val letters: List<String> = emptyList(),
    val average: String = "",
)

@Serializable
data class ClockCity(
    val name: String,
    val time: String,
    val half: String,
    val diff: String,
    val phase: String,
    val pos: Float,
)

@Serializable
data class ClockData(val cities: List<ClockCity>, val four: Boolean = false)

@Serializable
data class ToggleItem(val key: String, val label: String, val state: String, val value: Int)

@Serializable
data class TogglesData(
    val items: List<ToggleItem>,
    val names: Boolean = false,
    val pair: List<String> = listOf("wifi", "torch"),
    /** Whether the ringer may be silenced: without it the Sound button asks for access. */
    val canSilence: Boolean = false,
    /** How loud media and the ringtone are, from 0 to 1, for the two sliders of the 4x2. */
    val media: Float = 0.8f,
    val ring: Float = 0.55f,
    /** Every button lights up in its own colour, as in the control center, and not all in [accent]. */
    val colorful: Boolean = false,
    /** The phone's own accent colour, or 0 for the app's. */
    val accent: Int = 0,
)

// ---------------------------------------------------------------- words

private fun is24(ctx: Context) = DateFormat.is24HourFormat(ctx)

/** 2:30pm, or 14:30. */
internal fun clockLabel(ctx: Context, t: LocalTime): String =
    if (is24(ctx)) "%02d:%02d".format(Locale.US, t.hour, t.minute)
    else "${(t.hour + 11) % 12 + 1}:%02d".format(Locale.US, t.minute) + if (t.hour < 12) "am" else "pm"

/** 2pm, or 14:00. */
internal fun hourLabel(is24: Boolean, hour: Int): String {
    val h = ((hour % 24) + 24) % 24
    return if (is24) "%02d:00".format(Locale.US, h) else "${(h + 11) % 12 + 1}" + if (h < 12) "am" else "pm"
}

private fun grouped(n: Int) = String.format(Lang.locale, "%,d", n)

private fun shortDate(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("EEE d MMM", Lang.locale))

internal inline fun <reified T> MutableMap<String, String>.board(key: String, value: T) {
    put(key, BoardJson.encodeToString(kotlinx.serialization.serializer<T>(), value))
}

// ---------------------------------------------------------------- countdown

object CountdownProvider : DataProvider {
    override val keys = mapOf("countdown.data" to "The dates being counted down to")

    override fun collect(context: Context, out: MutableMap<String, String>) {
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val dates = BoardOptions.countdowns(context)
            .mapNotNull { c -> runCatching { LocalDate.parse(c.date) }.getOrNull()?.let { c.name to it } }
            .filter { !it.second.isBefore(today) }
            .sortedBy { it.second }
            // Nothing set yet: the next New Year, which is true for everyone.
            .ifEmpty { listOf(tr("New Year") to LocalDate.of(today.year + 1, 1, 1)) }
        val (name, date) = dates.first()
        val days = ChronoUnit.DAYS.between(today, date).toInt()
        fun left(d: LocalDate) = ChronoUnit.DAYS.between(today, d).toInt().let {
            when (it) { 0 -> tr("Today"); else -> trCount(it, "{0} day", "{0} days", grouped(it)) }
        }
        val hours = ceil(ChronoUnit.MINUTES.between(now, date.atStartOfDay()) / 60.0).toInt().coerceAtLeast(1)
        out.board(
            "countdown.data",
            CountdownData(
                big = when (days) { 0 -> tr("Today"); 1 -> hours.toString(); else -> grouped(days) },
                unit = when (days) { 0 -> ""; 1 -> trCount(hours, "hour", "hours"); else -> trCount(days, "day", "days") },
                under = when (days) { 0 -> ""; 1 -> trCount(hours, "hour left", "hours left"); else -> trCount(days, "day left", "days left") },
                name = name,
                date = shortDate(date),
                left = days,
                today = days == 0,
                rows = dates.drop(1).take(2).map { listOf(it.first, left(it.second)) },
            ),
        )
    }
}

// ---------------------------------------------------------------- next up

object CalendarProvider : DataProvider {
    override val keys = mapOf("nextup.data" to "The next calendar event and the rest of the day")

    fun hasPermission(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    private class Event(val start: LocalDateTime, val end: LocalDateTime, val name: String, val place: String)

    private const val CACHE_MS = 20_000L
    private var cached: List<Event> = emptyList()
    private var cachedAt = 0L

    @Synchronized
    private fun events(ctx: Context, from: LocalDateTime, to: LocalDateTime): List<Event> {
        val tick = SystemClock.elapsedRealtime()
        if (cachedAt != 0L && tick - cachedAt < CACHE_MS) return cached
        val zone = ZoneId.systemDefault()
        fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(ms(from).toString()).appendPath(ms(to).toString()).build()
        val list = ArrayList<Event>()
        ctx.contentResolver.query(
            uri,
            arrayOf(
                CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
                CalendarContract.Instances.TITLE, CalendarContract.Instances.EVENT_LOCATION,
                CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.SELF_ATTENDEE_STATUS,
            ),
            "${CalendarContract.Instances.VISIBLE} = 1", null, "${CalendarContract.Instances.BEGIN} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                if (c.getInt(4) != 0) continue
                if (c.getInt(5) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                fun at(ms: Long) = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone)
                val start = at(c.getLong(0))
                val end = at(c.getLong(1))
                // A trip or a conference that covers whole days is not what comes next.
                if (ChronoUnit.HOURS.between(start, end) >= 24) continue
                // The room or the street, not the whole address and not a video link.
                val place = (c.getString(3) ?: "").lineSequence().first().substringBefore(',').trim()
                    .takeUnless { it.contains("://") } ?: ""
                list += Event(start, end, c.getString(2)?.trim().orEmpty().ifEmpty { tr("Busy") }, place)
            }
        }
        cached = list
        cachedAt = tick
        return list
    }

    /** Read again on the next look, for right after access is given. */
    @Synchronized fun forget() { cachedAt = 0L }

    override fun collect(context: Context, out: MutableMap<String, String>) {
        if (!hasPermission(context)) {
            out.board("nextup.data", NextUpData(ask = Ask(tr("Calendar"), tr("Allow access in WidgetLab"))))
            return
        }
        val now = LocalDateTime.now()
        val midnight = now.toLocalDate().atStartOfDay()
        val tomorrow = midnight.plusDays(1)
        val all = events(context, now, midnight.plusDays(2)).filter { it.end.isAfter(now) }
        val today = all.filter { it.start.isBefore(tomorrow) }
        val then = all.firstOrNull { !it.start.isBefore(tomorrow) }
        fun clock(t: LocalDateTime) = clockLabel(context, t.toLocalTime())
        fun mins(t: LocalDateTime) = ChronoUnit.MINUTES.between(midnight, t).toInt()
        fun until(t: LocalDateTime) = ceil(ChronoUnit.SECONDS.between(now, t) / 60.0).toInt().coerceAtLeast(1)
        fun span(m: Int) = when {
            m < 60 -> tr("{0} min", m)
            m < 600 -> if (m % 60 == 0) tr("{0}h", m / 60) else tr("{0}h {1}m", m / 60, m % 60)
            else -> tr("{0}h", m / 60)
        }
        val base = NextUpData(
            now = mins(now), is24 = is24(context),
            thenWhen = then?.let { tr("Tomorrow, {0}", clock(it.start)) } ?: tr("Tomorrow"),
            thenAt = then?.let { clock(it.start) } ?: "",
            thenName = then?.name ?: tr("Nothing planned"),
            thenPlace = then?.place ?: "",
        )
        if (today.isEmpty()) {
            out.board("nextup.data", base.copy(state = "free", big = tr("Free")))
            return
        }
        // The one happening now, the latest to have started if they overlap; else the next.
        val on = today.filter { !it.start.isAfter(now) }.maxByOrNull { it.start }
        val hot = on ?: today.first()
        val rest = today.filter { it !== hot }
        val coming = rest.count { it.start.isAfter(now) }
        val place = if (hot.place.isEmpty()) "" else " · ${hot.place}"
        fun event(e: Event) = NextEvent(mins(e.start), mins(e.end), clock(e.start).removeSuffix("am").removeSuffix("pm"), e.name)
        out.board(
            "nextup.data",
            base.copy(
                state = if (on != null) "now" else "next",
                big = span(until(if (on != null) hot.end else hot.start)),
                name = hot.name,
                line = (if (on != null) tr("Until {0}", clock(hot.end)) else clock(hot.start)) + place,
                longLine = (if (on != null) tr("Until {0}", clock(hot.end)) else "${clock(hot.start).removeSuffix("am").removeSuffix("pm")} – ${clock(hot.end)}") + place,
                more = if (coming == 0) tr("Last today") else trCount(coming, "{0} more today", "{0} more today"),
                events = listOf(event(hot)) + rest.map { event(it) },
            ),
        )
    }
}

// ---------------------------------------------------------------- mobile data

object UsageProvider : DataProvider {
    override val keys = mapOf("usage.data" to "Mobile data used since the reset day")

    /** Usage access, switched on by hand in Settings; there is no pop-up for it. */
    fun hasAccess(ctx: Context): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java) ?: return false
        return runCatching {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName) == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    private const val TODAY_MS = 60_000L
    private const val GB = 1_000_000_000f
    private const val MB = 1_000_000f

    /** Finished days don't change, so each is asked for once. */
    private val pastDays = HashMap<LocalDate, Long>()
    private var today: Pair<LocalDate, Long>? = null
    private var todayAt = 0L

    /** The period [today] falls in: from the last reset day to the next. */
    internal fun period(today: LocalDate, resetDay: Int): Pair<LocalDate, LocalDate> {
        fun inMonth(d: LocalDate) = d.withDayOfMonth(min(resetDay, d.lengthOfMonth()))
        val here = inMonth(today.withDayOfMonth(1))
        return if (!here.isAfter(today)) here to inMonth(today.withDayOfMonth(1).plusMonths(1))
        else inMonth(today.withDayOfMonth(1).minusMonths(1)) to here
    }

    @Synchronized
    private fun bytes(ctx: Context, day: LocalDate, now: LocalDate): Long? {
        if (day != now) pastDays[day]?.let { return it }
        val tick = SystemClock.elapsedRealtime()
        if (day == now) today?.let { if (it.first == day && tick - todayAt < TODAY_MS) return it.second }
        val zone = ZoneId.systemDefault()
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = min(day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), System.currentTimeMillis())
        val stats = ctx.getSystemService(NetworkStatsManager::class.java) ?: return null
        @Suppress("DEPRECATION")
        val used = runCatching {
            stats.querySummaryForDevice(ConnectivityManager.TYPE_MOBILE, null, from, to)?.let { it.rxBytes + it.txBytes } ?: 0L
        }.getOrNull() ?: return null
        if (day == now) { today = day to used; todayAt = tick } else pastDays[day] = used
        return used
    }

    private fun size(bytes: Float): Pair<String, String> = when {
        bytes >= 100 * GB -> (bytes / GB).roundToInt().toString() to "GB"
        bytes >= GB -> String.format(Lang.locale, "%.1f", bytes / GB) to "GB"
        else -> (bytes / MB).roundToInt().toString() to "MB"
    }

    override fun collect(context: Context, out: MutableMap<String, String>) {
        if (!hasAccess(context)) {
            out.board("usage.data", UsageData(ask = Ask(tr("Data usage"), tr("Allow usage access in WidgetLab"))))
            return
        }
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val (start, next) = period(today, BoardOptions.dataResetDay(context))
        val days = ChronoUnit.DAYS.between(start, next).toInt()
        val passed = ChronoUnit.DAYS.between(start, today).toInt()
        val each = (0..passed).map { bytes(context, start.plusDays(it.toLong()), today) }
        if (each.any { it == null }) {
            out.board("usage.data", UsageData(ask = Ask(tr("Data usage"), tr("Not available on this phone"))))
            return
        }
        var sum = 0f
        val series = listOf(0f) + each.map { sum += it!! / GB; sum }
        val at = passed + now.toLocalTime().toSecondOfDay() / 86_400f
        val limit = BoardOptions.dataLimitGb(context)
        // A day and a half of data is the least a rate can be read from without swinging about.
        val known = at >= 1.5f
        val end = if (known) sum / at * days else sum
        val (value, unit) = size(sum * GB)
        val (dayV, dayU) = size(each.last()!!.toFloat())
        val left = ChronoUnit.DAYS.between(today, next).toInt()
        val spent = tr("{0} today", "$dayV $dayU")
        out.board(
            "usage.data",
            UsageData(
                value = value, unit = unit,
                a = if (limit > 0) tr("of {0}", "$limit GB") else if (start.dayOfMonth == 1) tr("this month") else tr("since {0}", start.format(DateTimeFormatter.ofPattern("d MMM", Lang.locale))),
                b = when {
                    limit > 0 && sum >= limit -> tr("Over the limit")
                    limit > 0 && end > limit -> tr("Slow down")
                    else -> spent
                },
                ra = if (known) size(end * GB).let { tr("Heading for {0}", "${it.first} ${it.second}") } else "",
                rb = if (left == 1) tr("Resets tomorrow") else trCount(left, "Resets in {0} day", "Resets in {0} days"),
                series = series.map { (it * 1000).roundToInt() / 1000f },
                at = (at * 100).roundToInt() / 100f,
                days = days, limit = limit.toFloat(), end = (end * 1000).roundToInt() / 1000f,
            ),
        )
    }
}

// ---------------------------------------------------------------- network speed

/**
 * How fast the connection is being used, from Android's own running totals of bytes in and
 * out: two readings and the time between them. It says what is being used now, not what the
 * line could do.
 */
object SpeedProvider : DataProvider {
    override val keys = mapOf("speed.data" to "Download and upload now, and over the last minute")

    private const val HISTORY = 60
    private const val STEP_MS = 850L

    private var lastAt = 0L
    private var lastRx = 0L
    private var lastTx = 0L
    private val downs = ArrayList<Float>()
    private val ups = ArrayList<Float>()

    private var day: String? = null
    private var since = ""
    private var total = 0L
    private var counted = -1L
    private var countedAt = 0L
    private var savedAt = 0L

    /** [since] is saved in English, so it is still right after a change of language. */
    private fun said(since: String) =
        if (since == "since midnight") tr("since midnight") else tr("since {0}", since.removePrefix("since "))

    /** Adds up the day's bytes. The totals restart when the phone does, so a drop is a restart. */
    private fun count(ctx: Context, all: Long) {
        val sp = ctx.getSharedPreferences("speed", Context.MODE_PRIVATE)
        val wall = System.currentTimeMillis()
        val today = LocalDate.now().toString()
        if (day == null) {
            day = sp.getString("day", null)
            since = sp.getString("since", "") ?: ""
            total = sp.getLong("total", 0L)
            counted = sp.getLong("counted", -1L)
            countedAt = sp.getLong("counted_at", 0L)
        }
        val delta = if (counted < 0) 0L else if (all >= counted) all - counted else all
        if (day != today) {
            // Watched right through midnight, it counts from midnight; otherwise from now, and
            // says so, since what was used in between belongs to neither day for certain.
            val through = day != null && wall - countedAt < 5 * 60_000L
            since = if (through) "since midnight" else "since ${clockLabel(ctx, LocalTime.now())}"
            total = if (through) delta else 0L
            day = today
            savedAt = 0L
        } else total += delta
        counted = all
        countedAt = wall
        val tick = SystemClock.elapsedRealtime()
        if (savedAt == 0L || tick - savedAt > 30_000L) {
            savedAt = tick
            sp.edit().putString("day", day).putString("since", since).putLong("total", total)
                .putLong("counted", counted).putLong("counted_at", countedAt).apply()
        }
    }

    /**
     * One reading a second. After a pause, such as the screen being off, the seconds in between
     * take its average: flat, and true, so the line never starts over.
     */
    internal fun add(series: MutableList<Float>, mbps: Float, gapMs: Long) {
        repeat((gapMs / 1_000f).roundToInt().coerceIn(1, HISTORY)) { series += mbps }
        while (series.size > HISTORY) series.removeAt(0)
    }

    /** 24.6 Mbps, or 42 Kbps: most of the time a phone is quiet, and 0.0 says nothing. */
    private fun rate(mbps: Float): Pair<String, String> = when {
        mbps >= 99.95f -> mbps.roundToInt().toString() to "Mbps"
        mbps >= 0.9995f -> String.format(Lang.locale, "%.1f", mbps) to "Mbps"
        else -> (mbps * 1000).roundToInt().toString() to "Kbps"
    }

    @Synchronized
    override fun collect(context: Context, out: MutableMap<String, String>) {
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        val now = SystemClock.elapsedRealtime()
        val known = rx != TrafficStats.UNSUPPORTED.toLong() && tx != TrafficStats.UNSUPPORTED.toLong()
        val gap = now - lastAt
        if (known && gap >= STEP_MS) {
            if (lastAt != 0L) {
                fun mbps(d: Long) = max(0L, d) * 8f / 1_000f / gap
                add(downs, mbps(rx - lastRx), gap)
                add(ups, mbps(tx - lastTx), gap)
            }
            lastAt = now
            lastRx = rx
            lastTx = tx
            count(context, rx + tx)
        }

        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val sp = context.getSharedPreferences("speed", Context.MODE_PRIVATE)
        if (online) {
            // To the minute is all it is shown to.
            val minute = System.currentTimeMillis() / 60_000L
            if (sp.getLong("online", 0L) != minute) sp.edit().putLong("online", minute).apply()
        }
        val gb = total / 1_000_000_000f
        val (down, downUnit) = rate(downs.lastOrNull() ?: 0f)
        val (up, upUnit) = rate(ups.lastOrNull() ?: 0f)
        out.board(
            "speed.data",
            SpeedData(
                online = online,
                down = down, up = up, downUnit = downUnit, upUnit = upUnit,
                downs = if (online) downs.map { (it * 1000).roundToInt() / 1000f } else emptyList(),
                ups = if (online) ups.map { (it * 1000).roundToInt() / 1000f } else emptyList(),
                via = when {
                    caps == null -> ""
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> tr("{0} · last minute", "Wi-Fi")
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> tr("{0} · last minute", tr("Mobile"))
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> tr("{0} · last minute", "Ethernet")
                    else -> tr("Last minute")
                },
                total = (if (gb >= 1f) String.format(Lang.locale, "%.1f GB", gb) else "${(gb * 1000).roundToInt()} MB") + " " + said(since),
                last = sp.getLong("online", 0L).takeIf { it > 0 }?.let {
                    val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(it * 60_000L), ZoneId.systemDefault())
                    tr("Last online {0}", if (t.toLocalDate() == LocalDate.now()) clockLabel(context, t.toLocalTime()) else shortDate(t.toLocalDate()))
                } ?: tr("No connection"),
            ),
        )
    }
}

// ---------------------------------------------------------------- steps

/**
 * Steps from the phone's own counter. The counter only gives one running total since the phone
 * was switched on, so the days are this app's doing: each reading adds what is new to the day it
 * was taken on. That is also why the week starts empty.
 */
@SuppressLint("StaticFieldLeak") // the application context, which lives as long as the process
object StepsProvider : DataProvider, SensorEventListener {
    override val keys = mapOf("steps.data" to "Today's steps, the goal and the week")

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
        val fresh = if (last < 0) 0L else if (total >= last) total - last else total
        val key = at.toLocalDate().toString()
        val before = sp.getInt("d_$key", 0)
        val after = (before + fresh).toInt()
        val goal = BoardOptions.stepGoal(ctx)
        sp.edit().apply {
            putLong("total", total)
            putInt("d_$key", after)
            if (before < goal && after >= goal) putString("met", "$key ${clockLabel(ctx, at.toLocalTime())}")
            // A month is more than any size shows.
            val old = at.toLocalDate().minusDays(31).toString()
            sp.all.keys.filter { it.startsWith("d_") && it.removePrefix("d_") < old }.forEach { remove(it) }
        }.apply()
    }

    override fun collect(context: Context, out: MutableMap<String, String>) {
        if (sensor(context) == null) {
            out.board("steps.data", StepsData(ask = Ask(tr("Steps"), tr("No step counter on this phone"))))
            return
        }
        if (!hasPermission(context)) {
            out.board("steps.data", StepsData(ask = Ask(tr("Steps"), tr("Allow access in WidgetLab"))))
            return
        }
        listen(context)
        val sp = prefs(context)
        val today = LocalDate.now()
        val week = (6 downTo 0).map { today.minusDays(it.toLong()) }
        val days = week.map { if (sp.contains("d_$it")) sp.getInt("d_$it", 0) else -1 }
        val steps = max(0, days.last())
        val goal = BoardOptions.stepGoal(context)
        val recorded = days.filter { it >= 0 }
        val first = recorded.size <= 1
        val met = sp.getString("met", null)?.split(' ', limit = 2)?.takeIf { it[0] == today.toString() }?.getOrNull(1)
        out.board(
            "steps.data",
            StepsData(
                value = grouped(steps),
                a = when { steps >= goal -> tr("Goal met"); first -> tr("First day"); else -> tr("{0} to go", grouped(goal - steps)) },
                b = if (steps >= goal && met != null) tr("at {0}", met) else tr("Goal {0}", grouped(goal)),
                goal = goal, goalText = grouped(goal),
                days = days.map { max(0, it) },
                letters = week.map { it.dayOfWeek.getDisplayName(TextStyle.NARROW_STANDALONE, Lang.locale).uppercase(Lang.locale) },
                average = if (first) "" else tr("{0} a day", grouped(recorded.average().roundToInt())),
            ),
        )
    }
}

// ---------------------------------------------------------------- world clock

object WorldClockProvider : DataProvider {
    override val keys = mapOf("clock.data" to "The time and the sky in each chosen city")

    override fun collect(context: Context, out: MutableMap<String, String>) {
        val cities = BoardOptions.cities(context).mapNotNull { Cities.find(it) }.distinctBy { it.name }.take(4)
        val home = ZonedDateTime.now()
        val h24 = is24(context)
        out.board("clock.data", ClockData(cities.map { city(it, home, h24) }, BoardOptions.clockFour(context)))
    }

    internal fun city(c: City, home: ZonedDateTime, h24: Boolean): ClockCity {
        val now = home.withZoneSameInstant(ZoneId.of(c.zone))
        val today = now.toLocalDate()
        val sun = Cities.sun(c, today)
        fun min(a: ZonedDateTime, b: ZonedDateTime) = ChronoUnit.SECONDS.between(a, b) / 60f
        val rise = sun.rise
        val set = sun.set
        val day: Boolean
        val pos: Float
        if (rise == null || set == null) {
            day = sun.alwaysUp
            pos = now.toLocalTime().toSecondOfDay() / 86_400f
        } else {
            day = !now.isBefore(rise) && now.isBefore(set)
            pos = when {
                day -> min(rise, now) / min(rise, set)
                now.isBefore(rise) -> (Cities.sun(c, today.minusDays(1)).set ?: rise.minusHours(12)).let { min(it, now) / min(it, rise) }
                else -> (Cities.sun(c, today.plusDays(1)).rise ?: set.plusHours(12)).let { min(set, now) / min(set, it) }
            }
        }
        val off = (now.offset.totalSeconds - home.offset.totalSeconds) / 60
        val h = abs(off) / 60
        val m = abs(off) % 60
        return ClockCity(
            name = c.shown,
            time = if (h24) "%02d:%02d".format(Locale.US, now.hour, now.minute)
            else "${(now.hour + 11) % 12 + 1}:%02d".format(Locale.US, now.minute),
            half = if (h24) "" else if (now.hour < 12) "am" else "pm",
            diff = when {
                c.zone == home.zone.id -> tr("Home")
                off == 0 -> tr("Same time")
                else -> (if (off < 0) "−" else "+") + tr("{0}h", if (m == 0) "$h" else "$h:%02d".format(Locale.US, m))
            },
            phase = if (!day) "night" else if (now.hour < 11) "morning" else "day",
            pos = (pos.coerceIn(0f, 1f) * 200).roundToInt() / 200f,
        )
    }
}
