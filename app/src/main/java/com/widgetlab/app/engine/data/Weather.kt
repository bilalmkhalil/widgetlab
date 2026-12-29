package com.widgetlab.app.engine.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.trAbout
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/**
 * The Today widget's sky: where the sun or moon is, which part of the day it is, and the
 * weather, humidity and air quality from Open-Meteo (open-meteo.com, free, no account).
 *
 * The weather is fetched in the background and kept, so drawing a widget never waits on the
 * network: [collect] reads what was last fetched and, when that is over five minutes old,
 * starts a new fetch that redraws the widgets when it lands. The only thing sent is the
 * phone's approximate location, rounded to two decimals (about a kilometre).
 *
 * Where the sun is comes from the clock and that day's sunrise and sunset, so it moves every
 * minute even while the weather is stale. Until a first fetch has given real sun times, it
 * assumes sunrise at 7:00 and sunset at 17:00.
 */
object WeatherProvider : DataProvider {
    override val keys = mapOf(
        "sky.phase" to "Morning, Midday or Night",
        "sky.body" to "sun by day, moon by night",
        "sky.pos" to "How far the sun or moon is across its band, 0 to 1",
        "sky.tone" to "The tile's colour: two phases and how far between them (morning|midday|0.4)",
        "weather.state" to "ok, loading, or permission (no location access yet)",
        "weather.temp" to "Temperature now (18)",
        "weather.unit" to "C or F",
        "weather.sky" to "The weather in a word (Sunny)",
        "weather.code" to "The weather as the WMO numbers it (2)",
        "weather.humidity" to "Relative humidity (52%)",
        "weather.aqi" to "US air quality index (45)",
        "weather.aqi_label" to "Air quality in a word (Good)",
        "weather.high" to "Today's high (19°)",
        "weather.low" to "Today's low (8°)",
        "weather.morning" to "Temperature at 9am (11°)",
        "weather.midday" to "Temperature at 1pm (18°)",
        "weather.night" to "Temperature at 9pm (9°)",
        "hours.data" to "The next twelve hours: temperature and chance of rain",
    )

    private const val PREFS = "weather"
    private const val TAG = "WidgetLabWeather"
    private const val STALE_MS = 5 * 60_000L
    private const val RETRY_MS = 5 * 60_000L
    /** Older than this and the figures are left out rather than shown as if they were current. */
    private const val EXPIRED_MS = 6 * 3_600_000L
    /** Midday starts here; before it, from sunrise, is the morning. */
    private val MIDDAY: LocalTime = LocalTime.of(11, 0)
    /** How long the tile takes to pass from one part of the day's colour to the next. */
    private const val BLEND_MIN = 40.0

    private val busy = AtomicBoolean(false)
    @Volatile private var lastTry = 0L
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class Day(
        val date: String,
        val rise: String,
        val set: String,
        val high: Double,
        val low: Double,
        val morning: Double? = null,
        val midday: Double? = null,
        val night: Double? = null,
    )

    /** One hour ahead: when (2026-12-25T14:00), how warm, the chance of rain, and if it is snow. */
    @Serializable
    private data class Hour(val at: String, val temp: Double, val rain: Int, val snow: Boolean = false)

    @Serializable
    private data class Snapshot(
        val fetched: Long,
        val unit: String,
        val temp: Double,
        val code: Int,
        val humidity: Int,
        val aqi: Int? = null,
        val days: List<Day>,
        /**
         * The forecast place's offset from UTC. Sunrise and sunset come back in that place's
         * own time (timezone=auto), so the clock is read in it too; the phone's zone can lag
         * behind after a flight. Null in a reading saved before this was kept.
         */
        val offsetSec: Int? = null,
        /** Empty in a reading saved before the Hours widget. */
        val hours: List<Hour> = emptyList(),
    )

