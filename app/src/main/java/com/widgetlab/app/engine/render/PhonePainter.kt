package com.widgetlab.app.engine.render

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.widgetlab.app.engine.data.PhoneData
import com.widgetlab.app.engine.data.PhoneFact
import com.widgetlab.app.engine.data.PhonePicture
import com.widgetlab.app.engine.render.BoardPainter.Companion.CAP
import com.widgetlab.app.engine.render.BoardPainter.Companion.LEAST
import kotlin.math.min

/**
 * The Phone widget: this very phone, and beside it what is worth knowing about it, laid out on a
 * grid of even rows and columns. The grid is only where things stand and the air between them; it
 * has no boxes. Each place on it holds one thing, large, over what it is, small.
 *
 * Until the phone's picture is there, a phone is drawn in the same place and the same pose, so
 * nothing moves when the picture arrives.
 */
internal class PhonePainter(private val b: BoardPainter, private val d: PhoneData) {
    private val w = b.w
    private val h = b.h
    private val p = if (b.two) 25f else 18f
    private val photo = PhonePicture.bitmap(d.photo)
    private val shape = photo?.let { it.width.toFloat() / it.height } ?: POSE

    fun draw() = when {
        !b.two -> row()
        w < 400f -> square()
        else -> tall()
    }

    // ---------------------------------------------------------------- the sizes

    /** 4x2 and 3x2: the phone the height of the tile, and three even rows beside it. */
    private fun tall() {
        val phone = spot(w - p, h - p, (w - 2 * p) * 0.5f, h - 2 * p)
        // In the middle where its width is what holds it back.
        phone.offset(0f, -(h - 2 * p - phone.height()) / 2f)
        phone(phone)
        val room = phone.left - 30f - p
        val cols = if (room >= 250f) 2 else 1
        val gap = 24f
        val side = (room - (cols - 1) * gap) / cols
        val block = FIGURE * CAP + UNDER + LEAST * CAP
        val step = (h - 2 * p - 3 * block) / 2f + block
        title(p, p, room)
        val facts = if (cols == 2) listOf(d.ram, d.storage, d.screen, d.system) else listOf(d.ram, d.storage)
        facts.forEachIndexed { i, f -> fact(f, p + (i % cols) * (side + gap), p + (1 + i / cols) * step, side, FIGURE) }
    }

    /** 2x2: the name over it all, under it two rows and the phone beside them. */
    private fun square() {
        title(p, p, w - 2 * p, 30f)
        val phone = spot(w - p, h - p, 122f, 150f)
        phone(phone)
        val room = phone.left - 16f - p
        val block = SMALL * CAP + UNDER + LEAST * CAP
        fact(d.ram, p, phone.top, room, SMALL)
        fact(d.storage, p, h - p - block, room, SMALL)
    }

    private fun row() {
        val tall = h - 2 * 15f
        val phone = spot(p + min(tall * shape, 76f), h - 15f, 76f, tall).apply { offset(0f, -(tall - height()) / 2f) }
        phone(phone)
        val x = phone.right + 18f
        val block = SMALL * CAP + UNDER + LEAST * CAP
        val top = (h - block) / 2f
        val facts = if (w >= 520f) listOf(d.ram, d.storage) else if (w >= 400f) listOf(d.storage) else emptyList()
        var right = w - p - 6f
        for (f in facts.asReversed()) {
            val need = minOf(maxOf(figure(f, SMALL), b.width(f.name, LEAST)), 110f)
            fact(f, right - need, top, need + 1f, SMALL)
            right -= need + 30f
        }
        val room = right - x
        val name = fitting(room)
        b.text(name, x, top + SMALL * CAP, 28f, b.fg, 600, room = room, spacing = -0.01f)
        b.text(if (facts.size == 2) d.chip else d.os, x, top + block, LEAST, b.fg2, room = room)
    }

    // ---------------------------------------------------------------- the places on the grid

    /** The phone's name and its chip, on the same two lines as a figure and what it is. */
    private fun title(x: Float, top: Float, room: Float, size: Float = FIGURE) {
        val name = fitting(room)
        val s = min(size, size * room / b.width(name, size, 600, -0.02f) * 0.985f).coerceAtLeast(LEAST)
        b.text(name, x - 1f, top + s * CAP, s, b.fg, 600, room = room, spacing = -0.02f)
        // Without its maker (SM7750) rather than cut short.
        val chip = if (b.width(d.chip, LEAST) > room) d.chip.substringAfter(' ') else d.chip
        b.text(chip, x, top + s * CAP + UNDER + LEAST * CAP, LEAST, b.fg2, room = room)
    }

