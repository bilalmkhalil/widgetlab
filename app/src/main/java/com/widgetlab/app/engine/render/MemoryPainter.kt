package com.widgetlab.app.engine.render

import android.graphics.BlurMaskFilter
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.capital
import com.widgetlab.app.engine.data.MemoryData
import com.widgetlab.app.engine.data.MemoryProvider
import com.widgetlab.app.engine.model.GraphicKind
import com.widgetlab.app.engine.render.BoardPainter.Companion.CAP
import com.widgetlab.app.engine.render.BoardPainter.Companion.LEAST
import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.trAbout
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The Memory widget's three styles, each a picture of real memory: a map of its blocks (Memory map),
 * a chip with a line for each GB (Circuit), and four sticks in their slots (Slots). All of them turn
 * orange once memory is full.
 */
internal class MemoryPainter(private val b: BoardPainter, private val d: MemoryData, private val kind: GraphicKind) {
    private val c = b.c
    private val w = b.w
    private val h = b.h
    private val two = b.two
    private val wide = w >= 520f
    private val small = w < 400f
    private val used = if (d.total > 0f) (d.used / d.total).coerceIn(0f, 1f) else 0f

    private val main = when {
        d.full -> b.tones?.beside ?: if (b.clear) 0xFFFFB594.toInt() else if (b.light) 0xFFE4511B.toInt() else 0xFFFF6A33.toInt()
        else -> b.acc
    }
    private val quieter = when {
        d.full -> b.tones?.run { over(beside, 0.52f) } ?: if (b.clear) 0x99FFB594.toInt() else if (b.light) 0xFFF6B095.toInt() else 0xFFA54822.toInt()
        b.tones != null -> b.tones.over(b.acc, 0.52f)
        b.clear -> 0x8CFFFFFF.toInt()
        b.light -> 0xFF82ABF0.toInt()
        else -> 0xFF295BB2.toInt()
    }
    private val empty = b.tones?.quiet ?: when { b.clear -> 0x2BFFFFFF; b.light -> 0x17101114; else -> 0x1FFFFFFF }

    fun draw() {
        if (d.total <= 0f) return
        when (kind) {
            GraphicKind.MEMORY_CIRCUIT -> circuit()
            GraphicKind.MEMORY_SLOTS -> slots()
            else -> map()
        }
    }

    // ---------------------------------------------------------------- the styles

    private fun map() {
        // As many columns as there are GB where that gives good blocks, else a column is half of one, or two.
        val gb = d.total.roundToInt()
        var cols = max(1, gb)
        while (cols < 9) cols *= 2
        while (cols > 18) cols = (cols + 1) / 2
        if (two) {
            val top = title() + 25f
            val y1 = h - P - labels(P, w - P, h - P) - 23f
            if (small) blocks(P, top, w - 2 * P, y1 - top, 8, (cols / 2f).roundToInt(), 4.5f, 4f, 9f)
            else blocks(P, top, w - 2 * P, y1 - top, cols, 4, 5f, 5f, 11f)
        } else if (small) {
            val tall = 30f
            val y = (h - ROW * CAP - 14f - tall) / 2f
            heading(SIDE, w - SIDE, y + ROW * CAP, ROW, said = false)
            blocks(SIDE, y + ROW * CAP + 14f, w - 2 * SIDE, tall, cols, 2, 3.5f, 3f, 6f)
        } else row { x, right ->
            // Beside long words there is room for fewer, or they would be slivers.
            var n = cols
            while (n > 9 && (right - x + 3.5f) / n - 3.5f < 9f) n = (n + 1) / 2
            blocks(x, (h - 58f) / 2f, right - x, 58f, n, 4, 3.5f, 3f, 7f)
        }
    }

    private fun circuit() {
        if (two) {
            val top = title() + 25f
            val foot = h - P
            if (small) pair(P, foot, gb(d.free), tr("free"))
            else {
                val taken = pair(P, foot, gb(d.used), tr("in use"))
                pairEnd(w - P, foot, gb(d.free), if (wide) tr("free of {0}", MemoryProvider.label(d.total)) else tr("free"), w - 2 * P - taken - 16f)
            }
            val (number, unit) = MemoryProvider.label(d.total).split(' ')
            chip(P, top, w - 2 * P, foot - BODY * CAP - 25f - top, if (small) 92f else 104f, number, if (small) 28f else 32f, unit, if (small) 0.86f else 1f)
        } else if (small) chip(SIDE, 18f, w - 2 * SIDE, h - 36f, 60f, "${d.pct}%", 21f, "", 0.66f)
        else row { x, right ->
            val (number, unit) = MemoryProvider.label(d.total).split(' ')
            chip(x, 18f, right - x, h - 36f, 60f, number, 22f, unit, 0.66f)
        }
    }