    fun hasPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    override fun collect(context: Context, out: MutableMap<String, String>) {
        val now = System.currentTimeMillis()
        val snap = load(context)
        // The same zone the sun times are in; see [Snapshot.offsetSec].
        val clock = snap?.offsetSec?.let { LocalDateTime.now(java.time.ZoneOffset.ofTotalSeconds(it)) }
            ?: LocalDateTime.now()
        val today = clock.toLocalDate()

        fun sun(date: LocalDate): Pair<LocalDateTime, LocalDateTime> {
            val d = snap?.days?.firstOrNull { it.date == date.toString() }
            val rise = d?.let { runCatching { LocalDateTime.parse(it.rise) }.getOrNull() }
            val set = d?.let { runCatching { LocalDateTime.parse(it.set) }.getOrNull() }
            return (rise ?: date.atTime(7, 0)) to (set ?: date.atTime(17, 0))
        }
        val (rise, set) = sun(today)
        fun min(a: LocalDateTime, b: LocalDateTime) =
            java.time.Duration.between(a, b).seconds / 60.0

        // Where the sun or moon is along its band, and which part of the day this is.
        val day = !clock.isBefore(rise) && clock.isBefore(set)
        val pos: Double
        if (day) {
            pos = min(rise, clock) / min(rise, set)
        } else {
            val start = if (clock.isBefore(rise)) sun(today.minusDays(1)).second else set
            val end = if (clock.isBefore(rise)) rise else sun(today.plusDays(1)).first
            pos = min(start, clock) / min(start, end)
        }
        val middayAt = today.atTime(MIDDAY)
        val phase = when {
            !day -> "night"
            clock.isBefore(middayAt) -> "morning"
            else -> "midday"
        }
        out["sky.phase"] = phase.replaceFirstChar { it.uppercase() }
        out["sky.body"] = if (day) "sun" else "moon"
        out["sky.pos"] = "%.4f".format(Locale.US, pos.coerceIn(0.0, 1.0))

        // The colour eases from one part of the day into the next over [BLEND_MIN] minutes
        // either side of the change, so the tile never jumps.
        fun ease(at: LocalDateTime, from: String, to: String): String? {
            val m = min(at, clock)
            if (m < -BLEND_MIN || m > BLEND_MIN) return null
            val t = ((m + BLEND_MIN) / (2 * BLEND_MIN)).coerceIn(0.0, 1.0)
            return "$from|$to|${"%.3f".format(Locale.US, t)}"
        }
        out["sky.tone"] = ease(rise, "night", "morning")
            ?: ease(middayAt, "morning", "midday")
            ?: ease(set, "midday", "night")
            ?: "$phase|$phase|0"

        val permitted = hasPermission(context)
        val fresh = snap != null && now - snap.fetched < EXPIRED_MS
        out["weather.state"] = when {
            fresh -> "ok"
            !permitted -> "permission"
            else -> "loading"
        }
        if (fresh) {
            val s = snap
            val d = s.days.firstOrNull { it.date == today.toString() }
            fun deg(v: Double?) = v?.let { "${it.roundToInt()}°" } ?: "--"
            out["weather.temp"] = s.temp.roundToInt().toString()
            out["weather.unit"] = s.unit
            out["weather.sky"] = describe(s.code, day)
            out["weather.code"] = s.code.toString()
            out["weather.humidity"] = "${s.humidity}%"
            out["weather.aqi"] = s.aqi?.toString() ?: "--"
            out["weather.aqi_label"] = s.aqi?.let { aqiLabel(it) } ?: tr("Air")
            out["weather.high"] = deg(d?.high)
            out["weather.low"] = deg(d?.low)
            out["weather.morning"] = deg(d?.morning)
            out["weather.midday"] = deg(d?.midday)
            out["weather.night"] = deg(d?.night)
        }

        out["hours.data"] = BoardJson.encodeToString(hours(context, snap.takeIf { fresh }, clock, permitted))

        if (permitted && (snap == null || now - snap.fetched > STALE_MS) && now - lastTry > RETRY_MS) {
            refresh(context.applicationContext)
        }
    }

    /**
     * The next twelve hours, and in words the thing worth knowing: when rain starts, or when it
     * stops. Rain counts from an even chance and is over once it falls under four in ten, so a
     * forecast hovering around half does not start and stop every hour.
     */
    private fun hours(ctx: Context, snap: Snapshot?, clock: LocalDateTime, permitted: Boolean): HoursData {
        if (snap == null && !permitted) return HoursData(ask = Ask(tr("Rain"), tr("Allow location in WidgetLab")))
        val from = clock.withMinute(0).withSecond(0).withNano(0)
        val start = snap?.hours?.indexOfFirst { it.at == from.toString() } ?: -1
        val next = if (start < 0) emptyList() else snap!!.hours.drop(start).take(12)
        if (snap == null || next.size < 12) return HoursData(ask = Ask(tr("Rain"), tr("Getting the forecast")))
        val h24 = android.text.format.DateFormat.is24HourFormat(ctx)
        fun at(i: Int) = hourLabel(h24, from.hour + i)
        val wet = next.map { it.rain }
        val falling = snap.code in 51..99
        val first = if (falling) 0 else wet.indexOfFirst { it >= RAIN_FROM }
        val snow = first >= 0 && next[first].snow
        val stop = if (first < 0) -1 else (first + 1 until 12).firstOrNull { wet[it] < RAIN_UNTIL } ?: -1
        val (a, b) = when {
            falling -> (if (snow) tr("Snowing") else tr("Raining")) to
                if (stop < 0) tr("Past {0}", at(11)) else tr("Stops at {0}", at(stop))
            first == 0 -> (if (snow) tr("Snow likely") else tr("Rain likely")) to if (stop < 0) tr("Past {0}", at(11)) else tr("Until {0}", at(stop))
            first > 0 -> (if (snow) tr("Snow from {0}", at(first)) else tr("Rain from {0}", at(first))) to if (stop < 0) tr("Past {0}", at(11)) else tr("Dry by {0}", at(stop))
            wet.max() >= RAIN_MAYBE -> tr("Rain possible") to tr("Around {0}", at(wet.indexOf(wet.max())))
            else -> tr("No rain") to tr("until {0}", at(12))
        }
        return HoursData(
            temps = listOf(snap.temp.roundToInt()) + next.drop(1).map { it.temp.roundToInt() },
            rain = wet, labels = listOf(tr("Now")) + (1 until 12).map { at(it) }, a = a, b = b,
        )
    }

