package com.widgetlab.app.engine.render

import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import com.widgetlab.app.engine.data.SpeedData
import com.widgetlab.app.engine.data.SpeedProvider
import com.widgetlab.app.engine.model.GraphicKind
import com.widgetlab.app.engine.render.BoardPainter.Companion.CAP
import com.widgetlab.app.engine.render.BoardPainter.Companion.LEAST
import com.widgetlab.app.engine.tr
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The Network speed widget's other styles, beside its waves: a head-up display (Head-up display), the
 * dots of a server monitor (Terminal), cells that light up (LCD bars), data on its way between the
 * phone and the internet (Phone and world), and trails of light (Streaks).
 */
internal class SpeedPainter(private val b: BoardPainter, private val d: SpeedData, private val kind: GraphicKind) {
    private val c = b.c
    private val w = b.w
    private val h = b.h
    private val two = b.two
    private val wide = w >= 520f
    private val small = w < 400f
    private val p = if (two) P else SIDE

    private val down = level(d.downs.lastOrNull() ?: 0f)
    private val up = level(d.ups.lastOrNull() ?: 0f)

    /** Download's colour, and the one that stands beside it in the styles without amber. */
    private val blue = if (b.clear) 0xFF8DBBFF.toInt() else b.acc
    private val slate = b.tones?.beside ?: when { b.clear -> Color.WHITE; b.light -> 0xFF6B778C.toInt(); else -> 0xFF8E9AAF.toInt() }
    private val amber = b.tones?.beside ?: when { b.clear -> 0xFFFFC477.toInt(); b.light -> 0xFFDD6B06.toInt(); else -> 0xFFFFA726.toInt() }
    private val empty = b.tones?.quiet ?: when { b.clear -> 0x2BFFFFFF; b.light -> 0x12101114; else -> 0x1AFFFFFF }

    fun draw() {
        when (kind) {
            GraphicKind.SPEED_HUD -> headUp()
            GraphicKind.SPEED_TERMINAL -> terminal()
            GraphicKind.SPEED_LCD -> cells()
            GraphicKind.SPEED_WORLD -> world()
            else -> streaks()
        }
    }

    // ---------------------------------------------------------------- pieces

    /**
     * How far up its scale a speed is: from one Kbps to a full Gbps, each ten times as fast a step
     * further, so that the few Kbps of a phone lying still show too. Only nothing at all is nothing.
     */
    private fun level(mbps: Float): Float =
        if (mbps <= 0f) 0f else ((log10(mbps) + 3f) / 6f).coerceIn(0.05f, 1f).pow(1.5f)

    /** The last minute in [n] steps, the newest last. Before the first reading it is nothing. */
    private fun series(all: List<Float>, n: Int): List<Float> {
        val full = List(max(0, MINUTE - all.size)) { 0f } + all.takeLast(MINUTE)
        return List(n) { i ->
            if (i == n - 1) full.last()
            else {
                val from = i * MINUTE / n
                val to = max(from + 1, (i + 1) * MINUTE / n)
                full.subList(from, min(MINUTE, to)).let { it.sum() / it.size }
            }
        }
    }

    /** What a series is measured against: its busiest moment, but never less than a fifth of an Mbps. */
    private fun top(all: List<Float>) = max(0.2f, all.maxOrNull() ?: 0f)

    /** The busiest moment of the last minute. In another unit than [now], it says so with a letter. */
    private fun peak(all: List<Float>, now: String): String {
        val (v, unit) = SpeedProvider.rate(all.maxOrNull() ?: 0f)
        return if (unit == now || v == "0") v else v + unit.take(1)
    }

    private fun unitSize(z: Float) = max(LEAST, z * 0.42f)
    private fun rateWidth(v: String, unit: String, z: Float) = b.width(v, z, 600, -0.025f) + 6f + b.width(unit, unitSize(z))

    /** The figure with its unit after it. Returns its whole width. */
    private fun rate(v: String, unit: String, x: Float, base: Float, z: Float): Float {
        val n = b.text(v, x - z * 0.04f, base, z, b.fg, 600, spacing = -0.025f)
        return n + 6f + b.text(unit, x + n + 6f, base, unitSize(z), b.fg2)
    }

    private fun flowWidth(v: String, unit: String, z: Float) = z * 0.48f + max(z * 0.24f, 11f) + rateWidth(v, unit, z)

    /** The arrow, the figure and its unit, from [x] on. [unit] may be only its first letter. */
    private fun flow(v: String, unit: String, x: Float, base: Float, z: Float, isUp: Boolean, color: Int): Float {
        val s = z * 0.6f
        b.arrow(x + s * 0.4f, base - z * CAP / 2f, s, isUp, color)
        val at = s * 0.8f + max(z * 0.24f, 11f)
        return at + rate(v, unit, x + at, base, z)
    }

    private fun flowMiddle(v: String, unit: String, x: Float, base: Float, z: Float, isUp: Boolean, color: Int) =
        flow(v, unit, x - flowWidth(v, unit, z) / 2f, base, z, isUp, color)

    /**
     * Text in figures all of one width, in the phone's own typeface for it. That comes in one weight,
     * so a line round each letter makes the heavier ones. Longer than [room] it is set smaller, and
     * where that is not enough, in the plain font. Returns how wide it came out.
     */
    private fun mono(
        s: String, x: Float, base: Float, size: Float, color: Int, bold: Boolean = false,
        align: Paint.Align = Paint.Align.LEFT, room: Float = Float.MAX_VALUE, spacing: Float = 0f,
    ): Float {
        val tp = b.paint(size, 400, color, spacing).apply { typeface = PhoneFonts.mono }
        val full = tp.measureText(s)
        if (full > room) {
            val z = max(min(size, LEAST), size * room / full * 0.985f)
            tp.textSize = z
            if (tp.measureText(s) > room) return b.text(s, x, base, min(size, LEAST + 1f), color, if (bold) 600 else 400, align, room)
        }
        tp.style = Paint.Style.FILL_AND_STROKE
        tp.strokeJoin = Paint.Join.ROUND
        tp.strokeWidth = tp.textSize * if (bold) 0.052f else 0.014f
        tp.textAlign = align
        c.drawText(s, x, base, tp)
        return tp.measureText(s)
    }

