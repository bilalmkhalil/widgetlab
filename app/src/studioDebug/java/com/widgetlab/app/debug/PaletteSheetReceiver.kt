package com.widgetlab.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.Log
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.WidgetLook
import com.widgetlab.app.engine.data.BatteryData
import com.widgetlab.app.engine.data.ClocksData
import com.widgetlab.app.engine.data.MemoryData
import com.widgetlab.app.engine.data.MusicData
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.render.WallpaperPalette
import com.widgetlab.app.engine.render.WidgetRenderer
import com.widgetlab.app.ui.READINGS
import com.widgetlab.app.ui.styleSample
import java.io.File
import java.util.stream.IntStream
import kotlinx.serialization.json.Json

/**
 * Debug builds: every widget in every palette of Dynamic Color, and in Solid, a picture for each, to
 * files/palettes. `tones` are another phone's palettes (accent1_600=ff306382;...) and `icons` what
 * it paints its app icons in, so that they are judged in real colours.
 */
class PaletteSheetReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        WallpaperPalette.pretend = intent.getStringExtra("icons")
        intent.getStringExtra("tones")?.let { t ->
            WallpaperPalette.pretended = t.split(';').associate { it.split('=').let { (n, c) -> "system_$n" to c.toLong(16).toInt() } }
        }
        val pending = goAsync()
        Thread {
            val dir = File(ctx.filesDir, "palettes").apply { mkdirs() }
            runCatching {
                val wide = intent.getBooleanExtra("wide", false)
                // Every design, then the states that have colours of their own: other skies, a battery that is low, memory that is full.
                fun of(id: String) = Presets.find(id)!!
                val clocks = ClocksData.SAMPLE
                fun sky(code: Int, day: Boolean) = mapOf("clocks.data" to Json.encodeToString(ClocksData.serializer(), clocks.copy(sky = clocks.sky!!.copy(code = code, day = day))))
                val states = listOf(
                    of("day_arc") to mapOf("sky.phase" to "Morning", "sky.pos" to "0.15", "sky.tone" to "morning|midday|0.0"),
                    of("day_arc") to mapOf("sky.phase" to "Night", "sky.pos" to "0.7", "sky.tone" to "night|night|0", "sky.body" to "moon"),
                    of("weather_clock_sky") to sky(0, true), of("weather_clock_sky") to sky(0, false), of("weather_clock_sky") to sky(63, true), of("weather_clock_sky") to sky(95, true),
                ) + Presets.batteryStyles.map { it.second to mapOf("battery.board" to Json.encodeToString(BatteryData.serializer(), BatteryData.SAMPLE.copy(level = 12))) } +
                    Presets.memoryStyles.map { it.second to MemoryData.values(MemoryData.SAMPLE.copy(free = 0.4f, pct = 96, full = true)) }
                val designs = Presets.all.flatMap { d -> Presets.stylesOf(d.id)?.map { it.second } ?: listOf(d) }.map { it to emptyMap<String, String>() } + states
                val jobs = WallpaperPalette.entries.flatMap { p -> listOf(p to false, p to true) } + listOf(null to false, null to true)
                IntStream.range(0, jobs.size).parallel().forEach { n ->
                    val (p, dark) = jobs[n]
                    val look = if (p == null) WidgetLook.SOLID else WidgetLook.DYNAMIC_COLOR
                    val tones = p?.tones(ctx, dark)
                    val tile = tones?.tile ?: AppSettings.tileColor(ctx, look, dark)!!
                    val (w, h) = if (wide) 300f to 144.6f else 136.6f to 144.6f
                    val k = 1.5f
                    val cols = if (wide) 4 else 9
                    val (cw, ch) = (w * k).toInt() + 14 to (h * k).toInt() + 14
                    val sheet = Bitmap.createBitmap(cols * cw + 14, (designs.size + cols - 1) / cols * ch + 14, Bitmap.Config.ARGB_8888)
                    val c = Canvas(sheet).apply { drawColor(0xFF39586E.toInt()) }
                    designs.forEachIndexed { i, (d, more) ->
                        val values = READINGS + ClocksData.sampleValues + MusicData.values(MusicData.SAMPLE) + (styleSample(d.id) ?: emptyMap()) + more
                        val b = WidgetRenderer.render(ctx, d, w, h, k, values, dark = dark, tileColor = tile, tones = tones)
                        c.drawBitmap(b, 14f + i % cols * cw, 14f + i / cols * ch, null)
                    }
                    File(dir, "${p?.name ?: "SOLID"}_${if (dark) "dark" else "light"}${if (wide) "_wide" else ""}.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    if (tones != null) Log.i("PaletteSheet", "$p dark=$dark " + check(tones))
                }
                Log.i("PaletteSheet", "done ${designs.size}")
            }.onFailure { Log.e("PaletteSheet", "failed", it) }
            pending.finish()
        }.start()
    }

    /** How well the words and what is lit read on the tile: 4.5 and 3 are the least there should be. */
    private fun check(t: com.widgetlab.app.engine.render.Tones): String {
        fun on(a: Int, b: Int) = androidx.core.graphics.ColorUtils.calculateContrast(a or Color.BLACK, b or Color.BLACK)
        val all = listOf("fg" to on(t.fg, t.tile), "fg2" to on(t.fg2, t.tile), "accent" to on(t.accent, t.tile), "onAccent" to on(t.onAccent, t.accent), "beside" to on(t.beside, t.tile), "fgQuiet" to on(t.fg, t.quiet))
        return (if (all.all { (n, v) -> v >= if (n == "accent" || n == "beside") 3.0 else 4.5 }) "ok " else "LOW ") + all.joinToString { (n, v) -> "$n %.1f".format(v) } + " tile ${Integer.toHexString(t.tile)}"
    }
}
