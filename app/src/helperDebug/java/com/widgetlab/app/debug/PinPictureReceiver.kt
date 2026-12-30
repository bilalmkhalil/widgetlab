package com.widgetlab.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import com.widgetlab.app.engine.PerLanguage
import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.trAbout
import com.widgetlab.app.engine.data.BatteryData
import com.widgetlab.app.engine.data.BoardJson
import com.widgetlab.app.engine.data.ClocksData
import com.widgetlab.app.engine.data.DataRegistry
import com.widgetlab.app.engine.data.MusicData
import com.widgetlab.app.engine.data.PhoneProvider
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.render.WidgetRenderer
import java.io.File

/**
 * Debug builds only: draws every widget at 2x2 and 4x2, light and dark, from made-up readings,
 * into files/pins. tools/gen_pin_pictures.py turns them into what the launcher's "Add to Home
 * screen" pop-up shows (see WidgetUpdater.requestPin).
 */
class PinPictureReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            val dir = File(context.filesDir, "pins").apply { mkdirs() }
            try {
                val alone = BatteryData.SAMPLE.copy(devices = emptyList())
                val values = DataRegistry.collect(context) + READINGS +
                    // The drawn phone: the makers' pictures are theirs, and never packed.
                    (PhoneProvider.KEY to PhoneProvider.of(READINGS, "")) +
                    ("battery.board" to BoardJson.encodeToString(BatteryData.serializer(), alone)) +
                    MusicData.values(MusicData.SAMPLE_2) + ClocksData.sampleValues +
                    BoardSheetReceiver.samples().values.associate { it.first() }
                // The boxes the Reno 15's launcher gives the two sizes, in its px.
                for (design in (Presets.all + Presets.styled.flatten().map { it.second }).distinctBy { it.id }) for ((cols, w) in listOf(2 to 478, 4 to 1050)) for (dark in listOf(false, true)) {
                    val bmp = WidgetRenderer.render(
                        context, design, w / DENSITY, 506 / DENSITY, DENSITY, values, dark = dark,
                        tileColor = if (dark) 0xFF1C1C1E.toInt() else -1,
                    )
                    File(dir, "${design.id}.$cols.${if (dark) "dark" else "light"}.png").outputStream()
                        .use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                File(dir, "done.txt").writeText("ok")
            } catch (t: Throwable) {
                File(dir, "done.txt").writeText(t.stackTraceToString())
            } finally {
                pending.finish()
            }
        }.start()
    }

    internal companion object {
        const val DENSITY = 3.5f

        /** For the widgets [BoardSheetReceiver] has no readings for. Nobody's real ones. */
        val READINGS by PerLanguage { mapOf(
            "battery.level" to "72", "battery.charging" to "0", "battery.temp_short" to "31°C",
            "battery.left" to tr("{0}h {1}m", 14, 20), "battery.left_short" to tr("{0} left", tr("{0}h", 14)), "battery.screen_on" to tr("{0}h {1}m", 3, 10),
            "battery.timeline" to "180:1.20:0,60:9.50:0,240:0.80:0,45:12.00:0,50:55.00:1,150:2.10:0,70:8.40:0,200:1.00:0",
            "battery.unplug_epoch" to "1798160400000",
            "sky.phase" to "Midday", "sky.body" to "sun", "sky.pos" to "0.6200", "sky.tone" to "midday|midday|0",
            "weather.state" to "ok", "weather.temp" to "18", "weather.unit" to "C", "weather.sky" to trAbout("sky", "Sunny"),
            "weather.humidity" to "52%", "weather.aqi" to "45", "weather.aqi_label" to trAbout("air", "Good"),
            "weather.high" to "19°", "weather.low" to "8°", "weather.morning" to "11°",
            "weather.midday" to "18°", "weather.night" to "9°",
            "storage.total" to "256 GB", "storage.used" to "118 GB", "storage.used_pct" to "46",
            "storage.free_value" to "138", "storage.free_unit" to "GB",
            "ram.total" to "12 GB", "ram.used" to "6.8 GB", "ram.free" to "5.2 GB", "ram.used_pct" to "57", "ram.state" to trAbout("memory", "relaxed"),
            "device.short_name" to tr("Your phone"), "device.name" to tr("Your phone"), "device.brand" to "OPPO",
            "device.chip" to "Snapdragon", "device.os" to "ColorOS 17", "device.android" to "Android 17",
            "device.patch" to "Nov 2026", "device.refresh" to "120 Hz", "device.screen" to "1256 × 2760", "device.uptime" to tr("{0}d {1}h", 3, 4),
            "cpu.avg" to "24", "cpu.clock" to "1.62 GHz", "cpu.clock_top" to "2.80 GHz", "cpu.core_count" to "8",
            "cpu.hist_avg" to (0 until 60).joinToString(",") { (22 + 12 * Math.sin(it / 4.0) + 6 * Math.sin(it / 1.7)).toInt().toString() },
            "cpu.hist_busiest" to (0 until 60).joinToString(",") { (42 + 16 * Math.sin(it / 4.0) + 9 * Math.sin(it / 1.7)).toInt().toString() },
            "system.load" to "24", "system.load_name" to "CPU", "system.load_icon" to "cpu", "thermal.status" to trAbout("phone", "Warm"), "thermal.pct" to "38",
        ) }
    }
}