    private fun figure(f: PhoneFact, size: Float) =
        b.width(f.value, size, 600, -0.03f) + if (f.unit.isEmpty()) 0f else size * 0.13f + b.width(f.unit, unit(size), 600)

    private fun unit(size: Float) = (size * 0.56f).coerceAtLeast(LEAST)

    /** One thing: how much, and under it of what. */
    private fun fact(f: PhoneFact, x: Float, top: Float, room: Float, size: Float) {
        // The figure and its unit are set smaller together, never one of them alone.
        val k = min(1f, room / figure(f, size))
        val base = top + size * CAP
        val left = x - size * k * 0.04f
        val end = left + b.text(f.value, left, base, size * k, b.fg, 600, spacing = -0.03f)
        if (f.unit.isNotEmpty()) b.text(f.unit, end + size * 0.13f * k, base, unit(size) * k, b.fg2, 600)
        b.text(f.name, x, base + UNDER + LEAST * CAP, LEAST, b.fg2, room = room)
    }

    /** The name without its 5G where it would come out too small with it. */
    private fun fitting(room: Float) = if (b.width(d.name, 25f, 600, -0.02f) > room) d.name.removeSuffix(" 5G") else d.name

    // ---------------------------------------------------------------- the phone

    /** The phone as large as [most] by [tall] lets it be, standing on [foot] with its right side at [right]. */
    private fun spot(right: Float, foot: Float, most: Float, tall: Float): RectF {
        val k = min(tall, most / shape)
        return RectF(right - k * shape, foot - k, right, foot)
    }

    private fun phone(r: RectF) {
        if (photo != null) b.c.drawBitmap(photo, null, r, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)) else drawn(r)
    }

    /** Back and front side by side, as the makers' own pictures have it, in the blue of the widgets. */
    private fun drawn(r: RectF) {
        val pw = r.height() * FRONT
        val curve = pw * 0.17f
        val back = RectF(r.left, r.top, r.left + pw, r.bottom)
        val front = RectF(r.right - pw, r.top, r.right, r.bottom)
        val clear = b.clear
        val blue = b.pal.accent
        fun body(at: RectF, out: Float = 0f) = Path().apply {
            addRoundRect(RectF(at.left - out, at.top - out, at.right + out, at.bottom + out), curve + out, curve + out, Path.Direction.CW)
        }
        // The back stops short of the front, so the two stay apart on glass as well.
        val behind = body(back).apply { op(body(front, (pw * 0.03f).coerceAtLeast(1.6f)), Path.Op.DIFFERENCE) }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fill.color = if (clear) 0x4DFFFFFF else b.fade(blue, 0.42f)
        b.c.drawPath(behind, fill)
        val s = pw * 0.44f
        val inset = pw * 0.09f
        b.box(back.left + inset, back.top + inset, s, s, s * 0.36f, if (clear) 0x59FFFFFF else b.fade(blue, 0.55f))
        for ((i, j) in listOf(0 to 0, 1 to 0, 0 to 1)) b.dot(back.left + inset + s * (0.3f + 0.4f * i), back.top + inset + s * (0.3f + 0.4f * j), s * 0.15f, b.tones?.tile ?: 0xE6FFFFFF.toInt())

        fill.color = if (clear) 0xE6FFFFFF.toInt() else blue
        b.c.drawPath(body(front), fill)
        val ink = if (clear) NAVY else b.onAcc
        val mid = front.centerX()
        b.dot(mid, front.top + pw * 0.13f, pw * 0.045f, b.fade(ink, 0.85f))
        val size = pw * 0.56f
        if (d.system.value.length in 1..2) b.text(d.system.value, mid, front.centerY() + size * CAP / 2f, size, ink, 600, Paint.Align.CENTER, spacing = -0.03f)
        val bar = pw * 0.34f
        b.box(mid - bar / 2f, front.bottom - pw * 0.115f, bar, pw * 0.035f, pw * 0.02f, b.fade(ink, 0.7f))
    }

    private companion object {
        /** A figure and the phone's name, on two rows of cells; [SMALL] on one, and on the 2x2. */
        const val FIGURE = 36f
        const val SMALL = 30f
        /** Between a figure and what it is. */
        const val UNDER = 12f
        /** How wide a phone is for its height, and the two of them together. */
        const val FRONT = 0.462f
        const val POSE = 0.8f
        val NAVY = 0xFF17345C.toInt()
    }
}
