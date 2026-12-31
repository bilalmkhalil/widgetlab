package com.widgetlab.app.engine.render

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.graphics.ColorUtils
import com.widgetlab.app.engine.data.MonthData
import com.widgetlab.app.engine.data.MonthEvent
import com.widgetlab.app.engine.model.GraphicKind
import com.widgetlab.app.engine.render.BoardPainter.Companion.CAP
import com.widgetlab.app.engine.render.BoardPainter.Companion.LEAST
import com.widgetlab.app.engine.tr
import kotlin.math.max
import kotlin.math.min

/**
 * The Month widget: the month as a calendar page, today in a blue circle, and beside it what is on.
 * One row high it is this week and the next event. In its second style the date is on a flip calendar.
 */
internal class MonthPainter(private val b: BoardPainter, private val d: MonthData, private val kind: GraphicKind) {
    private val w = b.w
    private val h = b.h
    private val wide = w >= 520f
    private val small = w < 400f

    /** Blue under white on live blur too, as it is the one thing to find at a glance. */
    private val disc = if (b.clear) BLUE else b.acc
    private val onDisc = b.tones?.onAccent ?: if (ColorUtils.calculateLuminance(disc or 0xFF000000.toInt()) > 0.42) 0xFF14181F.toInt() else Color.WHITE
    private val weekend = if (b.clear) 0xFFB3D1FF.toInt() else b.acc

    fun draw() = when {
        kind == GraphicKind.MONTH_FLIP -> if (b.two) flip() else flipRow()
        b.two -> page()
        else -> row()
    }

    // ---------------------------------------------------------------- two rows

    private fun page() {
        val grid = if (small) w - 2 * P else if (wide) 240f else 197f
        val title = P + TITLE * CAP
        val foot = h - P
        b.text(d.title, P - 1f, title, TITLE, b.fg, 500, room = grid, spacing = -0.01f)

        val heads = title + 22f + LEAST * CAP
        heads(P, grid, heads)
        val rows = (d.lead + d.days + 6) / 7
        val pitch = (foot - heads) / rows
        for (n in 1..d.days) {
            val at = d.lead + n - 1
            val x = column(P, grid, at % 7)
            val base = heads + (at / 7 + 1) * pitch
            day(n, x, base, n == d.today, min(R, min(pitch, (grid - 2 * HALF) / 6f - 1f) / 2f))
            d.marks[n]?.takeIf { n != d.today }?.let { b.dot(x, base + min(7.6f, (pitch - LEAST * CAP) / 2f), 2.2f, tone(it)) }
        }
        if (!small) (P + grid + if (wide) 34f else 22f).let { list(it, w - P - it, title, foot) }
    }

    /** What is on, its first line level with the title and its fourth event's last with the last week. */
    private fun list(x: Float, room: Float, first: Float, foot: Float) {
        val under = UNDER
        if (d.events.isEmpty()) {
            b.wrap(none(), SMALL, room, 4).forEachIndexed { i, l -> b.text(l, x, first + i * 29f, SMALL, b.fg2, room = room) }
            return
        }
        val pitch = (foot - first - under) / 3f
        val at = x + 2 * RING + 10f
        val left = x + room - at
        // All names in one size: a long one makes the others as small as itself.
        val size = if (d.events.all { b.width(it.name, NAME, 500) <= left }) NAME else LEAST
        d.events.take(4).forEachIndexed { i, e ->
            val base = first + i * pitch
            ring(e, x + RING, base - size * CAP / 2f)
            b.text(e.name, at, base, size, if (e.past) b.fg2 else b.fg, 500, room = left)
            b.text(if (b.width(e.at, LEAST) <= left) e.at else e.day, at, base + under, LEAST, b.fg2, room = left)
        }
    }

    // ---------------------------------------------------------------- one row

    private fun row() {
        val grid = if (small) 0f else if (wide) 232f else 206f
        val room = w - 2 * SIDE - if (small) 0f else grid + 26f
        val size = if (small) 28f else TITLE
        val gap = 16f
        val top = (h - size * CAP - gap - SMALL * CAP) / 2f
        b.text(d.title, SIDE - 1f, top + size * CAP, size, b.fg, 500, room = room, spacing = -0.01f)
        val base = top + (size + SMALL) * CAP + gap
        val next = d.events.firstOrNull { !it.past }
        if (next == null) b.text(d.weekday, SIDE, base, SMALL, b.fg2, room = room)
        else {
            ring(next, SIDE + RING, base - SMALL * CAP / 2f)
            val at = SIDE + 2 * RING + 9f
            val left = SIDE + room - at
            // The day it is on goes first where both don't fit: it says more than half a name.
            val day = b.width(next.day, SMALL) + 10f
            val n = b.text(next.name, at, base, SMALL, b.fg, 500, room = if (wide) left - day else left)
            if (wide || left - n >= day) b.text(next.day, at + n + 10f, base, SMALL, b.fg2, room = left - n - 10f)
        }
        if (small) return
        val x = w - SIDE - grid
        val between = 19f
        val heads = (h - 2 * LEAST * CAP - between) / 2f + LEAST * CAP
        heads(x, grid, heads)
        // Days of the month before or after are fainter.
        d.week.forEachIndexed { i, n ->
            val here = n in (d.today - 6)..(d.today + 6)
            day(n, column(x, grid, i), heads + between + LEAST * CAP, n == d.today, R, faint = !here)
        }
    }

