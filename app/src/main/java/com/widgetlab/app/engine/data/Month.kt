package com.widgetlab.app.engine.data

import android.content.Context
import android.os.SystemClock
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Instances
import androidx.core.text.util.LocalePreferences
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.PerLanguage
import com.widgetlab.app.engine.capital
import com.widgetlab.app.engine.store.BoardOptions
import com.widgetlab.app.engine.tr
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

@Serializable
data class MonthEvent(
    val name: String,
    /** Fri 21, 2:30pm. */
    val at: String,
    /** The day alone, where there is no room for more. */
    val day: String,
    /** The colour its calendar has, or 0 where it has none. */
    val color: Int = 0,
    val past: Boolean = false,
)

@Serializable
data class MonthData(
    /** 20 November. */
    val title: String,
    val weekday: String,
    /** November, and shorter where there is no room for that. */
    val month: String = "",
    val monthShort: String = "",
    /** The letters over the columns, from the day this phone's week begins on. */
    val heads: List<String>,
    /** Which of the columns are Saturday and Sunday. */
    val weekend: List<Int>,
    /** The column the 1st is in. */
    val lead: Int,
    val days: Int,
    val today: Int,
    /** The days of this week by their numbers, those of the months beside it too. */
    val week: List<Int>,
    /** The days with something on, and in which colour. */
    val marks: Map<Int, Int> = emptyMap(),
    /** This month's events: those still to come, then the latest that are over. At most [MonthProvider.MOST]. */
    val events: List<MonthEvent> = emptyList(),
    /** False until the calendar may be read. */
    val allowed: Boolean = true,
    /** Some have a dot here but are not listed, as their calendar is switched off. */
    val unlisted: Boolean = false,
) {
    companion object {
        val SAMPLE: MonthData by PerLanguage {
            val day = LocalDate.of(2026, 11, 20)
            fun event(name: String, from: LocalDateTime, hours: Long, color: Long, whole: Boolean = false) =
                MonthProvider.Event(name.hashCode().toLong(), name, from, from.plusHours(hours), whole, color.toInt())
            MonthProvider.of(
                LocalDateTime.of(day, LocalTime.of(9, 41)),
                listOf(
                    event(tr("Dentist"), LocalDate.of(2026, 11, 5).atTime(17, 0), 1, 0xFF33B679),
                    event(tr("Team breakfast"), LocalDate.of(2026, 11, 12).atTime(9, 0), 1, 0xFF3F8CFF),
                    event(tr("Mum’s birthday"), day.atStartOfDay(), 24, 0xFFF6BF26, true),
                    event(tr("Design review"), day.atTime(14, 30), 1, 0xFF3F8CFF),
                    event(tr("Dinner"), LocalDate.of(2026, 11, 24).atTime(19, 0), 2, 0xFF33B679),
                    event(tr("Family trip"), LocalDate.of(2026, 11, 27).atStartOfDay(), 72, 0xFFF4511E, true),
                ),
                DayOfWeek.SUNDAY,
            ) { "${(it.hour + 11) % 12 + 1}:%02d".format(java.util.Locale.US, it.minute) + if (it.hour < 12) "am" else "pm" }
        }
        fun values(d: MonthData): Map<String, String> = mapOf(MonthProvider.KEY to BoardJson.encodeToString(serializer(), d))
        val sampleValues: Map<String, String> by PerLanguage { values(SAMPLE) }
    }
}

/** One of the phone's calendars. Names repeat, and so may the [account] it is kept in; [id] does not. */
@Serializable
data class PhoneCalendar(val id: Long, val name: String, val account: String = "", val color: Int = 0)

/**
 * The month as a calendar page, and what is on in it. The events are those of the phone's own
 * calendar store, where its calendar app and every account it shows keep them. Read on the phone
 * and never sent anywhere.
 */
object MonthProvider : DataProvider {
    const val KEY = "month.data"
    /** The most events that are listed. */
    const val MOST = 4
    override val keys = mapOf(KEY to "This month as a calendar page, with its events")

    class Event(
        val id: Long, val name: String, val start: LocalDateTime, val end: LocalDateTime, val whole: Boolean, val color: Int,
        /** Which of the phone's calendars it is in. */
        val calendar: Long = 0,
    )

