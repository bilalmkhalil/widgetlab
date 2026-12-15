package com.widgetlab.app.engine.render

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.PathParser

/**
 * WidgetLab's line icons, drawn on a 24-unit grid with round ends, so they stay sharp at any
 * size and take any colour. Designs refer to them by name (see [names]).
 */
object Icons {
    private val data = mapOf(
        "battery" to "M4.5 7h11A2.5 2.5 0 0 1 18 9.5v5a2.5 2.5 0 0 1-2.5 2.5h-11A2.5 2.5 0 0 1 2 14.5v-5A2.5 2.5 0 0 1 4.5 7z M21 10.5v3",
        "bolt" to "M13 2.5 4.5 13.5H12l-1 8 8.5-11H12z",
        "storage" to "M3 13.5h18 M6 5h12l3 8.5v4A2.5 2.5 0 0 1 18.5 20h-13A2.5 2.5 0 0 1 3 17.5v-4z M7 16.75h.01 M10.5 16.75h.01",
        "memory" to "M4.5 7h15A1.5 1.5 0 0 1 21 8.5v6a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 14.5v-6A1.5 1.5 0 0 1 4.5 7z M7 16v3 M11 16v3 M15 16v3 M19 16v3 M7 10.5v2 M11 10.5v2 M15 10.5v2",
        "cpu" to "M7 5h10a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z M10 9.5h4v5h-4z M9.5 2v3 M14.5 2v3 M9.5 19v3 M14.5 19v3 M2 9.5h3 M2 14.5h3 M19 9.5h3 M19 14.5h3",
        "phone" to "M8.5 2h7A2.5 2.5 0 0 1 18 4.5v15a2.5 2.5 0 0 1-2.5 2.5h-7A2.5 2.5 0 0 1 6 19.5v-15A2.5 2.5 0 0 1 8.5 2z M10.5 5h3 M12 18.5h.01",
        "shield" to "M12 3l7.5 3v5.5c0 4.5-3.2 8.2-7.5 9.5-4.3-1.3-7.5-5-7.5-9.5V6z M9 12l2 2 4-4",
        "display" to "M5.5 4h13A2.5 2.5 0 0 1 21 6.5v7a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 13.5v-7A2.5 2.5 0 0 1 5.5 4z M8.5 20h7 M12 16v4",
        "clock" to "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z M12 7.5V12l3 2",
        "power" to "M12 3v8 M7 6.3a8 8 0 1 0 10 0",
        "thermo" to "M10 14.5V5a2 2 0 0 1 4 0v9.5a4 4 0 1 1-4 0z M12 17.5v-5",
        "wifi" to "M2.5 9a14 14 0 0 1 19 0 M5.5 12.5a9.5 9.5 0 0 1 13 0 M8.8 16a4.8 4.8 0 0 1 6.4 0 M12 19.5h.01",
        "signal" to "M4 20v-3 M9 20v-6 M14 20v-9 M19 20V5",
        "heart" to "M12 20s-7.5-4.5-7.5-10A4.25 4.25 0 0 1 12 7.5a4.25 4.25 0 0 1 7.5 2.5c0 5.5-7.5 10-7.5 10z",
        // A runner mid-stride: forward lean, one arm out, legs apart. Drawn so the
        // stride still reads at the 11dp a header icon gets.
        "plug" to "M9 3v5 M15 3v5 M6 8h12v3a6 6 0 0 1-12 0z M12 17v4",
        "gauge" to "M4.5 17a8.5 8.5 0 1 1 15 0 M12 13l3.5-4 M12 13h.01",
        "sun" to "M12 8a4 4 0 1 0 0 8a4 4 0 1 0 0-8z M12 2.5v2 M12 19.5v2 M2.5 12h2 M19.5 12h2 M5.3 5.3l1.4 1.4 M17.3 17.3l1.4 1.4 M5.3 18.7l1.4-1.4 M17.3 6.7l1.4-1.4",
        "calendar" to "M5.5 5h13A2.5 2.5 0 0 1 21 7.5v11a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 18.5v-11A2.5 2.5 0 0 1 5.5 5z M3 10h18 M8 3v4 M16 3v4",
        "layers" to "M12 3l9 5-9 5-9-5z M3 12.5l9 5 9-5 M3 17l9 5 9-5",
    )

    private val paths = HashMap<String, Path>()

    val names: Set<String> get() = data.keys

    private fun path(name: String): Path? = synchronized(paths) {
        paths[name] ?: data[name]?.let { PathParser.createPathFromPathData(it) }?.also { paths[name] = it }
    }

    /**
     * Draws icon [name] in a [size]px square at ([x], [y]), with an optional soft [halo] glow of
     * [haloRadius] px behind it. Unknown names draw nothing.
     */
    fun draw(
        c: Canvas, name: String, x: Float, y: Float, size: Float, color: Int,
        strokeUnits: Float = 2f, halo: Int = 0, haloRadius: Float = 0f,
    ) {
        val src = path(name) ?: return
        val k = size / 24f
        val p = Path(src).apply { transform(Matrix().apply { setScale(k, k); postTranslate(x, y) }) }
        c.drawPath(p, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeUnits * k
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            this.color = color
            if (halo != 0 && haloRadius > 0f) setShadowLayer(haloRadius, 0f, 0f, halo)
        })
    }
}
