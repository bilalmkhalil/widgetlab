package com.widgetlab.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.trCount
import com.widgetlab.app.engine.data.*
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.model.paintsOwnTile
import com.widgetlab.app.engine.render.WidgetRenderer
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Debug builds only: draws the boards from the sample readings of their designs, one sheet per
 * widget in files/sheets, at the boxes the Reno 15's launcher gives (its px over its density).
 * Rows: solid dark, solid light, live blur, then the widget's other moments.
 */
class BoardSheetReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        intent.getStringExtra("lang")?.let { Lang.choose(context, it) }
        val pending = goAsync()
        Thread {
            try {
                val dir = File(context.filesDir, "sheets").apply { mkdirs() }
                for ((id, states) in samples()) {
                    val rows = listOf("dark" to states[0], "light" to states[0], "blur" to states[0]) + states.drop(1).map { "dark" to it }
                    val sheet = Bitmap.createBitmap(1640, rows.size * 400 + 20, Bitmap.Config.ARGB_8888)
                    val c = Canvas(sheet).apply { drawColor(0xFF8A94A6.toInt()) }
                    rows.forEachIndexed { r, (mode, state) ->
                        var x = 20f
                        // 4x2, 2x2, then 4x1 over 2x1 and 3x2.
                        for ((w, h, at) in listOf(Triple(1050, 506, 0), Triple(478, 506, 0), Triple(1050, 192, 1), Triple(478, 192, 2), Triple(764, 506, 3), Triple(764, 192, 4))) {
                            val k = 0.5f
                            val bmp = draw(context, id, state, w / 3.5f, h / 3.5f, 3.5f * k, mode)
                            val y = 20f + r * 400
                            when (at) {
                                0 -> { c.drawBitmap(bmp, x, y, null); x += bmp.width + 20 }
                                1 -> c.drawBitmap(bmp, 20f, y + 268, null)
                                2 -> c.drawBitmap(bmp, 565f, y + 268, null)
                                3 -> c.drawBitmap(bmp, x, y, null)
                                4 -> c.drawBitmap(bmp, 824f, y + 268, null)
                            }
                        }
                    }
                    File(dir, "$id.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                File(dir, "done.txt").writeText("ok")
            } catch (t: Throwable) {
                File(context.filesDir, "sheets/done.txt").writeText(t.stackTraceToString())
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun draw(ctx: Context, id: String, value: Pair<String, String>, w: Float, h: Float, d: Float, mode: String): Bitmap {
        val design = Presets.all.first { it.id == id }
        val out = Bitmap.createBitmap((w * d).toInt(), (h * d).toInt(), Bitmap.Config.ARGB_8888)
        if (mode == "blur") Canvas(out).drawColor(0xFF6E5748.toInt())
        val bmp = WidgetRenderer.render(
            ctx, design, w, h, d, mapOf(value), tile = mode != "blur" && !paintsOwnTile(design), dark = mode != "light", blur = mode == "blur",
            tileColor = if (mode == "light") -1 else 0xFF000000.toInt(),
        )
        Canvas(out).drawBitmap(bmp, 0f, 0f, null)
        return out
    }

    companion object {
    internal fun samples(): Map<String, List<Pair<String, String>>> {
        fun <T> one(key: String, s: kotlinx.serialization.KSerializer<T>, v: T) = key to BoardJson.encodeToString(s, v)
        val labels = listOf(tr("Now"), "3pm", "4pm", "5pm", "6pm", "7pm", "8pm", "9pm", "10pm", "11pm", "12am", "1am")
        val h = HoursData.serializer()
        val cd = CountdownData.serializer()
        val nu = NextUpData.serializer()
        val us = UsageData.serializer()
        val sp = SpeedData.serializer()
        val st = StepsData.serializer()
        val tg = TogglesData.serializer()
        val date = java.time.LocalDate.of(2027, 1, 17).format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", Lang.locale))
        val trip = CountdownData("23", trCount(23, "day", "days"), tr("Family trip"), date, 23, rows = listOf(listOf(tr("Mum’s birthday"), trCount(41, "{0} day", "{0} days")), listOf(tr("Passport renewal"), trCount(96, "{0} day", "{0} days"))), under = trCount(23, "day left", "days left"))
        val ev = listOf(NextEvent(870, 915, "2:30", tr("Design review")), NextEvent(960, 990, "4:00", tr("Call")), NextEvent(1020, 1080, "5:00", tr("Dentist")), NextEvent(1140, 1200, "7:00", tr("Dinner")))
        val next = NextUpData(state = "next", big = tr("{0} min", 25), name = tr("Design review"), line = "2:30pm · " + tr("Room 4"), longLine = "2:30 – 3:15pm · " + tr("Room 4"), more = trCount(3, "{0} more today", "{0} more today"), now = 845, events = ev, thenWhen = tr("Tomorrow, {0}", "9:00am"), thenAt = "9:00am", thenName = tr("Team breakfast"), thenPlace = tr("Corner Café"))
        var sum = 0f
        val series = listOf(0f) + (0..24).map { sum += 0.15f + (it * 37 % 11) / 55f; sum }
        val use = UsageData(value = "6.2", a = tr("of {0}", "10 GB"), b = tr("{0} today", "412 MB"), ra = tr("Heading for {0}", "7.7 GB"), rb = trCount(7, "Resets in {0} day", "Resets in {0} days"), series = series.map { it * 6.2f / sum }, at = 24.6f, days = 31, limit = 10f, end = 7.7f)
        val wave = (0 until 60).map { (12 + 11 * Math.sin(it / 3.1) + 5 * Math.sin(it / 1.3)).toFloat().coerceAtLeast(0f) }
        val week = StepsData(value = "6,482", a = tr("{0} to go", "1,518"), b = tr("Goal {0}", "8,000"), days = listOf(7210, 9350, 5120, 8040, 6900, 8610, 6482), letters = (if (Lang.code == "pl") "SNPWŚCP" else "SSMTWTF").map { "$it" }, average = tr("{0} a day", "7,387"))
        val home = ZonedDateTime.of(2026, 12, 25, 14, 5, 0, 0, ZoneId.of("Europe/London"))
        fun cities(at: ZonedDateTime, four: Boolean) = ClockData(listOf("London", "Tokyo", "New York", "Dubai").map { WorldClockProvider.city(Cities.find(it)!!, at, false) }, four)
        fun switches(w: Int, b: Int, s: Int, t: Int, names: Boolean) = TogglesData(
            listOf(ToggleItem("wifi", "Wi-Fi", if (w == 1) tr("On") else tr("Off"), w), ToggleItem("bt", "Bluetooth", if (b == 1) tr("On") else tr("Off"), b), ToggleItem("sound", tr("Sound"), listOf(tr("Ring"), tr("Vibrate"), tr("Silent"))[s], s), ToggleItem("torch", tr("Flashlight"), if (t == 1) tr("On") else tr("Off"), t)),
            names = names, pair = if (names) listOf("sound", "torch") else listOf("wifi", "torch"),
        )
        return mapOf(
            "hours" to listOf(
                one("hours.data", h, HoursData(null, listOf(18, 18, 17, 16, 15, 15, 14, 13, 13, 12, 12, 11), listOf(5, 15, 55, 80, 90, 75, 45, 15, 5, 5, 0, 0), labels, tr("Rain from {0}", "4pm"), tr("Dry by {0}", "9pm"))),
                one("hours.data", h, HoursData(null, listOf(8, 8, 9, 10, 11, 12, 13, 13, 14, 15, 15, 16), List(12) { 0 }, labels, tr("No rain"), tr("until {0}", "2am"))),
                one("hours.data", h, HoursData(Ask(tr("Rain"), tr("Allow location in WidgetLab")))),
            ),
            "countdown" to listOf(
                one("countdown.data", cd, trip),
                one("countdown.data", cd, CountdownData(tr("Today"), "", tr("Family trip"), date, 0, today = true, rows = trip.rows.take(1))),
                one("countdown.data", cd, CountdownData("1,204", trCount(1204, "day", "days"), "A rather long name for a date", date, 1204, under = trCount(1204, "day left", "days left"))),
                one("countdown.data", cd, CountdownData("9", trCount(9, "hour", "hours"), tr("New Year"), date, 1, under = trCount(9, "hour left", "hours left"))),
            ),
            "next_up" to listOf(
                one("nextup.data", nu, next),
                one("nextup.data", nu, next.copy(state = "now", big = tr("{0} min", 27), now = 888, line = tr("Until {0}", "3:15pm") + " · " + tr("Room 4"), longLine = tr("Until {0}", "3:15pm") + " · " + tr("Room 4"))),
                one("nextup.data", nu, next.copy(state = "free", big = tr("Free"), events = emptyList())),
                one("nextup.data", nu, next.copy(big = tr("{0}h {1}m", 7, 25), name = "Dinner with a long title", events = ev.takeLast(1).map { it.copy(from = 1290, to = 1380, time = "9:30") }, more = tr("Last today"), line = "9:30pm", longLine = "9:30 – 11:00pm")),
                one("nextup.data", nu, NextUpData(ask = Ask(tr("Calendar"), tr("Allow access in WidgetLab")))),
            ),
            "data_usage" to listOf(
                one("usage.data", us, use),
                one("usage.data", us, use.copy(value = "9.4", b = tr("Slow down"), series = use.series.map { it * 9.4f / 6.2f }, end = 11.7f, ra = tr("Heading for {0}", "11.7 GB"))),
                one("usage.data", us, use.copy(value = "212", unit = "MB", a = tr("this month"), b = tr("{0} today", "38 MB"), series = listOf(0f, .1f, .174f, .212f), at = 2.5f, limit = 0f, end = 2.6f, ra = tr("Heading for {0}", "2.6 GB"), rb = trCount(29, "Resets in {0} day", "Resets in {0} days"))),
                one("usage.data", us, UsageData(ask = Ask(tr("Data usage"), tr("Allow usage access in WidgetLab")))),
            ),
            "net_speed" to listOf(
                one("speed.data", sp, SpeedData(true, "24.6", "3.1", downs = wave, ups = wave.reversed().map { it / 8 }, via = tr("{0} · last minute", "Wi-Fi"), total = "1.8 GB " + tr("since midnight"))),
                one("speed.data", sp, SpeedData(true, "62", "20", downUnit = "Kbps", upUnit = "Kbps", downs = List(60) { 0.05f + it % 3 * 0.02f }, ups = List(60) { 0.02f }, via = tr("{0} · last minute", tr("Mobile")), total = "212 MB " + tr("since {0}", "7:02am"))),
                one("speed.data", sp, SpeedData(true, "842", "96.4", downs = wave.take(12).map { it * 40 }, ups = wave.take(12), via = tr("{0} · last minute", "Wi-Fi"), total = "0 MB " + tr("since {0}", "7:02am"))),
                one("speed.data", sp, SpeedData(true, "0", "0", downUnit = "Kbps", upUnit = "Kbps", via = tr("{0} · last minute", "Wi-Fi"), total = "0 MB " + tr("since {0}", "7:02am"))),
                one("speed.data", sp, SpeedData(true, "8.4", "1.2", downs = listOf(0f, 3f, 8.4f), ups = listOf(0f, 0.6f, 1.2f), via = tr("{0} · last minute", "Wi-Fi"), total = "4 MB " + tr("since {0}", "7:02am"))),
                one("speed.data", sp, SpeedData(false, "0.0", "0.0", last = tr("Last online {0}", "1:52pm"))),
            ),
            "steps" to listOf(
                one("steps.data", st, week),
                one("steps.data", st, week.copy(value = "12,214", a = tr("Goal met"), b = tr("at {0}", "4:10pm"), days = week.days.dropLast(1) + 12214)),
                one("steps.data", st, week.copy(value = "160", a = tr("First day"), days = List(6) { 0 } + 160, average = "")),
            ),
            "world_clock" to listOf(
                one("clock.data", ClockData.serializer(), cities(home, false)),
                one("clock.data", ClockData.serializer(), cities(home.minusHours(5), true)),
            ),
            "toggles" to listOf(
                one("toggles.data", tg, switches(1, 1, 0, 0, false)),
                one("toggles.data", tg, switches(0, 0, 2, 1, true)),
                one("toggles.data", tg, switches(1, 0, 1, 0, false)),
            ),
        )
        }
    }
}
