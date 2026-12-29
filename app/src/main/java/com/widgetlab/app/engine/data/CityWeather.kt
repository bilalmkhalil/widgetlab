package com.widgetlab.app.engine.data

import android.content.Context
import android.util.Log
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/**
 * The weather in the two cities of the Weather clock, from Open-Meteo as in [WeatherProvider].
 * Only the cities' own places are sent, and only while somebody looks: [wanted] says whether such
 * a widget is on the Home screen, and the app asks for it while it shows one.
 */
object CityWeather {
    /** How many of the chosen cities have their weather shown. */
    const val CITIES = 2

    @Serializable
    private data class Reading(val at: Long, val temp: Double, val code: Int)

    @Serializable
    private data class Readings(val fahrenheit: Boolean = false, val cities: Map<String, Reading> = emptyMap())

    private const val TAG = "WidgetLabWeather"
    private const val STALE_MS = 30 * 60_000L
    private const val RETRY_MS = 5 * 60_000L
    /** Older than this it is left out rather than shown as if it were current. */
    private const val EXPIRED_MS = 6 * 3_600_000L
    /** How long the app counts as looking after it last asked, which it does every second. */
    private const val LOOKING_MS = 5_000L

    private val busy = AtomicBoolean(false)
    @Volatile private var lastTry = 0L
    @Volatile private var lastFor = ""
    @Volatile private var lookedAt = 0L
    private val json = Json { ignoreUnknownKeys = true }

    /** Set by the helper: whether a widget that shows it is on the Home screen. */
    @Volatile var wanted: (Context) -> Boolean = { false }

    /** WidgetLab has the page of such a widget open. Not for any other screen: the cities would be sent for nothing. */
    fun looking() { lookedAt = System.currentTimeMillis() }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("city_weather", Context.MODE_PRIVATE)

    private fun load(ctx: Context): Readings =
        prefs(ctx).getString("readings", null)?.let { runCatching { json.decodeFromString(Readings.serializer(), it) }.getOrNull() } ?: Readings()

    /** What is known about [cities] by name; asks for more in the background when it is getting old. */
    internal fun of(ctx: Context, cities: List<City>): Map<String, SkyNow> {
        // A zone that is not in the list has no place of its own.
        val real = cities.filter { it.lat != 0.0 || it.lon != 0.0 }
        if (real.isEmpty()) return emptyMap()
        val now = System.currentTimeMillis()
        val had = load(ctx).takeIf { it.fahrenheit == fahrenheit() }?.cities.orEmpty()
        if (real.any { c -> had[c.name].let { it == null || now - it.at > STALE_MS } }) refresh(ctx, real, now)
        return had.filterValues { now - it.at < EXPIRED_MS }.mapValues { (_, r) -> SkyNow(r.temp.roundToInt(), r.code, "") }
    }

    private fun refresh(ctx: Context, cities: List<City>, now: Long) {
        val names = cities.joinToString("|") { it.name }
        // A city that was only just chosen need not wait out the last try.
        if (now - lastTry < RETRY_MS && names == lastFor) return
        if (now - lookedAt > LOOKING_MS && !wanted(ctx)) return
        if (!busy.compareAndSet(false, true)) return
        lastTry = now
        lastFor = names
        thread(name = "city-weather", isDaemon = true) {
            try {
                val f = fahrenheit()
                val got = fetch(cities, f)
                if (got.isNotEmpty()) {
                    val before = load(ctx).takeIf { it.fahrenheit == f }?.cities.orEmpty()
                    prefs(ctx).edit().putString("readings", json.encodeToString(Readings.serializer(), Readings(f, before + got))).apply()
                    DataRegistry.changed(ctx)
                }
            } catch (t: Throwable) {
                // No network or a bad answer: keep what there was and try again later.
                Log.w(TAG, "city weather fetch failed", t)
            } finally {
                busy.set(false)
            }
        }
    }

    private fun fahrenheit() = WeatherProvider.usesFahrenheit()

    private fun fetch(cities: List<City>, fahrenheit: Boolean): Map<String, Reading> {
        fun list(of: (City) -> Double) = cities.joinToString(",") { "%.1f".format(Locale.US, of(it)) }
        val conn = URL(
            "https://api.open-meteo.com/v1/forecast?latitude=${list(City::lat)}&longitude=${list(City::lon)}" +
                "&current=temperature_2m,weather_code&temperature_unit=" + if (fahrenheit) "fahrenheit" else "celsius",
        ).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("User-Agent", "WidgetLab")
            check(conn.responseCode == 200) { "HTTP ${conn.responseCode}" }
            // One place comes back by itself, several as a list in the order they were asked for.
            val all = when (val e = json.parseToJsonElement(conn.inputStream.bufferedReader().use { it.readText() })) {
                is JsonArray -> e.map { it.jsonObject }
                else -> listOf(e.jsonObject)
            }
            val at = System.currentTimeMillis()
            return cities.zip(all).mapNotNull { (c, o) ->
                val cur = o["current"] as? JsonObject ?: return@mapNotNull null
                fun num(k: String) = cur[k]?.jsonPrimitive?.doubleOrNull
                c.name to Reading(at, num("temperature_2m") ?: return@mapNotNull null, num("weather_code")?.roundToInt() ?: 0)
            }.toMap()
        } finally {
            conn.disconnect()
        }
    }
}
