package com.widgetlab.app.engine.render

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.data.StorageData
import com.widgetlab.app.engine.data.StorageKind
import com.widgetlab.app.engine.data.StoragePart
import com.widgetlab.app.engine.model.GraphicKind
import com.widgetlab.app.engine.render.BoardPainter.Companion.CAP
import com.widgetlab.app.engine.render.BoardPainter.Companion.LEAST
import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.trAbout
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

/**
 * The Storage widget's three styles: a bar with a tall pointer where used ends (Marker), fine lines
 * with each kind's icon hanging from where its lines begin (Hanging icons), and a bar under a scale
 * of GB (Scale). The kinds have ColorOS's own colours, and its symbols drawn again by hand.
 *
 * Until Usage access is allowed only used and free are known: the used part is then one colour.
 */
internal class StoragePainter(private val b: BoardPainter, private val d: StorageData, private val kind: GraphicKind) {
    private val c = b.c
    private val w = b.w
    private val h = b.h
    private val two = b.two
    private val wide = w >= 520f
    private val small = w < 400f
    private val colours = b.tones?.let { StorageKind.entries.zip(it.kinds).toMap() } ?: when { b.clear -> ON_GLASS; b.light -> LIGHT; else -> DARK }
    private val ink = b.tones?.fg ?: if (b.light) Color.BLACK else Color.WHITE
    private val rest = b.fade(ink, if (b.light) 0.16f else 0.2f)
    private val used = if (d.totalGb > 0) (d.usedGb / d.totalGb).coerceIn(0f, 1f) else 0f

    /** The kinds there is something of, as shares of the storage. One plain part while they are not known. */
    private val parts: List<Pair<Int, Float>> = d.parts.filter { it.gb >= LITTLE }.let { known ->
        val all = known.sumOf { it.gb.toDouble() }.toFloat()
        if (all <= 0f) listOf(b.acc to used) else known.map { colour(it) to it.gb / all * used }
    }

    private fun colour(p: StoragePart) = colours.getValue(p.kind)

    fun draw() {
        if (d.total.isEmpty()) return
        when (kind) {
            GraphicKind.STORAGE_HANGING -> hanging()
            GraphicKind.STORAGE_SCALE -> scaled()
            else -> marker()
        }
    }

    // ---------------------------------------------------------------- the styles

    private fun marker() {
        if (two) {
            title(P, P, TITLE, whole = !small)
            val top = P + TITLE * CAP + 22f
            val low = foot()
            pointer(P, top, w - 2 * P, low - 24f - top, 20f)
            return
        }
        var right = w - SIDE
        val title = title(SIDE, 20f, ROW_TITLE, whole = wide)
        val middle = 20f + ROW_TITLE * CAP / 2f
        // The largest kinds, right to left so that the largest stands first, as far as there is room.
        val shown = d.parts.take(if (wide) 3 else if (small) 0 else 2)
        fun need(p: StoragePart) = 24f + 7f + b.width(amount(p.gb), BODY)
        var n = shown.size
        while (n > 0 && right - shown.take(n).sumOf { need(it).toDouble() + 22f }.toFloat() < title) n--
        for (p in shown.take(n).asReversed()) {
            b.text(amount(p.gb), right, middle + BODY * CAP / 2f, BODY, b.fg2, align = Paint.Align.RIGHT)
            icon(p.kind, right - need(p), middle - 12f, 24f)
            right -= need(p) + 22f
        }
        val y = 20f + ROW_TITLE * CAP + 15f
        pointer(SIDE, y, w - 2 * SIDE, h - 18f - y, 16f)
    }

    private fun scaled() {
        val steps = if (small) 2 else 4
        if (two) {
            title(P, P, TITLE, whole = false)
            val top = P + TITLE * CAP + 23f
            scale(P, top, w - 2 * P, foot() - 23f - top - LEAST * CAP - 9f, steps, 9f)
        } else {
            title(SIDE, 17f, ROW_TITLE, whole = false)
            val y = 17f + ROW_TITLE * CAP + 14f
            scale(SIDE, y, w - 2 * SIDE, h - 18f - y - LEAST * CAP - 8f, steps, 7f)
        }
    }

