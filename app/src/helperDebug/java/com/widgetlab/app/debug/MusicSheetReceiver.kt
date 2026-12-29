package com.widgetlab.app.debug

import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.tr
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.WidgetLook
import com.widgetlab.app.engine.data.Ask
import com.widgetlab.app.engine.data.MusicData
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.render.ConicLight
import com.widgetlab.app.engine.render.WidgetRenderer
import java.io.File

/**
 * Debug builds only: the Music widget at every size, in every look and at its odd moments, one
 * sheet per case in files/music, at the boxes the Reno 15's launcher gives.
 */
class MusicSheetReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            val dir = File(context.filesDir, "music").apply { mkdirs() }
            try {
                intent.getStringExtra("lang")?.let { Lang.choose(context, it) }
                val a = MusicData.SAMPLE
                val b = MusicData.SAMPLE_2
                val g = MusicData.SAMPLE_3
                val long = b.copy(title = "A name that goes on for longer than any widget is wide", artist = "One singer, another singer, a third one and the orchestra")
                val colors = StringBuilder()
                val cases = listOf(
                    Triple("dark_sun", "dark", a), Triple("dark_deep", "dark", b), Triple("dark_ring", "dark", g),
                    Triple("light_sun", "light", a), Triple("light_deep", "light", b),
                    Triple("blur_deep", "blur", b), Triple("blur_ring", "blur", g),
                    Triple("paused", "dark", g.copy(playing = false)), Triple("long", "dark", long),
                    Triple("start", "dark", b.copy(at = 6)), Triple("end", "light", b.copy(at = 301)),
                    Triple("nocover", "dark", a.copy(cover = "", colors = com.widgetlab.app.engine.data.CoverColors.NONE)),
                    Triple("stream", "dark", g.copy(length = 0, at = 4210)),
                    Triple("stream_short", "blur", g.copy(length = 0, at = 3599)), Triple("stream_days", "light", g.copy(length = 0, at = 100 * 3600 + 1234)),
                    Triple("hours", "blur", b.copy(length = 7384, at = 4210)), Triple("hours_first", "light", b.copy(length = 7384, at = 260)),
                    Triple("hours_ten", "dark", b.copy(length = 41_234, at = 36_754)),
                    Triple("ask", "dark", MusicData(ask = Ask(tr("Music"), tr("Allow media in WidgetLab")))),
                    Triple("idle", "light", MusicData.IDLE), Triple("idle_dark", "dark", MusicData.IDLE.copy(out = "buds")), Triple("idle_blur", "blur", MusicData.IDLE),
                )
                for ((name, mode, d) in cases) File(dir, "$name.png").outputStream().use { sheet(context, mode, d).compress(Bitmap.CompressFormat.PNG, 100, it) }
                // Any covers put into files/covers, to hold against ColorOS's own alert for them.
                for (f in File(context.filesDir, "covers").listFiles().orEmpty()) {
                    val art = android.graphics.BitmapFactory.decodeFile(f.path) ?: continue
                    val png = java.io.ByteArrayOutputStream().also { art.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                    val d = a.copy(cover = android.util.Base64.encodeToString(png, android.util.Base64.NO_WRAP), colors = com.widgetlab.app.engine.data.CoverColors.of(art))
                    val n = f.nameWithoutExtension
                    colors.append("$n #%06X\n".format(d.colors.bar and 0xFFFFFF))
                    for ((name, mode, m) in listOf(Triple("${n}_play", "dark", d), Triple("${n}_pause", "dark", d.copy(playing = false)), Triple("${n}_light", "light", d), Triple("${n}_blur", "blur", d))) {
                        File(dir, "cover_$name.png").outputStream().use { sheet(context, mode, m).compress(Bitmap.CompressFormat.PNG, 100, it) }
                    }
                }
                File(dir, "colors.txt").writeText(colors.toString())
                File(dir, "done.txt").writeText("ok, COUI-Kit's light: ${ConicLight.real}")
            } catch (t: Throwable) {
                File(dir, "done.txt").writeText(t.stackTraceToString())
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun sheet(ctx: Context, mode: String, d: MusicData): Bitmap {
        val out = Bitmap.createBitmap(1640, 1340, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawPaint(Paint().apply {
            shader = LinearGradient(0f, 0f, 1640f, 1340f, intArrayOf(0xFF5B7C99.toInt(), 0xFFB8A48C.toInt(), 0xFF3E5A4C.toInt()), null, Shader.TileMode.CLAMP)
        })
        val design = Presets.find(Presets.MUSIC_ID)!!
        for ((box, at) in listOf((1050 to 506) to (30f to 30f), (478 to 506) to (1120f to 30f), (764 to 506) to (30f to 576f), (764 to 192) to (834f to 576f), (478 to 192) to (834f to 798f), (1050 to 192) to (30f to 1112f))) {
            val (w, h) = box
            val bmp = WidgetRenderer.render(
                ctx, design, w / 3.5f, h / 3.5f, 3.5f, MusicData.values(d), tile = mode != "blur", dark = mode != "light", blur = mode == "blur",
                tileColor = if (mode == "light") -1 else 0xFF1C1C1E.toInt(),
                glass = if (mode == "blur") AppSettings.glassSpec(ctx, WidgetLook.LIVE_BLUR) else null,
            )
            c.drawBitmap(bmp, at.first, at.second, null)
        }
        return out
    }
}