    private const val RAIN_FROM = 50
    private const val RAIN_UNTIL = 40
    private const val RAIN_MAYBE = 30

    /** Fetches now if nothing has been fetched yet, for right after location access is given. */
    fun refreshIfEmpty(context: Context) {
        if (hasPermission(context) && load(context) == null) {
            lastTry = 0L
            refresh(context.applicationContext)
        }
    }

    private fun refresh(ctx: Context) {
        if (!busy.compareAndSet(false, true)) return
        lastTry = System.currentTimeMillis()
        thread(name = "weather", isDaemon = true) {
            try {
                val loc = location(ctx) ?: run { Log.w(TAG, "no location"); return@thread }
                val snap = fetch(loc.first, loc.second) ?: run { Log.w(TAG, "no forecast in the answer"); return@thread }
                Log.i(TAG, "weather fetched")
                ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString("snapshot", json.encodeToString(snap)).apply()
                DataRegistry.changed(ctx)
            } catch (t: Throwable) {
                // No network, no fix, a bad answer: keep what we had and try again later.
                Log.w(TAG, "weather fetch failed", t)
            } finally {
                busy.set(false)
            }
        }
    }

    /** The last snapshot decoded, with the text it came from: this is asked for every second. */
    @Volatile private var decoded: Pair<String, Snapshot?>? = null

    private fun load(ctx: Context): Snapshot? {
        val text = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("snapshot", null) ?: return null
        decoded?.let { if (it.first == text) return it.second }
        return runCatching { json.decodeFromString<Snapshot>(text) }.getOrNull().also { decoded = text to it }
    }

    /**
     * The phone's approximate position, rounded to two decimals. A recent last-known fix is
     * used as it is; otherwise a fresh one is asked for and waited on for up to 20 seconds, and
     * failing that the last position that worked is used again.
     */
    @SuppressLint("MissingPermission")
    private fun location(ctx: Context): Pair<Double, Double>? {
        if (!hasPermission(ctx)) return null
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        val known = lm.getProviders(true)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        // Written from the executor's thread and read here; the latch only orders the two when it
        // counts down, not when the wait times out, so the hand-over goes through an atomic.
        val fix = AtomicReference<Location?>(known?.takeIf { System.currentTimeMillis() - it.time < 3 * 3_600_000L })
        if (fix.get() == null) {
            val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .firstOrNull { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
            if (provider != null) {
                val latch = CountDownLatch(1)
                val exec = Executors.newSingleThreadExecutor()
                runCatching {
                    lm.getCurrentLocation(provider, null, exec) { fix.set(it); latch.countDown() }
                    latch.await(20, TimeUnit.SECONDS)
                }
                exec.shutdown()
            }
        }
        val got = fix.get() ?: known
        if (got != null) {
            val lat = (got.latitude * 100).roundToInt() / 100.0
            val lon = (got.longitude * 100).roundToInt() / 100.0
            prefs.edit().putString("lat", lat.toString()).putString("lon", lon.toString()).apply()
            return lat to lon
        }
        val lat = prefs.getString("lat", null)?.toDoubleOrNull() ?: return null
        val lon = prefs.getString("lon", null)?.toDoubleOrNull() ?: return null
        return lat to lon
    }

    private fun get(url: String): JsonObject {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("User-Agent", "WidgetLab")
            check(conn.responseCode == 200) { "HTTP ${conn.responseCode}" }
            return json.parseToJsonElement(conn.inputStream.bufferedReader().use { it.readText() }).jsonObject
        } finally {
            conn.disconnect()
        }
    }

    internal fun usesFahrenheit() = Locale.getDefault().country in setOf("US", "LR", "MM", "BS", "KY", "PW", "FM", "MH")