    private fun hanging() {
        if (!two) {
            title(SIDE, 17f, ROW_TITLE, whole = !small)
            val y = 17f + ROW_TITLE * CAP + 12f
            lines(SIDE, y, w - 2 * SIDE, if (d.parts.isEmpty()) h - 18f - y else 18f, 19f, 0f, if (small) 3 else 6, 8f)
            return
        }
        title(P, P, TITLE, whole = !small)
        val top = P + TITLE * CAP + 26f
        if (d.parts.isEmpty()) {
            lines(P, top, w - 2 * P, plain() - 26f - top, 0f, 0f, 0, 0f)
            return
        }
        val (icon, amount) = if (wide) 30f to 24f else if (small) 28f to 22f else 25f to 21f
        lines(P, top, w - 2 * P, h - P - (11f + icon + 12f + amount * CAP) - top, icon, amount, if (small) 3 else 6, 11f)
    }

    // ---------------------------------------------------------------- the pieces

    /** "154 GB free of 512 GB", its capitals at [top]. Returns where it ends. */
    private fun title(x: Float, top: Float, size: Float, whole: Boolean): Float {
        val base = top + size * CAP
        val left = x - size * 0.045f
        val end = left + b.text("${d.free} ${d.unit}", left, base, size, b.fg, 600, spacing = -0.025f)
        val at = end + size * 0.22f
        val words = if (whole) tr("free of {0}", d.total) else tr("free")
        return at + b.text(words, at, base, BODY, b.fg2, room = w - x - at)
    }

    /** What stands under the bar: the kinds, or what can be said without them. Returns its top. */
    private fun foot(): Float {
        if (d.parts.isEmpty()) return plain()
        val icon = 27f
        val top = h - P - 3 * icon - 2 * 12f
        val cols = if (small) 1 else 2
        val gap = if (wide) 44f else 30f
        val cw = (w - 2 * P - (cols - 1) * gap) / cols
        d.parts.take(3 * cols).forEachIndexed { i, p ->
            val x = P + (i % cols) * (cw + gap)
            val mid = top + icon / 2f + (i / cols) * (icon + 12f)
            val base = mid + BODY * CAP / 2f
            icon(p.kind, x, mid - icon / 2f, icon)
            val many = b.text(amount(p.gb) + if (cols == 2 && !wide) "" else " GB", x + cw, base, BODY, b.fg2, align = Paint.Align.RIGHT)
            b.text(name(p.kind), x + icon + 11f, base, BODY, b.fg, 500, room = cw - icon - 11f - many - 8f)
        }
        return top
    }

    /** How much is used, and how to have it told apart. Returns its top. */
    private fun plain(): Float {
        val say = if (d.ask) b.wrap(tr("Allow Usage access in WidgetLab to see what fills it"), LEAST, w - 2 * P, 3) else emptyList()
        say.forEachIndexed { i, l -> b.text(l, P, h - P - (say.size - 1 - i) * 27f, LEAST, b.fg2, room = w - 2 * P) }
        val base = if (say.isEmpty()) h - P else h - P - (say.size - 1) * 27f - LEAST * CAP - 15f
        b.text(tr("{0} used", "${d.usedGb.roundToInt()} GB"), P, base, BODY, b.fg, 500, room = w - 2 * P)
        return base - BODY * CAP
    }