    private const val CACHE_MS = 20_000L
    private var cached: List<Event> = emptyList()
    private var cachedFor: LocalDate? = null
    private var cachedAt = 0L

    /** Read again on the next look, for right after access is given. */
    @Synchronized fun forget() { cachedFor = null }

    @Synchronized
    private fun events(ctx: Context, first: LocalDate): List<Event> {
        val tick = SystemClock.elapsedRealtime()
        if (cachedFor == first && tick - cachedAt < CACHE_MS) return cached
        val zone = ZoneId.systemDefault()
        // A day more on both sides: whole days are kept in UTC, and may lie outside the month here.
        fun ms(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
        val uri = Instances.CONTENT_URI.buildUpon()
            .appendPath(ms(first.minusDays(1)).toString()).appendPath(ms(first.plusMonths(1).plusDays(1)).toString()).build()
        val list = ArrayList<Event>()
        ctx.contentResolver.query(
            uri,
            arrayOf(
                Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END,
                Instances.ALL_DAY, Instances.DISPLAY_COLOR, Instances.SELF_ATTENDEE_STATUS, Instances.CALENDAR_ID,
            ),
            "${Instances.VISIBLE} = 1", null, // Two that begin together always in the same order, or the widget is drawn anew for nothing.
            "${Instances.BEGIN} ASC, ${Instances.EVENT_ID} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                if (c.getInt(6) == Attendees.ATTENDEE_STATUS_DECLINED) continue
                val whole = c.getInt(4) != 0
                fun at(i: Int) = LocalDateTime.ofInstant(Instant.ofEpochMilli(c.getLong(i)), if (whole) ZoneOffset.UTC else zone)
                list += Event(c.getLong(0), c.getString(1)?.trim().orEmpty().ifEmpty { tr("Busy") }, at(2), at(3), whole, c.getInt(5), c.getLong(7))
            }
        }
        cached = list
        cachedFor = first
        cachedAt = tick
        return list
    }

