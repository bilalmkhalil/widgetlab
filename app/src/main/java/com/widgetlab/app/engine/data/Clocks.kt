package com.widgetlab.app.engine.data

import com.widgetlab.app.engine.trCount
import com.widgetlab.app.engine.trAbout
import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.capital
import com.widgetlab.app.engine.PerLanguage
import com.widgetlab.app.engine.Lang
import android.app.AlarmManager
import android.content.Context
import android.text.format.DateFormat
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.render.ToggleColors
import com.widgetlab.app.engine.store.BoardOptions
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/** The weather somewhere right now. [code] is the WMO's, as Open-Meteo gives it. */
@Serializable
data class SkyNow(val temp: Int, val code: Int, val word: String, val day: Boolean = true)

/** A city on a dial. [off] is how far it is from here, [date] whether it is today there. */
@Serializable
data class DialCity(
    val name: String,
    val zone: String,
    val hour: Int,
    val minute: Int,
    val day: Boolean,
    val date: String,
    val off: String,
    val sky: SkyNow? = null,
)

/** The next alarm set on the phone, in whichever app. */
@Serializable
data class NextAlarm(val time: String, val half: String, val left: String, val day: String)

/**
 * What the clock widgets show: City clock, Clock and Weather clock, all of them from this one value.
 * It changes by the minute. The hands are not redrawn for it on the Home screen: Android's own clock
 * view turns them there, the seconds too.
 */
@Serializable
data class ClocksData(
    val hour: Int,
    val minute: Int,
    val h24: Boolean,
    val weekday: String,
    val date: String,
    val sky: SkyNow? = null,
    val alarm: NextAlarm? = null,
    val cities: List<DialCity> = emptyList(),
    /** Where the second hand of a picture stands; -1 for where it is now. */
    val second: Int = -1,
    /** The date as the Weather clock says it: "Aug 14th" in English. */
    val dateLong: String = date,
    /** The accent chosen on the phone, which City clock's second hands take as ColorOS's do; 0 for none. */
    val accent: Int = 0,
) {
    /** The two digits of the hour, as the phone counts them. */
    val hh: String get() = digits(hour, h24)
    val mm: String get() = "%02d".format(Locale.US, minute)

    companion object {
        fun digits(hour: Int, h24: Boolean) = "%02d".format(Locale.US, if (h24) hour else (hour + 11) % 12 + 1)

        /** For pictures: ten to three on a mild, cloudy afternoon. */
        val SAMPLE: ClocksData by PerLanguage {
            val on = LocalDate.of(2024, 8, 14)
            val loc = Lang.locale
            fun sky(temp: Int, code: Int, day: Boolean = true) = SkyNow(temp, code, WeatherProvider.describe(code, day), day)
            fun city(name: String, zone: String, hour: Int, off: String, sky: SkyNow) =
                DialCity(Cities.find(name)?.shown ?: name, zone, hour, 50, sky.day, tr("Today"), tr("{0} h", off), sky)
            ClocksData(
                hour = 14, minute = 50, h24 = true,
                weekday = ClocksProvider.weekday(on, loc), date = ClocksProvider.short(on, loc), dateLong = ClocksProvider.long(on, loc), sky = sky(26, 2),
                alarm = NextAlarm("08:00", "", ClocksProvider.span(17 * 60 + 10), tr("Tomorrow")),
                cities = listOf(
                    city("Beijing", "Asia/Shanghai", 14, "0", sky(26, 2)),
                    city("Paris", "Europe/Paris", 8, "-6", sky(18, 61)),
                    city("Sydney", "Australia/Sydney", 16, "+2", sky(14, 0)),
                    city("New York", "America/New_York", 2, "-12", sky(21, 0, day = false)),
                ),
                second = 30,
            )
        }

        val sampleValues: Map<String, String> by PerLanguage { mapOf(ClocksProvider.KEY to BoardJson.encodeToString(serializer(), SAMPLE)) }
    }
}

object ClocksProvider : DataProvider {
    const val KEY = "clocks.data"
    override val keys = mapOf(KEY to "The time, date, weather, next alarm and chosen cities, for the clock widgets")

