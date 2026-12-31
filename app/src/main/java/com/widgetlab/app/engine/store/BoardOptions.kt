package com.widgetlab.app.engine.store

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** A date being counted down to. [date] is ISO, 2027-01-17. */
@Serializable
data class CountdownDate(val name: String, val date: String)

/**
 * What the widgets that need something from the user are set to: the dates to count down to, the
 * cities on the world clock, the data limit, the step goal and the toggles. One set for the
 * app, not one per placed widget. Chosen on each widget's own page.
 */
object BoardOptions {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("boards", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val dates = ListSerializer(CountdownDate.serializer())

    fun countdowns(ctx: Context): List<CountdownDate> =
        prefs(ctx).getString("countdowns", null)
            ?.let { runCatching { json.decodeFromString(dates, it) }.getOrNull() } ?: emptyList()

    fun setCountdowns(ctx: Context, list: List<CountdownDate>) =
        prefs(ctx).edit().putString("countdowns", json.encodeToString(dates, list)).apply()

    /** City names from the built-in list, or "home" for wherever the phone's clock is set. */
    fun cities(ctx: Context): List<String> =
        prefs(ctx).getString("cities", null)?.split('|')?.filter { it.isNotBlank() } ?: DEFAULT_CITIES

    fun setCities(ctx: Context, list: List<String>) =
        prefs(ctx).edit().putString("cities", list.joinToString("|")).apply()

    /** All four cities on the 2x2, rather than two with their skies. */
    fun clockFour(ctx: Context) = prefs(ctx).getBoolean("clock_four", false)
    fun setClockFour(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("clock_four", on).apply()

    /** The month's mobile data in GB; 0 for no limit. */
    fun dataLimitGb(ctx: Context) = prefs(ctx).getInt("data_limit", 0)
    fun setDataLimitGb(ctx: Context, gb: Int) = prefs(ctx).edit().putInt("data_limit", gb.coerceIn(0, 999)).apply()

    /** The day of the month the data starts again from nothing. */
    fun dataResetDay(ctx: Context) = prefs(ctx).getInt("data_reset", 1)
    fun setDataResetDay(ctx: Context, day: Int) = prefs(ctx).edit().putInt("data_reset", day.coerceIn(1, 31)).apply()

    fun stepGoal(ctx: Context) = prefs(ctx).getInt("step_goal", 8_000)
    fun setStepGoal(ctx: Context, goal: Int) = prefs(ctx).edit().putInt("step_goal", goal.coerceIn(1_000, 50_000)).apply()

    /** Names under the buttons of the 2x2. */
    fun toggleNames(ctx: Context) = prefs(ctx).getBoolean("toggle_names", false)
    fun setToggleNames(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("toggle_names", on).apply()

    /** A colour for each button, as in the control center, and not the phone's accent for all. */
    fun toggleColorful(ctx: Context) = prefs(ctx).getBoolean("toggle_colorful", false)
    fun setToggleColorful(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("toggle_colorful", on).apply()

    /** The two buttons a 2x1 has room for. */
    fun togglePair(ctx: Context): List<String> =
        prefs(ctx).getString("toggle_pair", null)?.split('|')?.takeIf { it.size == 2 } ?: listOf("wifi", "torch")
    fun setTogglePair(ctx: Context, pair: List<String>) =
        prefs(ctx).edit().putString("toggle_pair", pair.joinToString("|")).apply()

    /**
     * The phone's calendars whose events Month does not list, by their ids. Those that are off are
     * kept and not those that are on, so a calendar added later is on.
     */
    fun calendarsOff(ctx: Context): Set<Long> =
        prefs(ctx).getString("calendars_off", null)?.split('|')?.mapNotNull { it.toLongOrNull() }?.toSet().orEmpty()
    fun setCalendarListed(ctx: Context, id: Long, on: Boolean) {
        val off = if (on) calendarsOff(ctx) - id else calendarsOff(ctx) + id
        prefs(ctx).edit().putString("calendars_off", off.joinToString("|")).apply()
    }

    /** The colour picked for the phone in the Phone widget: "model|the picture's address", or empty. */
    fun phoneColour(ctx: Context): String = prefs(ctx).getString("phone_colour", null).orEmpty()
    fun setPhoneColour(ctx: Context, model: String, url: String) = prefs(ctx).edit().putString("phone_colour", "$model|$url").apply()

    private val DEFAULT_CITIES = listOf("home", "New York", "London", "Tokyo")
}