    /** A slim bar of what is used, a tall pointer where it ends, and a quiet ruler for what is free. */
    private fun pointer(x: Float, y: Float, long: Float, tall: Float, bar: Float) {
        val m = y + tall / 2f
        val r = bar / 2f
        // Never so near an end that the pointer would leave the tile or the bar be gone.
        val at = (x + long * used).coerceIn(x + bar + 10f, x + long - 3f)
        val end = at - 7f
        c.save()
        c.clipPath(Path().apply {
            addRoundRect(RectF(x, m - r, end, m + r), floatArrayOf(r, r, 2.5f, 2.5f, 2.5f, 2.5f, r, r), Path.Direction.CW)
        })
        var a = x
        val all = parts.sumOf { it.second.toDouble() }.toFloat().coerceAtLeast(0.0001f)
        for ((color, share) in parts) {
            val q = share / all * (end - x)
            b.box(a, m - r, q + 0.4f, bar, 0f, color)
            a += q
        }
        c.restore()
        val s = at + 9.5f
        val room = x + long - 1.2f - s
        if (room >= 0f) {
            val n = max(1, (room / 7.6f).roundToInt() + 1)
            val step = if (n > 1) room / (n - 1) else 0f
            for (j in 0 until n) {
                // A long line for every fifth, counted from the end, but none right beside the pointer.
                val far = (n - 1 - j) % 5 == 0 && j > 1
                val q = if (far) r else bar * 0.3f
                line(if (n > 1) s + j * step else x + long - 1.2f, m - q, m + q, b.fade(ink, (if (b.light) 0.16f else 0.2f) + if (far) 0.22f else 0.06f))
            }
        }
        b.box(at - 3f, y, 6f, tall, 3f, b.fg)
    }

    /** The GB written above, the bar under them. [y] is the top of the numbers. */
    private fun scale(x: Float, y: Float, long: Float, tall: Float, steps: Int, r: Float) {
        for (k in 0..steps) {
            val align = if (k == 0) Paint.Align.LEFT else if (k == steps) Paint.Align.RIGHT else Paint.Align.CENTER
            val nudge = if (k == 0) -0.8f else if (k == steps) 0.8f else 0f
            b.text("${k * d.totalGb / steps}", x + long * k / steps + nudge, y + LEAST * CAP, LEAST, b.fg2, align = align)
        }
        val top = y + LEAST * CAP + 9f
        val end = long * used
        var a = x
        val cells = parts.map { (color, share) -> (color to RectF(a, top, a + share * long + 0.4f, top + tall)).also { a += share * long } }
        b.glow(8f, 0.5f) { paint -> for ((color, cell) in cells) c.drawRect(cell, paint(color)) }
        b.box(x, top, long, tall, r, b.tones?.quiet ?: if (b.light) b.fade(ink, 0.08f) else if (b.clear) b.fade(ink, 0.22f) else 0xFF1F1F1F.toInt())
        c.save()
        c.clipPath(Path().apply { addRoundRect(RectF(x, top, x + max(end, 2 * r), top + tall), r, r, Path.Direction.CW) })
        for ((color, cell) in cells) b.box(cell.left, cell.top, cell.width(), cell.height(), 0f, color)
        c.restore()
        // On glass the one plain colour is white itself.
        val over = b.tones?.run { b.fade(tile, 0.7f) } ?: if (b.clear && d.parts.isEmpty()) b.fade(Color.BLACK, 0.3f) else b.fade(Color.WHITE, 0.7f)
        for (k in 1 until steps) {
            val on = long * k / steps
            val q = tall * 0.2f
            line(x + on, top + tall / 2f - q, top + tall / 2f + q, if (on < end) over else b.fade(ink, 0.35f), 1.8f)
        }
    }

