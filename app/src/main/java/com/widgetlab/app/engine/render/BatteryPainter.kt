package com.widgetlab.app.engine.render

import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.trAbout
import com.widgetlab.app.engine.trCount
import com.widgetlab.app.engine.data.BatteryData
import com.widgetlab.app.engine.data.BatteryDevice
import com.widgetlab.app.engine.data.BatteryStretch
import com.widgetlab.app.engine.data.BoardJson
import com.widgetlab.app.engine.data.hourLabel
import com.widgetlab.app.engine.model.GraphicKind
import com.widgetlab.app.engine.render.BoardPainter.Companion.CAP
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The Battery widget's six styles, on [BoardPainter]'s canvas and in its units. Each one draws the
 * phone alone, or the phone with the earbuds, the watch or both, whichever are connected, and
 * makes room for them by itself; the Ribbon alone is `drawDrainRibbon`, which was here first.
 *
 * A level at or under [LOW] takes the warning colour. A word is drawn in two colours where the
 * edge of a fill runs through it, so it reads on both sides.
 */
internal class BatteryPainter(private val b: BoardPainter, private val d: BatteryData, private val kind: GraphicKind) {
    private val c = b.c
    private val w = b.w
    private val h = b.h
    private val two = b.two
    private val big = w >= 520f
    private val small = w < 400f
    private val ds = d.devices.take(2)
    private val n = ds.size
    private val v = d.level.coerceIn(0, 100)

    /** The Ribbon keeps its blue on live blur, as it has alone; the others go white there like every board. */
    private val white = b.clear && kind != GraphicKind.BATTERY_RIBBON
    private val acc = if (white) Color.WHITE else b.pal.accent
    private val fill = b.tones?.accent ?: when { white -> Color.WHITE; b.light -> acc; else -> 0xFF1F6AE8.toInt() }
    private val on = b.tones?.onAccent ?: if (white) 0xFF17345C.toInt() else Color.WHITE
    /** Low. In Dynamic Color the palette's second colour says it. */
    private val warn = b.tones?.beside ?: when { white -> 0xFFFFD9BD.toInt(); b.light -> 0xFFC24A00.toInt(); else -> 0xFFFF8A3D.toInt() }
    private val onWarn = b.tones?.run { onto(beside) } ?: when { white -> 0xFF3A1700.toInt(); b.light -> Color.WHITE; else -> 0xFF1A0D02.toInt() }
    /** The phone's own fill in Skyline and Bands: the warning once it is low, unless it is being seen to. */
    private val phoneLow = v <= LOW && !d.charging
    private val phoneFill = if (phoneLow) warn else fill
    private val phoneAcc = if (phoneLow) warn else acc
    private val onPhone = if (phoneLow) onWarn else on
    private val track = b.tones?.quiet ?: when { b.clear -> 0x3DFFFFFF; b.light -> 0x1A000000; else -> 0x29FFFFFF }
    private val fg = b.fg
    private val fg2 = b.fg2

    fun draw() {
        when (kind) {
            GraphicKind.BATTERY_SKYLINE -> skyline()
            GraphicKind.BATTERY_RING -> ring()
            GraphicKind.BATTERY_BANDS -> bands()
            GraphicKind.BATTERY_UNTIL -> until()
            GraphicKind.BATTERY_FIGURES -> figures()
            else -> ribbon()
        }
    }

    // ---------------------------------------------------------------- words

    /** Two lines that belong together: a strong one and a quiet one. */
    private class Pair2(val a: String, val b: String)

    private fun span(min: Int): String {
        // To ten minutes from an hour up: the estimate is no better than that.
        val m = if (min >= 60) (min + 5) / 10 * 10 else max(1, min)
        return when {
            m >= 24 * 60 -> if (m % 1440 >= 60) tr("{0}d {1}h", m / 1440, m % 1440 / 60) else tr("{0}d", m / 1440)
            m >= 60 -> if (m % 60 > 0) tr("{0}h {1}m", m / 60, m % 60) else tr("{0}h", m / 60)
            else -> tr("{0} min", m)
        }
    }

    private val left = when {
        d.full -> Pair2(trAbout("battery", "Full"), tr("charged"))
        d.charging -> d.leftMin?.let { Pair2(span(it), tr("to full")) } ?: Pair2(tr("Charging"), "")
        d.idle -> Pair2(tr("Days"), tr("left"))
        d.leftMin != null -> Pair2(span(d.leftMin), tr("left"))
        else -> Pair2(tr("Phone"), tr("on battery"))
    }
    private val leftLong = when {
        d.full -> tr("Fully charged")
        d.charging -> d.leftMin?.let { tr("Full in {0}", span(it)) } ?: tr("Charging")
        d.idle -> tr("Days left")
        d.leftMin != null -> tr("{0} left", span(d.leftMin))
        else -> tr("On battery")
    }
    private val leftShort = when {
        d.full -> trAbout("battery", "Full")
        d.charging -> d.leftMin?.let { if (it < 60) tr("{0} min", it) else tr("{0} to full", tr("{0}h", (it + 30) / 60)) } ?: tr("Charging")
        d.idle -> tr("Days left")
        d.leftMin != null -> tr("{0} left", if (d.leftMin < 60) tr("{0}m", d.leftMin) else tr("{0}h", (d.leftMin + 30) / 60))
        else -> ""
    }
    /** The time alone, for a place too narrow for the words in some language. */
    private val leftBare = if (d.full || d.idle || d.leftMin == null) leftShort
    else if (d.leftMin < 60) tr("{0} min", d.leftMin) else tr("{0}h", (d.leftMin + 30) / 60)
    private val screen = Pair2(if (d.screenMin > 0) span(d.screenMin) else "", if (d.screenMin > 0) tr("on screen") else "")
    private val screenLong = if (d.screenMin > 0) tr("{0} on screen", span(d.screenMin)) else ""
    private val since = if (d.chargedAt.isNotEmpty()) tr("Charged {0}", d.chargedAt) else screenLong

    /** For a language whose word is too long for a narrow column; the icon above it says the rest. */
    private fun nameShort(k: String) = if (k == BatteryDevice.BUDS) trAbout("short", "Earbuds") else name(k)
    private fun name(k: String) = when (k) { BatteryDevice.BUDS -> tr("Earbuds"); BatteryDevice.WATCH -> tr("Watch"); else -> tr("Phone") }

    // ---------------------------------------------------------------- pieces

    private fun lab(s: String, x: Float, y: Float, color: Int = fg, align: Paint.Align = L, room: Float = w, size: Float = LAB) =
        b.text(s, x, y, size, color, 600, align, room)

    private fun sub(s: String, x: Float, y: Float, color: Int = fg2, align: Paint.Align = L, room: Float = w, size: Float = SUB) =
        b.text(s, x, y, size, color, 400, align, room)

