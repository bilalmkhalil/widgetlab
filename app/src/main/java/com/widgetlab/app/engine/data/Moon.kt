package com.widgetlab.app.engine.data

import android.content.Context
import android.text.format.DateFormat
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.phrase
import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.trCount
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The moon's phases, worked out on the phone from the date alone (no internet, no location).
 * Phase times use Meeus, Astronomical Algorithms ch. 49 (true phases with the main periodic
 * terms): within a couple of minutes of published tables.
 */
object MoonCalc {
    const val SYNODIC = 29.530588861
    private const val DAY_MS = 86_400_000.0

    enum class Kind(val offset: Double) { NEW(0.0), FIRST(0.25), FULL(0.5), LAST(0.75) }

    class Event(val kind: Kind, val atMs: Long)

    /** Where the moon is in its cycle: 0 new, 0.25 first quarter, 0.5 full, 0.75 last quarter. */
    class State(val phase: Double, val ageDays: Double, val illumination: Double)

    private fun rad(deg: Double) = deg * PI / 180.0

    /** Time of the phase with lunation number [k] (integer + the kind's offset), in epoch ms. */
    fun phaseTime(k: Double, kind: Kind): Long {
        val t = k / 1236.85
        val t2 = t * t
        val t3 = t2 * t
        val t4 = t3 * t
        var jde = 2451550.09766 + 29.530588861 * k + 0.00015437 * t2 - 0.000000150 * t3 + 0.00000000073 * t4
        val e = 1 - 0.002516 * t - 0.0000074 * t2
        val m = rad(2.5534 + 29.10535670 * k - 0.0000014 * t2 - 0.00000011 * t3)
        val mp = rad(201.5643 + 385.81693528 * k + 0.0107582 * t2 + 0.00001238 * t3 - 0.000000058 * t4)
        val f = rad(160.7108 + 390.67050284 * k - 0.0016118 * t2 - 0.00000227 * t3 + 0.000000011 * t4)
        val om = rad(124.7746 - 1.56375588 * k + 0.0020672 * t2 + 0.00000215 * t3)
        jde += when (kind) {
            Kind.NEW -> -0.40720 * sin(mp) + 0.17241 * e * sin(m) + 0.01608 * sin(2 * mp) +
                0.01039 * sin(2 * f) + 0.00739 * e * sin(mp - m) - 0.00514 * e * sin(mp + m) +
                0.00208 * e * e * sin(2 * m) - 0.00111 * sin(mp - 2 * f) - 0.00057 * sin(mp + 2 * f) +
                0.00056 * e * sin(2 * mp + m) - 0.00042 * sin(3 * mp) + 0.00042 * e * sin(m + 2 * f) +
                0.00038 * e * sin(m - 2 * f) - 0.00024 * e * sin(2 * mp - m) - 0.00017 * sin(om)
            Kind.FULL -> -0.40614 * sin(mp) + 0.17302 * e * sin(m) + 0.01614 * sin(2 * mp) +
                0.01043 * sin(2 * f) + 0.00734 * e * sin(mp - m) - 0.00515 * e * sin(mp + m) +
                0.00209 * e * e * sin(2 * m) - 0.00111 * sin(mp - 2 * f) - 0.00057 * sin(mp + 2 * f) +
                0.00056 * e * sin(2 * mp + m) - 0.00042 * sin(3 * mp) + 0.00042 * e * sin(m + 2 * f) +
                0.00038 * e * sin(m - 2 * f) - 0.00024 * e * sin(2 * mp - m) - 0.00017 * sin(om)
            Kind.FIRST, Kind.LAST -> {
                val base = -0.62801 * sin(mp) + 0.17172 * e * sin(m) - 0.01183 * e * sin(mp + m) +
                    0.00862 * sin(2 * mp) + 0.00804 * sin(2 * f) + 0.00454 * e * sin(mp - m) +
                    0.00204 * e * e * sin(2 * m) - 0.00180 * sin(mp - 2 * f) - 0.00070 * sin(mp + 2 * f) -
                    0.00040 * sin(3 * mp) - 0.00034 * e * sin(2 * mp - m) + 0.00032 * e * sin(m + 2 * f) +
                    0.00032 * e * sin(m - 2 * f) - 0.00028 * e * e * sin(mp + 2 * m) +
                    0.00027 * e * sin(2 * mp + m) - 0.00017 * sin(om)
                val w = 0.00306 - 0.00038 * e * cos(m) + 0.00026 * cos(mp) - 0.00002 * cos(mp - m) +
                    0.00002 * cos(mp + m) + 0.00002 * cos(2 * f)
                base + if (kind == Kind.FIRST) w else -w
            }
        }
        // JDE is Terrestrial Time; the clock runs about 69 s behind it.
        return ((jde - 2440587.5) * DAY_MS).toLong() - 69_000L
    }

    /** All principal phases from about [fromMs] to [toMs], in order. */
    fun events(fromMs: Long, toMs: Long): List<Event> {
        val k0 = floor(lunation(fromMs)) - 1
        val out = ArrayList<Event>()
        var k = k0
        while (true) {
            for (kind in Kind.entries) {
                val at = phaseTime(k + kind.offset, kind)
                if (at in fromMs..toMs) out += Event(kind, at)
                if (at > toMs) return out
            }
            k += 1.0
        }
    }

    /** Approximate lunation number (k = 0 at the new moon of 6 Jan 2000). */
    private fun lunation(ms: Long) = ((ms / DAY_MS + 2440587.5) - 2451550.09766) / SYNODIC