    /**
     * Fine lines, one for so many GB. Where a kind begins its line runs on down, and its icon and
     * amount hang beside it. Icons that would touch move apart, and their lines bend to follow.
     */
    private fun lines(x: Float, y: Float, long: Float, tall: Float, icon: Float, amount: Float, most: Int, gap: Float) {
        val n = (long / 5f).roundToInt()
        val step = (long - THIN) / (n - 1)
        fun at(i: Int) = x + THIN / 2f + i * step
        val top = y + THIN / 2f
        val foot = y + tall - THIN / 2f
        val counts = shareOut(n)
        val starts = counts.runningFold(0) { sum, k -> sum + k }
        val known = d.parts.filter { it.gb >= LITTLE }
        val soft = if (b.clear) 0.8f else if (b.light) 0.55f else 0.62f
        parts.forEachIndexed { i, (color, _) -> for (k in starts[i] + 1 until starts[i + 1]) line(at(k), top, foot, b.fade(color, soft)) }

        // Where each hangs: beside its own line, or as near as those beside it let it.
        val hung = known.take(most)
        val room = hung.map { 7.5f + max(icon, if (amount > 0f) b.width(amount(it.gb), amount, 500) else 0f) }
        val spots = FloatArray(hung.size)
        for (i in hung.indices) spots[i] = max(at(starts[i]), if (i == 0) 0f else spots[i - 1] + room[i - 1] + 7.5f)
        for (i in hung.indices.reversed()) spots[i] = min(spots[i], (if (i == hung.lastIndex) x + long else spots[i + 1] - 7.5f) - room[i])
        val low = y + tall + gap + icon + if (amount > 0f) 12f + amount * CAP else 0f
        parts.forEachIndexed { i, (color, _) ->
            val p = hung.getOrNull(i)
            if (p == null) {
                line(at(starts[i]), top, foot, color)
                return@forEachIndexed
            }
            c.drawPath(Path().apply {
                moveTo(at(starts[i]), top)
                if (spots[i] != at(starts[i])) {
                    lineTo(at(starts[i]), foot)
                    lineTo(spots[i], y + tall + gap - 3f)
                }
                lineTo(spots[i], low - THIN / 2f)
            }, b.stroke(color, THIN))
            icon(p.kind, spots[i] + 7.5f, y + tall + gap, icon)
            if (amount > 0f) b.text(amount(p.gb), spots[i] + 7.5f, low, amount, b.fg, 500)
        }
        for (k in starts.last() until n) line(at(k), top, foot, rest)
    }

    /** How many of [n] lines each part gets: at least one, and all of them together no more than is used. */
    private fun shareOut(n: Int): List<Int> {
        val exact = parts.map { it.second * n }
        val got = exact.map { max(1, it.toInt()) }.toMutableList()
        val want = exact.sum().roundToInt()
        for (i in exact.indices.sortedByDescending { exact[it] - exact[it].toInt() }) if (got.sum() < want && exact[i] >= 1f) got[i]++
        while (got.sum() > n) got[got.indexOf(got.max())]--
        return got
    }

    private fun line(x: Float, y0: Float, y1: Float, color: Int, thick: Float = THIN) = c.drawLine(x, y0, x, y1, b.stroke(color, thick))

    /** Whole GB, and a tenth of one only under ten of them. */
    private fun amount(gb: Float): String {
        val tenths = (gb * 10).roundToInt()
        return if (tenths >= 100 || tenths % 10 == 0) "${gb.roundToInt()}" else String.format(Lang.locale, "%.1f", gb)
    }

    private fun name(kind: StorageKind) = when (kind) {
        StorageKind.APPS -> tr("Apps")
        StorageKind.PHOTOS -> tr("Photos")
        StorageKind.VIDEOS -> tr("Videos")
        StorageKind.MUSIC -> trAbout("storage", "Music")
        StorageKind.FILES -> tr("Files")
        StorageKind.SYSTEM -> trAbout("storage", "System")
    }

