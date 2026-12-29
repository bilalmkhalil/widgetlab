package com.widgetlab.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.data.BatteryData
import com.widgetlab.app.engine.data.BatteryDevice
import com.widgetlab.app.engine.data.BatteryHistory
import com.widgetlab.app.engine.data.BatteryProvider
import com.widgetlab.app.engine.data.BoardJson
import com.widgetlab.app.engine.data.Companions
import com.widgetlab.app.engine.data.DataRegistry
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.render.WidgetRenderer
import java.io.File

/**
 * Debug builds only: the Battery styles in files/battery, a sheet per style and look. A row per
 * state (what is connected, then the odd ones: charging, full, nothing known yet), a column per
 * size, at half the Reno 15's px.
 */
class BatterySheetReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        intent.getStringExtra("lang")?.let { Lang.choose(context, it) }
        val pending = goAsync()
        Thread {
            val dir = File(context.filesDir, "battery").apply { mkdirs() }
            try {
                val only = intent.getStringExtra("style")
                val looks = (intent.getStringExtra("looks") ?: "dark,light,blur,odd").split(',')
                for ((name, design) in Presets.batteryStyles) if (only == null || name == only) for (look in looks) {
                    val rows = when (look) { "odd" -> odd(); "recorded" -> recorded(context); "levels" -> levels(); else -> connected() }
                    val sheet = Bitmap.createBitmap(2560, rows.size * 270 + 20, Bitmap.Config.ARGB_8888)
                    val c = Canvas(sheet).apply { drawColor(0xFF8A94A6.toInt()) }
                    val values = PinPictureReceiver.READINGS + if (look == "odd") mapOf("battery.timeline" to "") else emptyMap()
                    rows.forEachIndexed { r, data ->
                        var x = 20f
                        for ((w, h) in listOf(1050 to 506, 764 to 506, 478 to 506, 1050 to 192, 764 to 192, 478 to 192)) {
                            val k = 0.5f
                            val at = if (h == 506) x to 20f + r * 270 else when (w) { 1050 -> 1206f to 20f + r * 270; 764 -> 1206f to 130f + r * 270; else -> 1620f to 130f + r * 270 }
                            val bmp = WidgetRenderer.render(
                                context, design, w / 3.5f, h / 3.5f, 3.5f * k,
                                values + ("battery.board" to BoardJson.encodeToString(BatteryData.serializer(), data)),
                                tile = look != "blur", dark = look != "light" && look != "levels", blur = look == "blur",
                                tileColor = if (look == "light" || look == "levels") -1 else 0xFF000000.toInt(),
                            )
                            if (look == "blur") {
                                val under = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF2E5C86.toInt()) }
                                c.drawBitmap(under, at.first, at.second, null)
                            }
                            c.drawBitmap(bmp, at.first, at.second, null)
                            if (h == 506) x += bmp.width + 20
                        }
                    }
                    File(dir, "${name.replace(" ", "")}_$look.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                File(dir, "done.txt").writeText("ok")
            } catch (t: Throwable) {
                File(dir, "done.txt").writeText(t.stackTraceToString())
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun connected(): List<BatteryData> {
        val s = BatteryData.SAMPLE
        return listOf(emptyList(), s.devices.take(1), s.devices.drop(1), s.devices).map { s.copy(devices = it) }
    }

    /**
     * From a day written down as the helper writes it, through the code that reads it back: a
     * normal day, two hours after installing, and one on the charger. It takes the place of this
     * app's own history, so only for a phone that has none.
     */
    private fun recorded(ctx: Context): List<BatteryData> {
        val now = System.currentTimeMillis() / 60_000L
        fun day(hours: Int): Int {
            var level = 88f
            val log = (hours * 60 downTo 0 step 5).map { ago ->
                val hour = ago / 60
                val charging = hour == 15 || hour == 6 && ago % 60 < 40
                val screen = !charging && (hour in 17..23 && ago % 60 < 25 || hour in 1..5 && ago % 60 > 30)
                level = (level + if (charging) 4.2f else if (screen) -1.0f else -0.07f).coerceIn(3f, 100f)
                "${now - ago},${level.toInt()},${(if (screen) 1 else 0) or (if (charging) 2 else 0)}"
            }
            ctx.getSharedPreferences("battery_history", Context.MODE_PRIVATE).edit().putString("log", log.joinToString(";")).commit()
            return level.toInt()
        }
        fun read(level: Int, charging: Boolean) =
            BatteryProvider.board(ctx, BatteryHistory.timeline(ctx), level, charging, false, if (charging) 42 else null)
        val devices = listOf(BatteryDevice("buds", 45, 180), BatteryDevice("watch", 18, null))
        val whole = day(30).let { listOf(read(it, false), read(it, false).copy(devices = devices), read(it, true)) }
        val fresh = day(2).let { listOf(read(it, false), read(it, false).copy(devices = devices)) }
        android.util.Log.i("BatterySheet", (whole + fresh).joinToString("\n"))
        return whole + fresh
    }

    /** Two devices at levels where a fill's edge comes near the figure on it. */
    private fun levels() = listOf(10 to 20, 25 to 28, 30 to 32, 33 to 34, 35 to 36, 38 to 40, 45 to 50, 55 to 60, 70 to 85, 95 to 100).map { (a, b) ->
        BatteryData.SAMPLE.copy(level = 72, devices = listOf(BatteryDevice("buds", a, 180), BatteryDevice("watch", b, 400)))
    }

    private fun odd(): List<BatteryData> {
        val s = BatteryData.SAMPLE
        val unknown = s.devices.map { it.copy(leftMin = null) }
        val charged = listOf(BatteryDevice("buds", 100), BatteryDevice("watch", 81, 5 * 1440))
        return listOf(
            s.copy(level = 64, charging = true, leftMin = 35, chargedAt = "", devices = emptyList()),
            s.copy(level = 64, charging = true, leftMin = 95, chargedAt = "", devices = s.devices),
            s.copy(level = 100, charging = true, full = true, leftMin = null, chargedAt = "", devices = charged),
            s.copy(level = 100, charging = true, full = true, leftMin = null, chargedAt = "", devices = emptyList()),
            // Just installed: no day, no time left.
            BatteryData(level = 58, now = 845, devices = emptyList()),
            BatteryData(level = 58, now = 845, devices = unknown),
            s.copy(level = 9, leftMin = 50, devices = listOf(BatteryDevice("buds", 5, 20), BatteryDevice("watch", 60, 70)), is24 = true),
            s.copy(level = 88, leftMin = null, idle = true, devices = emptyList()),
            s.copy(level = 88, leftMin = 2400, devices = unknown),
            s.copy(level = 41, leftMin = 400, devices = listOf(BatteryDevice("buds", 40, 380), BatteryDevice("watch", 42, 410))),
            s.copy(level = 41, leftMin = 400, levels = s.levels.takeLast(5), day = s.day.takeLast(2), devices = unknown.take(1)),
        )
    }
}

/**
 * Debug builds only: says earbuds or a watch are connected, where there is no Bluetooth.
 * `--ei buds 45 --ei watch 18`; one left out is not connected, and `--ez real true` ends it.
 */
class PretendDevicesReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        fun one(kind: String, perPercent: Int) = intent.getIntExtra(kind, -1).takeIf { it in 0..100 }
            ?.let { BatteryDevice(kind, it, if (intent.getBooleanExtra("times", true)) it * perPercent else null) }
        Companions.pretend = if (intent.getBooleanExtra("real", false)) null else listOfNotNull(one("buds", 4), one("watch", 30))
        DataRegistry.changed(context)
    }
}
