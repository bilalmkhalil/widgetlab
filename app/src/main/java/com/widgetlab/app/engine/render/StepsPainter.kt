package com.widgetlab.app.engine.render

import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.PathParser
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.data.StepsData
import com.widgetlab.app.engine.data.grouped
import com.widgetlab.app.engine.model.GraphicKind
import com.widgetlab.app.engine.render.BoardPainter.Companion.CAP
import com.widgetlab.app.engine.render.BoardPainter.Companion.LEAST
import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.trCount
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The Steps widget's three styles: a striped bar with a pointer on its way to the goal (Walk), the
 * last seven days in tall pills (Columns), and the same days as a flight of stairs that rises by
 * what was walked on each (Stairs). They keep their own warm colours in every look.
 */
internal class StepsPainter(private val b: BoardPainter, private val d: StepsData, private val kind: GraphicKind) {
    private val c = b.c
    private val w = b.w
    private val h = b.h
    private val two = b.two
    private val wide = w >= 520f
    private val small = w < 400f
    private val ink = b.tones?.fg ?: if (b.light) Color.BLACK else Color.WHITE
    /** The two stripes, and the pointer and the line of the hours; and the lowest stair and the highest. */
    private val fire = b.tones?.run { Triple(accent, over(accent, 0.8f), accent) } ?: if (b.clear) FIRE_GLASS else if (b.light) FIRE_LIGHT else FIRE
    private val sun = b.tones?.run { if (dark) toned(accent, 72f) to toned(accent, 88f) else toned(accent, 34f) to toned(accent, 48f) }
        ?: if (b.clear) SUN_GLASS else if (b.light) SUN_LIGHT else SUN
    private val onStair = b.tones?.onAccent ?: ON_STAIR
    /** What is still open: a track, or the hatching over a day. */
    private val open = if (b.clear) 0.24f else if (b.light) 0.09f else 0.14f
    private val done = if (d.goal > 0) d.steps / d.goal.toFloat() else 0f
    private val met = done >= 1f
    private val value = grouped(d.steps)
    private val goal = grouped(d.goal)
    /** The days as they were walked; one from before the counting began has nothing. */
    private val days = List(7) { max(0, d.days.getOrElse(it) { 0 }) }
    private val letters = List(7) { d.letters.getOrElse(it) { "" } }

    fun draw() = when (kind) {
        GraphicKind.STEPS_COLUMNS -> columns()
        GraphicKind.STEPS_STAIRS -> stairs()
        else -> if (two) walk() else walkRow()
    }

    // ---------------------------------------------------------------- walk

    private fun walk() {
        val right = w - P
        val foot = h - P
        val disc = 56f
        val bar = if (small) 46f else 50f
        val size = if (wide) 66f else if (small) 60f else 64f
        val gap = (h - 2 * P - disc - bar - size * CAP) / 2f

        disc(P, P, disc)
        val x = P + disc + 15f
        val low = P + disc - 4f
        val high = P + 4f + TITLE * CAP
        // Right: the last hours, or how far it is where there is no room for them.
        var left = right
        val aside = when { small -> null; met -> tr("Goal met"); else -> "" }
        when {
            aside == null -> Unit
            aside.isNotEmpty() -> left -= b.text(aside, right, P + disc / 2f + BODY * CAP / 2f, BODY, b.fg2, align = Paint.Align.RIGHT)
            wide -> {
                val said = tr("last hour")
                val now = grouped(d.hours.lastOrNull() ?: 0)
                val tw = max(b.width(said, BODY), b.width(now, TITLE, 600))
                b.text(now, right - tw, high, TITLE, b.fg, 600)
                b.text(said, right - tw, low, BODY, b.fg2)
                left = right - tw - 22f - 132f
                hours(left, P + 8f, 124f, disc - 16f)
            }
            else -> {
                val one = b.text("${(done * 100).toInt()}%", right, high, TITLE, b.fg, 600, Paint.Align.RIGHT)
                left -= max(one, b.text(tr("of {0}", goal), right, low, BODY, b.fg2, align = Paint.Align.RIGHT))
            }
        }
        val room = left - 12f - x
        b.text(tr("Walk"), x, high, TITLE, b.fg, 500, room = room)
        if (d.streak > 0) {
            flame(x - 2f, low - BODY * CAP / 2f - 12f, 22f)
            b.text(run(), x + 25f, low, BODY, b.fg2, room = room - 25f)
        } else b.text(tr("Goal {0}", goal), x, low, BODY, b.fg2, room = room)

        bar(P, P + disc + gap, w - 2 * P, bar, 10f)

        // The number, and right of it as many of the three figures as leave it large.
        val steps = tr("steps")
        var figures = if (wide) listOf(KM, MIN, KCAL) else if (small) emptyList() else listOf(KM)
        fun need(f: Int) = 28f + 10f + max(b.width(figure(f), 28f, 600), b.width(unit(f), BODY))
        val whole = numberWidth(value, size) + 13f + b.width(steps, BODY)
        while (figures.isNotEmpty() && whole * 0.8f > w - 2 * P - figures.sumOf { need(it) + 27.0 }.toFloat()) figures = figures.dropLast(1)
        var at = right
        for (f in figures.asReversed()) {
            val tw = need(f) - 38f
            b.text(figure(f), at - tw, foot - BODY * CAP - 13f, 28f, b.fg, 600)
            b.text(unit(f), at - tw, foot, BODY, b.fg2)
            val tall = BODY * CAP + 13f + 28f * CAP
            symbol(f, at - tw - 38f, foot - tall / 2f - 14f, 28f)
            at -= need(f) + 27f
        }
        val end = P + number(value, P, foot, size, at - P - 13f - b.width(steps, BODY)) + 13f
        val feet = if (small) 23f else 26f
        feet(end - 2f, foot - size * CAP - 1f, feet)
        b.text(steps, end, foot, BODY, b.fg2, room = right - end)
    }