    private fun fetch(lat: Double, lon: Double): Snapshot? {
        val fahrenheit = usesFahrenheit()
        val unit = if (fahrenheit) "F" else "C"
        val at = "latitude=%.2f&longitude=%.2f".format(Locale.US, lat, lon)
        val f = get(
            "https://api.open-meteo.com/v1/forecast?$at" +
                "&current=temperature_2m,relative_humidity_2m,weather_code" +
                "&hourly=temperature_2m,precipitation_probability,weather_code&daily=temperature_2m_max,temperature_2m_min,sunrise,sunset" +
                "&timezone=auto&forecast_days=3&past_days=1" +
                "&temperature_unit=" + if (fahrenheit) "fahrenheit" else "celsius",
        )
        val aqi = runCatching {
            get("https://air-quality-api.open-meteo.com/v1/air-quality?$at&current=us_aqi&timezone=auto")
                .obj("current")?.num("us_aqi")?.roundToInt()
        }.getOrNull()

        val cur = f.obj("current") ?: return null
        val hourly = f.obj("hourly")
        val hTimes = hourly?.arr("time")?.map { it.jsonPrimitive.content } ?: emptyList()
        val hTemps = hourly?.arr("temperature_2m")?.map { it.jsonPrimitive.doubleOrNull } ?: emptyList()
        fun hour(date: String, h: Int): Double? {
            val i = hTimes.indexOf("%sT%02d:00".format(Locale.US, date, h))
            return if (i >= 0) hTemps.getOrNull(i) else null
        }
        val hRain = hourly?.arr("precipitation_probability")?.map { it.jsonPrimitive.doubleOrNull } ?: emptyList()
        val hCode = hourly?.arr("weather_code")?.map { it.jsonPrimitive.doubleOrNull } ?: emptyList()
        val hours = hTimes.mapIndexedNotNull { i, at ->
            val code = hCode.getOrNull(i)?.roundToInt() ?: 0
            Hour(at, hTemps.getOrNull(i) ?: return@mapIndexedNotNull null, hRain.getOrNull(i)?.roundToInt() ?: 0, code in 71..77 || code in 85..86)
        }
        val daily = f.obj("daily") ?: return null
        val dates = daily.arr("time")?.map { it.jsonPrimitive.content } ?: return null
        val days = dates.mapIndexedNotNull { i, date ->
            Day(
                date = date,
                rise = daily.arr("sunrise")?.getOrNull(i)?.jsonPrimitive?.content ?: return@mapIndexedNotNull null,
                set = daily.arr("sunset")?.getOrNull(i)?.jsonPrimitive?.content ?: return@mapIndexedNotNull null,
                high = daily.arr("temperature_2m_max")?.getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: return@mapIndexedNotNull null,
                low = daily.arr("temperature_2m_min")?.getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: return@mapIndexedNotNull null,
                morning = hour(date, 9),
                midday = hour(date, 13),
                night = hour(date, 21),
            )
        }
        return Snapshot(
            fetched = System.currentTimeMillis(),
            unit = unit,
            temp = cur.num("temperature_2m") ?: return null,
            code = cur.num("weather_code")?.roundToInt() ?: 0,
            humidity = cur.num("relative_humidity_2m")?.roundToInt() ?: 0,
            aqi = aqi,
            days = days,
            offsetSec = f.num("utc_offset_seconds")?.roundToInt(),
            hours = hours,
        )
    }

    private fun JsonObject.obj(k: String): JsonObject? = (this[k] as? JsonObject)
    private fun JsonObject.arr(k: String): JsonArray? = (this[k] as? JsonArray)
    private fun JsonObject.num(k: String): Double? =
        this[k]?.let { runCatching { it.jsonPrimitive.doubleOrNull }.getOrNull() }

    /** WMO weather codes, in one short word so it fits beside the temperature on a 2x2. */
    internal fun describe(code: Int, day: Boolean): String = when (code) {
        0 -> if (day) trAbout("sky", "Sunny") else trAbout("sky", "Clear")
        1 -> trAbout("sky", "Fair")
        2 -> trAbout("sky", "Cloudy")
        3 -> trAbout("sky", "Overcast")
        45, 48 -> trAbout("sky", "Fog")
        in 51..57 -> trAbout("sky", "Drizzle")
        in 61..67 -> trAbout("sky", "Rain")
        in 71..77, 85, 86 -> trAbout("sky", "Snow")
        in 80..82 -> trAbout("sky", "Showers")
        in 95..99 -> trAbout("sky", "Storm")
        else -> tr("Weather")
    }

    /** US AQI bands, named the way the board names them. */
    private fun aqiLabel(aqi: Int): String = when {
        aqi <= 50 -> trAbout("air", "Good")
        aqi <= 100 -> trAbout("air", "Fair")
        aqi <= 150 -> trAbout("air", "Poor")
        aqi <= 200 -> trAbout("air", "Unhealthy")
        aqi <= 300 -> trAbout("air", "Very poor")
        else -> trAbout("air", "Hazardous")
    }
}