    /** ColorOS's symbol for a kind, white on a tile of its colour. */
    private fun icon(kind: StorageKind, x: Float, y: Float, size: Float) = b.on(x, y, size) {
        // The light grey that reads in a bar on glass is too light behind a white gear.
        val back = if (b.clear && kind == StorageKind.SYSTEM) 0xFF697386.toInt() else colours.getValue(kind)
        b.box(0f, 0f, 24f, 24f, 7.4f, back)
        val white = b.tones?.onto(back) ?: Color.WHITE
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = white }
        fun both(path: Path, thick: Float) {
            c.drawPath(path, fill)
            c.drawPath(path, b.stroke(white, thick))
        }
        when (kind) {
            StorageKind.APPS -> for (i in 0..1) for (j in 0..1) b.box(5.7f + 6.9f * i, 5.7f + 6.9f * j, 5.7f, 5.7f, 1.9f, white)
            StorageKind.PHOTOS -> {
                b.dot(16.7f, 7.7f, 1.75f, white)
                both(poly(6.1f, 16.7f, 10f, 9.7f, 12.9f, 14.2f, 14.4f, 12.3f, 17.9f, 16.7f), 1.8f)
            }
            StorageKind.VIDEOS -> {
                b.box(4.9f, 7.1f, 10.6f, 9.8f, 2.5f, white)
                b.dot(7.6f, 9.8f, 0.85f, back)
                both(poly(17.7f, 10.7f, 18.7f, 9.7f, 18.7f, 14.3f, 17.7f, 13.3f), 1.5f)
            }
            StorageKind.MUSIC -> {
                c.drawOval(RectF(6.45f, 13.15f, 12.35f, 18.65f), fill)
                c.drawPath(NOTE, fill)
            }
            StorageKind.FILES -> for ((end, at) in listOf(9.7f to 8.2f, 12.9f to 12f, 17.1f to 15.8f)) c.drawLine(6.9f, at, end, at, b.stroke(white, 2.2f))
            StorageKind.SYSTEM -> c.drawPath(GEAR, fill)
        }
    }

    private fun poly(vararg p: Float) = Path().apply {
        moveTo(p[0], p[1])
        for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1])
        close()
    }

    private companion object {
        const val P = 25f
        /** From the side of a one-row tile, whose round ends need a little more. */
        const val SIDE = 27f
        const val TITLE = 44f
        const val ROW_TITLE = 30f
        const val BODY = 22f
        const val THIN = 2.4f
        /** Under this many GB a kind says 0 and takes no part of the bar. */
        const val LITTLE = 0.05f

        private fun colours(vararg c: Long) = StorageKind.entries.zip(c.map { it.toInt() }).toMap()
        // Apps, photos, videos, music, files, system: ColorOS 17's, a little lighter where the dark needs it.
        val DARK = colours(0xFF48BD54, 0xFF317FF5, 0xFF7567F5, 0xFFF08A2C, 0xFF00A1FF, 0xFF8E95A3)
        val LIGHT = colours(0xFF3DAF4A, 0xFF317FF5, 0xFF6153E6, 0xFFEB8226, 0xFF00A1FF, 0xFF858C99)
        val ON_GLASS = colours(0xFF55CF62, 0xFF4A92FF, 0xFF8C80FF, 0xFFFF9A3D, 0xFF2BB3FF, 0xFFD3D8E1)

        val NOTE: Path by lazy {
            androidx.core.graphics.PathParser.createPathFromPathData("M10.7 7.7C10.7 6.6 11.3 5.9 12.3 5.6L15.2 4.8C16 4.6 16.7 5.1 16.7 5.9V7.9C16.7 8.6 16.3 9.1 15.6 9.3L12.35 10.2V15.9H10.7Z")
        }
    }
}

/** The sign for the system, on a grid of 24: six soft lobes round a hole. */
internal val GEAR: Path by lazy {
    Path().apply {
        fillType = Path.FillType.EVEN_ODD
        for (i in 0 until 96) {
            val a = 2 * PI * i / 96
            val r = 6.75 + 0.95 * tanh(2.1 * cos(6 * a)) / tanh(2.1)
            val x = (12 + r * sin(a)).toFloat()
            val y = (12 - r * cos(a)).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
        addCircle(12f, 12f, 2.7f, Path.Direction.CW)
    }
}