    // ---------------------------------------------------------------- the flip calendar

    private fun flip() {
        if (small) {
            // The names under the cards are as far from them as from the edge.
            val base = h - P + 3f
            cards(EDGE, (w - 2 * EDGE - SPLIT) / 2f, h - 2 * EDGE - P - LEAST * CAP - 4f, 164f, true)
            val left = w - 2 * P - 14f
            val fits = b.width(d.weekday, SMALL, 600) + b.width(d.month, SMALL) <= left
            val month = if (fits) d.month else d.monthShort
            b.text(d.weekday, P, base, SMALL, weekend, 600, room = left - b.width(month, SMALL))
            b.text(month, w - P, base, SMALL, b.fg2, align = Paint.Align.RIGHT)
            return
        }
        val card = if (wide) 140f else 104f
        cards(EDGE, card, h - 2 * EDGE, if (wide) 190f else 142f, false)
        val x = EDGE + 2 * card + SPLIT + if (wide) 30f else 22f
        val room = w - P - x
        val size = if (wide) TITLE else 30f
        val top = P + size * CAP
        b.text(d.weekday, x - 1f, top, size, b.fg, 600, room = room)
        b.text(d.month, x, top + 31f, SMALL, b.fg2, room = room)
        val foot = h - P
        if (d.events.isEmpty()) {
            val lines = b.wrap(none(), SMALL, room, if (wide) 3 else 4)
            lines.forEachIndexed { i, l -> b.text(l, x, foot - (lines.size - 1 - i) * 29f, SMALL, b.fg2, room = room) }
            return
        }
        val two = d.events.take(2)
        val size2 = if (two.all { b.width(it.name, NAME, 500) <= room - NAMES }) NAME else LEAST
        two.forEachIndexed { i, e -> event(e, x, foot - UNDER - (two.size - 1 - i) * 74f, room, size2) }
    }

    private fun flipRow() {
        val card = 58f
        cards(10f, card, h - 20f, 66f, false)
        val x = 10f + 2 * card + SPLIT + 20f
        val next = d.events.firstOrNull { !it.past }
        val side = if (wide) 338f else w
        val room = (if (wide) side - 22f else w - SIDE) - x
        val size = 28f
        val gap = 16f
        val top = (h - (size + SMALL) * CAP - gap) / 2f + size * CAP
        val base = top + gap + SMALL * CAP
        if (small || wide) {
            b.text(d.weekday, x - 1f, top, size, b.fg, 600, room = room)
            b.text(d.month, x, base, SMALL, b.fg2, room = room)
            if (!wide) return
            if (next != null) event(next, side, top, w - SIDE - side, NAME)
            else b.wrap(none(brief = true), SMALL, w - SIDE - side, 2).let { l -> l.forEachIndexed { i, s -> b.text(s, side, if (l.size == 1) (h + SMALL * CAP) / 2f else if (i == 0) top else base, SMALL, b.fg2, room = w - SIDE - side) } }
            return
        }
        val n = b.text(d.weekday, x - 1f, top, size, b.fg, 600, room = room)
        if (next == null) return Unit.also { b.text(d.month, x, base, SMALL, b.fg2, room = room) }
        if (n + 10f + b.width(d.month, SMALL) <= room) b.text(d.month, x + n + 9f, top, SMALL, b.fg2)
        ring(next, x + RING, base - SMALL * CAP / 2f)
        val left = room - NAMES
        val day = b.width(next.day, SMALL) + 10f
        val m = b.text(next.name, x + NAMES, base, SMALL, b.fg, 500, room = left)
        if (left - m >= day) b.text(next.day, x + NAMES + m + 10f, base, SMALL, b.fg2)
    }