    private fun slots() {
        if (two && small) {
            val top = title() + 25f
            pair(P, h - P, gb(d.free), tr("free"))
            sticks(P, top, w - 2 * P, h - P - BODY * CAP - 25f - top, 15f, 5, 0.95f)
        } else if (two) {
            // Words down the left side, the sticks from top to bottom on the right.
            val size = if (wide) 46f else 38f
            val big = if (wide) 92f else 72f
            val deep = if (wide) 236f else 176f
            val left = w - P - deep
            val room = left - P - 20f
            val base = P + size * CAP
            heading(P, P + room, base, size, said = wide, percent = false)
            val foot = h - P
            val lines = 28f * CAP + 13f + BODY * CAP
            val taken = amount(P, foot, gb(if (wide) d.used else d.free), if (wide) tr("in use") else tr("free"), room)
            if (wide) max(P + taken + 24f, P + 136f).let { x -> amount(x, foot, gb(d.free), tr("free"), left - 20f - x) }
            val middle = (base + foot - lines) / 2f
            val number = b.text("${d.pct}", P - big * 0.05f, middle + big * CAP / 2f, big, b.fg, 600, spacing = -0.035f)
            b.text("%", P - big * 0.05f + number - big * 0.02f, middle + big * CAP / 2f, big / 2f, b.fg2, 500)
            sticks(left, P, deep, h - 2 * P, if (wide) 16f else 12f, 6, if (wide) 1f else 0.9f)
        } else if (small) {
            val tall = 2 * ROW * CAP + 17f
            val top = (h - tall) / 2f
            b.text(d.word.capital(), SIDE - ROW * 0.05f, top + ROW * CAP, ROW, b.fg, 600, room = w - 2 * SIDE - 104f - 14f, spacing = -0.02f)
            val n = b.text("${d.pct}", SIDE - 1f, top + tall, ROW, b.fg, 600)
            b.text("%", SIDE + n, top + tall, ROW, b.fg2, 500)
            sticks(w - SIDE - 104f, 18f, 104f, h - 36f, 8f, 3, 0.72f)
        } else row { x, right ->
            val deep = min(right - x, if (wide) 176f else 150f)
            sticks(right - deep, 18f, deep, h - 36f, if (wide) 13f else 11f, 3, 0.8f)
        }
    }

    // ---------------------------------------------------------------- the words

    /** The two-row sizes' first line. Returns its baseline. */
    private fun title(): Float {
        val size = if (wide) 46f else if (small) 32f else 38f
        val base = P + size * CAP
        heading(P, w - P, base, size, said = !small)
        return base
    }

    /** "RAM is busy" from [x], or "Busy" alone, and the percent at [right]. Returns where the words end. */
    private fun heading(x: Float, right: Float, base: Float, size: Float, said: Boolean, percent: Boolean = true): Float {
        val room = right - x - if (percent) percent(right, base, size) + size * 0.5f else 0f
        val first = if (said) tr("RAM is") + " " else ""
        val word = if (said) d.word else d.word.capital()
        val full = b.width(first, size, 500, TIGHT) + b.width(word, size, 600, TIGHT)
        val z = max(min(size, LEAST), size * min(1f, room / full))
        val at = x - z * 0.05f
        val said1 = if (said) b.width(first, z, 500, TIGHT).also { b.text(first.trim(), at, base, z, b.fg2, 500, spacing = TIGHT) } else 0f
        return at + said1 + b.text(word, at + said1, base, z, b.fg, 600, room = max(5f, x + room - at - said1), spacing = TIGHT)
    }

    /** Ends at [right]. Returns how wide it is. */
    private fun percent(right: Float, base: Float, size: Float): Float {
        val sign = b.text("%", right + size * 0.03f, base, size, b.fg2, 500, Paint.Align.RIGHT, spacing = TIGHT)
        return sign + 1f + b.text("${d.pct}", right + size * 0.03f - sign - 1f, base, size, b.fg, 600, Paint.Align.RIGHT, spacing = TIGHT)
    }