    private fun monoWidth(s: String, size: Float, spacing: Float = 0f) =
        b.paint(size, 400, b.fg, spacing).apply { typeface = PhoneFonts.mono }.measureText(s)

    /** When it was last online, or only the time where the words before it do not fit in [room]. */
    private fun last(room: Float, wide: (String) -> Float) = if (d.lastAt.isEmpty() || wide(d.last) <= room) d.last else d.lastAt

    private fun mix(ramp: IntArray, at: Float): Int {
        val q = at.coerceIn(0f, 1f) * (ramp.size - 1)
        val i = min(q.toInt(), ramp.size - 2)
        return ColorUtils.blendARGB(ramp[i], ramp[i + 1], q - i)
    }

    private fun line(x0: Float, y0: Float, x1: Float, y1: Float, paint: Paint) = c.drawLine(x0, y0, x1, y1, paint)

    /** A row of faint dots, where data would run if there were a connection. */
    private fun silence(x0: Float, x1: Float, y: Float) {
        if (x1 - x0 > 20f) c.drawPath(Path().apply { moveTo(x0, y); lineTo(x1, y) }, b.stroke(b.fg2, 3f, floatArrayOf(0.5f, 9f)))
    }

    // ---------------------------------------------------------------- LCD bars

    private val ramps = b.tones?.run { ramp(4) to ramp(4, beside = true) } ?: when {
        b.clear -> intArrayOf(0xFF9CC5FF.toInt(), 0xFFB9D7FF.toInt(), 0xFFDCECFF.toInt(), Color.WHITE) to
            intArrayOf(0xFFFFB35C.toInt(), 0xFFFFC477.toInt(), 0xFFFFD9A3.toInt(), 0xFFFFEED2.toInt())
        b.light -> intArrayOf(0xFF8DB8FF.toInt(), 0xFF3F83F2.toInt(), 0xFF1A62D6.toInt(), 0xFF0C3C97.toInt()) to
            intArrayOf(0xFFFFC98A.toInt(), 0xFFF59431.toInt(), 0xFFDD6B06.toInt(), 0xFFA34500.toInt())
        else -> intArrayOf(0xFF1A48B8.toInt(), 0xFF2F7BFF.toInt(), 0xFF4FB2FF.toInt(), 0xFF8DEBFF.toInt()) to
            intArrayOf(0xFF9A3A06.toInt(), 0xFFF0760E.toInt(), 0xFFFFAE2B.toInt(), 0xFFFFE38C.toInt())
    }

    /** One row of cells. Lit as far as the speed goes, and one more where it was at its fastest. */
    private fun cellRow(x: Float, y: Float, cw: Float, ch: Float, pitch: Float, all: List<Float>, ramp: IntArray) {
        val gap = 4f
        val n = max(6, ((cw + gap) / pitch).roundToInt())
        val one = (cw - (n - 1) * gap) / n
        val now = level(all.lastOrNull() ?: 0f)
        // Anything at all lights the first cell; only silence leaves them dark.
        val lit = if (now <= 0f) 0 else max(1, (now * n + 0.02f).toInt())
        // With a dark one between them, so that it is seen for what it is.
        val best = level(all.maxOrNull() ?: 0f).let { if (it <= now * 1.01f) -1 else max(ceil(it * n).toInt() - 1, lit + 1).coerceAtMost(n - 1) }
        fun at(j: Int) = x + j * (one + gap)
        b.glow(8f, 0.5f) { soft -> for (j in max(0, lit - 9) until lit) c.drawRoundRect(RectF(at(j), y, at(j) + one, y + ch), 3f, 3f, soft(mix(ramp, j / (n * 0.86f)))) }
        for (j in 0 until n) b.box(at(j), y, one, ch, 3f, when {
            j == best && j >= lit -> ramp.last()
            j < lit -> mix(ramp, j / (n * 0.86f))
            else -> empty
        })
    }

    private fun cells() {
        if (two) {
            val z = if (wide) 46f else if (small) 38f else 42f
            val between = if (small) 26f else 30f
            val gap = 16f
            val tall = (h - 2 * p - between) / 2f - z * CAP - gap
            for (i in 0..1) {
                val base = p + i * (z * CAP + gap + tall + between) + z * CAP
                val color = if (i == 0) blue else amber
                val v = if (i == 0) d.down else d.up
                val unit = if (i == 0) d.downUnit else d.upUnit
                if (!d.online) {
                    if (i == 0) b.text(tr("Offline"), p - z * 0.04f, base, z, b.fg, 600, spacing = -0.025f)
                    else b.text(d.last, p, base, BODY, b.fg2, room = w - 2 * p)
                } else if (small) flow(v, unit, p, base, z, i == 1, color)
                else {
                    b.arrow(p + 9f, base - NAME * CAP / 2f, 20f, i == 1, color)
                    val taken = rateWidth(v, unit, z)
                    rate(v, unit, w - p - taken, base, z)
                    b.text(if (i == 0) tr("Download") else tr("Upload"), p + 29f, base, NAME, b.fg, 500, room = w - 2 * p - taken - 45f)
                }
                cellRow(p, base + gap, w - 2 * p, tall, 14.5f, if (i == 0) d.downs else d.ups, if (i == 0) ramps.first else ramps.second)
            }
            return
        }
        // One row of the Home screen: the words beside their cells.
        val tall = 30f
        val z = if (small) 30f else 34f
        val gap = h - 2 * p - 2 * tall
        val downUnit = if (small) d.downUnit.take(1) else d.downUnit
        val upUnit = if (small) d.upUnit.take(1) else d.upUnit
        // Kept for the longest speed there is, so the cells do not shift from second to second.
        val words = if (d.online) max(flowWidth("00.0", if (small) "M" else MBPS, z), max(flowWidth(d.down, downUnit, z), flowWidth(d.up, upUnit, z)))
        else max(b.width(tr("Offline"), z, 600, -0.025f), b.width(last(w - 2 * p - 150f) { b.width(it, LEAST) }, LEAST)).coerceAtMost(w - 2 * p - 120f)
        for (i in 0..1) {
            val y = p + i * (tall + gap)
            val base = y + tall / 2f + z * CAP / 2f
            if (!d.online) {
                if (i == 0) b.text(tr("Offline"), p, base, z, b.fg, 600, spacing = -0.025f, room = words)
                else b.text(last(words) { b.width(it, LEAST) }, p, y + tall / 2f + LEAST * CAP / 2f, LEAST, b.fg2, room = words)
            } else if (i == 0) flow(d.down, downUnit, p, base, z, false, blue) else flow(d.up, upUnit, p, base, z, true, amber)
            val x = p + words + if (small) 14f else 22f
            cellRow(x, y, w - p - x, tall, if (small) 12.5f else 14.5f, if (i == 0) d.downs else d.ups, if (i == 0) ramps.first else ramps.second)
        }
    }