    /**
     * The day on two cards, each of two halves that meet at a hinge. Round where they follow the
     * tile's corners, all four of them when they are [across] it.
     */
    private fun cards(edge: Float, cw: Float, ch: Float, size: Float, across: Boolean) {
        val outer = max(INNER, (if (b.corner > 0f) b.corner else 48f) - edge)
        val inner = min(INNER, cw / 6f)
        val mid = edge + ch / 2f
        val upper = b.tones?.quiet ?: when { b.clear -> 0x3DFFFFFF; b.light -> 0x14000000; else -> 0x26FFFFFF }
        val lower = b.tones?.run { over(accent, 0.1f) } ?: when { b.clear -> 0x2BFFFFFF; b.light -> 0x0C000000; else -> 0x1DFFFFFF }
        val pin = b.tones?.fg2 ?: when { b.clear -> 0x99FFFFFF.toInt(); b.light -> 0xFFA9ADB8.toInt(); else -> 0xFF8A8D96.toInt() }
        d.today.toString().padStart(2, '0').forEachIndexed { i, digit ->
            val x = edge + i * (cw + SPLIT)
            val left = if (i == 0) outer else inner
            val right = if (i == 1 && across) outer else inner
            val foot = if (i == 0 && !across) outer else inner
            half(x, edge, cw, ch / 2f - HINGE, floatArrayOf(left, left, right, right, 4f, 4f, 4f, 4f), upper)
            half(x, mid + HINGE, cw, ch / 2f - HINGE, floatArrayOf(4f, 4f, 4f, 4f, inner, inner, foot, foot), lower)
            for (part in listOf(RectF(x, edge, x + cw, mid - HINGE), RectF(x, mid + HINGE, x + cw, edge + ch))) {
                b.c.save()
                b.c.clipRect(part.left, part.top, part.right, part.bottom)
                b.text(digit.toString(), x + cw / 2f, mid + size * CAP / 2f, size, b.fg, 600, Paint.Align.CENTER)
                b.c.restore()
            }
            // One row high there is no room for the pins beside a figure.
            if (b.two) for (px in listOf(x + 7f, x + cw - 13f)) b.box(px, mid - 10f, 6f, 20f, 3f, pin)
        }
    }

    private fun half(x: Float, y: Float, cw: Float, ch: Float, radii: FloatArray, color: Int) =
        b.c.drawPath(Path().apply { addRoundRect(RectF(x, y, x + cw, y + ch), radii, Path.Direction.CW) }, Paint(Paint.ANTI_ALIAS_FLAG).also { it.color = color })

    private fun event(e: MonthEvent, x: Float, base: Float, room: Float, size: Float) {
        val left = room - NAMES
        ring(e, x + RING, base - size * CAP / 2f)
        b.text(e.name, x + NAMES, base, size, if (e.past) b.fg2 else b.fg, 500, room = left)
        b.text(if (b.width(e.at, LEAST) <= left) e.at else e.day, x + NAMES, base + UNDER, LEAST, b.fg2, room = left)
    }

    // ---------------------------------------------------------------- pieces

    /** What is said where the events would be. */
    private fun none(brief: Boolean = false) = if (d.allowed) (if (d.unlisted) tr("Nothing else this month") else tr("No events this month")) else if (wide && !brief) tr("Allow calendar access in WidgetLab to see your events") else tr("Allow access in WidgetLab")

    /** The middle of column [i], the outer numbers touching both ends of [grid]. */
    private fun column(x: Float, grid: Float, i: Int) = x + HALF + i * (grid - 2 * HALF) / 6f

    private fun heads(x: Float, grid: Float, base: Float) = d.heads.forEachIndexed { i, s ->
        b.text(s, column(x, grid, i), base, LEAST, if (i in d.weekend) weekend else b.fg, 600, Paint.Align.CENTER)
    }

    private fun day(n: Int, x: Float, base: Float, today: Boolean, r: Float, faint: Boolean = false) {
        if (today) b.dot(x, base - LEAST * CAP / 2f, r, disc)
        b.text(n.toString(), x, base, LEAST, if (today) onDisc else if (faint) b.fg2 else b.fg, if (today) 600 else 500, Paint.Align.CENTER)
    }

    private fun ring(e: MonthEvent, x: Float, y: Float) =
        b.c.drawCircle(x, y, RING - 2f, b.stroke(b.fade(tone(e.color), if (e.past) 0.6f else 1f), 4f))

    /** A calendar's own colour, kept apart from the tile. In Dynamic Color each has one of the palette's. */
    private fun tone(color: Int): Int {
        if (color != 0) b.tones?.let { return it.one(color) }
        if (color == 0) return if (b.clear) Color.WHITE else b.acc
        val solid = color or 0xFF000000.toInt()
        val lum = ColorUtils.calculateLuminance(solid)
        return when {
            b.light && lum > 0.55 -> ColorUtils.blendARGB(solid, Color.BLACK, 0.22f)
            !b.light && lum < 0.16 -> ColorUtils.blendARGB(solid, Color.WHITE, 0.35f)
            else -> solid
        }
    }

    private companion object {
        const val P = 25f
        const val SIDE = 18f
        const val TITLE = 32f
        const val NAME = 24f
        const val SMALL = 22f
        /** Half of a two-figure number. */
        const val HALF = 12f
        /** Of today's circle, and of the ring before an event. */
        const val R = 15.5f
        const val RING = 7f
        const val BLUE = 0xFF3380FF.toInt()
        /** From the tile's edge to the flip cards, between the two, and half of what is open at the hinge. */
        const val EDGE = 12f
        const val SPLIT = 6f
        const val HINGE = 2.2f
        const val INNER = 12f
        /** From the ring to its name, and from the name down to the time. */
        const val NAMES = 24f
        val UNDER = 11f + LEAST * CAP
    }
}