    /** The wide one-row sizes: the words, [drawing] between where they end and the percent, which only the widest has. */
    private fun row(drawing: (Float, Float) -> Unit) {
        val size = if (wide) ROW else 28f
        val tall = size * CAP + 15f + BODY * CAP
        val base = (h - tall) / 2f + size * CAP
        val most = if (wide) w * 0.42f else w * 0.5f
        val end = max(heading(SIDE, SIDE + most, base, size, said = true, percent = false), SIDE + pair(SIDE, base + 15f + BODY * CAP, gb(d.free), tr("free")))
        var right = w - SIDE
        if (wide) right -= max(86f, percent(right, h / 2f + size * CAP / 2f, size) + 24f)
        drawing(max(end + 30f, SIDE + if (wide) 224f else 196f), right)
    }

    /** "2.9 GB free" on one line. Returns how wide it came out. */
    private fun pair(x: Float, base: Float, amount: String, word: String): Float {
        val n = b.text(amount, x, base, BODY, b.fg, 500)
        return n + 6f + b.text(word, x + n + 6f, base, BODY, b.fg2)
    }

    private fun pairEnd(right: Float, base: Float, amount: String, word: String, room: Float) {
        val n = b.text(word, right, base, BODY, b.fg2, align = Paint.Align.RIGHT, room = room - b.width(amount, BODY, 500) - 6f)
        b.text(amount, right - n - 6f, base, BODY, b.fg, 500, Paint.Align.RIGHT)
    }

    /** An amount over its word. Returns how wide it came out. */
    private fun amount(x: Float, base: Float, amount: String, word: String, room: Float) = max(
        b.text(amount, x, base - BODY * CAP - 13f, 28f, b.fg, 600, room = room), b.text(word, x, base, BODY, b.fg2, room = room),
    )

    private fun number(gb: Float) = String.format(Lang.locale, "%.1f", gb)
    private fun gb(gb: Float) = number(gb) + " GB"

    // ---------------------------------------------------------------- the map

