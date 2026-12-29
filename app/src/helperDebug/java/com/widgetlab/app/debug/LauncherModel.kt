package com.widgetlab.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.widgetlab.app.widget.WidgetSizes
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Debug builds only: ColorOS 17's launcher as far as the size of a widget goes, read from its own
 * code. It has a layout, an icon size in whole dp and what an app's name takes in dp (the owner sets
 * their text size, and may have none: 0), and says what it would report
 * for a widget of ours, what it would show of one, and where a folder of that span would be.
 */
internal class LauncherModel(width: Int, val d: Float, val columns: Int, val rows: Int, iconDp: Float, nameDp: Float) {
    private fun px(dp: Float) = (dp * d + 0.5f).toInt()
    private val taller = when (columns to rows) {
        3 to 5 -> 10f; 3 to 6 -> -6f; 4 to 5 -> 30f; 5 to 5 -> 43f; 5 to 6 -> 25f; 4 to 7, 5 to 8, 5 to 9 -> 0f; else -> 8f
    }
    val icon = (iconDp * d).toInt()
    val cellW = (width - 2 * px(when { columns == 3 -> 30f; columns == 4 -> 16f; rows == 9 -> 15f; else -> 10f })) / columns
    private val name = px(nameDp)
    val cellH = max(2 * px(if (columns == 5) 4f else 7f) + icon + name, cellW + (if (taller < 0) -px(-taller) else px(taller)))
    /** How far below its cell's top a folder begins, and what the launcher keeps clear above a widget. */
    val top = ((cellH - icon - name) * if (columns == 5 && name > 0) 0.6f else 0.5f).toInt()
    val clear = px(3f)
    /** A widget's own margin at the sides, and a folder's. */
    private val side = (cellW - icon) / 2
    private val folder = min(max(px(6f), ((2 * cellW - cellH - icon) / 2f).roundToInt()), side)

    /** In the launcher's dp, as a widget is told. */
    fun reported(c: Int, r: Int) = (c * cellW - 2 * folder) / d to shownH(r) / d
    /** In px, what is seen of a widget. */
    fun shownW(c: Int) = c * cellW - 2 * side
    fun shownH(r: Int) = r * cellH - 2 * clear
    /** In px, how tall a folder is. */
    fun tall(r: Int) = (r - 1) * cellH + icon
}

/**
 * Debug builds only: every layout, icon size, name size and screen width of ColorOS's, OxygenOS's and
 * realme UI's, against [WidgetSizes]; into files/grids.txt. "Cut" is what may never be: a widget
 * taller than what the launcher shows of it. Its width can't be, it fills what there is.
 */
class GridCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val out = StringBuilder()
        val screens = listOf(720 to 2f, 1080 to 3f, 1216 to 3.5f, 1240 to 3.5f, 1256 to 3.5f, 1264 to 3.5f, 1272 to 3.5f, 1440 to 4f)
        for ((columns, rows) in listOf(4 to 6, 4 to 7, 4 to 5, 5 to 6, 5 to 7, 5 to 8, 5 to 9, 5 to 5, 3 to 5, 3 to 6)) {
            var n = 0; var none = 0; var span = 0; var right = 0; var cut = 0
            var wide = 0f; var tall = 0f
            for ((width, d) in screens) for (icon in if (columns == 5) 44..56 else 48..60) for (name in listOf(0f, 14f, 16f, 17f, 18.25f, 20f, 22f, 25f, 28f)) {
                val m = LauncherModel(width, d, columns, rows, icon.toFloat(), name)
                if (m.icon > m.cellW) continue
                for (c in 2..columns) for (r in 1..2) {
                    n++
                    val (w, h) = m.reported(c, r).let { it.first * d to it.second * d }
                    val f = WidgetSizes.fit(width, d, w, h)
                    if (f == null) { none++; continue }
                    if (f.columns == c && f.rows == r) span++
                    // As WidgetSizes.box has it.
                    val bh = min(f.grid.height(f.rows), h)
                    val top = (f.grid.top - m.clear).coerceIn(0f, h - bh)
                    if (top + bh > m.shownH(r) + 0.5f) cut++
                    val offW = abs(min(f.grid.width(f.columns), w) - m.shownW(c)) / d
                    val offH = abs(bh - m.tall(r)) / d
                    if (max(offW, offH) <= 1.2f) right++
                    wide = max(wide, offW); tall = max(tall, offH)
                }
            }
            out.append("${columns}x$rows: $n widgets, $none not known, $span with the right span, $right to the dp, $cut cut, at worst ${wide.roundToInt()} dp off across and ${tall.roundToInt()} down\n")
        }
        for ((name, width, m) in listOf(
            Triple("Reno 15", 1256, LauncherModel(1256, 3.5f, 4, 6, 192 / 3.5f, 20f)),
            Triple("OnePlus 12", 1440, LauncherModel(1440, 4f, 4, 6, 60f, 18.25f)),
            Triple("Find X9 Pro at 1080", 1080, LauncherModel(1080, 3f, 4, 7, 60f, 0f)),
            Triple("Find X9 Pro at 1272", 1272, LauncherModel(1272, 3.5f, 4, 7, 60f, 0f)),
        )) for (c in 2..4) for (r in 1..2) {
            val (w, h) = m.reported(c, r).let { it.first * m.d to it.second * m.d }
            val f = WidgetSizes.fit(width, m.d, w, h)
            out.append("$name ${c}x$r: ${f?.grid?.width(f.columns)} x ${f?.grid?.height(f.rows)} at ${f?.grid?.top}, the launcher has ${m.shownW(c)} x ${m.tall(r)} at ${m.top}\n")
        }
        File(context.filesDir, "grids.txt").writeText(out.toString())
    }
}