    /** The first of [lines] that fits in [room] at the smallest size a line is ever set. */
    private fun best(room: Float, weight: Int, vararg lines: String) =
        lines.firstOrNull { b.width(it, BoardPainter.LEAST, weight) <= room } ?: lines.last()

    private fun numWidth(z: Float, value: Int, unit: Boolean = true) =
        b.width("$value", z, 600, -0.03f) + if (unit) z * 0.03f + b.width("%", z * 0.5f, 600) else 0f

    /** A level, with a smaller percent sign after it unless told otherwise. Returns how wide it came out. */
    private fun num(x: Float, base: Float, z0: Float, value: Int, color: Int, unit: Boolean = true, align: Paint.Align = L, room: Float = w): Float {
        val all = numWidth(z0, value, unit)
        val z = if (all > room) z0 * room / all else z0
        val wide = min(all, room)
        val x0 = when (align) { Paint.Align.CENTER -> x - wide / 2f; Paint.Align.RIGHT -> x - wide; else -> x }
        b.text("$value", x0 - z * 0.03f, base, z, color, 600, spacing = -0.03f)
        if (unit) b.text("%", x0 + wide, base, z * 0.5f, color, 600, Paint.Align.RIGHT)
        return wide
    }

    private fun low(value: Int) = value <= LOW
    private fun lowInk(value: Int) = if (low(value) && !white) warn else fg

    /** A device's fill, the ink on it, and how strong it is beside the phone's. */
    private inner class Tone(k: String, value: Int) {
        val fill = if (low(value)) warn else this@BatteryPainter.fill
        val ink = if (low(value)) onWarn else on
        val strength = if (low(value)) 1f else if (k == BatteryDevice.BUDS) 0.9f else 0.8f
        val rest = b.fade(fill, 0.17f)
        val solid = b.fade(fill, strength)
    }

    /** Draws [body] twice: in [inside] where [x0]..[y1] is, and in [outside] around it. */
    private inline fun split(x0: Float, y0: Float, x1: Float, y1: Float, outside: Int, inside: Int, body: (Int) -> Unit) {
        if (outside == inside) return body(inside)
        // Around it in at most two strips, as a fill always spans its box one way or the other.
        val rects = if (y0 <= 0f && y1 >= h) listOf(RectF(0f, 0f, x0, h), RectF(x1, 0f, w, h))
        else listOf(RectF(0f, 0f, w, y0), RectF(x1, y0, w, h))
        for (r in rects) if (r.width() > 0f && r.height() > 0f) {
            c.save(); c.clipRect(r.left, r.top, r.right, r.bottom); body(outside); c.restore()
        }
        if (x1 > x0 && y1 > y0) { c.save(); c.clipRect(x0, y0, x1, y1); body(inside); c.restore() }
    }

    private fun line(path: Path, color: Int, width: Float) = c.drawPath(path, b.stroke(color, width))

    /** The phone, earbuds or watch, centred on [x], [y] and about [z] high. The phone shows a bolt while it charges. */
    private fun glyph(k: String, x: Float, y: Float, z: Float, color: Int) {
        when (k) {
            BatteryDevice.BUDS -> for (s in intArrayOf(-1, 1)) {
                val cx = x + s * z * 0.27f
                b.dot(cx, y - z * 0.22f, z * 0.2f, color)
                b.box(cx + if (s < 0) -z * 0.13f else -z * 0.05f, y - z * 0.25f, z * 0.18f, z * 0.75f, z * 0.09f, color)
            }
            BatteryDevice.WATCH -> {
                c.drawCircle(x, y, z * 0.31f, b.stroke(color, z * 0.095f))
                val strap = Path()
                for (s in intArrayOf(-1, 1)) strap.apply {
                    moveTo(x - z * 0.2f, y + s * z * 0.33f); lineTo(x - z * 0.15f, y + s * z * 0.52f)
                    lineTo(x + z * 0.15f, y + s * z * 0.52f); lineTo(x + z * 0.2f, y + s * z * 0.33f); close()
                }
                c.drawPath(strap, solid(color))
                line(Path().apply { moveTo(x, y - z * 0.13f); lineTo(x, y + z * 0.02f); lineTo(x + z * 0.1f, y + z * 0.02f) }, color, z * 0.085f)
            }
            else -> {
                val r = z * 0.14f
                c.drawRoundRect(RectF(x - z * 0.29f, y - z * 0.5f, x + z * 0.29f, y + z * 0.5f), r, r, b.stroke(color, z * 0.095f))
                if (d.charging) bolt(x, y, z * 0.56f, color)
                else line(Path().apply { moveTo(x - z * 0.07f, y + z * 0.31f); lineTo(x + z * 0.07f, y + z * 0.31f) }, color, z * 0.095f)
            }
        }
    }

    /** How wide [glyph] is. */
    private fun glyphW(k: String, z: Float) = z * when (k) { BatteryDevice.BUDS -> 0.98f; else -> 0.66f }

    private fun bolt(x: Float, y: Float, z: Float, color: Int) = c.drawPath(Path().apply {
        moveTo(x + z * 0.12f, y - z * 0.5f); lineTo(x - z * 0.3f, y + z * 0.08f); lineTo(x - z * 0.02f, y + z * 0.08f)
        lineTo(x - z * 0.12f, y + z * 0.5f); lineTo(x + z * 0.3f, y - z * 0.08f); lineTo(x + z * 0.02f, y - z * 0.08f); close()
    }, solid(color))

