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
        val design = Presets.find(id)!!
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
        val tg = TogglesData.serializer()
        val date = java.time.LocalDate.of(2027, 1, 17).format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", Lang.locale))
        val trip = CountdownData("23", trCount(23, "day", "days"), tr("Family trip"), date, 23, rows = listOf(listOf(tr("Mum’s birthday"), trCount(41, "{0} day", "{0} days")), listOf(tr("Passport renewal"), trCount(96, "{0} day", "{0} days"))), under = trCount(23, "day left", "days left"))
        val ev = listOf(NextEvent(870, 915, "2:30", tr("Design review")), NextEvent(960, 990, "4:00", tr("Call")), NextEvent(1020, 1080, "5:00", tr("Dentist")), NextEvent(1140, 1200, "7:00", tr("Dinner")))
        val next = NextUpData(state = "next", big = tr("{0} min", 25), name = tr("Design review"), line = "2:30pm · " + tr("Room 4"), longLine = "2:30 – 3:15pm · " + tr("Room 4"), more = trCount(3, "{0} more today", "{0} more today"), now = 845, events = ev, thenWhen = tr("Tomorrow, {0}", "9:00am"), thenAt = "9:00am", thenName = tr("Team breakfast"), thenPlace = tr("Corner Café"))
        var sum = 0f
        val series = listOf(0f) + (0..24).map { sum += 0.15f + (it * 37 % 11) / 55f; sum }
        val use = UsageData(value = "6.2", a = tr("of {0}", "10 GB"), b = tr("{0} today", "412 MB"), ra = tr("Heading for {0}", "7.7 GB"), rb = trCount(7, "Resets in {0} day", "Resets in {0} days"), series = series.map { it * 6.2f / sum }, at = 24.6f, days = 31, limit = 10f, end = 7.7f)
        val wave = (0 until 60).map { (12 + 11 * Math.sin(it / 3.1) + 5 * Math.sin(it / 1.3)).toFloat().coerceAtLeast(0f) }
        val home = ZonedDateTime.of(2026, 12, 25, 14, 5, 0, 0, ZoneId.of("Europe/London"))
        fun cities(at: ZonedDateTime, four: Boolean) = ClockData(listOf("London", "Tokyo", "New York", "Dubai").map { WorldClockProvider.city(Cities.find(it)!!, at, false) }, four)
        fun switches(w: Int, b: Int, s: Int, t: Int, names: Boolean) = TogglesData(
            listOf(ToggleItem("wifi", "Wi-Fi", if (w == 1) tr("On") else tr("Off"), w), ToggleItem("bt", "Bluetooth", if (b == 1) tr("On") else tr("Off"), b), ToggleItem("sound", tr("Sound"), listOf(tr("Ring"), tr("Vibrate"), tr("Silent"))[s], s), ToggleItem("torch", tr("Flashlight"), if (t == 1) tr("On") else tr("Off"), t)),
            names = names, pair = if (names) listOf("sound", "torch") else listOf("wifi", "torch"),
        )
        val week = StepsData.SAMPLE
        val walked = listOf(
            week,
            // The goal met, and the best day of the week.
            week.copy(steps = 12_214, streak = 1, minutes = 124, hours = listOf(0, 0, 4_310, 2_200, 90, 0, 0), days = week.days.dropLast(1) + 12_214),
            // The first day, hardly begun.
            week.copy(steps = 160, streak = 0, minutes = 2, hours = List(6) { 0 } + 160, days = List(6) { -1 } + 160),
            week.copy(steps = 0, streak = 0, minutes = 0, hours = List(7) { 0 }, days = List(7) { 0 }),
            week.copy(steps = 48_920, goal = 50_000, streak = 1_204, minutes = 511, hours = listOf(3_000, 0, 9_000, 9_100, 8_000, 0, 7_420), days = listOf(-1, -1, 38_000, 210, 0, 4_100, 48_920)),
            StepsData(ask = Ask(tr("Steps"), tr("Allow access in WidgetLab"))),
        ).map { StepsData.values(it).entries.first().toPair() }
        val disk = StorageData.SAMPLE
        fun parts(vararg gb: Float) = listOf(StorageKind.APPS, StorageKind.SYSTEM, StorageKind.PHOTOS, StorageKind.VIDEOS, StorageKind.FILES, StorageKind.MUSIC).zip(gb.toList()).map { (k, n) -> StoragePart(k, n) }
        val filled = listOf(
            disk,
            // No Usage access yet, and with it but not read yet.
            disk.copy(parts = emptyList(), ask = true),
            disk.copy(parts = emptyList()),
            // Nearly full, one kind far ahead of the rest.
            StorageData("840", "MB", "128 GB", 128, 127.2f, parts(96f, 21f, 6.4f, 2.1f, 1.7f, 0f)),
            // A new phone of 1 TB.
            StorageData("951", "GB", "1 TB", 1000, 49f, parts(12.4f, 33.6f, 1.6f, 0.9f, 0.5f, 0f)),
        ).map { StorageData.values(it).entries.first().toPair() }
        val memory = listOf(
            MemoryData.SAMPLE,
            // The kernel's table not to be read: only used and free.
            MemoryProvider.of(12.0, 5.2, null, false),
            MemoryProvider.of(12.0, 0.7, 8.4, false),
            MemoryProvider.of(16.0, 10.4, 3.1, false),
            MemoryProvider.of(8.0, 3.4, 2.7, false),
            MemoryProvider.of(4.0, 1.3, 1.6, false),
            MemoryProvider.of(24.0, 12.6, 6.4, false),
            MemoryProvider.of(1.5, 0.4, 0.6, false),
        ).map { MemoryData.values(it).entries.first().toPair() }
        val page = MonthData.SAMPLE
        fun month(y: Int, m: Int, d: Int, start: java.time.DayOfWeek, events: List<MonthProvider.Event> = emptyList()) =
            MonthProvider.of(java.time.LocalDate.of(y, m, d).atTime(12, 0), events, start) { "%02d:%02d".format(it.hour, it.minute) }
        val busy = (1..31).map { n -> MonthProvider.Event(n % 6L, listOf("A long birthday name", "A rather long name for a meeting", "Gym", "Call", "Standup", "Übung")[n % 6], java.time.LocalDate.of(2026, 8, n).atTime(8 + n % 9, 0), java.time.LocalDate.of(2026, 8, n).atTime(9 + n % 9, 0), n % 6 == 0, listOf(0xFFF6BF26, 0xFFD50000, 0xFF0B8043, 0xFF3F51B5, 0xFF616161, 0xFF8E24AA)[n % 6].toInt()) }
        val months = listOf(
            page,
            // No access yet, and a month with nothing in it, four weeks long.
            page.copy(marks = emptyMap(), events = emptyList(), allowed = false),
            month(2027, 2, 9, java.time.DayOfWeek.MONDAY),
            // Every event there is, in a calendar that is switched off: only their dots are left.
            page.copy(marks = (1..30).associateWith { 0xFFF4511E.toInt() }, events = emptyList(), unlisted = true),
            // Six weeks, all of it busy, on its last days: what is over fills the list.
            month(2026, 8, 30, java.time.DayOfWeek.MONDAY, busy),
            month(2026, 9, 30, java.time.DayOfWeek.SATURDAY, busy.take(0) + MonthProvider.Event(1, "Trip to the mountains", java.time.LocalDate.of(2026, 9, 28).atStartOfDay(), java.time.LocalDate.of(2026, 10, 4).atStartOfDay(), true, 0)),
        ).map { MonthData.values(it).entries.first().toPair() }
        val fast = SpeedData.SAMPLE
        val speeds = listOf(
            fast,
            fast.copy(down = "62", up = "20", downUnit = "Kbps", upUnit = "Kbps", downs = List(60) { 0.05f + it % 3 * 0.02f }.dropLast(1) + 0.062f, ups = List(60) { 0.02f }, net = tr("Mobile"), tick = 11),
            // Four figures, and only the first seconds of them.
            fast.copy(down = "1240", up = SpeedProvider.rate(96.4f).first, downs = fast.downs.take(11).map { it * 12 } + 1240f, ups = fast.ups.take(11).map { it * 5 } + 96.4f, tick = 12),
            fast.copy(down = "0", up = "0", downUnit = "Kbps", upUnit = "Kbps", downs = emptyList(), ups = emptyList(), tick = 0),
            // Fast a moment ago and quiet now, each in its own unit.
            fast.copy(down = SpeedProvider.rate(1.4f).first, up = "386", upUnit = "Kbps", downs = fast.downs.dropLast(6) + listOf(40f, 12f, 4f, 2f, 1.6f, 1.4f), ups = fast.ups.dropLast(4) + listOf(4f, 1f, 0.5f, 0.386f), tick = 25),
            SpeedData(false, "0", "0", "Kbps", "Kbps", last = tr("Last online {0}", "1:52pm"), lastAt = "1:52pm"),
        ).map { SpeedData.values(it).entries.first().toPair() }
        return Presets.speedStyles.drop(1).associate { it.second.id to speeds } + Presets.monthStyles.associate { it.second.id to months } + Presets.memoryStyles.associate { it.second.id to memory } + Presets.stepsStyles.associate { it.second.id to walked } + Presets.storageStyles.associate { it.second.id to filled } + mapOf(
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