    private fun walkRow() {
        val mini = small
        val right = w - 28f
        val size = 34f
        val bar = 28f
        val top = (h - size * CAP - 15f - bar) / 2f
        val base = top + size * CAP
        var x = 28f
        if (!mini) {
            disc(22f, 22f, h - 44f)
            x = 22f + h - 44f + 18f
        }
        val said = if (mini) tr("steps") else tr("of {0}", goal)
        val end = x + number(value, x, base, size, right - x) + 9f
        var room = right - end
        if (!mini && d.streak > 0) {
            val days = run()
            val tw = b.width(days, BODY)
            if (room - tw - 29f - 14f >= b.width(said, BODY)) {
                b.text(days, right, base, BODY, b.fg2, align = Paint.Align.RIGHT)
                flame(right - tw - 29f, base - BODY * CAP / 2f - 12.5f, 24f)
                room -= tw + 43f
            }
        }
        b.text(said, end, base, BODY, b.fg2, room = room)
        bar(x, base + 15f, right - x, bar, 7f)
    }

    /** What is walked, in stripes, up to a pointer; what is left in white. With the goal met, all stripes. */
    private fun bar(x: Float, y: Float, long: Float, tall: Float, r: Float) {
        val (one, other, tip) = fire
        val gap = 6.5f
        val pin = 4.5f
        val at = if (met) x + long - pin / 2f else x + (long * done).coerceIn(pin / 2f, long - pin / 2f)
        val end = at - pin / 2f - gap
        if (end - x >= 5f) {
            c.save()
            c.clipPath(slab(x, end, y, tall, min(r, (end - x) / 2f), 2.5f))
            c.drawColor(one)
            val pitch = tall * 0.62f
            val lean = tall * -0.2493f // tan 14°
            val stripe = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = other }
            var s = x
            while (s + lean < end) {
                c.drawPath(Path().apply {
                    moveTo(s, y); lineTo(s + pitch / 2f, y); lineTo(s + pitch / 2f + lean, y + tall); lineTo(s + lean, y + tall); close()
                }, stripe)
                s += pitch
            }
            c.restore()
        }
        b.box(at - pin / 2f, y - 5f, pin, tall + 10f, pin / 2f, tip)
        val from = at + pin / 2f + gap
        if (!met && x + long - from >= 5f) {
            val left = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = b.tones?.fg ?: if (b.clear) 0xEBFFFFFF.toInt() else if (b.light) 0xFF1B1B1E.toInt() else Color.WHITE }
            c.drawPath(slab(from, x + long, y, tall, 2.5f, min(r, (x + long - from) / 2f)), left)
        }
    }

    /** A box round by [l] at its left and by [r] at its right. */
    private fun slab(x0: Float, x1: Float, y: Float, tall: Float, l: Float, r: Float) = Path().apply {
        addRoundRect(android.graphics.RectF(x0, y, x1, y + tall), floatArrayOf(l, l, r, r, r, r, l, l), Path.Direction.CW)
    }

    /** The last seven hours as a line that comes out of nothing; the dot is now. */
    private fun hours(x: Float, y: Float, long: Float, tall: Float) {
        val most = d.hours.maxOrNull()?.takeIf { it > 0 } ?: 1
        val pts = d.hours.mapIndexed { i, n -> x + long * i / (d.hours.size - 1).coerceAtLeast(1) to y + tall - tall * n / most }
        if (pts.isEmpty()) return
        val color = fire.third
        val path = Path().apply {
            moveTo(pts[0].first, pts[0].second)
            for ((p, q) in pts.zipWithNext()) {
                val mid = (p.first + q.first) / 2f
                cubicTo(mid, p.second, mid, q.second, q.first, q.second)
            }
        }
        val fade = LinearGradient(x, 0f, x + long, 0f, intArrayOf(b.fade(color, 0f), color, color), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
        b.glow(6f, 0.7f) { paint ->
            c.drawPath(path, paint(color).apply { style = Paint.Style.STROKE; strokeWidth = 6f; shader = fade })
        }
        c.drawPath(path, b.stroke(color, 4f).apply { shader = fade })
        val (ex, ey) = pts.last()
        b.dot(ex, ey, 6f, color)
        c.drawCircle(ex, ey, 6f, b.stroke(b.fg, 3.4f))
    }

    private fun disc(x: Float, y: Float, size: Float) {
        b.dot(x + size / 2f, y + size / 2f, size / 2f, b.fade(ink, if (b.clear) 0.2f else if (b.light) 0.07f else 0.13f))
        walker(x + size * 0.21f, y + size * 0.21f, size * 0.58f)
    }

    private fun run() = trCount(d.streak, "{0} day", "{0} days", grouped(d.streak))

    private fun figure(f: Int) = when (f) {
        KM -> String.format(Lang.locale, if (d.km >= 100f) "%.0f" else "%.1f", d.km)
        MIN -> grouped(d.minutes)
        else -> grouped(d.kcal)
    }
    private fun unit(f: Int) = when (f) { KM -> "km"; MIN -> "min"; else -> "kcal" }

    // ---------------------------------------------------------------- columns

    private fun columns() {
        // The full height is the best day, or the goal while no day has reached it.
        val most = max(days.max(), d.goal).coerceAtLeast(1)
        val now = b.tones?.accent ?: if (b.clear) 0xFFFFD45C.toInt() else if (b.light) 0xFFF5A800.toInt() else 0xFFFFC93C.toInt()
        val past = b.tones?.run { over(accent, 0.28f) } ?: if (b.clear) 0x57FFFFFF else if (b.light) 0xFFFCE0A0.toInt() else 0xFF2F2F33.toInt()
        val onNow = b.tones?.onAccent ?: if (b.light || b.clear) 0xFF2B1D00.toInt() else 0xFF241A00.toInt()
        val onPast = b.tones?.fg ?: if (b.light) 0xFF4A3300.toInt() else Color.WHITE
        val x0: Float
        val y0: Float
        val y1: Float
        val gap: Float
        val end: Float
        if (two) {
            val base = head { beside(it) }
            x0 = P; y0 = base + 30f; y1 = h - P; end = w - P
            gap = if (wide) 14f else if (small) 6f else 11f
        } else {
            x0 = rowHead(); y0 = 17f; y1 = h - 17f; end = w - if (small) 26f else 24f
            gap = if (wide) 9f else if (small) 5f else 7f
        }
        val bw = (end - x0 - 6 * gap) / 7f
        val r = min(bw / 2f, if (two) 26f else 17f)
        val tall = y1 - y0
        for (i in 0..6) {
            val x = x0 + i * (bw + gap)
            val today = i == 6
            // Never lower than round, so that a slow day is a dot and not a sliver, with room for its letter.
            val high = if (days[i] == 0) 0f else (tall * days[i] / most).coerceAtLeast(if (two || !small) max(2 * r, 36f) else 2 * r)
            if (high < tall - 1f) hatch(x, y0, bw, y1, high, r)
            if (today) b.glow(if (two) 9f else 6f, 0.45f) { paint -> c.drawPath(slabUp(x, y1 - high, bw, y1, r), paint(now)) }
            if (high > 0f) b.box(x, y1 - high, bw, high, r, if (today) now else past)
            if (two || !small) {
                val color = if (high == 0f) b.fg2 else if (today) onNow else onPast
                b.text(letters[i], x + bw / 2f, y1 - if (two && !small) 18f else 11f, LEAST, color, 600, Paint.Align.CENTER)
            }
        }
    }

    private fun slabUp(x: Float, y: Float, bw: Float, y1: Float, r: Float) =
        Path().apply { if (y1 > y) addRoundRect(android.graphics.RectF(x, y, x + bw, y1), r, r, Path.Direction.CW) }

    /** What a day is short of the full height, hatched. It ends round the top of the day's own pill. */
    private fun hatch(x: Float, y0: Float, bw: Float, y1: Float, high: Float, r: Float) {
        c.save()
        c.clipPath(slabUp(x, y0, bw, y1, r).apply { if (high > 0f) op(slabUp(x, y1 - high, bw, y1, r), Path.Op.DIFFERENCE) })
        // Under a pill with round feet its corners would be left hatched.
        if (high > 0f) c.clipRect(x, y0, x + bw, y1 - high + r)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = b.fade(ink, open + 0.02f); strokeWidth = 3f }
        val tall = y1 - y0
        var s = x - (x + y0) % HATCH
        while (s < x + bw + tall) {
            c.drawLine(s + 3f, y0 - 3f, s - tall - 3f, y1 + 3f, line)
            s += HATCH
        }
        c.restore()
    }

    // ---------------------------------------------------------------- stairs

    private fun stairs() {
        val (low, top) = sun
        val totals = days.runningReduce { sum, n -> sum + n }
        val climb = (totals[6] - totals[0]).coerceAtLeast(1)
        fun rises(lo: Float, hi: Float) = totals.map { lo + (hi - lo) * (it - totals[0]) / climb }
        if (two) {
            val base = head {}
            val said = if (small) tr("steps today") else tr("{0} in 7 days", grouped(totals[6]))
            b.text(said, P, base + numberSize() * 0.17f + 11f + BODY * CAP, BODY, b.fg2, room = w - 2 * P - if (small) 0f else w * 0.25f)
        }
        val x0 = if (two) 0f else rowHead()
        val bw = (w - x0) / 7f
        val gap = if (two) 4f else if (small) 2.5f else 3f
        val rise = if (two) rises(74f, if (small) 178f else 190f) else rises(if (small) 16f else 34f, 88f)
        val r = if (two) 9f else if (small) 5f else 7f
        val steps = (0..6).map { i ->
            val x = x0 + i * bw
            val y = h - rise[i]
            Path().apply {
                addRoundRect(android.graphics.RectF(x, y, x + bw - if (i < 6) gap else -4f, h + 4f), floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f), Path.Direction.CW)
            } to ColorUtils.blendARGB(low, top, i / 6f)
        }
        b.glow(if (two) 9f else 6f, 0.38f) { paint -> for ((step, color) in steps) c.drawPath(step, paint(color)) }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        for ((step, color) in steps) c.drawPath(step, fill.apply { this.color = color })

        if (!two && small) return
        for (i in 0..6) {
            var x = x0 + i * bw + (bw - if (i < 6) gap else 0f) / 2f
            // Clear of the tile's round corners.
            if (two && small && (i == 0 || i == 6)) x += if (i == 0) 1.5f else -1.5f
            if (!two && i == 6) x -= 2.5f
            val y = h - rise[i] + (if (two) 13f else if (i == 6) 14f else 11f) + LEAST * CAP
            // On the lowest stair of one row the round corner leaves the last no room.
            val cut = !two && i == 6 && rise[i] < 60f
            if (d.days.getOrElse(i) { -1 } >= 0 && !cut) b.text(short(days[i], bw), x, y, LEAST, onStair, 600, Paint.Align.CENTER, room = bw - gap - 1f)
            if (two) b.text(letters[i], x, h - 15f, LEAST, b.fade(onStair, 0.8f), 500, Paint.Align.CENTER)
        }
        if (two) {
            val z = if (small) 40f else 48f
            walker(6 * bw + bw / 2f - z * 0.53f, h - rise[6] - z * 0.94f, z)
        }
    }

    /** A day's steps as fits its stair: whole, or in thousands. */
    private fun short(n: Int, room: Float): String = when {
        two && room > 70f || n < 100 -> grouped(n)
        room > (if (two) 50f else 45f) || n < 9_950 -> String.format(Lang.locale, "%.1f", n / 1000f)
        else -> "${(n / 1000f).roundToInt()}"
    }

    // ---------------------------------------------------------------- shared

    private fun numberSize() = if (wide) 74f else if (small) 60f else 66f

    private fun numberWidth(s: String, size: Float) = b.width(s, size, 600, -0.025f) - size * 0.045f

    /** The figure from [x], set smaller where [room] is less than it needs. Returns how wide it came out. */
    private fun number(s: String, x: Float, base: Float, size: Float, room: Float): Float {
        val z = size * min(1f, room / numberWidth(s, size)).coerceAtLeast(0.4f)
        return b.text(s, x - z * 0.045f, base, z, b.fg, 600, spacing = -0.025f) - z * 0.045f
    }

    /** Today's steps over the drawing, and [beside] them at the right, given their baseline. Returns that. */
    private fun head(beside: (Float) -> Unit): Float {
        val size = numberSize()
        val base = P + size * CAP
        val steps = tr("steps")
        val x = P + number(value, P, base, size, w - 2 * P) + 12f
        // The narrow Stairs says it under the figure.
        val said = !(small && kind == GraphicKind.STEPS_STAIRS)
        if (said && x + b.width(steps, BODY) <= w - P) b.text(steps, x, base, BODY, b.fg2)
        beside(base)
        return base
    }

    /** The best of the week, or how far today is while it is the only day there is. */
    private fun beside(base: Float) {
        if (small) return
        val alone = d.days.count { it > 0 } <= 1
        val top = P + BODY * CAP
        val best = days.max()
        val (a, z) = when {
            alone -> "${(done * 100).toInt()}%" to tr("of {0}", goal)
            wide -> grouped(best) to tr("best day, {0}", if (days[6] == best) tr("today") else d.best)
            else -> grouped(best) to tr("best day")
        }
        b.text(a, w - P, top, BODY, b.fg, 600, Paint.Align.RIGHT)
        b.text(z, w - P, base, BODY, b.fg2, align = Paint.Align.RIGHT)
    }

    /** The one-row sizes' figure with the goal under it. Returns where the drawing begins. */
    private fun rowHead(): Float {
        val x0 = if (wide) 236f else if (small) 146f else 168f
        val size = 36f
        val gap = size * 0.17f + 8f
        val base = (h - size * CAP - gap - BODY * CAP) / 2f + size * CAP
        number(value, 27f, base, size, x0 - 27f - 10f)
        b.text(tr("of {0}", goal), 27f, base + gap + BODY * CAP, BODY, b.fg2, room = x0 - 27f - 10f)
        return x0
    }

    private fun walker(x: Float, y: Float, size: Float) = b.on(x, y, size) {
        b.dot(13.1f, 4.1f, 2.15f, b.fg)
        for ((path, thick) in WALKER) c.drawPath(path, b.stroke(b.fg, thick))
    }

    private fun feet(x: Float, y: Float, size: Float) = b.on(x, y, size) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = b.fade(ink, if (b.clear) 0.8f else 0.55f) }
        for ((side, turn, cx, cy) in listOf(listOf(0f, -10f, 7.2f, 9.6f), listOf(1f, 10f, 16.8f, 6.8f))) {
            c.save()
            c.rotate(turn, cx, cy)
            c.drawOval(cx - 3.2f, cy - 4.9f, cx + 3.2f, cy + 4.9f, fill)
            c.restore()
            c.drawPath(HEELS[side.toInt()], fill)
        }
    }

    private fun flame(x: Float, y: Float, size: Float) = b.on(x, y, size) {
        c.drawPath(FLAME, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 1.6f, 0f, 22.4f, b.tones?.accent ?: 0xFFFF3D2E.toInt(), b.tones?.accent ?: 0xFFFF8A1F.toInt(), Shader.TileMode.CLAMP)
        })
        c.drawPath(FLAME_HEART, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = b.tones?.tile ?: 0xFFFFD24A.toInt() })
    }

    /** A winding way, a stopwatch or a flame, solid and quiet, their insides cut out. */
    private fun symbol(f: Int, x: Float, y: Float, size: Float) = b.on(x, y, size) {
        c.saveLayerAlpha(-2f, -2f, 26f, 26f, if (b.clear) 217 else 128)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink }
        val cut = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        when (f) {
            KM -> {
                c.drawPath(WAY, b.stroke(ink, 2.2f).apply { strokeCap = Paint.Cap.BUTT })
                b.dot(19.1f, 4.9f, 3f, ink)
                c.drawPath(WAY_END, fill)
                c.drawPath(WAY_END, b.stroke(ink, 1.7f))
            }
            MIN -> {
                b.box(8.4f, 1.8f, 7.2f, 2.2f, 1.1f, ink)
                b.dot(12f, 13.5f, 8.6f, ink)
                c.drawPath(HANDS, b.stroke(ink, 2.2f).apply { xfermode = cut })
            }
            else -> {
                c.drawPath(BURN, fill)
                c.drawPath(BURN_HEART, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = cut })
            }
        }
        c.restore()
    }

    private companion object {
        const val P = 25f
        const val TITLE = 26f
        const val BODY = 22f
        const val HATCH = 11.314f // 8 across the lines, at 45°

        const val KM = 0
        const val MIN = 1
        const val KCAL = 2

        /** The two stripes, and the pointer and the line of the hours. */
        val FIRE = Triple(0xFFE34326.toInt(), 0xFFEA5A40.toInt(), 0xFFFF5A1F.toInt())
        val FIRE_LIGHT = Triple(0xFFE34326.toInt(), 0xFFEA5A40.toInt(), 0xFFF04A14.toInt())
        val FIRE_GLASS = Triple(0xFFF04A2A.toInt(), 0xFFF76B50.toInt(), 0xFFFF6A33.toInt())
        /** The lowest stair and the highest. */
        val SUN = 0xFFFF4D3D.toInt() to 0xFFFFB03A.toInt()
        val SUN_LIGHT = 0xFFF5503A.toInt() to 0xFFFFAA2E.toInt()
        val SUN_GLASS = 0xFFFF6A55.toInt() to 0xFFFFC25C.toInt()
        val ON_STAIR = 0xFF2A0D00.toInt()

        private fun path(d: String) = PathParser.createPathFromPathData(d)
        val WALKER by lazy {
            listOf(
                path("M12.2 8.6L11.3 13.4") to 3.3f,
                path("M11.4 8.3L8.4 10.2L7.7 13M12.9 8.6L14.8 11L17.4 11.7") to 1.75f,
                path("M11.8 13.6L14 16.6L15 21.1M10.9 13.6L10.3 17.2L7.5 20.9") to 2.05f,
            )
        }
        val HEELS by lazy {
            listOf(
                path("M5.9 16.2L11 15.3C11.6 18.2 11 20.6 9.1 20.9C7.2 21.2 6.1 19.2 5.9 16.2Z"),
                path("M18.1 13.4L13 12.5C12.4 15.4 13 17.8 14.9 18.1C16.8 18.4 17.9 16.4 18.1 13.4Z"),
            )
        }
        val FLAME by lazy { path("M12.4 1.6C13 5.6 19.2 8.3 19.2 14.6C19.2 19.1 16 22.4 12 22.4C8 22.4 4.8 19.2 4.8 15C4.8 12 6.4 10.1 7.6 8.4C8 9.9 8.8 10.8 9.9 11.2C9.3 7.5 10.2 3.9 12.4 1.6Z") }
        val FLAME_HEART by lazy { path("M12.3 12C12.8 14 15.4 15 15.4 17.7C15.4 19.9 13.9 21.4 12 21.4C10.1 21.4 8.6 19.9 8.6 18C8.6 15.9 11.2 14.8 12.3 12Z") }
        val WAY by lazy { path("M5.1 18.5V6.4A3.5 3.5 0 0 1 12.1 6.4V17.6A3.5 3.5 0 0 0 19.1 17.6V5") }
        val WAY_END by lazy { path("M3 18.5H7.2L5.1 20.9Z") }
        val HANDS by lazy { path("M12 9.8V13.9L14.7 15.7") }
        val BURN by lazy { path("M14 1.8C14.3 4.6 15 7 16.6 8.5C17.3 7.9 17.8 7.2 18.2 6.6C18.5 6.2 19.1 6.2 19.4 6.6C20.9 8.6 21.7 10.7 21.7 13C21.7 18.3 17.4 22.3 12 22.3C6.6 22.3 2.3 18.3 2.3 13C2.3 11.2 2.7 9.5 3.4 7.9C3.7 7.3 4.4 7.3 4.7 7.8C5.2 8.8 5.8 9.7 6.7 10.4C7 6.3 9.3 3 12.9 1.4C13.5 1.2 13.9 1.3 14 1.8Z") }
        val BURN_HEART by lazy { path("M12.2 11.6C12.5 13.7 15.2 14.8 15.2 17.2C15.2 19 13.8 20.2 12 20.2C10.2 20.2 8.8 19 8.8 17.3C8.8 15.1 11.5 14 12.2 11.6Z") }
    }
}