    private fun solid(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    /** The day in at most [most] stretches: the shortest neighbours join, never a charge with a drain. */
    private fun fit(all: List<BatteryStretch>, most: Int): List<BatteryStretch> {
        val s = all.filter { it.min > 0 }.toMutableList()
        while (s.size > most) {
            val i = (0 until s.size - 1).filter { s[it].up == s[it + 1].up }.minByOrNull { s[it].min + s[it + 1].min } ?: break
            s[i] = BatteryStretch(s[i].min + s[i + 1].min, s[i].change + s[i + 1].change, s[i].up)
            s.removeAt(i + 1)
        }
        return s
    }

    private fun rate(s: BatteryStretch) = max(0f, -s.change / s.min)
    private fun peak(s: List<BatteryStretch>) = max(s.filter { !it.up }.maxOfOrNull { rate(it) } ?: 0f, 0.0001f)

    // ---------------------------------------------------------------- ribbon

    /** The day as bars: how wide is how long, how bright is how fast it went, hollow is on the charger. */
    private fun bars(x0: Float, y: Float, bw: Float, bh: Float, r: Float, thin: Float, gap: Float) {
        val s = fit(d.day, max(3, ((bw + gap) / (thin + gap)).toInt()))
        if (s.isEmpty()) return b.box(x0, y, bw, bh, r, b.fade(acc, FLOOR))
        val total = s.sumOf { it.min }.toFloat()
        val room = bw - gap * (s.size - 1)
        val raw = s.map { max(thin * 0.5f, it.min / total * room) }
        val k = room / raw.sum()
        val peak = peak(s)
        val top = shiftL(acc, 0.07f)
        val foot = shiftL(acc, -0.05f)
        var x = x0
        for ((i, q) in s.withIndex()) {
            val a = raw[i] * k
            val rr = min(r, min(a, bh) / 2f)
            val strength = if (q.up) 0.2f else FLOOR + (1f - FLOOR) * rate(q) / peak
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, y, 0f, y + bh, b.fade(top, strength), b.fade(foot, strength), Shader.TileMode.CLAMP)
            }
            c.drawRoundRect(RectF(x, y, x + a, y + bh), rr, rr, p)
            if (q.up) c.drawRoundRect(RectF(x + 1.75f, y + 1.75f, x + a - 1.75f, y + bh - 1.75f), max(0f, rr - 1.75f), max(0f, rr - 1.75f), b.stroke(acc, 3.5f))
            x += a + gap
        }
    }

    /** A device's level standing up in a capsule, its icon at the top and its figure at the foot. */
    private fun capsule(x: Float, y: Float, cw: Float, ch: Float, k: String, value: Int, z0: Float, icon: Float, inset: Float) {
        val t = Tone(k, value)
        val top = y + ch * (1f - value / 100f)
        val z = if (value < 100) z0 else z0 * 0.82f
        var base = y + ch - inset
        val head = if (two) 14f else 7f
        // Off the edge of the fill, which would cut the figure through the middle.
        if (top > base - z * CAP - 5f && top < base + 4f) base = top - if (two) 9f else 2f
        val least = y + head + icon + (if (two) 4f else 3f) + z * CAP
        base = max(base, least)
        // With the icon in the way above, wholly on the fill instead, as low as the end allows.
        if (top > base - z * CAP && top < base) base = min(top + z * CAP + 2f, y + ch - 7f)
        c.save()
        c.clipPath(Path().apply { addRoundRect(RectF(x, y, x + cw, y + ch), CORNER, CORNER, Path.Direction.CW) })
        b.box(x, y, cw, ch, 0f, t.rest)
        b.box(x, top, cw, y + ch - top, 0f, t.solid)
        split(0f, top, w, h, fg, t.ink) { ink ->
            glyph(k, x + cw / 2f, y + head + icon / 2f, icon, ink)
            num(x + cw / 2f, base, z, value, ink, false, C)
        }
        c.restore()
    }

    private fun ribbon() {
        if (two) {
            val p = 25f
            val cw = if (big) 72f else if (small) 50f else 62f
            val g = if (big) 12f else if (small) 8f else 10f
            val x1 = w - p - n * cw - (n - 1) * g
            val rw = x1 - g - p
            val base = p + 62f * CAP
            val y: Float
            if (small) {
                num(p, base, 62f, v, fg, n < 2, room = rw)
                val y2 = base + 17f + SUB * CAP
                sub(if (n < 2) leftLong else leftShort, p, y2, room = rw)
                y = y2 + 20f
            } else {
                val tx = p + num(p, base, 62f, v, fg) + 16f
                val room = x1 - g - tx
                val long = big || n < 2
                lab(if (long) leftLong else left.a, tx, p + LAB * CAP, room = room)
                sub(if (long) screenLong else left.b, tx, base, room = room)
                y = base + 25f
            }
            bars(p, y, rw, h - p - y, CORNER, if (small) 17f else 20f, if (small) 5f else 6f)
            ds.forEachIndexed { i, q -> capsule(x1 + i * (cw + g), p, cw, h - 2 * p, q.kind, q.level, if (small) 28f else 34f, 32f, 14f) }
            return
        }
        val p = 18f
        val cw = if (big) 54f else if (small) 46f else 50f
        val g = 7f
        val x1 = w - p - n * cw - (n - 1) * g
        if (small) {
            num(p + 4f, p + 1f + 40f * CAP, 40f, v, fg, room = x1 - 14f - p)
            bars(p + 4f, 62f, x1 - 14f - p - 4f, 30f, 15f, 12f, 4f)
        } else {
            var x = p + 4f + num(p + 4f, 55f + 50f * CAP / 2f, 50f, v, fg) + 18f
            if (big) {
                val a = lab(leftLong, x, 49f, room = 160f)
                val e = sub(screenLong, x, 78f, room = 160f, size = LEAST_BODY)
                x += max(a, e) + 18f
            }
            bars(x, p, x1 - 14f - x, 74f, CORNER, 14f, 5f)
        }
        ds.forEachIndexed { i, q -> capsule(x1 + i * (cw + g), p, cw, 74f, q.kind, q.level, 23f, 20f, 12f) }
    }

    // ---------------------------------------------------------------- skyline

    /** The day's levels as points from [x0] to [x1]; a flat one while there is no day yet. */
    private fun sky(x0: Float, x1: Float, foot: Float, tall: Float): List<Pair<Float, Float>> {
        val l = if (d.levels.size >= 2) d.levels else listOf(v.toFloat(), v.toFloat())
        return l.mapIndexed { i, q -> x0 + (x1 - x0) * i / (l.size - 1) to foot - tall * q / 100f }
    }

    private fun skyline() {
        val g = 3f
        val cw = if (two) (if (big) 132f else if (small) 62f else 100f) else (if (big) 112f else if (small) 62f else 78f)
        val pw = w - n * (cw + g)
        val p = if (two) 25f else 22f
        b.box(0f, 0f, pw, h, 0f, b.fade(phoneAcc, 0.16f))
        fun area(pts: List<Pair<Float, Float>>) = b.curve(pts).apply { lineTo(pw, h); lineTo(pts.first().first, h); close() }
        if (two) {
            val path = area(sky(0f, pw, h, h))
            c.drawPath(path, solid(phoneFill))
            fun body(ink: Int) {
                val room = pw - 2 * p
                num(p, 227f, 62f, v, ink, pw > 190f, room = room)
                lab(if (!small) tr("Phone") else if (pw > 190f) best(room, 600, leftLong, leftShort, leftBare) else best(room, 600, leftShort, leftBare), p, h - p, ink, room = room, size = if (small) SUB else LAB)
                if (!small) sub(leftLong, p, p + SUB * CAP, ink, room = room)
            }
            if (fg == onPhone) body(fg) else {
                c.save(); c.clipOutPath(path); body(fg); c.restore()
                c.save(); c.clipPath(path); body(onPhone); c.restore()
            }
        } else if (small && n > 0) {
            // No room for a day, so the phone is a level like the others.
            val top = h * (1f - v / 100f)
            b.box(0f, top, pw, h - top, 0f, phoneFill)
            val z = if (n == 1) 50f else 44f
            split(0f, top, w, h, fg, onPhone) { num(pw / 2f + 3f, h / 2f + z * CAP / 2f, z, v, it, align = C, room = pw - 24f) }
        } else {
            val tx = p + num(p, 55f + 46f * CAP / 2f, 46f, v, fg) + 14f
            val words = if (big) max(lab(tr("Phone"), tx, 49f, room = 170f), sub(leftLong, tx, 78f, fg, room = 170f)) + 8f
            else if (d.charging) { bolt(tx + 4f, 55f, 30f, fg); 22f } else 6f
            val x0 = tx + words
            c.save()
            c.clipRect(0f, 0f, pw, h)
            b.fadeIn(x0, 46f) { c.drawPath(area(sky(x0, pw, h, h)), solid(phoneFill)) }
            c.restore()
        }
        ds.forEachIndexed { i, q ->
            val x = pw + g + i * (cw + g)
            val t = Tone(q.kind, q.level)
            val top = h * (1f - q.level / 100f)
            val last = i == n - 1
            b.box(x, 0f, cw, h, 0f, t.rest)
            b.box(x, top, cw, h - top, 0f, t.solid)
            split(0f, top, w, h, fg, t.ink) { ink ->
                if (two && small) {
                    val cx = x + cw / 2f - if (last) 3f else 0f
                    val base = if (top < 225f || top > 262f) h - p else top - 13f
                    glyph(q.kind, cx, 43f, 34f, ink)
                    num(cx, base, 34f, q.level, ink, false, C, cw - 12f)
                } else if (two) {
                    val xx = x + if (big) 20f else 12f
                    val room = cw - 2 * (xx - x)
                    glyph(q.kind, xx + glyphW(q.kind, 32f) / 2f, 41f, 32f, ink)
                    num(xx, 227f, 40f, q.level, ink, room = room)
                    lab(if (big) name(q.kind) else best(room, 600, name(q.kind), nameShort(q.kind)), xx, h - p, ink, room = room, size = if (big) LAB else LEAST_BODY)
                } else {
                    val cx = x + cw / 2f - if (last) 5f else 0f
                    // Off the edge of the fill: above it where that leaves the icon its room, else on it.
                    val base = if (top >= 92f) 88f else if (top > 69f) max(top - 4f, 66f) else max(88f, top + 30f * CAP + 3f)
                    glyph(q.kind, cx, if (base > 86f) 33f else 28f, if (base > 80f) 28f else 24f, ink)
                    num(cx, base, 30f, q.level, ink, false, C, cw - 18f)
                }
            }
        }
    }

    // ---------------------------------------------------------------- day ring

    private fun arc(cx: Float, cy: Float, r: Float, from: Float, sweep: Float, color: Int, width: Float) =
        c.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), from - 90f, sweep, false, b.stroke(color, width))

    /** The day bent round a dial, oldest at the top and clockwise to now; on the charger it runs thin. */
    private fun dial(cx: Float, cy: Float, r: Float, sw: Float, most: Int) {
        val s = fit(d.day, most)
        if (s.size < 2) return gauge(cx, cy, r, sw, v)
        val total = s.sumOf { it.min }.toFloat()
        fun deg(len: Float) = (len / r * 180f / PI).toFloat()
        val gap = deg(4.5f)
        val raw = s.map { max(it.min / total * 360f, 2 * deg(sw / 2f) + gap + 0.6f) }
        val k = 360f / raw.sum()
        val peak = peak(s)
        var a = 0f
        for ((i, q) in s.withIndex()) {
            val sweep = raw[i] * k
            val width = if (q.up) sw * 0.34f else sw
            val inset = deg(width / 2f) + gap / 2f
            arc(cx, cy, r, a + inset, max(0.3f, sweep - 2 * inset), if (q.up) acc else b.fade(acc, 0.32f + 0.68f * rate(q) / peak), width)
            a += sweep
        }
    }

    private fun gauge(cx: Float, cy: Float, r: Float, sw: Float, value: Int) {
        c.drawCircle(cx, cy, r, b.stroke(track, sw))
        val color = if (low(value)) warn else acc
        if (value >= 100) c.drawCircle(cx, cy, r, b.stroke(color, sw))
        else if (value > 0) arc(cx, cy, r, 0f, 3.6f * value, color, sw)
    }

    private fun ring() {
        fun facts(f: Pair2, x: Float, y: Float, z: Float, room: Float) {
            b.text(f.a, x - 1f, y, z, fg, 600, room = room, spacing = -0.02f)
            sub(f.b, x, y + if (z > 34f) 33f else 29f, room = room)
        }
        if (two) {
            val r = if (small) 111f else 119f
            val sw = 20f
            val cx = if (small) w / 2f else 144f
            val cy = 144f
            dial(cx, cy, r - sw / 2f, sw, if (small) 13 else 14)
            val inner = 2 * (r - sw) - 34f
            if (small && n > 0) {
                num(cx, 146f, 58f, v, fg, align = C, room = inner)
                sub(leftShort, cx, 96f, align = C, room = inner - 24f, size = LEAST_BODY)
                fun part(q: BatteryDevice) = glyphW(q.kind, 26f) + 6f + numWidth(26f, q.level, false)
                var x = cx - (ds.sumOf { part(it).toDouble() }.toFloat() + 16f * (n - 1)) / 2f
                for (q in ds) {
                    val iw = glyphW(q.kind, 26f)
                    glyph(q.kind, x + iw / 2f, 182f, 26f, lowInk(q.level))
                    num(x + iw + 6f, 191f, 26f, q.level, fg, false)
                    x += part(q) + 16f
                }
                return
            }
            val bare = !small && n == 0
            val down = if (bare) 22f else 0f
            num(cx, 154f + down, 62f, v, fg, align = C, room = inner)
            glyph("phone", cx, 85f + down, 28f, fg)
            if (!bare) sub(leftShort, cx, 188f, align = C, room = inner - 20f)
            if (small) return
            val e = w - 25f
            if (n == 0) {
                val z = if (big) 42f else 28f
                val f = listOf(left, screen).filter { it.a.isNotEmpty() }
                if (f.size == 1) facts(f[0], 295f, if (big) 142f else 141f, z, e - 295f)
                else f.forEachIndexed { i, q -> facts(q, 295f, if (big) 86f + 113f * i else 96f + 91f * i, z, e - 295f) }
                return
            }
            if (big) ds.forEachIndexed { i, q ->
                val x = 295f
                val y = if (n > 1) i * 147f else 73f
                glyph(q.kind, x + 13f, y + 40f, 30f, fg)
                val taken = num(e, y + 54f, 40f, q.level, fg, align = R)
                lab(name(q.kind), x + 38f, y + 48f, room = e - taken - x - 48f)
                b.box(x, y + 76f, e - x, 14f, 7f, track)
                b.box(x, y + 76f, max(14f, (e - x) * q.level / 100f), 14f, 7f, if (low(q.level)) warn else acc)
                sub(note(q), x, y + 116f, room = e - x)
            } else ds.forEachIndexed { i, q ->
                val x = 292f + (e - 288f) / 2f
                val y = if (n == 1) 144f else if (i == 0) 80f else 208f
                gauge(x, y, 48.5f, 13f, q.level)
                glyph(q.kind, x, y - 15f, 26f, fg)
                num(x, y + 27f, 30f, q.level, fg, false, C, 56f)
            }
            return
        }
        val p = 18f
        val r = 37f
        val sw = 9f
        val cy = 55f
        fun face(x: Float, k: String, value: Int) {
            glyph(k, x, cy - 13f, 18f, fg)
            num(x, cy + 18f, 23f, value, fg, false, C, 35f)
        }
        fun dev(x: Float, q: BatteryDevice) { gauge(x, cy, r - sw / 2f, sw, q.level); face(x, q.kind, q.level) }
        dial(p + r, cy, r - sw / 2f, sw, 7)
        face(p + r, "phone", v)
        val x = p + 2 * r + 15f
        val step = 2 * r + if (big) 18f else 14f
        if (small) {
            if (n > 1) { dev(w / 2f, ds[0]); dev(w - p - r, ds[1]) }
            else {
                if (n == 0) {
                    if (left.b.isEmpty()) lab(left.a, x, 64f, room = w - p - x)
                    else { lab(left.a, x, 49f, room = w - p - x); sub(left.b, x, 78f, room = w - p - x) }
                } else {
                    // Between the two dials there is room for a short time or a short word, and
                    // where neither is known the dials say enough.
                    val f = when {
                        d.full -> Pair2(trAbout("battery", "Full"), "")
                        d.leftMin != null || d.idle -> leftWord()
                        else -> null
                    }
                    val room = w - 2 * p - 4 * r - 10f
                    if (f != null) {
                        lab(f.a, w / 2f, if (f.b.isEmpty()) 63f else 49f, align = C, room = room, size = LEAST_BODY)
                        sub(f.b, w / 2f, 76f, align = C, room = room, size = LEAST_BODY)
                    }
                }
                if (n == 1) dev(w - p - r, ds[0])
            }
            return
        }
        val room = w - p - (if (n == 0) 130f else n * step) - x - 10f
        if (big) { lab(tr("Phone"), x, 49f, room = room); sub(leftLong, x, 78f, room = room) }
        else { lab(left.a, x, 49f, room = room); sub(left.b, x, 78f, room = room) }
        if (n == 0) { lab(screen.a, w - p - 12f, 49f, align = R, room = 130f); sub(screen.b, w - p - 12f, 78f, align = R, room = 130f) }
        ds.forEachIndexed { i, q -> dev(w - p - r - (n - 1 - i) * step, q) }
    }

    /** [left] to the hour, for where a full one is too long: 15h, left. */
    private fun leftWord(): Pair2 {
        val m = d.leftMin
        return if (m == null || d.full) left else Pair2(if (m < 60) tr("{0} min", m) else tr("{0}h", (m + 30) / 60), left.b)
    }

    /** What is known of a device beyond its level. */
    private fun note(q: BatteryDevice): String {
        val m = q.leftMin
        return when {
            m != null && low(q.level) -> tr("{0} left, charge soon", hours(m))
            m != null -> tr("{0} left", hours(m))
            low(q.level) -> tr("Charge soon")
            else -> tr("Connected")
        }
    }

    private fun hours(min: Int) = when {
        min >= 48 * 60 -> ((min + 720) / 1440).let { trCount(it, "{0} day", "{0} days") }
        min >= 60 -> tr("{0}h", (min + 30) / 60)
        else -> tr("{0} min", min)
    }

    // ---------------------------------------------------------------- bands

    /** What was spent since the last charge, latest first, as shares of the band past [e]. */
    private fun spent(e: Float, bw: Float, bh: Float) {
        if (d.charging) return
        val cut = d.day.indexOfLast { it.up }
        val s = fit(d.day.drop(cut + 1).filter { it.change < 0f }, 5).reversed()
        val peak = peak(s)
        var x = e + 3f
        for (q in s) {
            val a = min(bw * -q.change / 100f, bw - x)
            if (a <= 0f) break
            b.box(x, 0f, max(2f, a - 3f), bh, 0f, b.fade(phoneAcc, 0.26f + 0.5f * rate(q) / peak))
            x += a
        }
    }

    private fun bands() {
        val g = 3f
        val bw = if (two || n == 0) w else if (small) 150f else if (big) 390f else 272f
        val bh = if (!two) h else when (n) { 0 -> h; 1 -> 190f; else -> 144f }
        val e = bw * v / 100f
        b.box(0f, 0f, bw, bh, 0f, b.fade(phoneAcc, 0.14f))
        b.box(0f, 0f, e, bh, 0f, phoneFill)
        spent(e, bw, bh)
        if (two) {
            val p = 25f
            val base = p + 62f * CAP
            split(0f, 0f, e, h, fg, onPhone) { ink ->
                val x = p + num(p, base, 62f, v, ink) + 16f
                val room = w - p - x
                val y = if (n == 0) h - p else base + 19f + LAB * CAP
                lab(leftLong, p, y, ink, room = w - 2 * p)
                if (!small) {
                    lab(tr("Phone"), x, p + LAB * CAP, ink, room = room)
                    sub(if (big && screenLong.isNotEmpty()) screenLong else since, x, base, ink, room = room)
                } else if (n == 0) sub(since, p, y - 31f, ink, room = w - 2 * p)
                else if (n == 1) sub(since, p, y + 31f, ink, room = w - 2 * p)
            }
            if (n == 0) return
            val each = (h - bh - g * n) / n
            ds.forEachIndexed { i, q ->
                val t = Tone(q.kind, q.level)
                val y = bh + g + i * (each + g)
                val m = y + each / 2f - if (i == n - 1) 3f else 0f
                val f = w * q.level / 100f
                b.box(0f, y, w, each, 0f, t.rest)
                b.box(0f, y, f, each, 0f, t.solid)
                val iw = glyphW(q.kind, 32f)
                val ix = if (f > p + iw + 4f) p else f + 10f
                split(0f, 0f, f, h, fg, t.ink) { ink ->
                    glyph(q.kind, ix + iw / 2f, m, 32f, ink)
                    val taken = num(w - p + 3f, m + 34f * CAP / 2f, 34f, q.level, ink, align = R)
                    if (!small) sub(name(q.kind), w - p - taken - 11f, m + SUB * CAP / 2f, ink, R)
                }
            }
            return
        }
        val p = 22f
        split(0f, 0f, e, h, fg, onPhone) { ink ->
            if (small) {
                num(p, p + 40f * CAP - 2f, 40f, v, ink, room = bw - p - 14f)
                sub(if (n == 0) leftLong else leftShort, p, 86f, ink, room = bw - p - 12f, size = LEAST_BODY)
            } else {
                val x = p + num(p, 55f + 50f * CAP / 2f, 50f, v, ink) + 16f
                val room = bw - x - 12f
                if (bw > 380f) { lab(tr("Phone"), x, 49f, ink, room = room); sub(leftLong, x, 78f, ink, room = room) }
                else leftWord().let { lab(it.a, x, 49f, ink, room = room); sub(it.b, x, 78f, ink, room = room) }
            }
        }
        if (n == 0) return
        val x = bw + g
        val dw = w - x
        val each = (h - g * (n - 1)) / n
        val tight = n > 1 || small
        ds.forEachIndexed { i, q ->
            val t = Tone(q.kind, q.level)
            val y = i * (each + g)
            val m = y + each / 2f + if (n == 1) 0f else if (i == 0) 3f else -3f
            val f = dw * q.level / 100f
            val z = if (tight) 26f else 32f
            val icon = if (tight) 24f else 28f
            val iw = glyphW(q.kind, icon)
            b.box(x, y, dw, each, 0f, t.rest)
            b.box(x, y, f, each, 0f, t.solid)
            c.save()
            c.clipRect(x, y, w, y + each)
            split(0f, 0f, x + f, h, fg, t.ink) { ink ->
                glyph(q.kind, if (f > iw + 16f) x + 10f + iw / 2f else x + f + 6f + iw / 2f, m, icon, ink)
                num(w - if (small) 18f else 22f, m + z * CAP / 2f, z, q.level, ink, !small, R)
            }
            c.restore()
        }
    }

    // ---------------------------------------------------------------- until

    /** When something runs out: [min] from now. */
    private inner class Mark(val kind: String, val level: Int, val min: Int, val up: Boolean = false) {
        val color = if (low(level) && !up) warn else if (kind == "phone") acc else fg
        val label = if (min < 90) clock(min).let { it.first + it.second } else hourLabel(d.is24, (d.now + min + 30) / 60)
        val weight = if (kind == "phone") 600 else 400
    }

    /** The time [min] from now: 5:55 and am, or 17:55 and nothing. */
    private fun clock(min: Int): Pair<String, String> {
        val t = (d.now + min) % 1440
        val hour = t / 60
        return if (d.is24) "%d:%02d".format(java.util.Locale.US, hour, t % 60) to ""
        else "%d:%02d".format(java.util.Locale.US, (hour + 11) % 12 + 1, t % 60) to if (hour < 12) "am" else "pm"
    }

    /** The day it falls on, once that is not plain from the time alone. */
    private fun day(min: Int): String =
        if (min < 20 * 60) "" else " " + java.time.DayOfWeek.of((d.weekday - 1 + (d.now + min) / 1440) % 7 + 1)
            .getDisplayName(java.time.format.TextStyle.SHORT_STANDALONE, Lang.locale)

    /** Moves [xs] apart until no two of [widths] touch, and keeps them all between [lo] and [hi]. */
    private fun spread(xs: List<Float>, widths: List<Float>, lo: Float, hi: Float, gap: Float): List<Float> {
        val order = xs.indices.sortedBy { xs[it] }
        val out = xs.toFloatArray()
        var edge = lo
        for (i in order) { out[i] = max(out[i], edge + widths[i] / 2f); edge = out[i] + widths[i] / 2f + gap }
        edge = hi
        for (i in order.reversed()) { out[i] = min(out[i], edge - widths[i] / 2f); edge = out[i] - widths[i] / 2f - gap }
        return out.toList()
    }

    private fun until() {
        val phone = d.leftMin?.takeIf { !d.full }?.let { Mark("phone", v, it, d.charging) }
        // One that lasts far past the phone would squeeze the whole chart into its start.
        val reach = max(24 * 60, (phone?.min ?: 0) * 3 / 2)
        val marks = ds.filter { (it.leftMin ?: Int.MAX_VALUE) <= reach }.map { Mark(it.kind, it.level, it.leftMin!!) } + listOfNotNull(phone)
        val rest = ds.filter { q -> marks.none { it.kind == q.kind } }
        // With no time to tell there is only the level, which is what Figures is for.
        if (marks.isEmpty() && !(two && d.idle)) return figures()
        val horizon = max(180, marks.maxOfOrNull { it.min } ?: 0) / 60f
        if (two) untilTwo(phone, marks, rest, horizon) else untilRow(phone, marks, rest, horizon)
    }

    private fun untilTwo(phone: Mark?, marks: List<Mark>, rest: List<BatteryDevice>, horizon: Float) {
        val p = 25f
        val base = p + 62f * CAP
        // Devices whose time is not known yet: their levels, stacked at the top right.
        val side = if (rest.isEmpty()) 0f else 10f + rest.maxOf { glyphW(it.kind, 24f) + 6f + numWidth(SUB, it.level) }
        rest.forEachIndexed { i, q ->
            val y = if (i == 0) p + SUB * CAP else base
            val taken = num(w - p, y, SUB, q.level, lowInk(q.level), align = R)
            glyph(q.kind, w - p - taken - 6f - glyphW(q.kind, 24f) / 2f, y - SUB * CAP / 2f, 24f, lowInk(q.level))
        }
        val room = w - 2 * p - side
        val x: Float
        if (phone != null) {
            val (t, half) = clock(phone.min)
            val hw = if (half.isEmpty()) 0f else 5f + b.width(half, 30f, 600)
            val full = b.width(t, 62f, 600, -0.03f) + hw
            val z = if (full > room) 62f * room / full else 62f
            val tw = b.text(t, p - 2f, base, z, fg, 600, spacing = -0.03f)
            if (half.isNotEmpty()) b.text(half, p + tw + 3f, base, z * 30f / 62f, fg, 600)
            x = p + tw + hw * z / 62f + 18f
        } else x = p + num(p, base, 62f, v, fg, room = room) + 18f
        // What the time is the time of, and the same without the phone's name where that is too long.
        val verb = if (phone == null) tr("Phone") to tr("Phone") else if (phone.up) tr("Phone full") to trAbout("battery", "Full")
            else if (big) tr("Phone runs out") to tr("Runs out") else tr("Phone out") to tr("Out")
        val far = phone?.let { day(it.min) }.orEmpty()
        val wide = w - p - side - x
        val said = (verb.first + far).let { if (b.width(it, LAB, 600) <= (wide)) it else verb.second + far }
        if (big) {
            lab(said, x, p + LAB * CAP, room = wide)
            sub(if (phone == null) leftLong else tr("{0}% now, {1}", v, leftLong.replaceFirstChar { it.lowercase() }), x, base, room = wide)
        } else if (!small) {
            lab(said, x, p + LAB * CAP, room = wide)
            sub(if (phone == null) leftLong else tr("{0}% now", v), x, base, room = wide)
        } else {
            val taken = if (phone == null) 0f else sub("$v%", w - p, 103f, align = R) + 12f
            val free = w - 2 * p - taken
            lab(if (phone == null) leftLong else if (b.width(verb.first + far, LAB, 600) <= free) verb.first + far else verb.second + far, p, 103f, room = free)
        }

        val nowX = if (big) 204f else if (small) 52f else 112f
        val per = (w - p - (if (small) 22f else 35f) - nowX) / horizon
        val y0 = if (small) 128f else 100f
        val y1 = if (small) 212f else 222f
        fun at(level: Float) = y1 - level / 100f * (y1 - y0)
        if (d.levels.size >= 2) {
            val pts = d.levels.mapIndexed { i, l -> nowX - (d.levels.size - 1 - i) * 0.5f * per to at(l) }
            c.save()
            c.clipRect(0f, 0f, nowX + 2f, h)
            val area = b.curve(pts).apply { lineTo(nowX, y1); lineTo(pts.first().first, y1); close() }
            c.drawPath(area, b.gradient(y0, y1, acc, 0.45f, 0.04f))
            line(b.curve(pts), acc, 4.5f)
            c.restore()
        }
        c.drawPath(Path().apply { moveTo(-4f, y1); lineTo(w + 4f, y1) }, b.stroke(b.fade(fg2, 0.55f), 1.6f))
        fun dotted(x1: Float, from: Float, to: Float, color: Int) = c.drawPath(
            Path().apply { moveTo(nowX, from); lineTo(x1, to) }, b.stroke(color, 4.5f, floatArrayOf(0.1f, 9.5f)),
        )
        if (phone == null) { dotted(w + 10f, at(v.toFloat()), at(v * 0.8f), acc); b.dot(nowX, at(v.toFloat()), 7f, acc) }
        val size = if (small) LEAST_BODY else SUB
        fun wide(m: Mark) = b.width(m.label, size, m.weight).let { if (small) it else it + glyphW(m.kind, 24f) + 7f }
        val xs = marks.map { nowX + it.min / 60f * per }
        val at = spread(xs, marks.map { wide(it) }, if (n == 0) nowX + 40f else p, w - p, 9f)
        marks.forEachIndexed { i, m ->
            val end = if (m.up) y0 else y1
            dotted(xs[i], at(m.level.toFloat()), end, m.color)
            b.dot(nowX, at(m.level.toFloat()), 7f, m.color)
            b.dot(xs[i], end, 7f, m.color)
            if (small) {
                glyph(m.kind, at[i], 235f, 20f, fg)
                b.text(m.label, at[i], 266f, size, fg, m.weight, C)
            } else {
                val iw = glyphW(m.kind, 24f)
                val x0 = at[i] - wide(m) / 2f
                glyph(m.kind, x0 + iw / 2f, 255f, 24f, fg)
                b.text(m.label, x0 + iw + 7f, 263f, size, fg, m.weight)
            }
        }
        if (n == 0) sub(tr("now"), nowX, if (small) 266f else 263f, align = C, size = size)
    }

    private fun untilRow(phone: Mark?, marks: List<Mark>, rest: List<BatteryDevice>, horizon: Float) {
        val p = 22f
        var x0 = p + 8f
        if (big && phone != null) {
            val (t, half) = clock(phone.min)
            var x = p + b.text(t, p - 1f, 55f + 50f * CAP / 2f, 50f, fg, 600, spacing = -0.03f)
            if (half.isNotEmpty()) x += 4f + b.text(half, x + 4f, 55f + 50f * CAP / 2f, 25f, fg, 600)
            x += 16f
            val verb = (if (phone.up) tr("Phone full") else tr("Phone out")) + day(phone.min)
            x0 = x + max(lab(verb, x, 49f, room = 175f), sub(tr("{0}% now", v), x, 78f, room = 150f)) + 26f
        } else if (!small || n == 0) {
            val z = if (small) 40f else 50f
            x0 = p + num(p, 55f + z * CAP / 2f, z, v, fg) + if (small) 18f else 24f
        }
        // Whatever has no time to stand at: a column of its own at the end, icon over level.
        val cols = rest.map { it.kind to it.level } + if (phone == null && small && n > 0) listOf("phone" to v) else emptyList()
        val x1 = w - p - 22f - cols.size * 52f
        cols.forEachIndexed { i, (k, value) ->
            val x = w - p - 20f - (cols.size - 1 - i) * 52f
            glyph(k, x, 36f, 28f, fg)
            num(x, 90f, 28f, value, lowInk(value), false, C)
        }
        if (marks.isEmpty()) return
        val per = (x1 - x0) / horizon
        val y = 58f
        fun rule(color: Int, width: Float) = line(Path().apply { moveTo(x0, y); lineTo(x1, y) }, color, width)
        rule(track, 5f)
        rule(b.fade(acc, 0.55f), 5f)
        b.dot(x0, y, 5f, acc)
        val widths = marks.map { max(26f, b.width(it.label, LEAST_BODY, it.weight)) }
        val xs = marks.map { x0 + it.min / 60f * per }
        val at = spread(xs, widths, if (n == 0) x0 + 38f else 12f, if (cols.isEmpty()) w - 14f else x1 + 14f, 7f)
        marks.forEachIndexed { i, m ->
            glyph(m.kind, at[i], 31f, 25f, fg)
            b.dot(xs[i], y, 8f, m.color)
            b.text(m.label, at[i], 92f, LEAST_BODY, fg, m.weight, C)
        }
        if (n == 0) sub(tr("now"), x0 - 5f, 92f, size = LEAST_BODY, room = at.min() - widths[0] / 2f - x0)
    }

    // ---------------------------------------------------------------- figures

    /** The day in [m] even columns: how much went in each, or null where it was mostly on the charger. */
    private fun columns(m: Int): List<Float?> {
        val total = d.day.sumOf { it.min }.toFloat()
        val start = max(0f, 1440f - total)
        val len = 1440f / m
        val use = FloatArray(m)
        val up = FloatArray(m)
        var t = start
        for (q in d.day) {
            for (i in 0 until m) {
                val over = min((i + 1) * len, t + q.min) - max(i * len, t)
                if (over <= 0f) continue
                if (q.up) up[i] += over else use[i] += rate(q) * over
            }
            t += q.min
        }
        return List(m) { if (up[it] > len * 0.4f) null else if ((it + 1) * len <= start) 0f else use[it] }
    }

    /** The day hour by hour, standing on the tile's own bottom edge. */
    private fun hoursChart(x0: Float, y: Float, cw: Float, ch: Float, m: Int, r: Float = 8f) {
        val gap = 5f
        val cols = columns(m)
        val peak = max(cols.maxOf { it ?: 0f }, 0.01f)
        val bw = (cw - gap * (m - 1)) / m
        cols.forEachIndexed { i, use ->
            val x = x0 + i * (bw + gap)
            val k = min(r, bw / 2f)
            val tall = if (use == null) ch * 0.62f else max(ch * 0.14f, ch * use / peak)
            fun bar(inset: Float, foot: Float) = Path().apply {
                addRoundRect(
                    RectF(x + inset, y + ch - tall + inset, x + bw - inset, foot),
                    floatArrayOf(k, k, k, k, 0f, 0f, 0f, 0f), Path.Direction.CW,
                )
            }
            if (use == null) {
                c.drawPath(bar(1.5f, y + ch + 6f), solid(b.fade(acc, 0.12f)))
                line(bar(1.5f, y + ch + 6f), acc, 3f)
            } else c.drawPath(bar(0f, y + ch), solid(b.fade(acc, if (i == m - 1) 1f else if (use == 0f) 0.24f else 0.5f)))
        }
    }

    private fun figures() {
        val its = listOf(BatteryDevice("phone", v)) + ds
        if (two) {
            val p = 25f
            if (small) {
                val xs = if (n > 1) listOf(25f, 112f, 186f) else listOf(25f, 150f)
                val base = p + 46f + 50f * CAP
                its.forEachIndexed { i, q ->
                    val room = (xs.getOrNull(i + 1)?.takeIf { i < n } ?: (w - 10f)) - xs[i] - 12f
                    glyph(q.kind, xs[i] + glyphW(q.kind, 32f) / 2f, 41f, 32f, fg)
                    num(xs[i], base, if (i == 0) 50f else 36f, q.level, lowInk(q.level), n < 2, room = room)
                }
                lab(leftLong, p, base + 17f + SUB * CAP, room = w - 2 * p, size = SUB)
                hoursChart(0f, 178f, w, 110f, 12)
                return
            }
            val z = if (big) 62f else 52f
            val top = p + SUB * CAP
            val base = top + 17f + z * CAP
            hoursChart(0f, 158f, w, 130f, if (big) 24 else 18)
            val xs = if (n == 1) listOf(p, if (big) 462f else 300f) else if (big) listOf(p, 318f, 462f) else listOf(p, 210f, 330f)
            var end = 0f
            its.forEachIndexed { i, q ->
                val room = (xs.getOrNull(i + 1)?.takeIf { i < n } ?: (w - 14f)) - xs[i] - 16f
                sub(name(q.kind), xs[i], top, room = room)
                val e = xs[i] + num(xs[i], base, z, q.level, lowInk(q.level), room = room)
                if (i == 0) end = e
            }
            if (n == 0) {
                val z2 = if (big) 42f else 29f
                val f = listOfNotNull(
                    if (d.charging) tr("Full in") to left.a else if (d.leftMin != null || d.idle) tr("Time left") to left.a else null,
                    if (d.screenMin > 0) tr("On screen") to screen.a else null,
                )
                val from = end + if (big) 44f else 26f
                val step = (w - p - from) / 2f + if (big) 24f else 8f
                f.forEachIndexed { i, (a, value) ->
                    val x = from + i * step
                    val room = if (i == 0) step - 10f else w - 12f - x
                    sub(if (d.full && i == 0) tr("Charge") else if (d.charging && d.leftMin == null && i == 0) tr("Now") else a, x, top, room = room)
                    b.text(value, x - 1f, base, z2, fg, 600, room = room, spacing = -0.02f)
                }
            } else if (big) {
                val x = end + 16f
                val room = xs[1] - x - 14f
                val a = max(lab(left.a, x, base - 26f, room = room), sub(left.b, x, base, room = room))
                val x2 = x + a + 24f
                if (n == 1 && screen.a.isNotEmpty()) {
                    lab(screen.a, x2, base - 26f, room = xs[1] - x2 - 14f)
                    sub(screen.b, x2, base, room = xs[1] - x2 - 14f)
                }
            } else sub(leftLong, p, base + 30f, room = w - 2 * p, size = LEAST_BODY)
            return
        }
        val p = 22f
        if (small && n > 0) {
            val xs = if (n > 1) listOf(52f, w / 2f + 4f, w - 48f) else listOf(w * 0.3f, w * 0.71f)
            its.forEachIndexed { i, q ->
                glyph(q.kind, xs[i], 36f, 30f, fg)
                num(xs[i], 90f, if (i == 0) 34f else 30f, q.level, lowInk(q.level), false, C)
            }
            return
        }
        var x = p
        its.forEachIndexed { i, q ->
            val z = if (i == 0) 46f else 32f
            val icon = if (i == 0) 34f else 28f
            val iw = glyphW(q.kind, icon)
            glyph(q.kind, x + iw / 2f, 55f, icon, fg)
            x += iw + 9f
            x += num(x, 55f + z * CAP / 2f, z, q.level, lowInk(q.level), i == 0) + if (big) 26f else 15f
            if (i == 0 && !small && n < (if (big) 2 else 1)) {
                val a = if (left.b.isEmpty()) lab(left.a, x, 64f, room = 120f) else max(lab(left.a, x, 49f, room = 120f), sub(left.b, x, 78f, room = 120f))
                x += a + 18f
            }
        }
        val room = w - x - 4f
        if (room > 40f) hoursChart(x + 4f, 22f, room, 88f, (room / 21f).toInt().coerceIn(5, 18), 6f)
    }

    companion object {
        private val L = Paint.Align.LEFT
        private val C = Paint.Align.CENTER
        private val R = Paint.Align.RIGHT
        private const val LAB = 24.5f
        private const val SUB = 23f
        /** The smallest text anywhere here: about 10 dp on the phone. */
        private const val LEAST_BODY = 21f
        /** The tile's corner less the padding round the drawing, so the curves run side by side. */
        private const val CORNER = 23f
        /** What the quietest stretch keeps of the colour. */
        private const val FLOOR = 0.34f
        const val LOW = 20

        /** Whether [json], a `battery.board` value, has anything connected in it. */
        fun hasDevices(json: String): Boolean = json.startsWith("{") &&
            runCatching { BoardJson.decodeFromString(BatteryData.serializer(), json).devices.isNotEmpty() }.getOrDefault(false)
    }
}