    /** Blocks filled down the columns: the apps', then the system's, then what is free. The map's own corners are rounder. */
    private fun blocks(x: Float, y: Float, bw: Float, bh: Float, cols: Int, rows: Int, gap: Float, r: Float, round: Float) {
        val n = cols * rows
        val apps = (((d.apps ?: d.used) / d.total) * n).roundToInt()
        val lit = (used * n).roundToInt()
        val cw = (bw - gap * (cols - 1)) / cols
        val ch = (bh - gap * (rows - 1)) / rows
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until n) {
            val col = i / rows
            val row = i % rows
            val left = x + col * (cw + gap)
            val top = y + row * (ch + gap)
            fun corner(first: Boolean, up: Boolean) = if (col == (if (first) 0 else cols - 1) && row == (if (up) 0 else rows - 1)) round else r
            p.color = if (i < apps) main else if (i < lit) quieter else empty
            val k = floatArrayOf(corner(true, true), corner(false, true), corner(false, false), corner(true, false)).flatMap { listOf(it, it) }.toFloatArray()
            c.drawPath(Path().apply { addRoundRect(RectF(left, top, left + cw, top + ch), k, Path.Direction.CW) }, p)
        }
    }

    private enum class Part { APPS, SYSTEM, USED, FREE }

    /**
     * The parts under the map, each with its sign, amount and name: the first from the left edge, the
     * last to the right one, one between them in the middle of the room. Returns how tall they are.
     */
    private fun labels(x: Float, right: Float, base: Float): Float {
        val apps = d.apps
        val parts = if (apps == null) listOf(Part.USED to d.used, Part.FREE to d.free)
        else listOf(Part.APPS to apps, Part.SYSTEM to max(0f, d.used - apps), Part.FREE to d.free)
        val most = if (wide) 28f else 24f
        val under = if (small) 0f else if (wide) 22f else 20f
        val sign = if (wide) 38f else if (small) 21f else 31f
        val gap = if (wide) 13f else if (small) 7f else 10f
        val least = if (small) 10f else 14f
        var size = most
        // The unit goes before a number gets too small to read.
        var unit = if (small && parts.size > 2) "" else " GB"
        fun wide(i: Int): Float {
            val (part, gb) = parts[i]
            val line = b.width(number(gb), size, 600) + if (unit.isEmpty()) 0f else b.width(unit, size, 500)
            return sign * part.shape + gap + max(line, if (under > 0f) b.width(name(part), under) else 0f)
        }
        fun all() = parts.indices.sumOf { wide(it).toDouble() }.toFloat() + least * (parts.size - 1)
        while (all() > right - x && size > 21f) size -= 0.5f
        if (all() > right - x) unit = ""
        val lines = size * CAP + if (under > 0f) 11f + under * CAP else 0f
        val tall = max(lines, sign)
        val low = base - (tall - lines) / 2f
        val wides = parts.indices.map(::wide)
        val spots = if (parts.size == 2) listOf(x, right - wides[1])
        else listOf(x, (x + wides[0] + right - wides[2] - wides[1]) / 2f, right - wides[2])
        parts.forEachIndexed { i, (part, gb) ->
            sign(part, spots[i], base - tall / 2f, sign * part.shape)
            val at = spots[i] + sign * part.shape + gap
            val line = low - if (under > 0f) under * CAP + 11f else 0f
            val n = b.text(number(gb), at, line, size, b.fg, 600)
            b.text(unit, at + n, line, size, b.fg2, 500)
            if (under > 0f) b.text(name(part), at, low, under, b.fg2, room = (spots.getOrNull(i + 1) ?: (right + 6f)) - at - 4f)
        }
        return tall
    }

    /** What a sign's size is multiplied with for the four to look equally large. */
    private val Part.shape get() = when (this) { Part.APPS -> 0.9f; Part.SYSTEM -> 1f; else -> 0.86f }

    private fun name(part: Part) = when (part) {
        Part.APPS -> tr("Apps")
        Part.SYSTEM -> trAbout("storage", "System")
        Part.USED -> tr("in use").capital()
        Part.FREE -> tr("free").capital()
    }

    /** In the colour of its blocks: the Storage widget's signs for apps and system, a block for used, an empty one for free. */
    private fun sign(part: Part, x: Float, cy: Float, s: Float) = when (part) {
        Part.APPS -> {
            val a = s * 0.45f
            for (i in 0..1) for (j in 0..1) b.box(x + (s - a) * i, cy - s / 2f + (s - a) * j, a, a, a * 0.33f, main)
        }
        Part.SYSTEM -> b.on(x - 4.3f * s / GEAR_WIDE, cy - 12f * s / GEAR_WIDE, 24f * s / GEAR_WIDE) {
            c.drawPath(GEAR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = quieter })
        }
        Part.USED -> b.box(x, cy - s / 2f, s, s, s * 0.33f, main)
        Part.FREE -> {
            val e = s * 0.17f
            // A little stronger than its blocks, so that so fine a line shows.
            val grey = b.tones?.fg2 ?: if (b.clear) 0x99FFFFFF.toInt() else if (b.light) 0xFF9B9CA4.toInt() else 0xFF8A8B92.toInt()
            c.drawRoundRect(RectF(x + e / 2f, cy - s / 2f + e / 2f, x + s - e / 2f, cy + s / 2f - e / 2f), s * 0.25f, s * 0.25f, b.stroke(grey, e))
        }
    }

    // ---------------------------------------------------------------- the chip

    /**
     * A chip seen from straight above, [s] wide, in the middle of the box. Only the chip has depth, the
     * same on all four sides; its pins and lines are flat. The lines light up one after the other.
     * [big] and [unit] stand on it, and [m] is how fine the lines are.
     */
    private fun chip(x: Float, y: Float, bw: Float, bh: Float, s: Float, big: String, size: Float, unit: String, m: Float) {
        // A line for each GB where that makes a good chip, else for another even share of one.
        val each = listOf(1f, 0.5f, 2f, 1.5f, 0.25f, 3f, 4f).firstOrNull { (d.total / it).let { n -> n in 6f..16f && n % 2f == 0f } } ?: (d.total / 12f)
        val rows = (d.total / each / 2f).roundToInt()
        val v = d.used / each
        val mid = (rows - 1) / 2f
        val cx = x + bw / 2f
        val cy = y + bh / 2f
        val r = s * 0.15f
        val pitch = s * 0.74f / (rows - 1)
        val lw = min(5.4f * m, pitch * 0.6f)
        val dot = min(8f * m, bh / (2.5f * rows))
        val far = (bh - 2 * dot) / (rows - 1)
        val pinLong = 9f * m
        val pinTall = min(lw + 4.6f * m, pitch * 0.74f)
        val off = b.tones?.run { over(accent, 0.22f) } ?: if (b.clear) Color.WHITE else if (b.light) 0xFFD6D7DC.toInt() else 0xFF34353A.toInt()
        for (q in 0 until rows * 2) {
            val i = q % rows
            val side = if (q < rows) -1 else 1
            val f = (v - q).coerceIn(0f, 1f).let { if (it < 0.03f) 0f else if (it > 0.97f) 1f else it }
            val edge = cx + side * s / 2f
            val from = cy + (i - mid) * pitch
            val to = cy + (i - mid) * far
            val end = if (side < 0) x + dot else x + bw - dot
            val start = edge + side * pinLong
            val room = abs(end - start) - abs(to - from) - dot
            // The outer lines turn later than the inner ones, so they run beside each other.
            val spread = (mid - abs(i - mid)) * 2.5f / mid * min(pitch * 0.9f, max(0f, room) * 0.3f) * 0.55f
            val turn = start + side * (max(2f, min(room * 0.42f, 34f * m)) + spread)
            val line = Path().apply {
                moveTo(start - side * 2f, from)
                lineTo(turn, from)
                lineTo(turn + side * abs(to - from), to)
                lineTo(end, to)
            }
            fun pin(color: Int) = b.box(min(edge - side * 3f, start), from - pinTall / 2f, pinLong + 3f, pinTall, 1.6f * m, color)
            val base = if (f >= 1f) main else off
            // Glass shows through what is not in use, all of it as one.
            val faint = b.clear && f < 1f
            if (faint) c.saveLayerAlpha(RectF(min(edge, end) - dot - 4f, min(from, to) - dot - 4f, max(edge, end) + dot + 4f, max(from, to) + dot + 4f), 97)
            c.drawPath(line, b.stroke(base, lw))
            b.dot(end, to, dot, base)
            if (f <= 0f || f >= 1f) pin(base)
            if (faint) c.restore()
            if (f > 0f && f < 1f) {
                val part = Path()
                PathMeasure(line, false).let { it.getSegment(0f, it.length * f, part, true) }
                c.drawPath(part, b.stroke(main, lw))
                pin(main)
            }
        }
        val x0 = cx - s / 2f
        val y0 = cy - s / 2f
        // The same shadow all round.
        if (b.clear || b.light) c.drawRoundRect(
            RectF(x0 - 2 * m, y0 - 2 * m, x0 + s + 2 * m, y0 + s + 2 * m), r, r,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33000000; maskFilter = BlurMaskFilter(8f * m / 0.577f, BlurMaskFilter.Blur.NORMAL) },
        )
        val col = b.tones?.chip(CHIP_LIGHT) ?: if (b.clear) CHIP_GLASS else if (b.light) CHIP_LIGHT else CHIP_DARK
        val w1 = s * 0.066f
        val step = s * 0.034f
        val w2 = s * 0.02f
        step(x0, y0, s, w1, r, col[0], col[1], col[2], col[3], m)
        val at = w1 + step
        step(x0 + at, y0 + at, s - 2 * at, w2, max(3f, r - w1 * 0.8f - step * 0.6f), col[4], col[5], col[6], col[7], m)
        val ink = col[8]
        val plate = s - 2 * (at + w2)
        // The mark that says which way round a chip goes.
        if (s > 80f) b.dot(x0 + at + w2 + plate * 0.1f, y0 + at + w2 + plate * 0.1f, 3f * m, b.fade(ink, 0.32f))
        val small = 20f
        val gap = small * if (s > 80f) 0.5f else 0.33f
        val tall = size * CAP + if (unit.isEmpty()) 0f else gap + small * CAP
        val line = cy - tall / 2f + size * CAP
        chipText(big, cx, line, size, ink, 600, plate - 4f)
        if (unit.isNotEmpty()) chipText(unit, cx, line + gap + small * CAP, small, b.fade(ink, 0.74f), 500, plate - 4f)
    }

    /** Without the halo of text on glass: the chip is behind it, whatever the wallpaper. */
    private fun chipText(s: String, x: Float, base: Float, size: Float, color: Int, weight: Int, room: Float) {
        val p = b.paint(size, weight, color).apply { clearShadowLayer(); textAlign = Paint.Align.CENTER }
        val full = p.measureText(s)
        if (full > room) p.textSize = size * room / full
        c.drawText(s, x, base, p)
    }

    /** A square step seen from straight above: four slopes of one width, opposite ones alike, round what is on top. */
    private fun step(x: Float, y: Float, s: Float, wide: Float, r: Float, edge: Int, ends: Int, sides: Int, top: Int, m: Float) {
        b.box(x, y, s, s, r, edge)
        val e = 1.1f * m
        c.save()
        c.clipPath(Path().apply { addRoundRect(RectF(x + e, y + e, x + s - e, y + s - e), r - e, r - e, Path.Direction.CW) })
        b.box(x, y, s, s, 0f, sides)
        val mid = x + s / 2f to y + s / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ends }
        for (at in listOf(y, y + s)) c.drawPath(Path().apply { moveTo(x, at); lineTo(x + s, at); lineTo(mid.first, mid.second); close() }, p)
        c.restore()
        b.box(x + wide, y + wide, s - 2 * wide, s - 2 * wide, max(2f, r - wide * 0.8f), top)
    }

    // ---------------------------------------------------------------- the sticks

    /** Four sticks upright, each with [rows] chips and its contacts down the right, lit from the bottom, one stick after the other. */
    private fun sticks(x: Float, y: Float, bw: Float, bh: Float, gap: Float, rows: Int, m: Float) {
        val sw = (bw - 3 * gap) / 4f
        val lit = (used * 4 * rows).roundToInt()
        val board = b.tones?.quiet ?: when { b.clear -> 0x33FFFFFF; b.light -> 0x13000000; else -> 0x26FFFFFF }
        val off = b.tones?.run { over(accent, 0.28f) } ?: when { b.clear -> 0x2BFFFFFF; b.light -> 0x1A000000; else -> 0x26FFFFFF }
        val gold = b.tones?.beside ?: when { b.clear -> 0xFFF2CD78; b.light -> 0xFFCF9A2B; else -> 0xFFD9A740 }.toInt()
        val pad = sw * 0.17f
        val contact = sw * 0.2f
        val r = sw * 0.2f
        val g = 5f * m
        val cw = sw - 2 * pad - contact * 0.8f
        val ch = (bh - 2 * pad - g * (rows - 1)) / rows
        val pitch = 7.6f * m
        val from = y + r + 1.5f * m
        val long = bh - 2 * (r + 1.5f * m)
        val n = ((long + pitch * 0.36f) / pitch).toInt()
        val nudge = (long - (n * pitch - pitch * 0.36f)) / 2f
        for (s in 0 until 4) {
            val left = x + s * (sw + gap)
            b.box(left, y, sw, bh, r, board)
            // One is left out for the notch, off the middle as on a real one.
            for (i in 0 until n) if (i != n * 2 / 5) b.box(left + sw - contact, from + nudge + i * pitch, contact, pitch * 0.64f, 1.2f * m, gold)
            for (i in 0 until rows) b.box(left + pad, y + bh - pad - (i + 1) * ch - i * g, cw, ch, 3.6f * m, if (s * rows + i < lit) main else off)
        }
    }

    private companion object {
        const val P = 25f
        /** From the side of a one-row tile, whose round ends need a little more. */
        const val SIDE = 28f
        const val ROW = 30f
        const val BODY = 22f
        const val TIGHT = -0.022f
        /** The gear is this wide on its grid of 24. */
        const val GEAR_WIDE = 15.4f

        private fun chip(vararg c: Long) = c.map { it.toInt() }
        // The edge, its slopes at top and bottom and at the sides, the step; the same of the plate; the text.
        val CHIP_DARK = chip(0xFF4A4D56, 0xFF3A3C44, 0xFF2F3137, 0xFF26282D, 0xFF41444D, 0xFF383A42, 0xFF32343B, 0xFF2B2D33, 0xFFFFFFFF)
        val CHIP_LIGHT = chip(0xFF3E4048, 0xFF3A3C44, 0xFF2F3137, 0xFF25272C, 0xFF41444D, 0xFF383A42, 0xFF32343B, 0xFF2A2C32, 0xFFFFFFFF)
        val CHIP_GLASS = chip(0xFFFFFFFF, 0xFFDEE6F2, 0xFFCFDAEA, 0xFFF3F6FB, 0xFFFFFFFF, 0xFFE3EAF4, 0xFFD8E1EE, 0xFFFBFCFE, 0xFF14233D)
    }
}