    /** The calendars the events above come from: those switched on in the phone's own calendar app. */
    fun calendars(ctx: Context): List<PhoneCalendar> {
        if (!CalendarProvider.hasPermission(ctx)) return emptyList()
        val list = ArrayList<PhoneCalendar>()
        runCatching {
            ctx.contentResolver.query(
                Calendars.CONTENT_URI,
                arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.CALENDAR_COLOR),
                "${Calendars.VISIBLE} = 1", null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val account = c.getString(2).orEmpty()
                    list += PhoneCalendar(c.getLong(0), c.getString(1)?.trim().orEmpty().ifEmpty { account.ifEmpty { tr("Calendar") } }, account, c.getInt(3))
                }
            }
        }
        return list.sortedWith(compareBy({ it.name.lowercase() }, { it.account }, { it.id }))
    }

    /** The calendars as they go from the helper to WidgetLab, and back. */
    fun said(list: List<PhoneCalendar>): String = BoardJson.encodeToString(ListSerializer(PhoneCalendar.serializer()), list)
    fun heard(json: String): List<PhoneCalendar> = BoardJson.decodeFromString(ListSerializer(PhoneCalendar.serializer()), json)

    override fun collect(context: Context, out: MutableMap<String, String>) {
        val now = LocalDateTime.now()
        val allowed = CalendarProvider.hasPermission(context)
        val all = if (allowed) runCatching { events(context, now.toLocalDate().withDayOfMonth(1)) }.getOrDefault(emptyList()) else emptyList()
        out.board(KEY, of(now, all, weekStart(), BoardOptions.calendarsOff(context)) { clockLabel(context, it) }.copy(allowed = allowed))
    }

    /** The day a week begins on, as chosen in Android's settings or else usual in the phone's region. */
    private fun weekStart(): DayOfWeek = when (LocalePreferences.getFirstDayOfWeek()) {
        LocalePreferences.FirstDayOfWeek.MONDAY -> DayOfWeek.MONDAY
        LocalePreferences.FirstDayOfWeek.TUESDAY -> DayOfWeek.TUESDAY
        LocalePreferences.FirstDayOfWeek.WEDNESDAY -> DayOfWeek.WEDNESDAY
        LocalePreferences.FirstDayOfWeek.THURSDAY -> DayOfWeek.THURSDAY
        LocalePreferences.FirstDayOfWeek.FRIDAY -> DayOfWeek.FRIDAY
        LocalePreferences.FirstDayOfWeek.SATURDAY -> DayOfWeek.SATURDAY
        else -> DayOfWeek.SUNDAY
    }

    /** [off] are the calendars whose events are not listed. They still mark their days. */
    fun of(now: LocalDateTime, all: List<Event>, weekStart: DayOfWeek, off: Set<Long> = emptySet(), clock: (LocalTime) -> String): MonthData {
        val today = now.toLocalDate()
        val first = today.withDayOfMonth(1)
        val next = first.plusMonths(1)
        fun column(d: LocalDate) = (d.dayOfWeek.value - weekStart.value + 7) % 7
        fun said(d: LocalDate, pattern: String) = d.format(DateTimeFormatter.ofPattern(pattern, Lang.locale))
        val columns = List(7) { weekStart.plus(it.toLong()) }

        val (quiet, listed) = all.filter { it.start < next.atStartOfDay() && (it.end > first.atStartOfDay() || it.start >= first.atStartOfDay()) }
            .partition { it.calendar in off }
        // The same event kept in two accounts is one here. Only now, so that one of the two being off does not lose it.
        val here = listed.distinctBy { listOf(it.name, it.start, it.end) }.sortedBy { it.start }
        /** The last day it is on. One that ends at midnight is over with the day before. */
        fun last(e: Event) = if (e.end > e.start) e.end.minusNanos(1).toLocalDate() else e.start.toLocalDate()

        val marks = sortedMapOf<Int, Int>()
        // A day has one dot. Those that are not listed only get it where there is nothing else.
        for (e in here + quiet.sortedBy { it.start }) {
            var d = maxOf(e.start.toLocalDate(), first)
            val to = minOf(last(e), next.minusDays(1))
            while (d <= to) { marks.putIfAbsent(d.dayOfMonth, e.color); d = d.plusDays(1) }
        }

        fun day(d: LocalDate) = when (d) {
            today -> tr("Today")
            today.plusDays(1) -> tr("Tomorrow")
            else -> said(d, "EEE d").capital()
        }
        fun event(e: Event, past: Boolean): MonthEvent {
            val from = e.start.toLocalDate()
            val on = from < today && !past
            val brief = if (on) (if (last(e) == today) tr("Today") else tr("Until {0}", day(last(e)))) else day(from)
            return MonthEvent(
                e.name, when {
                    on -> brief
                    // Over several days, the days say more than that they are whole.
                    last(e) > from && e.whole -> "${day(from)} – ${said(last(e), "EEE d")}"
                    e.whole -> tr("{0}, all day", brief)
                    else -> "$brief, ${clock(e.start.toLocalTime())}"
                }, brief, e.color, past,
            )
        }
        val (over, coming) = here.partition { it.end <= now && it.start < now }
        // One that comes back every day is listed once, or it would be all there is.
        val ahead = coming.distinctBy { it.id }.take(MOST)
        val seen = ahead.map { it.id }.toSet()
        val behind = over.asReversed().distinctBy { it.id }.filter { it.id !in seen }.take(MOST - ahead.size)
        val begins = today.minusDays(column(today).toLong())
        return MonthData(
            title = said(today, "d MMMM"),
            weekday = today.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, Lang.locale).capital(),
            month = said(today, "LLLL").capital(), monthShort = said(today, "LLL").capital(),
            heads = columns.map { StepsProvider.letter(it) },
            weekend = columns.indices.filter { columns[it] >= DayOfWeek.SATURDAY },
            lead = column(first), days = today.lengthOfMonth(), today = today.dayOfMonth,
            week = List(7) { begins.plusDays(it.toLong()).dayOfMonth },
            marks = marks, unlisted = quiet.isNotEmpty(),
            events = ahead.map { event(it, false) } + behind.map { event(it, true) },
        )
    }
}
