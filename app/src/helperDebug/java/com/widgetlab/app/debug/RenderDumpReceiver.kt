package com.widgetlab.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import com.widgetlab.app.engine.data.DataRegistry
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.render.WallpaperAccent
import com.widgetlab.app.engine.render.WidgetRenderer
import java.io.File

/**
 * Debug builds only. `adb shell am broadcast -n com.widgetlab.app/.debug.RenderDumpReceiver`
 * renders every design at a set of widget sizes (dp) into files/dump/<design>_<w>x<h>.png.
 */
class RenderDumpReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            try {
                WallpaperAccent.invalidate()
                val dir = File(context.filesDir, "dump").apply { deleteRecursively(); mkdirs() }
                val values = DataRegistry.collect(context)
                val d = context.resources.displayMetrics.density
                // The boxes the Reno 15 launcher shows at each grid size (see WidgetSizes).
                val sizes = listOf(
                    136.6f to 83.4f, 218.3f to 83.4f, 300f to 83.4f, // 2x1, 3x1, 4x1
                    144.6f to 144.6f, 226.3f to 144.6f, 307.4f to 144.6f, // 2x2, 3x2, 4x2
                    144.6f to 234.3f, 226.3f to 234.3f, 307.4f to 234.3f, // 2x3, 3x3, 4x3
                    307.4f to 324f, // 4x4
                )
                for (design in Presets.all) for ((w, h) in sizes) for (mode in listOf("", "_light", "_blur")) {
                    // "_blur": content as drawn on live blur, over the glass colour we expect.
                    val bmp = WidgetRenderer.render(
                        context, design, w, h, d, values,
                        tile = mode != "_blur", dark = mode != "_light", blur = mode == "_blur",
                    )
                    if (mode == "_blur") {
                        val under = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
                        android.graphics.Canvas(under).apply {
                            drawColor(WallpaperAccent.blur(context).backdrop)
                            drawBitmap(bmp, 0f, 0f, null)
                        }
                        File(dir, "${design.id}_${w.toInt()}x${h.toInt()}$mode.png").outputStream().use {
                            under.compress(Bitmap.CompressFormat.PNG, 100, it)
                        }
                        continue
                    }
                    File(dir, "${design.id}_${w.toInt()}x${h.toInt()}$mode.png").outputStream().use {
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
                // The moon at eight phases, to check the terminator and names.
                for (k in 0 until 8) {
                    val ph = k * 125
                    val v = values + mapOf(
                        "moon.phase" to ph.toString(),
                        "moon.phase_prev" to ((ph + 750) % 1000).toString(),
                        "moon.phase_next" to ((ph + 250) % 1000).toString(),
                        "moon.name" to com.widgetlab.app.engine.data.MoonCalc.name(ph / 1000.0),
                    )
                    val bmp = WidgetRenderer.render(context, Presets.moon, 307.4f, 324f, d, v)
                    File(dir, "moonphase_$ph.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                File(dir, "values.txt").writeText(values.toSortedMap().entries.joinToString("\n") { "${it.key} = ${it.value}" })
                File(dir, "accent.txt").writeText(Integer.toHexString(WallpaperAccent.accent(context)) + "\nblur " + WallpaperAccent.blur(context))
            } finally {
                pending.finish()
            }
        }.start()
    }
}