    // ---------------------------------------------------------------- terminal

    private val greens = b.tones?.ramp(3) ?: when {
        b.clear -> intArrayOf(0xFF8CE8B4.toInt(), 0xFFB9F5D2.toInt(), 0xFFEFFFF6.toInt())
        b.light -> intArrayOf(0xFF7CCB9F.toInt(), 0xFF1C9A55.toInt(), 0xFF0A5A2E.toInt())
        else -> intArrayOf(0xFF0E5C34.toInt(), 0xFF1FBF6B.toInt(), 0xFF7DFFB2.toInt())
    }
    private val golds = b.tones?.ramp(3, beside = true) ?: when {
        b.clear -> intArrayOf(0xFFFFC477.toInt(), 0xFFFFD9A3.toInt(), 0xFFFFF1DC.toInt())
        b.light -> intArrayOf(0xFFEDB565.toInt(), 0xFFD07A10.toInt(), 0xFF8F4B00.toInt())
        else -> intArrayOf(0xFF7A4A08.toInt(), 0xFFE8951C.toInt(), 0xFFFFD98A.toInt())
    }

    /** The last minute in dots: download up from the middle, upload down from it. */
    private fun dots(x0: Float, x1: Float, y0: Float, y1: Float) {
        val grid = if (small) 6.4f else 6.6f
        val r = 2.35f
        val cols = ((x1 - x0 - 2 * r) / grid).toInt() + 1
        val rows = ((y1 - y0 - 2 * r - 2f) / grid).toInt() + 1
        // What is left over of the width goes between the dots, so both edges are met.
        val dx = (x1 - x0 - 2 * r) / (cols - 1)
        val dy = (y1 - y0 - 2 * r - 2f) / (rows - 1)
        val above = (rows * 0.6f).roundToInt()
        val under = rows - above
        val mid = y0 + r + (above - 1) * dy + dy / 2f + 1f
        fun half(all: List<Float>, room: Int, dir: Float, ramp: IntArray) {
            val v = series(all, cols)
            val top = top(all)
            fun each(from: Int, tip: Boolean, body: (Float, Float, Int) -> Unit) {
                for (i in from until cols) {
                    val n = if (d.online) max(1, (room * v[i] / top).roundToInt()).coerceAtMost(room) else 1
                    for (j in (if (tip) max(0, n - 2) else 0) until n) body(x0 + r + i * dx, mid - dir * (dy * (j + 0.5f) + 1f), if (d.online) mix(ramp, j / max(1f, room - 1f)) else b.fade(b.fg2, 0.5f))
                }
            }
            if (d.online && dir > 0f && (v.takeLast(20).maxOrNull() ?: 0f) > 0f) b.glow(5f, 0.6f) { soft -> each(max(0, cols - 20), true) { x, y, color -> c.drawCircle(x, y, r, soft(color)) } }
            each(0, false) { x, y, color -> b.dot(x, y, r, color) }
        }
        half(d.downs, above, 1f, greens)
        half(d.ups, under, -1f, golds)
    }

    private fun terminal() {
        val ink = b.tones?.fg ?: when { b.clear -> b.fg; b.light -> 0xFF10251A.toInt(); else -> 0xFFEAFFF3.toInt() }
        val quiet = b.tones?.fg2 ?: when { b.clear -> b.fg2; b.light -> 0xFF5F7167.toInt(); else -> 0xFF8FA99B.toInt() }
        val green = if (b.light) greens[1] else greens[2]
        val gold = if (b.clear) golds[0] else golds[1]
        /** Arrow, figure and unit on one line. */
        fun said(v: String, unit: String, x: Float, base: Float, z: Float, isUp: Boolean, color: Int): Float {
            val s = z * 0.58f
            b.arrow(x + s * 0.4f, base - z * CAP / 2f, s, isUp, color)
            val at = x + s * 0.8f + 11f
            val n = mono(v, at, base, z, ink, true, spacing = -0.03f)
            return at + n + 9f + mono(unit, at + n + 9f, base, LEAST, quiet) - x
        }
        if (!two) {
            // No frame at one row: there the corners are as good as round.
            val downUnit = if (small) d.downUnit.take(1) else d.downUnit
            val upUnit = if (small) d.upUnit.take(1) else d.upUnit
            val z = 28f
            val base = p + z * CAP + 4f
            val foot = h - p - 4f
            val taken = if (d.online) max(z * 0.464f + 20f + monoWidth("0000", z, -0.03f) + monoWidth(if (small) "M" else MBPS, LEAST),
                max(said(d.down, downUnit, p, base, z, false, green), said(d.up, upUnit, p, foot, z, true, gold)))
            else {
                val room = if (small) 132f else 220f
                max(mono(tr("Offline"), p, base, z, ink, true, room = room), mono(last(room) { monoWidth(it, LEAST) }, p, foot, LEAST, quiet, room = room))
            }
            dots(p + taken + if (small) 14f else 22f, w - p, p, h - p)
            return
        }
        // The frame, with the names set into its top line.
        val m = 17f
        val r = max(20f, (if (b.corner > 0f) b.corner else 48f) - m)
        val name = "net"
        val from = m + r + 4f
        val gap = monoWidth(name, 22f) + 20f
        val via = if (small || !d.online) "" else d.net
        val end = w - m - r - 4f
        val sign = if (via.isEmpty()) 0f else monoWidth(via, 22f) + 20f
        c.drawPath(Path().apply {
            moveTo(from + gap, m); lineTo(end - sign, m)
            if (via.isNotEmpty()) moveTo(end, m)
            lineTo(w - m - r, m); quadTo(w - m, m, w - m, m + r)
            lineTo(w - m, h - m - r); quadTo(w - m, h - m, w - m - r, h - m)
            lineTo(m + r, h - m); quadTo(m, h - m, m, h - m - r)
            lineTo(m, m + r); quadTo(m, m, m + r, m); lineTo(from, m)
        }, b.stroke(b.fade(quiet, if (b.clear) 0.6f else 0.45f), 2f))
        val set = m + 22f * 0.36f
        mono(name, from + 10f, set, 22f, green, true)
        if (via.isNotEmpty()) mono(via, end - sign + 10f, set, 22f, quiet)
        val x0 = m + 17f
        val x1 = w - m - 17f
        val foot = h - m - 24f
        if (!d.online) {
            val z = if (wide) 44f else 36f
            val base = m + 28f + z * CAP
            mono(tr("Offline"), x0, base, z, ink, true, room = x1 - x0)
            mono(last(x1 - x0) { b.width(it, LEAST + 1f) }, x0, foot, 22f, quiet, room = x1 - x0)
            dots(x0, x1, base + 24f, foot - 22f * CAP - 24f)
        } else if (wide) {
            val x = w - 196f
            val room = x1 - x
            dots(x0, x - 24f, m + 25f, h - m - 19f)
            val z = 44f
            val base = m + 30f + z * CAP
            fun unit(s: String, y: Float, isUp: Boolean, color: Int) {
                b.arrow(x + 8f, y - 22f * CAP / 2f, 17f, isUp, color)
                mono(s, x + 25f, y, 22f, quiet)
            }
            mono(d.down, x - 2f, base, z, ink, true, room = room, spacing = -0.034f)
            unit(d.downUnit, base + 14f + 22f * CAP, false, green)
            mono(tr("peak {0}", peak(d.downs, d.downUnit)), x, base + 2 * (14f + 22f * CAP), 22f, quiet, room = room)
            mono(d.up, x - 2f, foot - 22f * CAP - 14f, z - 8f, ink, true, room = room, spacing = -0.034f)
            unit(d.upUnit, foot, true, gold)
        } else {
            val z = if (small) 36f else 40f
            val z2 = 28f
            val base = m + 27f + z * CAP
            val a = said(d.down, d.downUnit, x0, base, z, false, green)
            val e = said(d.up, d.upUnit, x0, foot, z2, true, gold)
            if (!small) {
                mono(tr("peak {0}", peak(d.downs, d.downUnit)), x1, base, 22f, quiet, align = Paint.Align.RIGHT, room = x1 - x0 - a - 14f)
                mono(tr("peak {0}", peak(d.ups, d.upUnit)), x1, foot, 22f, quiet, align = Paint.Align.RIGHT, room = x1 - x0 - e - 14f)
            }
            dots(x0, x1, base + 20f, foot - z2 * CAP - 20f)
        }
    }

