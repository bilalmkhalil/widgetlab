package com.widgetlab.app.debug

import com.widgetlab.app.engine.capital
import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.Lang
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import com.widgetlab.app.engine.GlassVariation
import com.widgetlab.app.engine.data.BoardJson
import com.widgetlab.app.engine.data.ClocksData
import com.widgetlab.app.engine.data.ClocksProvider
import com.widgetlab.app.engine.data.NextAlarm
import com.widgetlab.app.engine.data.SkyNow
import com.widgetlab.app.engine.data.WeatherProvider
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.model.WidgetDesign
import com.widgetlab.app.engine.model.paintsOwnTile
import com.widgetlab.app.engine.render.PhoneFonts
import com.widgetlab.app.engine.render.WidgetRenderer
import java.io.File

/**
 * Debug builds only: every clock at every size it can be dragged to, one sheet a widget in
 * files/clocks. Rows: solid light, solid dark, live blur as Folder over a dark and a pale backdrop,
 * then other moments: names and figures as long as they get, nothing known, night, rain.
 */
class ClockSheetReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            val dir = File(context.filesDir, "clocks").apply { mkdirs() }
            try {
                intent.getStringExtra("lang")?.let { Lang.choose(context, it) }
                // The phone's own font, where the test has put a copy beside the sheets, set as ColorOS sets it.
                File(context.filesDir, "fonts/sans.ttf").takeIf { it.exists() }?.let { f ->
                    val fonts = (1..7).map { Font.Builder(f).setWeight(it * 100).setFontVariationSettings("'wght' ${it * 100}").build() }
                    val family = FontFamily.Builder(fonts[0]).apply { fonts.drop(1).forEach { addFont(it) } }.build()
                    PhoneFonts.plain = Typeface.CustomFallbackBuilder(family).setSystemFallback("sans-serif").build()
                }
                val one = ClocksData.SAMPLE
                val on = java.time.LocalDate.of(2025, 9, 28)
                val long = one.copy(
                    hour = 22, minute = 48, h24 = false, weekday = ClocksProvider.weekday(on, Lang.locale), date = ClocksProvider.short(on, Lang.locale), dateLong = ClocksProvider.long(on, Lang.locale), sky = SkyNow(-12, 95, WeatherProvider.describe(95, false), false),
                    alarm = NextAlarm("10:45", "pm", ClocksProvider.span(2 * 1440 + 13 * 60), java.time.DayOfWeek.WEDNESDAY.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, Lang.locale).capital()),
                    cities = one.cities.zip(listOf("San Francisco", "Buenos Aires", "Kuala Lumpur", "Los Angeles")).mapIndexed { i, (c, n) ->
                        c.copy(name = n, date = tr("Yesterday"), off = "−10:30 h", day = i % 2 == 0, sky = SkyNow(-12, listOf(73, 2, 45, 80)[i], "Snow", i % 2 == 0))
                    },
                )
                val bare = one.copy(sky = null, alarm = null, cities = one.cities.map { it.copy(sky = null) })
                val moments = listOf("light" to one, "dark" to one, "blur" to one.copy(sky = SkyNow(16, 0, "Clear", false)), "pale" to one, "dark" to long.copy(accent = 0xFF5C97BD.toInt(), cities = long.cities.map { it.copy(day = false) }), "light" to bare.copy(cities = bare.cities.map { it.copy(day = false) }), "light" to long.copy(hour = 6, minute = 37, sky = SkyNow(104, 0, WeatherProvider.describe(0, true))))
                val all = (Presets.clockStyles + Presets.weatherClockStyles).map { it.second } + Presets.all.first { it.id == "city_clock" }
                for (design in all) {
                    val sheet = Bitmap.createBitmap(1640, moments.size * 400 + 20, Bitmap.Config.ARGB_8888)
                    val c = Canvas(sheet).apply { drawColor(0xFF8A94A6.toInt()) }
                    moments.forEachIndexed { r, (mode, data) ->
                        val y = 20f + r * 400
                        for ((w, h, x, dy) in listOf(listOf(1050, 506, 20, 0), listOf(478, 506, 565, 0), listOf(764, 506, 824, 0), listOf(1050, 192, 20, 273), listOf(764, 192, 565, 273), listOf(478, 192, 967, 273))) {
                            c.drawBitmap(draw(context, design, data, w / 3.5f, h / 3.5f, mode), x.toFloat(), y + dy, null)
                        }
                    }
                    File(dir, "${design.id}.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                File(dir, "done.txt").writeText("ok")
            } catch (t: Throwable) {
                File(dir, "done.txt").writeText(t.stackTraceToString())
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun draw(ctx: Context, design: WidgetDesign, data: ClocksData, w: Float, h: Float, mode: String): Bitmap {
        val d = 3.5f / 2
        val blur = mode == "blur" || mode == "pale"
        val bmp = WidgetRenderer.render(
            ctx, design, w, h, d, mapOf(ClocksProvider.KEY to BoardJson.encodeToString(ClocksData.serializer(), data)),
            tile = !blur && !paintsOwnTile(design), dark = mode != "light", blur = blur,
            tileColor = if (mode == "light") -1 else 0xFF000000.toInt(), glass = if (blur) GlassVariation.FOLDER.spec else null,
        )
        if (!blur) return bmp
        // The backdrop only where the widget is, as the launcher's blur is.
        val back = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
        val r = 22f * d
        Canvas(back).apply {
            drawRoundRect(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat(), r, r, android.graphics.Paint(1).apply { color = if (mode == "blur") 0xFF4E4A63.toInt() else 0xFFA79A8C.toInt() })
            drawBitmap(bmp, 0f, 0f, null)
        }
        return back
    }
}
