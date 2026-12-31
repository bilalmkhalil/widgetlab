package com.widgetlab.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioManager
import android.util.Log
import com.widgetlab.app.engine.data.StepsProvider
import com.widgetlab.app.engine.data.TogglesProvider
import com.widgetlab.app.engine.data.UsageProvider
import java.time.LocalDate
import java.time.LocalDateTime

/** Debug builds only: checks the sums behind the boards that a simulator has no sensor or access for. */
class BoardCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        fun check(what: String, got: Any?, want: Any?) = Log.i("BoardCheck", "${if (got == want) "ok  " else "FAIL"} $what: $got" + if (got == want) "" else ", wanted $want")

        fun period(y: Int, m: Int, d: Int, reset: Int) = UsageProvider.period(LocalDate.of(y, m, d), reset).let { "${it.first}..${it.second}" }
        check("period from the 1st", period(2026, 12, 25, 1), "2026-12-01..2027-01-01")
        check("period on the reset day", period(2026, 12, 15, 15), "2026-12-15..2027-01-15")
        check("period before the reset day", period(2026, 12, 14, 15), "2026-11-15..2026-12-15")
        check("period, 31st in a short month", period(2027, 2, 28, 31), "2027-02-28..2027-03-31")
        check("period, before the 31st in March", period(2027, 3, 30, 31), "2027-02-28..2027-03-31")

        // Its own file, so a check never touches the steps really counted.
        val ctx = object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                super.getSharedPreferences(if (name == "steps") "steps_check" else name, mode)
        }
        val sp = ctx.getSharedPreferences("steps", Context.MODE_PRIVATE)
        sp.edit().clear().apply()
        val day = LocalDateTime.of(2026, 12, 24, 9, 0)
        StepsProvider.add(ctx, 50_000, day)
        check("first reading counts nothing", sp.getInt("d_2026-12-24", -1), 0)
        StepsProvider.add(ctx, 53_000, day.plusHours(2))
        check("then what is new", sp.getInt("d_2026-12-24", -1), 3_000)
        StepsProvider.add(ctx, 400, day.plusHours(4), sp.getInt("boot", 0) + 1)
        check("a restart starts from zero", sp.getInt("d_2026-12-24", -1), 3_400)
        StepsProvider.add(ctx, 8_600, day.plusHours(6), sp.getInt("boot", 0))
        check("the goal met is a day in a row", StepsProvider.read(ctx, day.plusHours(6)).streak, 1)
        StepsProvider.add(ctx, 9_000, day.plusDays(1), sp.getInt("boot", 0))
        check("a new day starts its own count", sp.getInt("d_2026-12-25", -1), 400)
        sp.edit().clear().apply()

        fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 12, day, hour, minute)
        fun read(day: Int, hour: Int, minute: Int = 0) = StepsProvider.read(ctx, at(day, hour, minute))
        val goal = com.widgetlab.app.engine.store.BoardOptions.stepGoal(ctx)
        // An app that already had days, from before it counted days in a row.
        sp.edit().putLong("total", 1_000).putInt("d_2026-12-18", goal).putInt("d_2026-12-20", goal).putInt("d_2026-12-21", goal + 5).apply()
        StepsProvider.add(ctx, 1_100, at(22, 9))
        check("days in a row from the days kept", read(22, 9).streak, 2)
        StepsProvider.add(ctx, 1_100L + goal, at(22, 10))
        check("one more with the goal met", read(22, 11).streak, 3)
        StepsProvider.add(ctx, 1_200L + goal, at(22, 12))
        check("and only once a day", read(22, 12).streak, 3)
        check("still there the next morning", read(23, 7).streak, 3)
        check("gone after a day without", read(24, 7).streak, 0)
        sp.edit().clear().apply()

        StepsProvider.add(ctx, 1_000, at(24, 9))
        StepsProvider.add(ctx, 2_000, at(24, 9, 10))
        check("ten minutes of walking", read(24, 9, 10).minutes, 10)
        check("all in this hour", read(24, 9, 15).hours, listOf(0, 0, 0, 0, 0, 0, 1_000))
        check("an hour later in the one before", read(24, 10, 15).hours.takeLast(2), listOf(1_000, 0))
        StepsProvider.add(ctx, 2_600, at(24, 11, 10))
        read(24, 11, 10).let {
            check("a walk handed over late takes as long as one does", it.minutes, 16)
            check("and is spread over the hours since", it.hours.sum(), 1_600)
            check("a little in each", it.hours.takeLast(2).all { n -> n in 240..360 }, true)
        }
        StepsProvider.add(ctx, 2_700, at(25, 0, 5))
        check("a new day has its own minutes", read(25, 0, 5).minutes, 1)
        check("the hours go on through midnight", read(25, 0, 5).hours.last() , 100)
        check("an old day is not in the week", read(25, 0, 5).days, listOf(-1, -1, -1, -1, -1, 1_600, 100))
        sp.edit().clear().apply()

        // A counter that goes back without the phone being switched off.
        fun today() = sp.getInt("d_2026-12-24", -1)
        StepsProvider.add(ctx, 127_400, at(24, 9))
        StepsProvider.add(ctx, 127_500, at(24, 9, 5))
        StepsProvider.add(ctx, 127_497, at(24, 9, 6))
        check("a few steps back add nothing", today(), 100)
        StepsProvider.add(ctx, 127_500, at(24, 9, 7))
        check("nor do they count twice", today(), 100)
        StepsProvider.add(ctx, 127_520, at(24, 9, 8))
        check("and it goes on from there", today(), 120)
        StepsProvider.add(ctx, 0, at(24, 9, 9))
        StepsProvider.add(ctx, 127_530, at(24, 9, 10))
        check("a zero for a moment is not a walk", today(), 120)
        StepsProvider.add(ctx, 127_630, at(24, 9, 12))
        check("and the next steps count", today(), 220)
        repeat(50) { StepsProvider.add(ctx, 127_630L - it % 2, at(24, 9, 13)) }
        check("fifty wrong readings, still the same", today(), 220)
        sp.edit().clear().apply()

        // What the versions before made of it, as found on a phone.
        val ten = java.time.LocalDateTime.of(2026, 12, 24, 9, 0).atZone(java.time.ZoneId.systemDefault()).toEpochSecond() / 600
        sp.edit().putLong("total", 127_927).putLong("at", ten * 600).putInt("d_2026-12-24", 4_072_013).putInt("m_2026-12-24", 911_630)
            .putInt("d_2026-12-23", 30_355_309).putInt("d_2026-12-22", 7_000).putInt("streak", 5).putString("streak_day", "2026-12-24")
            .putString("recent", "${ten - 3}:64,${ten - 2}:508660,${ten - 1}:112").apply()
        read(24, 9, 1).let {
            check("days of millions go, the others stay", it.days.takeLast(3), listOf(7_000, -1, 176))
            check("with their time and their run", listOf(it.minutes, it.streak), listOf(1, 0))
            check("and their hours", it.hours.sum(), 176)
        }
        StepsProvider.add(ctx, 128_027, at(24, 9, 10))
        check("then it counts on", today(), 276)
        sp.edit().clear().apply()

        val gb = 1_000_000_000L
        val device = mapOf("storage.free_value" to "154", "storage.free_unit" to "GB", "storage.total" to "512 GB")
        val disk = com.widgetlab.app.engine.data.StorageProvider.of(
            device, 500 * gb, 154 * gb,
            mapOf(com.widgetlab.app.engine.data.StorageKind.APPS to 100 * gb, com.widgetlab.app.engine.data.StorageKind.PHOTOS to 200 * gb), true,
        )
        check("the system is what is left", disk.parts.map { "${it.kind} ${it.gb}" }, listOf("PHOTOS 200.0", "APPS 100.0", "SYSTEM 58.0"))
        check("all of it is what is used", disk.parts.sumOf { it.gb.toDouble() }.toFloat(), disk.usedGb)

        with(com.widgetlab.app.engine.data.MemoryProvider) {
            val some = of(12.0, 2.93, 6.31, false)
            check("used and free make the whole", some.used + some.free, 12f)
            check("a percent of what is on the box", some.pct, 76)
            check("a phone short of memory is full whatever the percent", of(12.0, 3.0, 5.0, true).full, true)
            check("more than is in use is not believed", of(4.0, 1.5, 9.0, false).apps, null)
            check("what programs hold", held(listOf("MemTotal:       11873456 kB", "AnonPages:       6606029 kB"))?.let { Math.round(it * 10).toInt() }, 63)
            check("a table that is kept from us", held(emptyList()), null)
            val out = HashMap<String, String>().also { collect(ctx, it) }
            Log.i("BoardCheck", "memory here: ${out[KEY]}")
        }

        with(com.widgetlab.app.engine.data.MonthProvider) {
            fun at(m: Int, d: Int, h: Int = 0) = java.time.LocalDateTime.of(2026, m, d, h, 0)
            fun on(id: Long, name: String, a: java.time.LocalDateTime, b: java.time.LocalDateTime, whole: Boolean = false) = com.widgetlab.app.engine.data.MonthProvider.Event(id, name, a, b, whole, id.toInt())
            val all = listOf(
                on(1, "before", at(10, 31, 9), at(10, 31, 10)), on(2, "into", at(10, 30), at(11, 3), true), on(3, "over", at(11, 19, 9), at(11, 19, 10)),
                on(4, "daily", at(11, 19, 8), at(11, 19, 9)), on(4, "daily", at(11, 20, 18), at(11, 20, 19)), on(4, "daily", at(11, 21, 18), at(11, 21, 19)),
                on(5, "whole", at(11, 20), at(11, 21), true), on(6, "whole", at(11, 20), at(11, 21), true), on(7, "next month", at(12, 1), at(12, 2), true),
            )
            val m = of(at(11, 20, 12), all, java.time.DayOfWeek.SUNDAY) { "${it.hour}:00" }
            check("coming first, each once, then what is over", m.events.map { it.name to it.past }, listOf("whole" to false, "daily" to false, "over" to true, "into" to true))
            check("the days with something on", m.marks.keys.toList(), listOf(1, 2, 19, 20, 21))
            check("November 2026 begins on a Sunday", listOf(m.lead, m.days, m.today), listOf(0, 30, 20))
            check("this week", m.week, (15..21).toList())
            check("a week over the month's end", of(at(11, 30, 12), all, java.time.DayOfWeek.MONDAY) { "" }.week, listOf(30, 1, 2, 3, 4, 5, 6))
            // Calendar 9 has a shift on every day of the month, all day; 1 and 2 have the rest.
            fun kept(id: Long, name: String, a: java.time.LocalDateTime, b: java.time.LocalDateTime, calendar: Long, color: Int, whole: Boolean = false) =
                com.widgetlab.app.engine.data.MonthProvider.Event(id, name, a, b, whole, color, calendar)
            val shifts = (1..30).map { kept(100L + it, "shift", at(11, it), at(11, it).plusDays(1), 9, 90, true) }
            val rest = listOf(
                kept(1, "dentist", at(11, 21, 9), at(11, 21, 10), 1, 10), kept(2, "review", at(11, 23, 9), at(11, 23, 10), 2, 20),
                // Kept in two calendars, the one that is off read first.
                kept(3, "meeting", at(11, 25, 9), at(11, 25, 10), 9, 90), kept(4, "meeting", at(11, 25, 9), at(11, 25, 10), 2, 20),
            )
            fun shown(events: List<com.widgetlab.app.engine.data.MonthProvider.Event>, off: Set<Long>) = of(at(11, 20, 12), events, java.time.DayOfWeek.SUNDAY, off) { "" }
            val before = shown(shifts + rest, emptySet())
            check("with all on, the shifts fill the list", before.events.map { it.name }, listOf("shift", "shift", "dentist", "shift"))
            check("and have every dot, as before", before.marks.values.toSet() to before.unlisted, setOf(90) to false)
            val after = shown(shifts + rest, setOf(9L))
            check("shifts off: the others take their place, in both calendars or one", after.events.map { it.name }, listOf("dentist", "review", "meeting"))
            check("a day's dot goes to what is listed", listOf(21, 23, 25).map { after.marks[it] }, listOf(10, 20, 20))
            check("and to the shift where there is nothing else", after.marks.filterKeys { it !in listOf(21, 23, 25) }.values.toSet() to after.marks.size, setOf(90) to 30)
            val only = shown(shifts, setOf(9L))
            check("only shifts, and they are off", Triple(only.events.size, only.marks.size, only.unlisted), Triple(0, 30, true))
            check("nothing at all is still nothing", shown(emptyList(), setOf(9L)).unlisted, false)
            check("a calendar never seen is on", shown(shifts + kept(5, "new", at(11, 22, 9), at(11, 22, 10), 77, 70), setOf(9L)).events.map { it.name }, listOf("new"))
            check("calendars over the bridge", listOf(com.widgetlab.app.engine.data.PhoneCalendar(3, "Zmiany", "a|b", -5), com.widgetlab.app.engine.data.PhoneCalendar(4, "Zmiany")).let { heard(said(it)) == it }, true)
            val had = com.widgetlab.app.engine.store.BoardOptions.calendarsOff(ctx)
            com.widgetlab.app.engine.store.BoardOptions.setCalendarListed(ctx, 1234567, false)
            check("the choice is kept", com.widgetlab.app.engine.store.BoardOptions.calendarsOff(ctx), had + 1234567L)
            com.widgetlab.app.engine.store.BoardOptions.setCalendarListed(ctx, 1234567, true)
            check("and taken back", com.widgetlab.app.engine.store.BoardOptions.calendarsOff(ctx), had)
            val out = HashMap<String, String>().also { collect(ctx, it) }
            Log.i("BoardCheck", "month here: ${out[KEY]}")
        }

        val line = mutableListOf(5f, 6f)
        com.widgetlab.app.engine.data.SpeedProvider.add(line, 7f, 1_040L)
        check("a second is one reading", line.toList(), listOf(5f, 6f, 7f))
        com.widgetlab.app.engine.data.SpeedProvider.add(line, 1f, 8_000L)
        check("a pause keeps the line and fills it", line.toList(), listOf(5f, 6f, 7f) + List(8) { 1f })
        com.widgetlab.app.engine.data.SpeedProvider.add(line, 2f, 3_600_000L)
        check("a long pause is a full flat minute", line.toList(), List(60) { 2f })

        // What moves by the second is read by itself: that has to be all those widgets show.
        val everything = com.widgetlab.app.engine.data.DataRegistry.collect(context)
        for (design in com.widgetlab.app.engine.model.Presets.all.filter { it.id != com.widgetlab.app.engine.model.Presets.MUSIC_ID && com.widgetlab.app.engine.model.showsLiveData(it) }) {
            val keys = com.widgetlab.app.widget.WidgetUpdater.allKeysOf(design).toSet()
            var t = android.os.SystemClock.elapsedRealtimeNanos()
            com.widgetlab.app.engine.data.DataRegistry.collect(context)
            val all = android.os.SystemClock.elapsedRealtimeNanos() - t
            t = android.os.SystemClock.elapsedRealtimeNanos()
            val few = com.widgetlab.app.engine.data.DataRegistry.collect(context, keys)
            val some = android.os.SystemClock.elapsedRealtimeNanos() - t
            check("${design.id} has all it shows", few != null && (keys.filter { it in everything } - few.keys).isEmpty(), true)
            val same = listOf(160f to 160f, 330f to 160f, 330f to 76f, 160f to 76f).all { (w, h) ->
                fun draw(v: Map<String, String>) = com.widgetlab.app.engine.render.WidgetRenderer.render(context, design, w, h, 2f, v)
                draw(everything).sameAs(draw(everything.filterKeys { few != null && it in few }))
            }
            check("${design.id} looks the same with only that", same, true)
            Log.i("BoardCheck", "${design.id}: everything ${all / 100_000 / 10f} ms, only that ${some / 100_000 / 10f} ms")
        }
        repeat(3) {
            Log.i("BoardCheck", "each: " + com.widgetlab.app.engine.data.DataRegistry.providers.map { p ->
                val t = android.os.SystemClock.elapsedRealtimeNanos()
                runCatching { p.collect(context, HashMap(everything)) }
                p.javaClass.simpleName.removeSuffix("Provider") to (android.os.SystemClock.elapsedRealtimeNanos() - t) / 100_000 / 10f
            }.sortedByDescending { it.second }.take(7).joinToString { "${it.first} ${it.second}" })
        }
        check("the core count alone doesn't make a widget move", com.widgetlab.app.engine.model.showsLiveData(com.widgetlab.app.engine.model.Presets.find(com.widgetlab.app.engine.model.Presets.PHONE_ID)!!), false)

        val am = context.getSystemService(AudioManager::class.java)
        for (i in 1..3) {
            val before = am.ringerMode
            val r = runCatching { TogglesProvider.nextSound(context) }
            Log.i("BoardCheck", "sound $before -> ${am.ringerMode} ${r.exceptionOrNull() ?: ""}")
        }
    }
}