    /**
     * The moon at [ms]. The phase is placed between the real phase times around it, so the
     * picture matches the calendar even though the moon moves unevenly.
     */
    fun state(ms: Long): State {
        val around = events(ms - 9 * DAY_MS.toLong(), ms + 9 * DAY_MS.toLong())
        val before = around.lastOrNull { it.atMs <= ms }
        val after = around.firstOrNull { it.atMs > ms }
        val phase = if (before != null && after != null) {
            val span = (after.atMs - before.atMs).toDouble()
            val end = if (after.kind == Kind.NEW) 1.0 else after.kind.offset
            before.kind.offset + (end - before.kind.offset) * (ms - before.atMs) / span
        } else {
            ((lunation(ms) % 1.0) + 1.0) % 1.0
        }
        val lastNew = events(ms - 31 * DAY_MS.toLong(), ms).lastOrNull { it.kind == Kind.NEW }
        val age = lastNew?.let { (ms - it.atMs) / DAY_MS } ?: (phase * SYNODIC)
        return State(phase % 1.0, age, (1 - cos(2 * PI * phase)) / 2)
    }

    fun name(phase: Double): String {
        val p = ((phase % 1.0) + 1.0) % 1.0
        // The four main phases are named only within about a day of the moment itself.
        val s = 1.0 / SYNODIC
        return when {
            p < s || p >= 1 - s -> phrase("New Moon")
            p < 0.25 - s -> phrase("Waxing Crescent")
            p < 0.25 + s -> phrase("First Quarter")
            p < 0.5 - s -> phrase("Waxing Gibbous")
            p < 0.5 + s -> phrase("Full Moon")
            p < 0.75 - s -> phrase("Waning Gibbous")
            p < 0.75 + s -> phrase("Last Quarter")
            else -> phrase("Waning Crescent")
        }
    }

    fun label(kind: Kind) = when (kind) {
        Kind.NEW -> phrase("New Moon")
        Kind.FIRST -> phrase("First Quarter")
        Kind.FULL -> phrase("Full Moon")
        Kind.LAST -> phrase("Last Quarter")
    }
}

object MoonProvider : DataProvider {
    override val keys = mapOf(
        "moon.phase" to "Phase in thousandths: 0 new, 250 first quarter, 500 full, 750 last quarter",
        "moon.phase_prev" to "Phase a week ago",
        "moon.phase_next" to "Phase a week from now",
        "moon.name" to "Phase name (Waning Crescent)",
        "moon.name_short" to "Short phase name (Crescent)",
        "moon.lit" to "Share lit (4%)",
        "moon.age" to "Days since new moon (27.6 days)",
        "moon.next" to "Next full or new moon (New Moon)",
        "moon.next_date" to "Its day and time (Wed 9 Dec at 15:41)",
        "moon.next_short" to "Its day (9 Dec)",
        "moon.other" to "The other of full or new moon",
        "moon.other_short" to "Its day",
        "moon.ev1_phase" to "Phase of the next full or new moon (500 or 0)",
        "moon.ev1_short" to "Its day",
        "moon.ev2_phase" to "Phase of the one after",
        "moon.ev2_short" to "Its day",
        "moon.clock" to "Time now",
    )

    override fun collect(context: Context, out: MutableMap<String, String>) {
        val now = System.currentTimeMillis()
        val s = MoonCalc.state(now)
        val week = (7.38 * 86_400_000).toLong()
        out["moon.phase"] = permille(s.phase)
        out["moon.phase_prev"] = permille(MoonCalc.state(now - week).phase)
        out["moon.phase_next"] = permille(MoonCalc.state(now + week).phase)
        val name = MoonCalc.name(s.phase)
        out["moon.name"] = tr(name)
        out["moon.name_short"] = when {
            "Crescent" in name -> tr("Crescent")
            "Gibbous" in name -> tr("Gibbous")
            else -> tr(name)
        }
        out["moon.lit"] = "${(s.illumination * 100).roundToInt()}%"
        out["moon.age"] = trCount(s.ageDays, "{0} days", "{0} days", String.format(Lang.locale, "%.1f", s.ageDays))

        val main = MoonCalc.events(now, now + 40L * 86_400_000)
            .filter { it.kind == MoonCalc.Kind.NEW || it.kind == MoonCalc.Kind.FULL }
        val zone = ZoneId.systemDefault()
        val loc = Lang.locale
        val day = DateTimeFormatter.ofPattern("EEE d MMM", loc)
        val short = DateTimeFormatter.ofPattern("d MMM", loc)
        val time = DateFormat.getTimeFormat(context)
        fun at(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone)
        main.getOrNull(0)?.let {
            out["moon.next"] = tr(MoonCalc.label(it.kind))
            out["moon.next_date"] = tr("{0} at {1}", day.format(at(it.atMs)), time.format(Date(it.atMs)))
            out["moon.next_short"] = short.format(at(it.atMs))
            out["moon.ev1_phase"] = if (it.kind == MoonCalc.Kind.FULL) "500" else "0"
            out["moon.ev1_short"] = short.format(at(it.atMs))
        }
        main.getOrNull(1)?.let {
            out["moon.other"] = tr(MoonCalc.label(it.kind))
            out["moon.other_short"] = short.format(at(it.atMs))
            out["moon.ev2_phase"] = if (it.kind == MoonCalc.Kind.FULL) "500" else "0"
            out["moon.ev2_short"] = short.format(at(it.atMs))
        }
        out["moon.clock"] = time.format(Date(now))
    }

    private fun permille(p: Double) = ((((p % 1.0) + 1.0) % 1.0) * 1000).roundToInt().coerceIn(0, 999).toString()
}
