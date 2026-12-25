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
        StepsProvider.add(ctx, 400, day.plusHours(4))
        check("a restart starts from zero", sp.getInt("d_2026-12-24", -1), 3_400)
        StepsProvider.add(ctx, 8_600, day.plusHours(6))
        check("the goal is noted once met", sp.getString("met", null)?.substringBefore(' '), "2026-12-24")
        StepsProvider.add(ctx, 9_000, day.plusDays(1))
        check("a new day starts its own count", sp.getInt("d_2026-12-25", -1), 400)
        sp.edit().clear().apply()

        val line = mutableListOf(5f, 6f)
        com.widgetlab.app.engine.data.SpeedProvider.add(line, 7f, 1_040L)
        check("a second is one reading", line.toList(), listOf(5f, 6f, 7f))
        com.widgetlab.app.engine.data.SpeedProvider.add(line, 1f, 8_000L)
        check("a pause keeps the line and fills it", line.toList(), listOf(5f, 6f, 7f) + List(8) { 1f })
        com.widgetlab.app.engine.data.SpeedProvider.add(line, 2f, 3_600_000L)
        check("a long pause is a full flat minute", line.toList(), List(60) { 2f })

        val am = context.getSystemService(AudioManager::class.java)
        for (i in 1..3) {
            val before = am.ringerMode
            val r = runCatching { TogglesProvider.nextSound(context) }
            Log.i("BoardCheck", "sound $before -> ${am.ringerMode} ${r.exceptionOrNull() ?: ""}")
        }
    }
}