    // ---------------------------------------------------------------- head-up display

    private val ice = b.tones?.accent ?: when { b.clear -> Color.WHITE; b.light -> 0xFF1A62D6.toInt(); else -> 0xFF57C8FF.toInt() }
    private val ember = b.tones?.beside ?: when { b.clear -> 0xFFFFC477.toInt(); b.light -> 0xFFDD6B06.toInt(); else -> 0xFFFFA23A.toInt() }
    private val hint = b.tones?.fg2 ?: when { b.clear -> b.fg2; b.light -> 0xFF5A6B88.toInt(); else -> 0xFF8FB9D0.toInt() }
    private val hudInk = b.tones?.fg ?: if (b.light) 0xFF0E1B33.toInt() else b.fg

    private fun arc(cx: Float, cy: Float, r: Float, from: Float, sweep: Float, paint: Paint) =
        c.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), from, sweep, false, paint)

    private fun flat(color: Int, width: Float) = b.stroke(color, width).apply { strokeCap = Paint.Cap.BUTT }

    /** The dial: download in blocks and upload in a fine line inside them. With [minute], a spoke for each second round it. */
    private fun dial(cx: Float, cy: Float, r: Float, minute: Boolean) {
        val s = r / 129f
        val a0 = 135f
        val sweep = 270f
        val outer = if (minute) r - 43f * s else r - 8f
        val thick = if (minute) 15f * s else 13f
        val blocks = if (minute) 44 else 26
        val lit = if (down <= 0f) 0 else max(1, (blocks * down).roundToInt())
        val gap = if (minute) 1.6f else 3f
        fun block(i: Int, paint: Paint) = arc(cx, cy, outer, a0 + sweep * i / blocks + gap / 2f, sweep / blocks - gap, paint)
        val inner = if (minute) r - 58f * s else outer - thick / 2f - 7f
        val fine = if (minute) 5f * s else 5f
        fun spoke(i: Int, v: Float, paint: Paint) {
            val a = (-90f + 360f * (i + 0.5f) / MINUTE) * PI.toFloat() / 180f
            val from = r - 25f * s
            val to = from + (5f + 19f * v) * s
            line(cx + from * cos(a), cy + from * sin(a), cx + to * cos(a), cy + to * sin(a), paint)
        }
        val v = if (minute) series(d.downs, MINUTE).map { (it / top(d.downs)).coerceIn(0f, 1f) } else emptyList()
        if (down > 0f || up > 0f) b.glow(6f, 0.7f) { soft ->
            fun lamp(color: Int, width: Float) = soft(color).apply { style = Paint.Style.STROKE; strokeWidth = width }
            if (minute) for (i in 45 until MINUTE) if (v[i] > 0f) spoke(i, v[i], lamp(ice, 3.4f * s))
            for (i in 0 until lit) block(i, lamp(ice, thick))
            if (up > 0f) arc(cx, cy, inner, a0, max(3f, sweep * up), lamp(ember, fine))
        }
        if (minute) {
            for (i in 0 until MINUTE) spoke(i, v[i], flat(b.fade(ice, if (!d.online) 0.25f else 0.25f + 0.75f * (i / MINUTE.toFloat()).pow(1.4f)), 3.4f * s))
            c.drawCircle(cx, cy, r - 29f * s, flat(b.fade(ice, 0.35f), 1.2f))
        }
        for (i in 0 until blocks) block(i, flat(if (i < lit) ice else b.fade(ice, if (b.light) 0.16f else 0.18f), thick))
        arc(cx, cy, inner, a0, sweep, flat(b.fade(ice, 0.3f), 1.4f))
        val e = max(3f, sweep * up)
        if (up > 0f) arc(cx, cy, inner, a0, e, flat(ember, fine))
        if (!minute) return
        for (a in listOf(a0, a0 + sweep)) (a * PI.toFloat() / 180f).let { q ->
            line(cx + (r - 32f * s) * cos(q), cy + (r - 32f * s) * sin(q), cx + (r - 64f * s) * cos(q), cy + (r - 64f * s) * sin(q), flat(b.fade(ice, 0.7f), 2f))
        }
        // A small pointer where the upload ends, where there is room for one beside the figure.
        if (!small && up > 0.12f) {
            c.save()
            val q = (a0 + e) * PI.toFloat() / 180f
            c.translate(cx + (inner - 9f * s) * cos(q), cy + (inner - 9f * s) * sin(q))
            c.rotate(a0 + e)
            c.scale(s, s)
            c.drawPath(Path().apply { moveTo(0f, 0f); lineTo(-9f, -5f); lineTo(-9f, 5f); close() }, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ember })
            c.restore()
        }
    }

    /** The last minute in blocks of [rows], the newest three the brightest. */
    private fun columns(x0: Float, x1: Float, y0: Float, y1: Float, all: List<Float>, color: Int, rows: Int) {
        val n = ((x1 - x0) / 9f).toInt().coerceIn(6, 30)
        val v = series(all, n)
        val top = top(all)
        val step = (x1 - x0 + 2.6f) / n
        val tall = (y1 - y0 - 3f * (rows - 1)) / rows
        for (i in 0 until n) {
            val on = if (v[i] <= 0f) 0 else max(1, (rows * v[i] / top).roundToInt()).coerceAtMost(rows)
            for (j in 0 until rows) b.box(
                x0 + step * i, y1 - (j + 1) * tall - j * 3f, step - 2.6f, tall, 1f,
                b.fade(color, if (j < on) (if (i > n - 4) 1f else 0.62f) else 0.14f),
            )
        }
    }

    /** The line that ties a reading to the dial: a bend at its left end, and a mark at its right. */
    private fun rule(x0: Float, x1: Float, y: Float, bend: Float, color: Int) {
        c.drawPath(Path().apply { moveTo(x0 - 16f, y + bend); lineTo(x0, y); lineTo(x1, y) }, b.stroke(b.fade(color, 0.6f), 1.8f).apply { strokeCap = Paint.Cap.BUTT; strokeJoin = Paint.Join.MITER })
        b.box(x1 - 26f, y - 2.5f, 26f, 5f, 0f, color)
    }

    /** A breath of its colour over the tile, whatever colour that is. */
    private fun air(cx: Float, cy: Float) {
        if (b.clear) return
        val inside = if (b.light) b.fade(ice, 0f) else b.fade(ice, 0.17f)
        val outside = if (b.light) b.fade(ice, 0.1f) else b.fade(ice, 0.02f)
        c.drawRect(0f, 0f, w, h, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(cx, cy, max(w, h) * 0.75f, intArrayOf(inside, outside), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        })
    }

    private fun headUp() {
        if (!two) return headUpRow()
        val r = if (small) min(w / 2f - 13f, h / 2f - 15f) else h / 2f - 15f
        val cx = if (small) w / 2f else r + 15f
        val mid = h / 2f
        val s = r / 129f
        air(cx, mid)
        dial(cx, mid, r, minute = true)
        // The figure inside the dial, with its unit under it and at 2x2 the upload under that.
        val hole = 2 * (r - 66f * s)
        if (!d.online) {
            val at = d.lastAt.isNotEmpty()
            mono(tr("Offline"), cx, mid + (if (at) -3f else 9f), 27f, hudInk, true, Paint.Align.CENTER, room = hole - 8f)
            if (at) mono(d.lastAt, cx, mid + 24f, LEAST, hint, align = Paint.Align.CENTER, room = hole - 16f)
        } else {
            val z = if (small) 34f else 44f
            val y = if (small) mid - 17f else mid
            mono(d.down, cx - 1f, y + z * 0.36f - 4f, z, hudInk, true, Paint.Align.CENTER, room = hole, spacing = -0.04f)
            mono(d.downUnit, cx, y + z * 0.36f + 27f, LEAST, hint, align = Paint.Align.CENTER)
            if (small) {
                val n = monoWidth(d.up, 22f) + if (d.upUnit == d.downUnit) 0f else 2f + monoWidth("K", LEAST)
                val x = cx - (n + 19f) / 2f
                b.arrow(x + 6f, mid + 47f, 15f, true, ember)
                val said = mono(d.up, x + 19f, mid + 55f, 22f, hudInk, true)
                if (d.upUnit != d.downUnit) mono(d.upUnit.take(1), x + 21f + said, mid + 55f, LEAST, hint)
            }
        }
        if (small) return
        val x0 = cx + r + if (wide) 26f else 16f
        val x1 = w - p
        val tall = (h - 2 * p - 24f) / 2f
        val top = p + 6f
        val low = h - p - 6f
        if (wide) {
            rule(x0, x1, top, 16f, ice)
            rule(x0, x1, low, -16f, ember)
            fun reading(y: Float, name: String, said: String, strong: Boolean, all: List<Float>, color: Int) {
                val base = y + 22f * CAP
                val taken = mono(said, x1, base, 22f, if (strong) hudInk else hint, strong, Paint.Align.RIGHT)
                mono(name, x0, base, 22f, hint, spacing = 0.08f, room = x1 - x0 - taken - 12f)
                columns(x0, x1, base + 15f, y + tall - 24f, all, color, 5)
            }
            val upSaid = d.up + if (d.upUnit == d.downUnit) "" else d.upUnit.take(1)
            reading(p + 24f, tr("DOWN"), if (d.online) tr("peak {0}", peak(d.downs, d.downUnit)) else "–", false, d.downs, ice)
            reading(p + tall + 24f, tr("UP"), if (d.online) upSaid else "–", true, d.ups, ember)
        } else {
            rule(x0, x1, top, 16f, ice)
            rule(x0, x1, low, -16f, ember)
            fun reading(y: Float, name: String, v: String, unit: String) {
                mono(name, x0, y + LEAST * CAP, LEAST, hint, spacing = 0.08f, room = x1 - x0)
                val base = y + LEAST * CAP + 14f + 32f * CAP
                val n = mono(v, x0 - 1f, base, 32f, hudInk, true, spacing = -0.035f)
                if (unit != d.downUnit) mono(unit.take(1), x0 + n + 4f, base, LEAST, hint)
            }
            val best = SpeedProvider.rate(d.downs.maxOrNull() ?: 0f)
            reading(p + 24f, tr("UP"), if (d.online) d.up else "–", if (d.online) d.upUnit else d.downUnit)
            reading(p + tall + 24f, tr("PEAK"), if (d.online) best.first else "–", if (d.online && best.first != "0") best.second else d.downUnit)
        }
    }

    private fun headUpRow() {
        val r = (h - 2 * p) / 2f + 3f
        val cx = p + r - 3f
        // The dial is open at its foot, so it stands a little lower than its middle to look level.
        val cy = h / 2f + 4f
        air(cx, h / 2f)
        dial(cx, cy, r, minute = false)
        b.arrow(cx, cy, 17f, false, ice)
        val x = cx + r + if (small) 14f else 22f
        val z = 30f
        val z2 = 24f
        val base = p + z * CAP + 5f
        val foot = h - p - 5f
        if (!d.online) {
            val room = if (small) w - p - x else min(w - p - x, 230f)
            val a = mono(tr("Offline"), x, base, z - 2f, hudInk, true, room = room)
            val e = mono(last(room) { monoWidth(it, LEAST) }, x, foot, LEAST, hint, room = room)
            if (!small) columns(x + max(a, e) + 26f, w - p, p + 4f, h - p - 4f, emptyList(), ice, 6)
            return
        }
        fun said(v: String, unit: String, y: Float, size: Float, color: Int, isUp: Boolean): Float {
            val mark = 20f
            if (isUp) b.arrow(x + 7f, y - size * CAP / 2f, 16f, true, color)
            val n = mono(v, x + if (isUp) mark else 0f, y, size, hudInk, true, spacing = -0.035f)
            val at = (if (isUp) mark else 0f) + n + 8f
            return at + mono(if (small) unit.take(1) else unit, x + at, y, LEAST, hint)
        }
        val widest = max(monoWidth("0000", z, -0.035f), 20f + monoWidth("0000", z2, -0.035f)) + 8f + monoWidth(if (small) "M" else MBPS, LEAST)
        val taken = max(widest, max(said(d.down, d.downUnit, base, z, ice, false), said(d.up, d.upUnit, foot, z2, ember, true)))
        if (small) return
        val from = x + taken + 26f
        rule(from + 16f, w - p, p + 2.5f, 16f, ice)
        columns(from + 16f, w - p, p + 15f, h - p, d.downs, ice, 5)
    }

    // ---------------------------------------------------------------- phone and world

    private fun handset(x: Float, y: Float, pw: Float, ph: Float, line: Float = pw * 0.055f) {
        b.box(x + line / 2f, y + line / 2f, pw - line, ph - line, pw * 0.2f, b.fade(empty, 0.7f))
        c.drawRoundRect(RectF(x + line / 2f, y + line / 2f, x + pw - line / 2f, y + ph - line / 2f), pw * 0.2f, pw * 0.2f, b.stroke(b.fg, line))
        b.box(x + pw * 0.36f, y + pw * 0.17f, pw * 0.28f, max(2f, pw * 0.075f), pw, b.fg)
    }

    private fun globe(cx: Float, cy: Float, r: Float, line: Float = r * 0.066f) {
        val q = r - line / 2f
        val pen = b.stroke(b.fg, line).apply { strokeCap = Paint.Cap.BUTT }
        b.dot(cx, cy, q, b.fade(empty, 0.7f))
        c.drawCircle(cx, cy, q, pen)
        c.drawPath(Path().apply {
            addOval(RectF(cx - q * 0.45f, cy - q, cx + q * 0.45f, cy + q), Path.Direction.CW)
            val k = q * 0.5f
            val e = sqrt(q * q - k * k)
            moveTo(cx - q, cy); lineTo(cx + q, cy)
            moveTo(cx - e, cy - k); lineTo(cx + e, cy - k)
            moveTo(cx - e, cy + k); lineTo(cx + e, cy + k)
        }, pen)
    }

    /**
     * Data on its way from [from] to [to], growing as it gets there; the faster it goes, the closer
     * together. Along a line at [across], which stands upright with [tall]. With nothing on its way
     * only the path is left.
     */
    private fun beads(from: Float, to: Float, across: Float, r: Float, level: Float, color: Int, tall: Boolean = false) {
        val length = abs(to - from)
        val most = max(3, (length / (r * 2.45f)).toInt() + 1)
        val n = if (level <= 0f) most else (3 + (most - 3) * level).roundToInt().coerceIn(3, most)
        for (i in 0 until n) {
            val q = i / (n - 1f)
            val at = from + (to - from) * q
            val size = if (level <= 0f) r * 0.34f else r * (0.42f + 0.58f * q)
            val ink = b.fade(color, if (level <= 0f) 0.35f else 0.22f + 0.78f * q)
            if (tall) b.dot(across, at, size, ink) else b.dot(at, across, size, ink)
        }
    }

    private fun world() {
        if (!two) return worldRow()
        if (small) {
            val r = min(70f, w * 0.26f)
            globe(w / 2f, -4f, r)
            val pw = 88f
            handset(w / 2f - pw / 2f, h - 66f, pw, 190f)
            val a = r + 10f
            val e = h - 80f
            val middle = (a + e) / 2f
            if (!d.online) {
                b.text(tr("Offline"), w / 2f, middle - 1f, 34f, b.fg, 600, Paint.Align.CENTER, room = w - 2 * p, spacing = -0.025f)
                b.text(d.last, w / 2f, middle + 14f + LEAST * CAP, LEAST, b.fg2, align = Paint.Align.CENTER, room = w - 2 * p)
                return
            }
            beads(a + 6f, e - 6f, w / 2f - 15f, 6.4f, down, blue, tall = true)
            beads(e - 5f, a + 5f, w / 2f + 15f, 5.2f, up, slate, tall = true)
            val room = w / 2f - 36f - 18f
            fun side(v: String, unit: String, x: Float, align: Paint.Align) {
                b.text(v, x, middle + 2f, 38f, b.fg, 600, align, room = room, spacing = -0.025f)
                b.text(unit, x, middle + 15f + LEAST * CAP, LEAST, b.fg2, align = align, room = room)
            }
            side(d.down, d.downUnit, w / 2f - 36f, Paint.Align.RIGHT)
            side(d.up, d.upUnit, w / 2f + 36f, Paint.Align.LEFT)
            return
        }
        val tall = if (wide) h - 2 * p else 180f
        val pw = tall * 0.5f
        val r = if (wide) tall * 0.36f else 58f
        val mid = h / 2f
        handset(p, (h - tall) / 2f, pw, tall)
        globe(w - p - r, mid, r)
        val pad = if (wide) 24f else 18f
        val x0 = p + pw + pad
        val x1 = w - p - 2 * r - pad
        val centre = (x0 + x1) / 2f
        val z = if (wide) 52f else 34f
        val z2 = if (wide) 37.5f else 28f
        if (!d.online) {
            b.text(tr("Offline"), centre, mid - 27f, if (wide) 46f else 34f, b.fg, 600, Paint.Align.CENTER, room = x1 - x0, spacing = -0.025f)
            silence(x0 + 2f, x1 - 2f, mid)
            b.text(last(x1 - x0) { b.width(it, LEAST) }, centre, mid + 27f + BODY * CAP, BODY, b.fg2, align = Paint.Align.CENTER, room = x1 - x0)
            return
        }
        fun fit(v: String, unit: String, size: Float) = size * min(1f, (x1 - x0) / flowWidth(v, unit, size))
        beads(x1 - 7f, x0 + 7f, mid - 17f, if (wide) 7.4f else 6f, down, blue)
        beads(x0 + 7f, x1 - 7f, mid + 17f, if (wide) 6f else 5f, up, slate)
        flowMiddle(d.down, d.downUnit, centre, mid - 44f, fit(d.down, d.downUnit, z), false, blue)
        val under = fit(d.up, d.upUnit, z2)
        flowMiddle(d.up, d.upUnit, centre, mid + 44f + under * CAP, under, true, slate)
    }

    private fun worldRow() {
        if (small) {
            // The way between them above, and both speeds under it.
            val r = 23f
            handset(p + 2f, p, 26f, 2 * r, 2.6f)
            globe(w - p - r, p + r, r, 2.4f)
            val z = 27f
            val base = h - p
            if (!d.online) {
                silence(p + 42f, w - p - 2 * r - 12f, p + r)
                b.text("${tr("Offline")} · ${d.lastAt}".removeSuffix(" · "), w / 2f, base, 22f, b.fg, 500, Paint.Align.CENTER, room = w - 2 * p - 8f)
                return
            }
            beads(w - p - 2 * r - 14f, p + 44f, p + r - 9f, 5.4f, down, blue)
            beads(p + 44f, w - p - 2 * r - 14f, p + r + 9f, 4.6f, up, slate)
            flow(d.down, d.downUnit.take(1), p + 2f, base, z, false, blue)
            flow(d.up, d.upUnit.take(1), w - p - 2f - flowWidth(d.up, d.upUnit.take(1), z), base, z, true, slate)
            return
        }
        val r = (h - 2 * p) / 2f
        handset(p + 2f, p, r, 2 * r, 3.2f)
        globe(w - p - r, h / 2f, r, 3f)
        val x0 = p + 2f + r + 18f
        val x1 = w - p - 2 * r - 18f
        val centre = (x0 + x1) / 2f
        if (!d.online) {
            val n = max(b.text(tr("Offline"), centre, h / 2f - 7f, 32f, b.fg, 600, Paint.Align.CENTER, spacing = -0.025f, room = x1 - x0),
                b.text(d.last, centre, h / 2f + 11f + BODY * CAP, BODY, b.fg2, align = Paint.Align.CENTER, room = x1 - x0))
            silence(x0, centre - n / 2f - 16f, h / 2f)
            silence(centre + n / 2f + 16f, x1, h / 2f)
            return
        }
        // Each speed stands in the middle of its own way, which runs on at both sides of it.
        val z = 32f
        val n = max(flowWidth(d.down, d.downUnit, z), flowWidth(d.up, d.upUnit, z)) / 2f + 20f
        val gap = 2 * z * CAP / 3f + 5f
        fun lane(y: Float, isUp: Boolean) {
            val color = if (isUp) slate else blue
            flowMiddle(if (isUp) d.up else d.down, if (isUp) d.upUnit else d.downUnit, centre, y + z * CAP / 2f, z, isUp, color)
            val size = if (isUp) 5f else 6f
            val pace = if (isUp) up else down
            val left = listOf(x0 + size, centre - n)
            val right = listOf(centre + n, x1 - size)
            // One way in two halves, so the second goes on where the first left off.
            val halves = if (isUp) listOf(left, right) else listOf(right.reversed(), left.reversed())
            halves.forEachIndexed { i, (a, e) -> half(a, e, y, size, pace, color, i) }
        }
        lane(h / 2f - gap, false)
        lane(h / 2f + gap, true)
    }

    /** [beads] over one half of a way: the first half sets out small, the second arrives large. */
    private fun half(from: Float, to: Float, y: Float, r: Float, level: Float, color: Int, second: Int) {
        val most = max(2, (abs(to - from) / (r * 2.6f)).toInt() + 1)
        val n = if (level <= 0f) most else (2 + (most - 2) * level).roundToInt().coerceIn(2, most)
        for (i in 0 until n) {
            val q = (second + i / (n - 1f)) / 2f
            val x = from + (to - from) * i / (n - 1f)
            if (level <= 0f) b.dot(x, y, r * 0.34f, b.fade(color, 0.35f)) else b.dot(x, y, r * (0.42f + 0.58f * q), b.fade(color, 0.22f + 0.78f * q))
        }
    }

    // ---------------------------------------------------------------- streaks

    /** The same number between 0 and 1 for the same trail every time, so that it can be followed as it moves. */
    private fun chance(row: Int, k: Int, salt: Int): Float {
        var x = row * 374_761_393 + k * 668_265_263 + salt * 1_274_126_177
        x = (x xor (x ushr 13)) * 1_274_126_177
        return ((x xor (x ushr 16)) and 0xFFFF) / 65_536f
    }

    /**
     * Trails of light in [rows] between two heights, from [x0] to the edge. The faster, the longer
     * and the more of them. Download comes in to the left, upload goes out to the right, and every
     * second takes them all a step further.
     */
    private fun trails(x0: Float, y0: Float, y1: Float, rows: Int, level: Float, color: Int, isUp: Boolean, thick: Float, longest: Float) {
        // Nothing on its way: only where it would go.
        if (level <= 0f) return c.drawPath(Path().apply { moveTo(x0, (y0 + y1) / 2f); lineTo(w, (y0 + y1) / 2f) }, b.stroke(b.fade(color, 0.4f), 3f, floatArrayOf(0.5f, 9f)))
        // Where they begin beside the words they come out of nothing, rather than from behind an edge.
        if (x0 > 0f) b.fadeIn(x0, 46f) { trail(x0, y0, y1, rows, level, color, isUp, thick, longest) }
        else trail(x0, y0, y1, rows, level, color, isUp, thick, longest)
    }

    private fun trail(x0: Float, y0: Float, y1: Float, rows: Int, level: Float, color: Int, isUp: Boolean, thick: Float, longest: Float) {
        val slot = longest + 14f
        val pitch = if (rows > 1) (y1 - y0 - thick) / (rows - 1) else 0f
        for (row in 0 until rows) {
            val y = y0 + thick / 2f + row * pitch
            val step = d.tick * (0.31f + 0.22f * chance(row, 0, if (isUp) 5 else 4)) * slot
            val shift = chance(row, 7, 6) * slot + if (isUp) step else -step
            val first = floor((x0 - shift) / slot).toInt() - 1
            for (k in first..first + ((w - x0) / slot).toInt() + 3) {
                if (chance(row, k, 1) > 0.25f + 0.95f * level) continue
                val long = longest * (0.2f + 0.8f * level.pow(0.7f)) * (0.66f + 0.34f * chance(row, k, 2))
                val a = shift + k * slot + (slot - long) * chance(row, k, 3)
                val e = a + long
                if (e < x0 || a > w) continue
                val strong = b.fade(color, 0.55f + 0.45f * chance(row, k, 4))
                val gone = b.fade(color, 0f)
                c.drawRoundRect(RectF(a, y - thick / 2f, e, y + thick / 2f), thick / 2f, thick / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(a, 0f, e, 0f, if (isUp) gone else strong, if (isUp) strong else gone, Shader.TileMode.CLAMP)
                })
            }
        }
    }

    private fun streaks() {
        if (!d.online) {
            if (two) {
                val z = if (wide) 62f else 48f
                b.text(tr("Offline"), p - 1f, p + z * CAP, z, b.fg, 600, spacing = -0.025f, room = w - 2 * p)
                b.text(d.last, p, h - p, BODY, b.fg2, room = w - 2 * p)
                silence(0f, w, (p + z * CAP + h - p - BODY * CAP) / 2f)
            } else {
                val a = b.text(tr("Offline"), p + 2f, h / 2f - 7f, 32f, b.fg, 600, spacing = -0.025f)
                val e = b.text(d.last, p + 2f, h / 2f + 11f + BODY * CAP, BODY, b.fg2, room = w - 2 * p)
                silence(p + max(a, e) + 26f, w, h / 2f)
            }
            return
        }
        if (!two && small) {
            // The units in one letter: there is no room for them in full twice over.
            val z = 30f
            val base = p + z * CAP
            flow(d.down, d.downUnit.take(1), p, base, z, false, blue)
            flow(d.up, d.upUnit.take(1), w - p - flowWidth(d.up, d.upUnit.take(1), z), base, z, true, slate)
            trails(0f, base + 14f, base + 36f, 2, down, blue, false, 5f, 110f)
            trails(0f, base + 48f, base + 53f, 1, up, slate, true, 5f, 70f)
            return
        }
        if (!two) {
            val z = 36f
            val z2 = 30f
            val a = flow(d.down, d.downUnit, p, p + z * CAP, z, false, blue)
            val e = flow(d.up, d.upUnit, p, h - p, z2, true, slate)
            val x = p + max(max(a, e), flowWidth("00.0", MBPS, z)) + 22f
            trails(x, p, p + 45f, 5, down, blue, false, 5f, if (wide) 170f else 130f)
            trails(x, h - p - 16f, h - p, 2, up, slate, true, 5f, 80f)
            return
        }
        if (small) {
            val z = 54f * min(1f, (w - 2 * p) / flowWidth(d.down, d.downUnit, 54f))
            val z2 = 34f
            flow(d.down, d.downUnit, p, p + z * CAP, z, false, blue)
            flow(d.up, d.upUnit, p, h - p, z2, true, slate)
            val a = p + z * CAP + 22f
            val e = h - p - z2 * CAP - 22f
            val m = a + (e - a) * 0.7f
            trails(0f, a, m - 4f, 6, down, blue, false, 6f, 170f)
            trails(0f, m + 9f, e, 2, up, slate, true, 6f, 85f)
            return
        }
        val z = if (wide) 72f else 54f
        val z2 = if (wide) 50f else 38f
        val base = p + z * CAP
        val a = flow(d.down, d.downUnit, p, base, z, false, blue)
        val e = flow(d.up, d.upUnit, p, h - p, z2, true, slate)
        if (wide) {
            b.text(tr("Download"), p, base + 15f + 22f * CAP, 22f, b.fg2)
            val x = p + max(max(a, e), flowWidth("00.0", MBPS, z)) + 20f
            trails(x, p, h * 0.6f + 3f, 8, down, blue, false, 6.5f, 230f)
            trails(x, h - p - z2 * CAP, h - p, 3, up, slate, true, 6.5f, 105f)
        } else {
            trails(0f, base + 21f, h - p - z2 * CAP - 21f, 6, down, blue, false, 6.5f, 210f)
            trails(p + e + 20f, h - p - z2 * CAP, h - p, 3, up, slate, true, 6.5f, 90f)
        }
    }

    private companion object {
        const val P = 25f
        const val SIDE = 18f
        const val BODY = 23f
        const val NAME = 24f
        const val MINUTE = 60
        /** The unit that takes the most room. */
        val MBPS = SpeedProvider.rate(1f).second
    }
}