    /** After [WeatherProvider], whose reading of the weather here it takes from [out]. */
    override fun collect(context: Context, out: MutableMap<String, String>) {
        val now = ZonedDateTime.now()
        val loc = Lang.locale
        val h24 = DateFormat.is24HourFormat(context)
        val here = out["weather.code"]?.toIntOrNull()?.let { code ->
            out["weather.temp"]?.toIntOrNull()?.let { SkyNow(it, code, out["weather.sky"].orEmpty(), out["sky.body"] != "moon") }
        }
        val chosen = BoardOptions.cities(context).mapNotNull { id -> Cities.find(id)?.let { id to it } }.distinctBy { it.second.name }.take(4)
        val away = CityWeather.of(context, chosen.take(CityWeather.CITIES).filter { it.first != "home" || here == null }.map { it.second })
        out.board(
            KEY,
            ClocksData(
                hour = now.hour, minute = now.minute, h24 = h24,
                weekday = weekday(now.toLocalDate(), loc),
                date = short(now.toLocalDate(), loc),
                dateLong = long(now.toLocalDate(), loc),
                accent = ToggleColors.accent(context),
                sky = here,
                alarm = alarm(context, now, h24, loc),
                cities = chosen.map { (id, c) -> city(c, now, if (id == "home" && here != null) here else away[c.name]) },
            ),
        )
    }

    internal fun weekday(on: LocalDate, loc: Locale): String = on.dayOfWeek.getDisplayName(TextStyle.SHORT, loc)

    internal fun short(on: LocalDate, loc: Locale): String =
        on.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(loc, "MMMd"), loc))

    /** As ColorOS has it: the month first in English, and the day counted. */
    internal fun long(now: LocalDate, loc: Locale): String {
        if (loc.language != "en") return short(now, loc)
        val n = now.dayOfMonth
        val end = if (n in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
        return now.format(DateTimeFormatter.ofPattern("MMM d", loc)) + end
    }

    internal fun city(c: City, home: ZonedDateTime, sky: SkyNow? = null): DialCity {
        val there = home.withZoneSameInstant(ZoneId.of(c.zone))
        val sun = Cities.sun(c, there.toLocalDate())
        val day = if (sun.rise == null || sun.set == null) sun.alwaysUp else !there.isBefore(sun.rise) && there.isBefore(sun.set)
        val off = (there.offset.totalSeconds - home.offset.totalSeconds) / 60
        val m = abs(off) % 60
        return DialCity(
            name = c.shown, zone = c.zone, hour = there.hour, minute = there.minute, day = day,
            date = when (ChronoUnit.DAYS.between(home.toLocalDate(), there.toLocalDate())) { 0L -> tr("Today"); 1L -> tr("Tomorrow"); else -> tr("Yesterday") },
            off = tr("{0} h", (if (off < 0) "-" else if (off > 0) "+" else "") + "${abs(off) / 60}" + if (m == 0) "" else ":%02d".format(Locale.US, m)),
            sky = sky?.copy(day = day, word = WeatherProvider.describe(sky.code, day)),
        )
    }

    private fun alarm(ctx: Context, now: ZonedDateTime, h24: Boolean, loc: Locale): NextAlarm? {
        val at = runCatching { ctx.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime }.getOrNull() ?: return null
        val t = Instant.ofEpochMilli(at).atZone(now.zone)
        // The minute it is now is part way gone: 8:00 is an hour from 7:00 and some seconds.
        val left = ChronoUnit.MINUTES.between(now.truncatedTo(ChronoUnit.MINUTES), t)
        if (left < 0) return null
        return NextAlarm(
            time = if (h24) "%02d:%02d".format(Locale.US, t.hour, t.minute) else "${(t.hour + 11) % 12 + 1}:%02d".format(Locale.US, t.minute),
            half = if (h24) "" else if (t.hour < 12) "am" else "pm",
            left = span(left), day = day(now.toLocalDate(), t.toLocalDate(), loc),
        )
    }

    internal fun span(min: Long): String {
        val d = min / 1440
        val h = min / 60 % 24
        val m = min % 60
        return trAbout("alarm", "{0} left", listOfNotNull(
            if (d > 0) trCount(d, "{0} day", "{0} days") else null,
            if (h > 0) tr("{0} hr", h) else null,
            if (d == 0L && (m > 0 || h == 0L)) tr("{0} min", m) else null,
        ).joinToString(" "))
    }

    private fun day(today: LocalDate, on: LocalDate, loc: Locale) = when (ChronoUnit.DAYS.between(today, on)) {
        0L -> tr("Today")
        1L -> tr("Tomorrow")
        else -> on.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, loc).capital()
    }
}
