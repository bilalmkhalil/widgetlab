package com.widgetlab.app.engine.data

import kotlinx.serialization.Serializable

/** Earbuds or a watch connected to the phone, with the level it reports. */
@Serializable
data class BatteryDevice(
    /** [BUDS] or [WATCH]: what is drawn for it. */
    val kind: String,
    val level: Int,
    /** Minutes it has left at the rate it has been going; null until that has been watched long enough. */
    val leftMin: Int? = null,
) {
    companion object {
        const val BUDS = "buds"
        const val WATCH = "watch"
    }
}

/** A stretch of the day: how long, and how far the level went. [up] while on the charger. */
@Serializable
data class BatteryStretch(val min: Int, val change: Float, val up: Boolean = false)

/**
 * What the Battery widget's styles draw, as one value (`battery.board`, see [BoardJson]): the
 * phone, its last day, and whatever is connected to it that has a battery of its own.
 */
@Serializable
data class BatteryData(
    val level: Int,
    val charging: Boolean = false,
    val full: Boolean = false,
    /** Minutes until empty or, on the charger, until full. Null when there is nothing to say it by. */
    val leftMin: Int? = null,
    /** It hardly drains, so it will last for days: more than can honestly be put in hours. */
    val idle: Boolean = false,
    /** Screen-on minutes in the day. */
    val screenMin: Int = 0,
    val day: List<BatteryStretch> = emptyList(),
    /** The level every half hour, oldest first; the last one is now. Up to 24 hours of it. */
    val levels: List<Float> = emptyList(),
    /** When it last came off the charger (9am), or nothing if that was not in the day. */
    val chargedAt: String = "",
    /** Minutes since midnight, and the day of the week (1 is Monday). */
    val now: Int = 0,
    val weekday: Int = 1,
    val is24: Boolean = false,
    val devices: List<BatteryDevice> = emptyList(),
) {
    companion object {
        /**
         * A made-up day with both devices connected, for the pictures the styles are chosen by:
         * they have to show the difference between the styles, whatever is connected just then.
         */
        val SAMPLE: BatteryData by lazy {
            val day = listOf(
                90 to -7f, 60 to -10f, 90 to -10f, 60 to -5f, 60 to -10f, 60 to -8f, 60 to 40f, 60 to -7f, 60 to -3f,
                360 to -8f, 42 to -6f, 48 to -2f, 60 to -2f, 30 to 42f, 60 to -3f, 48 to -8f, 72 to -4f, 60 to -2f, 60 to -7f,
            )
            val marks = ArrayList<Pair<Float, Float>>().apply { add(0f to 92f) }
            for ((m, c) in day) marks += marks.last().first + m to marks.last().second + c
            BatteryData(
                level = 72, leftMin = 950, screenMin = 250,
                day = day.map { (m, c) -> BatteryStretch(m, c, c > 0) },
                levels = smoothed(marks), chargedAt = "9am", now = 14 * 60 + 5, weekday = 5,
                devices = listOf(BatteryDevice(BatteryDevice.BUDS, 45, 180), BatteryDevice(BatteryDevice.WATCH, 18, 540)),
            )
        }

        /** [SAMPLE] as the value a design reads. */
        val sampleValues: Map<String, String> by lazy { mapOf("battery.board" to BoardJson.encodeToString(serializer(), SAMPLE)) }

        /**
         * The level every half hour up to the last of [marks] (minute to level), rounded off a
         * little so a day of whole percents does not draw as stairs, and exact at its end.
         */
        internal fun smoothed(marks: List<Pair<Float, Float>>): List<Float> {
            if (marks.isEmpty()) return emptyList()
            val end = marks.last().first
            var i = 0
            fun at(t: Float): Float {
                if (t <= marks.first().first) return marks.first().second
                if (t >= end) return marks.last().second
                while (i > 0 && marks[i].first > t) i--
                while (i < marks.size - 2 && marks[i + 1].first < t) i++
                val (t0, a) = marks[i]
                val (t1, b) = marks[i + 1]
                return if (t1 <= t0) b else a + (b - a) * (t - t0) / (t1 - t0)
            }
            val n = ((end - marks.first().first) / 30f).toInt().coerceIn(0, 48)
            return (n downTo 0).map { k ->
                val t = end - k * 30f
                // Narrower towards now, so the line ends on the level itself.
                val s = (k / 2.4f).coerceAtMost(1f) * 25f
                if (s == 0f) return@map marks.last().second
                var sum = 0f
                var w = 0f
                for (q in -10..10) {
                    val d = q / 4f
                    val g = kotlin.math.exp(-d * d / 2f)
                    sum += g * at(t + d * s)
                    w += g
                }
                Math.round(sum / w * 10f) / 10f
            }
        }
    }
}
