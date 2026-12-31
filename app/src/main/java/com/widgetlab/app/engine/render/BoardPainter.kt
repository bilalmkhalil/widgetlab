package com.widgetlab.app.engine.render

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.PathParser
import com.widgetlab.app.engine.data.Ask
import com.widgetlab.app.engine.data.BatteryData
import com.widgetlab.app.engine.data.BoardJson
import com.widgetlab.app.engine.data.ClockCity
import com.widgetlab.app.engine.data.ClockData
import com.widgetlab.app.engine.data.ClocksData
import com.widgetlab.app.engine.data.CountdownData
import com.widgetlab.app.engine.data.HoursData
import com.widgetlab.app.engine.data.MemoryData
import com.widgetlab.app.engine.data.MonthData
import com.widgetlab.app.engine.data.MusicData
import com.widgetlab.app.engine.data.NextUpData
import com.widgetlab.app.engine.data.PhoneData
import com.widgetlab.app.engine.data.SpeedData
import com.widgetlab.app.engine.data.StepsData
import com.widgetlab.app.engine.data.StorageData
import com.widgetlab.app.engine.data.TogglesData
import com.widgetlab.app.engine.data.UsageData
import com.widgetlab.app.engine.data.hourLabel
import com.widgetlab.app.engine.model.GraphicKind
import com.widgetlab.app.engine.tr
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Where the toggle buttons go, in the boards' own units. Shared by the drawing and by the
 * Home screen, which lays a tappable view over each button.
 */
object ToggleLayout {
    /** A button: the area that takes the tap, and the circle drawn in it. */
    class Spot(val key: String, val x: Float, val y: Float, val w: Float, val h: Float, val cx: Float, val cy: Float, val d: Float)

    /** Two sliders beside (WIDE), words beside (SIDE), icons alone, names under, or one row. */
    enum class Kind { WIDE, SIDE, SQUARE, NAMED, STRIP, MINI }

    fun kind(bw: Float, bh: Float, names: Boolean): Kind = when {
        bh == BoardPainter.ONE -> if (bw >= 400f) Kind.STRIP else Kind.MINI
        bw >= 520f -> Kind.WIDE
        bw >= 400f -> Kind.SIDE
        names -> Kind.NAMED
        else -> Kind.SQUARE
    }

    fun spots(data: TogglesData, bw: Float, bh: Float): List<Spot> {
        val k = kind(bw, bh, data.names)
        val keys = if (k == Kind.MINI) data.pair else data.items.map { it.key }
        val cols = if (k == Kind.STRIP) 4 else 2
        val rows = if (bh == BoardPainter.ONE) 1 else 2
        // Circles alone share the space evenly: the same gap between them as at the edges.
        val d = when (k) {
            Kind.WIDE -> SLIDER
            Kind.SIDE -> 80f
            Kind.SQUARE -> (minOf(bw, bh) - 3 * 20f) / 2f
            Kind.NAMED -> 84f
            else -> bh - 2 * 15f
        }
        val name = if (k == Kind.NAMED) 27f else 0f
        val gy = (bh - rows * (d + name)) / (rows + 1)
        val beside = k == Kind.SIDE
        val gx = when (k) { Kind.SIDE -> 18f; Kind.WIDE -> GAP; else -> (bw - cols * d) / (cols + 1) }
        val cw = if (beside) (bw - gx * (cols + 1)) / cols else d
        return keys.take(cols * rows).mapIndexed { i, key ->
            val x = gx + (i % cols) * (cw + gx)
            val y = gy + (i / cols) * (d + name + gy)
            Spot(key, x, y, cw, d + name, x + d / 2f, y + d / 2f, d)
        }
    }

    /** How tall a slider is, and a circle beside it; and the gap round each of them. */
    const val SLIDER = 114f
    const val GAP = 20f
    /** How large the icon on a slider is; it stands where a circle's would. */
    const val ICON = 52f

    /** Media above, the ringtone below: right of the circles on the 4x2, and nowhere else. */
    fun sliders(bw: Float, bh: Float): List<RectF> =
        if (kind(bw, bh, false) != Kind.WIDE) emptyList()
        else List(2) { i -> (GAP + i * (SLIDER + GAP)).let { RectF(3 * GAP + 2 * SLIDER, it, bw - GAP, it + SLIDER) } }
}

/**
 * The boards drawn as one piece: Hours, Countdown, Next up, Data usage, Network speed,
 * World clock and Toggles, and those with a painter of their own. Each is drawn in the units of its design: a tile 288 tall for
 * two rows of cells, 110 for one, and as wide as the widget makes it, all scaled to the real
 * size at once. Text is placed by its ink (cap tops and baselines), so every gap is the
 * padding and nothing else.
 *
 * On live blur the drawing is all white, whatever the wallpaper: the blue that marks what
 * matters on a tile is a white there, and everything behind it steps back by being see-through.
 */
internal class BoardPainter(
    internal val c: Canvas,
    widthPx: Float,
    heightPx: Float,
    internal val pal: ResolvedPalette,
    internal val onBlur: Boolean,
    /** One row of cells rather than two. Told, not worked out: a 5x2 has the shape of a 2x1. */
    oneRow: Boolean,
    /** The tile's corner in px, for a drawing that follows its edge. */
    cornerPx: Float = 0f,
    /** Leave out what the Home screen moves by itself (Music, see [MusicPainter], and the hands of the clocks). */
    private val still: Boolean = false,
) {
    internal val h = if (oneRow) ONE else TWO
    /** How many px one unit is. */
    internal val u = heightPx / h
    internal val corner = cornerPx / u
    internal val w = widthPx / u
    internal val two = h == TWO
    private val wide = w >= 520f
    private val strip = !two && w >= 400f
    private val p = if (two) 25f else 18f

    internal val clear = onBlur && pal.dark
    internal val light = !pal.dark
    internal val fg = pal.fg
    internal val fg2 = pal.fg2
    internal val acc = if (clear) Color.WHITE else pal.accent
    /** Dynamic Color's palette. In every other look there is none, and a drawing has the colours it was given. */
    internal val tones = pal.tones
    internal val onAcc = tones?.onAccent ?: if (clear) 0xFF17345C.toInt() else Color.WHITE
    private val track = tones?.quiet ?: when { clear -> 0x33FFFFFF; light -> 0x14141413; else -> 0x1FFFFFFF }
    private val slate = tones?.beside ?: when { clear -> 0xFFC9D8EA.toInt(); light -> 0xFF64748B.toInt(); else -> 0xFF8CA6C4.toInt() }

    fun draw(kind: GraphicKind, json: String) {
        c.save()
        c.scale(u, u)
        runCatching {
            when (kind) {
                GraphicKind.HOURS -> hours(BoardJson.decodeFromString(HoursData.serializer(), json))
                GraphicKind.COUNTDOWN -> countdown(BoardJson.decodeFromString(CountdownData.serializer(), json))
                GraphicKind.NEXT_UP -> nextUp(BoardJson.decodeFromString(NextUpData.serializer(), json))
                GraphicKind.DATA_USAGE -> usage(BoardJson.decodeFromString(UsageData.serializer(), json))
                GraphicKind.NET_SPEED -> speed(BoardJson.decodeFromString(SpeedData.serializer(), json))
                GraphicKind.SPEED_HUD, GraphicKind.SPEED_TERMINAL, GraphicKind.SPEED_LCD, GraphicKind.SPEED_WORLD, GraphicKind.SPEED_STREAKS ->
                    SpeedPainter(this, BoardJson.decodeFromString(SpeedData.serializer(), json), kind).draw()
                GraphicKind.STEPS_WALK, GraphicKind.STEPS_COLUMNS, GraphicKind.STEPS_STAIRS ->
                    BoardJson.decodeFromString(StepsData.serializer(), json).let { d -> d.ask?.let { ask(it) } ?: StepsPainter(this, d, kind).draw() }
                GraphicKind.STORAGE_MARKER, GraphicKind.STORAGE_HANGING, GraphicKind.STORAGE_SCALE ->
                    StoragePainter(this, BoardJson.decodeFromString(StorageData.serializer(), json), kind).draw()
                GraphicKind.MEMORY_MAP, GraphicKind.MEMORY_CIRCUIT, GraphicKind.MEMORY_SLOTS ->
                    MemoryPainter(this, BoardJson.decodeFromString(MemoryData.serializer(), json), kind).draw()
                GraphicKind.WORLD_CLOCK -> clock(BoardJson.decodeFromString(ClockData.serializer(), json))
                GraphicKind.TOGGLES -> toggles(BoardJson.decodeFromString(TogglesData.serializer(), json))
                GraphicKind.MUSIC -> BoardJson.decodeFromString(MusicData.serializer(), json).let { d ->
                    d.ask?.let { ask(it) } ?: MusicPainter(this, d, still).draw()
                }
                GraphicKind.MONTH, GraphicKind.MONTH_FLIP -> MonthPainter(this, BoardJson.decodeFromString(MonthData.serializer(), json), kind).draw()
                GraphicKind.PHONE -> PhonePainter(this, BoardJson.decodeFromString(PhoneData.serializer(), json)).draw()
                GraphicKind.BATTERY_RIBBON, GraphicKind.BATTERY_SKYLINE, GraphicKind.BATTERY_RING, GraphicKind.BATTERY_BANDS,
                GraphicKind.BATTERY_UNTIL, GraphicKind.BATTERY_FIGURES ->
                    BatteryPainter(this, BoardJson.decodeFromString(BatteryData.serializer(), json), kind).draw()
                in ClockPainter.KINDS -> ClockPainter(this, BoardJson.decodeFromString(ClocksData.serializer(), json), kind).draw(hands = !still)
                else -> Unit
            }
        }
        c.restore()
    }

    // ---------------------------------------------------------------- pieces

    internal fun paint(size: Float, weight: Int, color: Int, spacing: Float = 0f) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        textSize = size
        this.color = color
        typeface = PhoneFonts.sans(weight)
        letterSpacing = spacing
        // Dark ink sits on a white button or chip, where a dark halo is only a smudge.
        if (pal.halo != 0 && ColorUtils.calculateLuminance(color or 0xFF000000.toInt()) > 0.4) setShadowLayer(5f, 0f, 0f, pal.halo)
    }

    internal fun width(s: String, size: Float, weight: Int = 400, spacing: Float = 0f) = paint(size, weight, fg, spacing).measureText(s)

    /**
     * One line of text on [base]. Longer than [room], it is first set smaller, though never too
     * small to read, and only then cut. Returns how wide it came out.
     */
    internal fun text(
        s: String, x: Float, base: Float, size: Float, color: Int, weight: Int = 400,
        align: Paint.Align = Paint.Align.LEFT, room: Float = Float.MAX_VALUE, spacing: Float = 0f,
    ): Float {
        if (s.isEmpty() || room <= 4f) return 0f
        val tp = paint(size, weight, color, spacing)
        var t = s
        val full = tp.measureText(s)
        if (full > room) {
            // A hair under, so rounding does not leave it a fraction too long and cut it.
            tp.textSize = max(min(size, LEAST), size * room / full * 0.985f)
            if (tp.measureText(s) > room) t = TextUtils.ellipsize(s, tp, room, TextUtils.TruncateAt.END).toString()
        }
        tp.textAlign = align
        c.drawText(t, x, base, tp)
        return tp.measureText(t)
    }

    private val shape = Paint(Paint.ANTI_ALIAS_FLAG)

    internal fun fade(color: Int, f: Float) = ColorUtils.setAlphaComponent(color, (Color.alpha(color) * f).roundToInt().coerceIn(0, 255))

    internal fun box(x: Float, y: Float, bw: Float, bh: Float, r: Float, color: Int) {
        if (bw <= 0f || bh <= 0f) return
        shape.color = color
        val k = min(r, min(bw, bh) / 2f)
        c.drawRoundRect(RectF(x, y, x + bw, y + bh), k, k, shape)
    }

    internal fun stroke(color: Int, width: Float, dash: FloatArray? = null) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        this.color = color
        dash?.let { pathEffect = DashPathEffect(it, 0f) }
    }

    internal fun dot(x: Float, y: Float, r: Float, color: Int) {
        shape.color = color
        c.drawCircle(x, y, r, shape)
    }

    /**
     * A smooth line through every point, held close enough to them not to overshoot. [within]
     * holds it strictly between each two points: a running total must never seem to fall.
     */
    internal fun curve(pts: List<Pair<Float, Float>>, within: Boolean = false) = Path().apply {
        if (pts.isEmpty()) return@apply
        moveTo(pts[0].first, pts[0].second)
        for (i in 0 until pts.size - 1) {
            val a = pts[max(0, i - 1)]
            val b = pts[i]
            val d = pts[i + 1]
            val e = pts[min(pts.size - 1, i + 2)]
            var y1 = b.second + (d.second - a.second) * CURVE
            var y2 = d.second - (e.second - b.second) * CURVE
            if (within) {
                val lo = min(b.second, d.second)
                val hi = max(b.second, d.second)
                y1 = y1.coerceIn(lo, hi)
                y2 = y2.coerceIn(lo, hi)
            }
            cubicTo(
                b.first + (d.first - a.first) * CURVE, y1,
                min(d.first, max(b.first, d.first - (e.first - b.first) * CURVE)), y2,
                d.first, d.second,
            )
        }
    }

    internal fun gradient(y0: Float, y1: Float, color: Int, from: Float, to: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, y0, 0f, y1, fade(color, from), fade(color, to), Shader.TileMode.CLAMP)
    }

    /** [block] drawn on a grid [grid] units wide that is [size] wide here: how the small symbols are written. */
    internal inline fun on(x: Float, y: Float, size: Float, grid: Float = 24f, block: () -> Unit) {
        c.save()
        c.translate(x, y)
        c.scale(size / grid, size / grid)
        block()
        c.restore()
    }

    /**
     * The soft light a coloured shape throws on a dark tile: [block] draws the shape with the paints
     * it is handed, blurred by [reach]. Nothing on a light tile or on glass, which light up nothing.
     */
    internal inline fun glow(reach: Float, strength: Float, block: ((Int) -> Paint) -> Unit) {
        if (clear || light) return
        val soft = BlurMaskFilter(reach / 0.577f, BlurMaskFilter.Blur.NORMAL)
        c.saveLayerAlpha(null, (255 * strength).roundToInt())
        block { color -> Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; maskFilter = soft } }
        c.restore()
    }

    /** Draws [block] fading in from nothing over the first [over] units right of [x0]. */
    internal fun fadeIn(x0: Float, over: Float, block: () -> Unit) {
        val all = RectF(x0, 0f, w, h)
        c.saveLayer(all, null)
        // Past the line's rounded start, which would show as a speck where the fade begins.
        c.clipRect(x0 + 2f, 0f, w, h)
        block()
        c.drawRect(all, Paint().apply {
            shader = LinearGradient(x0, 0f, x0 + over, 0f, 0x00FFFFFF, Color.WHITE, Shader.TileMode.CLAMP)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        })
        c.restore()
    }

    /**
     * The figure, and beside it two lines that share its cap line and its baseline. [ra] and [rb]
     * are the wide size's two lines at the right edge. Returns the baseline.
     */
    private fun head(big: String, a: String, b: String, unit: String = "", ra: String = "", rb: String = ""): Float {
        val base = p + HERO * CAP
        val x = p + figure(big, unit, p, base, HERO) + 16f
        fun line(l: String, r: String, y: Float, size: Float, color: Int, weight: Int) {
            val taken = if (r.isEmpty()) 0f else text(r, w - p, y, BODY, fg2, align = Paint.Align.RIGHT) + 16f
            text(l, x, y, size, color, weight, room = w - p - x - taken)
        }
        line(a, ra, p + TITLE * CAP, TITLE, fg, 600)
        line(b, rb, base, BODY, fg2, 400)
        return base
    }

    /** The 2x2's: too narrow for words beside the figure, so they go under it. Returns the last baseline. */
    private fun stack(big: String, a: String, b: String, unit: String = ""): Float {
        val room = w - 2 * p
        val base = p + HERO * CAP
        val full = figureWidth(big, unit, HERO)
        figure(big, unit, p, base, HERO * min(1f, room / full))
        val one = base + 17f + TITLE * CAP
        text(a, p, one, TITLE, fg, 600, room = room)
        val two = one + 12f + BODY * CAP
        text(b, p, two, BODY, fg2, room = room)
        return two
    }

    private fun figureWidth(big: String, unit: String, size: Float) =
        width(big, size, 600, -0.03f) + if (unit.isEmpty()) 0f else 5f + width(unit, size * 0.45f, 600)

    private fun figure(big: String, unit: String, x: Float, base: Float, size: Float): Float {
        val n = text(big, x - size * 0.04f, base, size, fg, 600, spacing = -0.03f) - size * 0.04f
        return if (unit.isEmpty()) n else n + 5f + text(unit, x + n + 5f, base, size * 0.45f, fg, 600)
    }

    /** The one-row sizes' figure and two lines, centred down the tile. Returns where they end. */
    private fun rowHead(big: String, a: String, b: String, unit: String = "", chart: Boolean = true): Float {
        val size = if (wide) 58f else 50f
        val x = p + 2f + figure(big, unit, p + 2f, h / 2f + size * CAP / 2f, size) + 18f
        // The words give way to the drawing only down to where they still say something.
        val all = w - p - x
        val room = if (chart && all - CHART - 22f >= 110f) all - CHART - 22f else all
        val aw = text(a, x, h / 2f - 23f + TITLE * CAP, TITLE, fg, 600, room = room)
        val bw = text(b, x, h / 2f + 23f, BODY, fg2, room = room)
        return x + max(aw, bw)
    }

    /** What is said when there is nothing to draw. */
    private fun ask(ask: Ask) {
        val room = w - 2 * p
        if (two) {
            text(ask.title, p - 1f, p + 40f * CAP, 40f, fg, 600, room = room, spacing = -0.03f)
            val lines = wrap(ask.line, BODY, room, 4)
            lines.forEachIndexed { i, l -> text(l, p, h - p - (lines.size - 1 - i) * 31f, BODY, fg2, room = room) }
        } else {
            val lines = wrap(ask.line, SMALL, room - 4f, 2)
            val gap = if (lines.size > 1) 11f else 15f
            val tall = TITLE * CAP + lines.size * (gap + SMALL * CAP)
            val top = (h - tall) / 2f
            text(ask.title, p + 2f, top + TITLE * CAP, TITLE, fg, 600, room = room)
            lines.forEachIndexed { i, l -> text(l, p + 2f, top + TITLE * CAP + (i + 1) * (gap + SMALL * CAP), SMALL, fg2, room = room - 2f) }
        }
    }

    internal fun wrap(s: String, size: Float, room: Float, most: Int, weight: Int = 400): List<String> {
        val out = ArrayList<String>()
        var line = ""
        for (word in s.split(' ')) {
            val next = if (line.isEmpty()) word else "$line $word"
            if (line.isEmpty() || width(next, size, weight) <= room) line = next
            else { out += line; line = word }
        }
        if (line.isNotEmpty()) out += line
        return if (out.size <= most) out else out.take(most - 1) + out.drop(most - 1).joinToString(" ")
    }

    // ---------------------------------------------------------------- hours

    private fun hours(d: HoursData) {
        d.ask?.let { return ask(it) }
        fun bars(x0: Float, x1: Float, y0: Float, y1: Float, n: Int, gap: Float): Float {
            val bw = (x1 - x0 - gap * (n - 1)) / n
            for (i in 0 until n) {
                val q = d.rain[i]
                val dry = q < 10
                val tall = if (dry) 5f else max(5f, (y1 - y0) * q / 100f)
                box(x0 + i * (bw + gap), y1 - tall, bw, tall, 11f, if (dry) fade(fg2, 0.35f) else fade(acc, 0.4f + 0.6f * q / 100f))
            }
            return bw + gap
        }
        val hero = "${d.temps[0]}°"
        if (two) {
            val broad = w >= 400f
            val n = if (broad) 12 else 8
            val gap = if (broad) 9f else 7f
            val foot = h - p
            val base = if (broad) head(hero, d.a, d.b, ra = if (wide) tr("Next 12 hours") else "") else stack(hero, d.a, d.b)
            val y1 = foot - SMALL * CAP - 14f
            // The 2x2 has room for the rain or the temperature, so on a dry day it is the temperature.
            val line = broad || d.rain.take(n).all { it < 10 }
            val cy = base + if (line) 24f else 0f
            val ch = if (broad) 34f else if (line) y1 - cy - 26f else 0f
            val pitch = bars(p, w - p, cy + ch + 18f, y1, n, gap)
            val bw = pitch - gap
            if (line) {
                val hi = d.temps.max()
                val lo = d.temps.min()
                val pts = d.temps.take(n).mapIndexed { i, t ->
                    p + i * pitch + bw / 2f to cy + 4f + (ch - 4f) * if (hi == lo) 0.5f else (hi - t).toFloat() / (hi - lo)
                }
                // The last temperature takes the line's own end, so the line stops short of it.
                val end = "${d.temps[n - 1]}°"
                val stop = w - p - width(end, SMALL, 600) - 10f
                val (ex, ey) = pts.last()
                c.save()
                c.clipRect(0f, 0f, stop, h)
                c.drawPath(curve(pts), stroke(fg, 3f))
                c.restore()
                dot(pts[0].first, pts[0].second, 6f, fg)
                if (ex > stop) text(end, w - p, (ey + SMALL * CAP / 2f), SMALL, fg, 600, Paint.Align.RIGHT)
            }
            val step = if (wide) 2 else 3
            for (i in 0 until n step step) {
                val half = width(d.labels[i], SMALL) / 2f
                text(d.labels[i], (p + i * pitch + bw / 2f).coerceIn(p + half, w - p - half), foot, SMALL, fg2, align = Paint.Align.CENTER)
            }
        } else if (strip) {
            val end = rowHead(hero, d.a, d.b)
            if (w - p - end - 22f >= 90f) bars(end + 22f, w - p, p, h - p, 12, if (wide) 7f else 4f)
        } else {
            val base = p + MINI * CAP
            val used = figure(hero, "", p, base, MINI)
            text(d.a, w - p, p + (MINI + BODY) * CAP / 2f, BODY, fg, 600, Paint.Align.RIGHT, room = w - 2 * p - used - 10f)
            bars(p, w - p, base + 13f, h - p, 12, 5f)
        }
    }

    // ---------------------------------------------------------------- countdown

    private fun countdown(d: CountdownData) {
        val quiet = fade(fg2, 0.35f)
        if (two) {
            val side = w >= 400f
            val r = if (wide) h / 2f - p else if (side) 100f else min(w, h) / 2f - 18f
            val cx = if (side) p + r else w / 2f
            val cy = h / 2f
            for (i in 0 until TICKS) {
                val a = -PI / 2 + i * 2 * PI / TICKS
                val lit = d.today || i < d.left
                c.drawLine(
                    cx + cos(a).toFloat() * (r - 18f), cy + sin(a).toFloat() * (r - 18f),
                    cx + cos(a).toFloat() * (r - 2f), cy + sin(a).toFloat() * (r - 2f), stroke(if (lit) acc else quiet, 4.6f),
                )
            }
            /** How wide a line may be with its far edge [dy] from the ring's middle. */
            fun chord(dy: Float): Float = 2 * kotlin.math.sqrt(max(0f, (r - 28f) * (r - 28f) - dy * dy))
            /** The figure and the lines under it, centred in the ring as one block. */
            fun block(most: Float, lines: List<Triple<String, Float, Boolean>>) {
                var size = if (d.today) 54f else most
                val under = lines.sumOf { (13f + it.second * CAP).toDouble() }.toFloat() + if (lines.isEmpty()) 0f else 4f
                repeat(3) { size *= min(1f, chord((size * CAP + under) / 2f - 6f) / width(d.big, size, 600, -0.03f)) }
                var y = cy - (size * CAP + under) / 2f + size * CAP
                text(d.big, cx, y, size, fg, 600, Paint.Align.CENTER, spacing = -0.03f)
                y += 4f
                for ((s, z, strong) in lines) {
                    y += 13f + z * CAP
                    text(s, cx, y, z, if (strong) fg else fg2, if (strong) 600 else 400, Paint.Align.CENTER, room = chord(y - cy))
                }
            }
            if (!side) {
                block(92f, listOf(Triple(if (d.today) d.name else d.unit, 25f, true), Triple(if (d.today) d.date else d.name, BODY, false)))
                return
            }
            block(if (wide) 108f else 88f, if (d.today) emptyList() else listOf(Triple(d.unit, if (wide) 27f else 24f, false)))
            val x = p + 2 * r + if (wide) 30f else 24f
            val room = w - p - x
            if (d.rows.isEmpty() || !wide) {
                // Nothing after it: the one date sits level with its ring, as large as it fits.
                val at = if (wide) 32f else 24f
                val lines = if (width(d.name, at, 600) <= room) listOf(d.name) else wrap(d.name, at, room, 2, 600)
                val size = min(46f, lines.minOf { 32f * room / width(it, 32f, 600) }).coerceAtLeast(LEAST)
                val pitch = size * 1.12f
                val tall = size * CAP + (lines.size - 1) * pitch + 20f + 26f * CAP
                val top = (h - tall) / 2f
                lines.forEachIndexed { i, l -> text(l, x, top + size * CAP + i * pitch, size, fg, 600, room = room, spacing = -0.015f) }
                text(d.date, x, top + tall, 26f, fg2, room = room)
                return
            }
            text(d.name, x, p + 34f * CAP, 34f, fg, 600, room = room, spacing = -0.015f)
            text(d.date, x, p + 34f * CAP + 15f + BODY * CAP, BODY, fg2, room = room)
            val last = h - p
            val first = last - 40f * (d.rows.size - 1)
            box(x, (p + 34f * CAP + 15f + BODY * CAP + first - 24f * CAP) / 2f, room, 1.5f, 1f, fade(fg2, 0.35f))
            d.rows.forEachIndexed { i, row ->
                val base = first + 40f * i
                val dw = text(row[1], w - p, base, 24f, fg, 600, Paint.Align.RIGHT)
                text(row[0], x, base, 24f, fg, room = room - dw - 14f)
            }
            return
        }
        // A long number gives way in the 2x1, where the name has to fit beside it.
        val size = if (d.today) 42f else if (!strip && d.big.length > 3) 42f else 62f
        val under = if (d.today) d.date else d.under
        val top = h / 2f - 23f
        val x = p + 2f + text(d.big, p + 2f, h / 2f + size * CAP / 2f, size, fg, 600, spacing = -0.03f) + 16f
        if (strip) {
            val all = w - p - x
            val room = if (all - CHART - 22f >= 110f) min(230f, all - CHART - 22f) else all
            val aw = text(d.name, x, top + 26f * CAP, 26f, fg, 600, room = room)
            val bw = text(under, x, h / 2f + 23f, BODY, fg2, room = room)
            val x0 = x + max(aw, bw) + 24f
            val x1 = w - p - 3f
            if (x1 - x0 < 80f) return
            // As many ticks as there is room for at an even step; the lit ones are days.
            val n = max(8, ((x1 - x0) / 9.2f).toInt() + 1).coerceAtMost(TICKS)
            for (i in 0 until n) {
                val tx = x0 + (x1 - x0) * i / (n - 1)
                c.drawLine(tx, p + 3f, tx, h - p - 3f, stroke(if (d.today || i >= n - d.left) acc else quiet, 4.6f))
            }
        } else {
            val r = 32f
            val cx = w - p - 36f
            // The ring only where the words fit beside it at a size that reads.
            val beside = cx - 36f - 10f - x
            val ring = width(d.name, SMALL, 600) <= beside && width(under, SMALL) <= beside
            val room = if (ring) beside else w - p - x
            text(d.name, x, top + TITLE * CAP, TITLE, fg, 600, room = room)
            text(under, x, h / 2f + 23f, BODY, fg2, room = room)
            if (!ring) return
            c.drawCircle(cx, h / 2f, r, stroke(quiet, 8f))
            val sweep = if (d.today) 360f else 360f * min(d.left, TICKS) / TICKS
            c.drawArc(RectF(cx - r, h / 2f - r, cx + r, h / 2f + r), -90f, sweep, false, stroke(acc, 8f))
        }
    }

    // ---------------------------------------------------------------- next up

    private fun nextUp(d: NextUpData) {
        d.ask?.let { return ask(it) }
        if (d.state == "free") return free(d)
        val hot = d.events.first()
        val from = d.now / 60 * 60
        // The window grows until what comes next is properly inside it.
        fun window(sizes: List<Int>): Int = from + 60 * (sizes.firstOrNull { from + it * 60 >= max(hot.from + 45, d.now + 45) } ?: sizes.last())

        fun ribbon(x0: Float, x1: Float, y0: Float, y1: Float, to: Int, names: Boolean) {
            fun at(m: Int) = x0 + (x1 - x0) * (m - from) / (to - from).toFloat()
            val r = min(12f, (y1 - y0) / 3f)
            box(x0, y0, x1 - x0, y1 - y0, r, track)
            // The one that matters last, so an event it overlaps never covers it.
            for ((i, e) in d.events.withIndex().reversed()) {
                if (e.from >= to || e.to <= from) continue
                val a = at(max(from, e.from))
                val b = max(a + 6f, at(min(to, e.to)) - if (names) 4f else 3f).coerceAtMost(x1)
                val main = i == 0
                if (main && d.state == "now") {
                    box(a, y0, b - a, y1 - y0, r, fade(acc, 0.38f))
                    c.save()
                    c.clipRect(a, y0, at(d.now), y1)
                    box(a, y0, b - a, y1 - y0, r, acc)
                    c.restore()
                } else {
                    box(a, y0, b - a, y1 - y0, r, if (main) acc else fade(fg2, if (light) 0.42f else 0.45f))
                }
                // The one that is on is named in the title, and the line for now runs through it.
                if (!names || main && d.state == "now") continue
                val z = LEAST
                val ink = if (main) onAcc else fg
                val room = b - a - 16f
                if (width(e.time, z, 600) <= room) text(e.time, a + 9f, y0 + 12f + z * CAP, z, ink, 600)
                // Only names whose words fit whole: half a word in a chip says nothing.
                if (e.name.split(' ').all { width(it, z) <= room }) {
                    val lines = wrap(e.name, z, room, 2)
                    lines.forEachIndexed { k, l -> text(l, a + 9f, y1 - 12f - (lines.size - 1 - k) * 24f, z, ink, room = room) }
                }
            }
            val nx = at(d.now).coerceIn(x0 + 1.5f, x1 - 1.5f)
            c.drawLine(nx, y0 - 5f, nx, y1 + 5f, stroke(fg, 3f))
        }

        if (two) {
            val foot = h - p
            val y1 = foot - SMALL * CAP - 16f
            fun labels(to: Int, n: Int) {
                for (i in 0..n) {
                    val m = from + (to - from) * i / n
                    val align = when (i) { 0 -> Paint.Align.LEFT; n -> Paint.Align.RIGHT; else -> Paint.Align.CENTER }
                    text(hourLabel(d.is24, m / 60), p + (w - 2 * p) * i / n, foot, SMALL, fg2, align = align)
                }
            }
            if (w >= 400f) {
                val to = window(if (wide) listOf(6, 9, 12, 18, 24) else listOf(4, 6, 8, 12, 24))
                val left = w - 2 * p - figureWidth(d.big, "", HERO) - 16f
                val base = head(d.big, d.name, if (width(d.longLine, BODY) <= left) d.longLine else d.line, ra = if (wide) d.more else "")
                ribbon(p, w - p, base + p, y1, to, true)
                labels(to, if (wide) 3 else 2)
            } else {
                val to = window(listOf(4, 6, 8, 12, 24))
                ribbon(p, w - p, stack(d.big, d.name, d.line) + 20f, y1, to, false)
                labels(to, 2)
            }
        } else if (strip) {
            val x = rowHead(d.big, d.name, d.line) + 24f
            if (w - p - x >= 85f) ribbon(x, w - p, p + 5f, h - p - 5f, window(listOf(6, 9, 12, 18, 24)), false)
        } else {
            val base = p + TITLE * CAP
            val bw = text(d.big, w - p, base, BODY, fg, 600, Paint.Align.RIGHT)
            text(d.name, p, base, TITLE, fg, 600, room = w - 2 * p - bw - 12f)
            ribbon(p, w - p, base + 18f, h - p, window(listOf(4, 6, 8, 12, 24)), false)
        }
    }

    private fun free(d: NextUpData) {
        val planned = d.thenAt.isNotEmpty()
        if (two) {
            val room = w - 2 * p
            text(tr("Free"), p - 1f, p + 50f * CAP, 50f, fg, 600, spacing = -0.03f)
            val under = p + 50f * CAP + 15f + BODY * CAP
            text(tr("for the rest of today"), p, under, BODY, fg2, room = room)
            val place = d.thenPlace.isNotEmpty()
            val name = if (place) h - p - 30f else h - p
            val say = name - 27f * CAP - 13f
            box(p, (under + say - SMALL * CAP) / 2f, room, 1.5f, 1f, fade(fg2, 0.35f))
            text(d.thenWhen, p, say, SMALL, fg2, room = room)
            text(d.thenName, p, name, 27f, fg, 600, room = room)
            if (place) text(d.thenPlace, p, h - p, SMALL, fg2, room = room)
        } else if (strip) {
            val end = rowHead(tr("Free"), tr("Rest of today"), tr("Nothing more on"), chart = wide)
            if (!wide) return
            val x = max(w / 2f + 10f, end + 28f)
            val room = w - p - 2f - x
            if (room < 110f) return
            text(d.thenName, w - p - 2f, h / 2f - 23f + TITLE * CAP, TITLE, fg, 600, Paint.Align.RIGHT, room = room)
            text(d.thenWhen, w - p - 2f, h / 2f + 23f, BODY, fg2, align = Paint.Align.RIGHT, room = room)
        } else {
            text(tr("Free today"), p, h / 2f - 25f + 28f * CAP, 28f, fg, 600, room = w - 2 * p)
            text(if (!planned) tr("Tomorrow too, so far") else "${d.thenAt} ${d.thenName}", p, h / 2f + 25f, BODY, fg2, room = w - 2 * p)
        }
    }

    // ---------------------------------------------------------------- data usage

    private fun usage(d: UsageData) {
        d.ask?.let { return ask(it) }
        val base: Float
        var x0 = 0f
        if (two) {
            base = when {
                wide -> head(d.value, d.a, d.b, d.unit, d.ra.ifEmpty { d.rb }, if (d.ra.isEmpty()) "" else d.rb)
                w >= 400f -> head(d.value, d.a, d.b, d.unit)
                else -> stack(d.value, d.a, d.b, d.unit)
            }
        } else if (strip) {
            base = 0f
            x0 = rowHead(d.value, d.a, d.b, d.unit) + 4f
            if (w - x0 < 90f) return
        } else {
            base = p + MINI * CAP
            val used = figure(d.value, d.unit, p, base, MINI)
            text(d.a, w - p, base, BODY, fg2, align = Paint.Align.RIGHT, room = w - 2 * p - used - 10f)
        }
        val top = if (two) base + if (w >= 400f) 32f else 20f else if (strip) p + 4f else base + 12f
        val foot = h - if (two) 18f else 8f
        val peak = max(max(d.limit, d.end), max(d.series.lastOrNull() ?: 0f, 0.05f)) * if (d.limit > 0f) 1f else 1.06f
        fun x(day: Float) = x0 + (w - x0) * day / d.days
        fun y(v: Float) = foot - (foot - top) * v / peak
        val pts = d.series.mapIndexed { i, v -> x(if (i == d.series.size - 1) d.at else i.toFloat()) to y(v) }
        if (pts.size < 2) return
        val (nx, ny) = pts.last()
        val chart = {
            val line = curve(pts, within = true)
            c.drawPath(Path(line).apply { lineTo(nx, h); lineTo(x0, h); close() }, gradient(top, h, acc, 0.42f, 0.04f))
            if (d.limit > 0f) c.drawLine(x0, y(d.limit), w, y(d.limit), stroke(fade(fg2, 0.75f), 2f, floatArrayOf(7f, 7f)))
            c.drawPath(line, stroke(acc, 3.4f))
            if (d.end > (d.series.last())) c.drawPath(Path().apply { moveTo(nx, ny); lineTo(w, y(d.end)) }, stroke(acc, 3.4f, floatArrayOf(0.5f, 8f)))
            dot(nx.coerceIn(x0 + 8f, w - 8f), ny, 7f, fg)
        }
        if (strip) fadeIn(x0, (w - x0) * 0.25f, chart) else chart()
    }

    // ---------------------------------------------------------------- network speed

    internal fun arrow(x: Float, y: Float, z: Float, up: Boolean, color: Int) {
        val k = z / 2f
        val tip = if (up) y - k else y + k
        val back = if (up) y - k * 0.2f else y + k * 0.2f
        c.drawPath(Path().apply {
            moveTo(x, y - k); lineTo(x, y + k)
            moveTo(x - k * 0.8f, back); lineTo(x, tip); lineTo(x + k * 0.8f, back)
        }, stroke(color, z * 0.17f))
    }

    private fun speed(d: SpeedData) {
        fun unitSize(z: Float) = max(LEAST, z * 0.42f)
        /** The figure with its unit small after it. Returns its whole width. */
        fun rate(v: String, unit: String, x: Float, base: Float, z: Float): Float {
            val n = text(v, x, base, z, fg, 600, spacing = -0.03f)
            return n + 5f + text(unit, x + n + 5f, base, unitSize(z), fg2)
        }
        fun rateW(v: String, unit: String, z: Float) = width(v, z, 600, -0.03f) + 5f + width(unit, unitSize(z))
        var x0 = 0f
        val y0: Float
        val y1: Float
        if (!d.online) {
            if (two) {
                val z = if (w >= 400f) HERO else 54f
                text(tr("Offline"), p - 1f, p + z * CAP, z, fg, 600, spacing = -0.03f)
                text(d.last, p, h - p, BODY, fg2, room = w - 2 * p)
                val a = p + z * CAP + p * 0.7f
                val b = h - p - BODY * CAP - p * 0.7f
                c.drawPath(Path().apply { val y = a + (b - a) * SPLIT; moveTo(0f, y); lineTo(w, y) }, stroke(fg2, 3f, floatArrayOf(0.5f, 9f)))
            } else {
                val a = text(tr("Offline"), p + 2f, h / 2f - 25f + 28f * CAP, 28f, fg, 600)
                val b = text(d.last, p + 2f, h / 2f + 25f, BODY, fg2, room = w - 2 * p)
                val x = p + max(a, b) + 26f
                if (w - x > 60f) c.drawPath(Path().apply { moveTo(x, h / 2f); lineTo(w, h / 2f) }, stroke(fg2, 3f, floatArrayOf(0.5f, 9f)))
            }
            return
        }
        if (two) {
            val room = w - 2 * p
            val z = if (wide) HERO else 56f * min(1f, room / (40f + rateW(d.down, d.downUnit, 56f)))
            val b = p + z * CAP
            arrow(p + z * 0.24f, p + z * CAP / 2f, z * 0.62f, false, acc)
            rate(d.down, d.downUnit, p + z * 0.72f, b, z)
            val z2 = if (wide) 46f else 42f
            if (wide) {
                val uw = rateW(d.up, d.upUnit, z2)
                rate(d.up, d.upUnit, w - p - uw, b, z2)
                arrow(w - p - uw - 21f, b - z2 * CAP / 2f, 27f, true, slate)
                val tw = text(d.total, w - p, h - p, BODY, fg2, align = Paint.Align.RIGHT)
                text(d.via, p, h - p, BODY, fg2, room = room - tw - 16f)
                y1 = h - p - BODY * CAP - p * 0.7f
            } else {
                rate(d.up, d.upUnit, p + z * 0.72f, h - p, z2)
                arrow(p + z * 0.24f, h - p - z2 * CAP / 2f, z2 * 0.62f, true, slate)
                y1 = h - p - z2 * CAP - p * 0.7f
            }
            y0 = b + p * 0.7f
        } else if (strip) {
            val b1 = p + 40f * CAP
            val b2 = h - p
            arrow(p + 11f, p + 40f * CAP / 2f, 25f, false, acc)
            arrow(p + 11f, b2 - 32f * CAP / 2f, 20f, true, slate)
            val end = p + 32f + max(rate(d.down, d.downUnit, p + 32f, b1, 40f), rate(d.up, d.upUnit, p + 32f, b2, 32f))
            x0 = max(190f, end + 4f)
            y0 = 8f
            y1 = h - 8f
        } else {
            // No room for the unit in full twice over; its first letter tells K from M.
            val z = 36f
            val b = p + z * CAP
            val mid = p + z * CAP / 2f
            arrow(p + 9f, mid, 22f, false, acc)
            val n = text(d.down, p + 25f, b, z, fg, 600, spacing = -0.03f)
            text(d.downUnit.take(1), p + 25f + n + 2f, b, LEAST, fg2)
            val k = text(d.upUnit.take(1), w - p, b, LEAST, fg2, align = Paint.Align.RIGHT)
            val uw = text(d.up, w - p - k - 2f, b, z, fg, 600, Paint.Align.RIGHT, spacing = -0.03f) + k + 2f
            arrow(w - p - uw - 16f, mid, 22f, true, slate)
            y0 = b + 8f
            y1 = h - 4f
        }
        val n = if (w > 400f) 60 else 30
        val axis = y0 + (y1 - y0) * SPLIT
        // Each wave against its own busiest moment, but never less than a fifth of an Mbps, so an
        // idle line stays low instead of turning a few kilobits into mountains.
        fun wave(all: List<Float>, tall: Float, dir: Float): List<Pair<Float, Float>> {
            // Always the full width: before the first reading the line lies flat, and moves from there.
            val v = List(max(0, n - all.size)) { 0f } + all.takeLast(n)
            val smooth = v.indices.map { i -> (v[max(0, i - 1)] + 2 * v[i] + v[min(v.size - 1, i + 1)]) / 4f }
            val peak = max(0.2f, smooth.max())
            return smooth.mapIndexed { i, q -> w - (w - x0) * (v.size - 1 - i) / (n - 1) to axis - dir * (3f + q / peak * (tall - 6f)) }
        }
        val downs = wave(d.downs, axis - y0, 1f)
        val ups = wave(d.ups, (y1 - axis) * 0.9f, -1f)
        val chart = {
            fun closed(pts: List<Pair<Float, Float>>) = curve(pts, within = true).apply { lineTo(pts.last().first, axis); lineTo(pts.first().first, axis); close() }
            c.drawPath(closed(downs), gradient(y0, axis, acc, 0.5f, 0.06f))
            c.drawPath(closed(ups), gradient(axis, y1, slate, 0.05f, 0.42f))
            c.drawPath(curve(downs, within = true), stroke(acc, 2.6f))
            c.drawPath(curve(ups, within = true), stroke(slate, 2.2f))
        }
        if (strip) fadeIn(x0, (w - x0) * 0.2f, chart) else chart()
    }

    // ---------------------------------------------------------------- world clock

    private fun clock(d: ClockData) {
        if (d.cities.isEmpty()) return
        val quad = two && !wide && w < 400f && d.four && d.cities.size > 2
        val stacked = two && w < 400f && !quad
        val most = when { quad -> 4; stacked -> 2; wide -> 4; w >= 400f -> 3; else -> 2 }
        val list = d.cities.take(most)
        val soft = tones?.fg2 ?: 0xE0FFFFFF.toInt()
        val white = tones?.fg ?: Color.WHITE
        val cols = when { quad -> 2; stacked -> 1; else -> list.size }
        val rows = (list.size + cols - 1) / cols
        val rowTime = list.minOf { k ->
            var z = 42f
            fun whole() = width(k.time, z, 600, -0.03f) + if (k.half.isEmpty()) 0f else 3f + width(k.half, max(LEAST, z * 0.45f), 600)
            repeat(3) { z *= min(1f, (w / list.size - 24f) / whole()) }
            z
        }
        list.forEachIndexed { i, k ->
            // A row that is not full shares its width out, so no cell is left without a sky.
            val row = i / cols
            val inRow = min(cols, list.size - row * cols)
            val cw = w / inRow
            val ch = h / rows
            val x = (i % cols) * cw
            val y = row * ch
            val cell = RectF(x, y, x + cw, y + ch)
            if (clear) {
                shape.color = when (k.phase) { "night" -> 0x610B1030; "day" -> 0x29FFFFFF; else -> 0x12FFFFFF }
                c.drawRect(cell, Paint().apply { color = shape.color })
            } else {
                val (a, b) = tones?.sky(k.phase) ?: SKY.getValue(k.phase)
                // Half a unit over, so two skies meet without a hairline of tile between them.
                c.drawRect(cell.left, cell.top, cell.right + 0.5f, cell.bottom + 0.5f, Paint().apply {
                    shader = LinearGradient(0f, y, 0f, y + ch, a, b, Shader.TileMode.CLAMP)
                })
            }
            fun time(cx: Float, base: Float, z0: Float, room: Float, centred: Boolean) {
                fun whole(z: Float) = width(k.time, z, 600, -0.03f) + if (k.half.isEmpty()) 0f else 3f + width(k.half, max(LEAST, z * 0.45f), 600)
                var z = z0
                repeat(3) { z *= min(1f, room / whole(z)) }
                val at = if (centred) cx - whole(z) / 2f else cx - 1f
                val n = text(k.time, at, base, z, white, 600, spacing = -0.03f)
                text(k.half, at + n + 3f, base, max(LEAST, z * 0.45f), white, 600)
            }
            when {
                quad -> {
                    val xx = x + if (i % 2 == 1) 14f else 22f
                    val room = x + cw - xx - if (i % 2 == 1) 14f else 8f
                    text(k.name, xx, y + 22f + 23f * CAP, 23f, white, 600, room = room)
                    text(k.diff, xx, y + 22f + 23f * CAP + 12f + LEAST * CAP, LEAST, soft, room = room)
                    time(xx, y + ch - 22f, 38f, room, false)
                }
                stacked -> {
                    val r = 33f
                    val cx = w - p - r - 2f
                    val dw = width(k.diff, SMALL)
                    val nw = text(k.name, p, y + p + 26f * CAP, 26f, white, 600, room = w - 2 * p - dw - 12f)
                    if (nw > 0f) text(k.diff, w - p, y + p + 26f * CAP, SMALL, soft, align = Paint.Align.RIGHT)
                    time(p, y + ch - p, 50f, cx - r - 14f - p, false)
                    sky(cx, y + ch - p - 2f, r, 10f, k)
                }
                two -> {
                    val cx = x + cw / 2f
                    val under = p + 26f * CAP + 14f + BODY * CAP
                    text(k.name, cx, p + 26f * CAP, 26f, white, 600, Paint.Align.CENTER, room = cw - 14f)
                    text(k.diff, cx, under, BODY, soft, align = Paint.Align.CENTER, room = cw - 14f)
                    time(cx, h - p, 46f, cw - 14f, true)
                    // The arc in the middle of what the words leave.
                    val r = min(58f, cw / 2f - 16f)
                    sky(cx, (under + h - p - 46f * CAP) / 2f + r / 2f + 2f, r, 14f, k)
                }
                else -> {
                    // Clear of the tile's round ends, and one size of time right along the row.
                    val a = x + if (i == 0) 16f else 8f
                    val b = x + cw - if (i == list.size - 1) 16f else 8f
                    val q = p + 3f
                    text(k.name, (a + b) / 2f, q + 24f * CAP, 24f, white, 600, Paint.Align.CENTER, room = b - a)
                    time((a + b) / 2f, h - q, rowTime, b - a, true)
                }
            }
        }
    }

    /** The arc of the day or night, with the sun or the moon as far along it as it really is. */
    private fun sky(cx: Float, ay: Float, r: Float, size: Float, k: ClockCity) {
        c.drawArc(RectF(cx - r, ay - r, cx + r, ay + r), 180f, 180f, false, stroke(tones?.run { fade(fg, 0.45f) } ?: 0x61FFFFFF, 2.4f, floatArrayOf(0.5f, 7f)))
        val a = PI * (1 - k.pos)
        val x = cx + cos(a).toFloat() * r
        val y = ay - sin(a).toFloat() * r
        if (k.phase == "night") {
            val moon = Path().apply { addCircle(x, y, size, Path.Direction.CW) }
            val bite = Path().apply { addCircle(x + size * 0.5f, y - size * 0.3f, size * 0.88f, Path.Direction.CW) }
            moon.op(bite, Path.Op.DIFFERENCE)
            shape.color = tones?.accent ?: 0xFFEEF0FF.toInt()
            c.drawPath(moon, shape)
        } else {
            dot(x, y, size * 1.7f, tones?.run { fade(accent, 0.22f) } ?: 0x38FFE7A3)
            dot(x, y, size, tones?.accent ?: 0xFFFFE9A8.toInt())
        }
    }

    // ---------------------------------------------------------------- toggles

    /** What the toggles light up in. */
    internal var toggleColors = ToggleColors()

    private fun toggles(d: TogglesData) {
        toggleColors = ToggleColors(d)
        // The launcher draws them itself, all but their names; see [TogglePress] and [ToggleSlide].
        val kind = ToggleLayout.kind(w, h, d.names)
        for (s in ToggleLayout.spots(d, w, h)) {
            val t = d.items.firstOrNull { it.key == s.key } ?: continue
            if (!still) circle(t.key, t.value, s.cx, s.cy, s.d)
            when (kind) {
                ToggleLayout.Kind.SIDE -> {
                    val x = s.cx + s.d / 2f + 10f
                    val room = s.x + s.w - x + 4f
                    val tall = 21f * CAP + 15f + SMALL * CAP
                    text(t.label, x, s.cy - tall / 2f + 21f * CAP, 21f, fg, 600, room = room)
                    if (!still) text(t.state, x, s.cy + tall / 2f, SMALL, fg2, room = room)
                }
                ToggleLayout.Kind.NAMED -> text(t.label, s.cx, s.y + s.h, SMALL, fg, align = Paint.Align.CENTER, room = s.w + 14f)
                else -> Unit
            }
        }
        if (still) return
        val quiet = d.items.any { it.key == "sound" && it.value > 0 }
        ToggleLayout.sliders(w, h).zip(listOf("media" to d.media, "ring" to if (quiet) 0f else d.ring)).forEach { (r, it) ->
            val (key, level) = it
            val to = r.left + r.width() * level.coerceIn(0f, 1f)
            pane(r, on = false)
            speaker(key, level, r, on = false)
            if (to > r.left) {
                c.save()
                c.clipRect(r.left, r.top, to, r.bottom)
                pane(r, on = true, key)
                speaker(key, level, r, on = true)
                c.restore()
            }
        }
    }

    /** A toggle: one shape, on or off, so only the fill and the icon's colour say which. */
    internal fun circle(key: String, value: Int, cx: Float, cy: Float, d: Float) {
        pane(RectF(cx - d / 2f, cy - d / 2f, cx + d / 2f, cy + d / 2f), toggleColors.lit(key, value), key)
        face(key, value, cx, cy, d)
    }

    /** The icon of a toggle [d] across that is set to [value]. */
    internal fun face(key: String, value: Int, cx: Float, cy: Float, d: Float) =
        glyph(key, value, cx, cy, d * 0.46f, toggleInk(toggleColors.lit(key, value), key))

    /** How [t] is set, beside its circle on the 3x2, where [toggles] puts it. */
    internal fun state(s: ToggleLayout.Spot, state: String) {
        val x = s.cx + s.d / 2f + 10f
        text(state, x, s.cy + (21f * CAP + 15f + SMALL * CAP) / 2f, SMALL, fg2, room = s.x + s.w - x + 4f)
    }

    /** A slider's icon at the near end of [r], struck through when there is nothing to hear. */
    internal fun speaker(key: String, level: Float, r: RectF, on: Boolean) =
        glyph(key, if (level > 0f) 1 else 0, r.left + r.height() / 2f, r.centerY(), ToggleLayout.ICON, toggleInk(on, key))

    private fun toggleInk(on: Boolean, key: String) = when { on -> if (clear) toggleColors.of(key, 0xFF1F6BEB.toInt(), dark = false) else onAcc; light -> tones?.fg ?: 0xFF3A3A42.toInt(); else -> fg }

    /**
     * A round-ended shape, lit or not. Lit, it has the colour of [key], or that of the palette in
     * Dynamic Color. It is flat but on live blur, where it has the contour glow a Home screen folder
     * has: a fine line all the way round, brightest along the top and bottom and faint at the sides,
     * and softer below. Measured on the phone, as two rings one in the other.
     */
    internal fun pane(r: RectF, on: Boolean, key: String = "") {
        val round = min(r.width(), r.height()) / 2f
        shape.color = when {
            // Not quite white on live blur, or there would be no white line to see on it.
            on -> if (clear) 0xD6FFFFFF.toInt() else tones?.accent ?: toggleColors.of(key, acc, dark = !light)
            clear -> 0x33FFFFFF
            tones != null -> tones.quiet
            light -> 0x12000000
            else -> 0x29FFFFFF
        }
        c.drawRoundRect(r, round, round, shape)
        if (!onBlur) return
        val plain = light && !on
        rim(r, round, plain, when { plain || on && clear -> 3f; on -> 1.25f; else -> 1f })
    }

    /** The light alone, round the edge of [r]. [plain]: on a pale grey, where white light needs an edge to stand against. */
    internal fun rim(r: RectF, round: Float, plain: Boolean, more: Float) {
        fun ring(inset: Float, width: Float, ink: Paint) {
            val i = inset + width / 2f
            c.drawRoundRect(RectF(r).apply { inset(i, i) }, round - i, round - i, ink)
        }
        if (plain) ring(0f, 1f, stroke(0x12000000, 1f))
        for ((width, glow) in listOf(2.5f to GLOW_SOFT, 1.25f to GLOW_SHARP)) {
            val colors = IntArray(glow.size) { ColorUtils.setAlphaComponent(Color.WHITE, (glow[it] * more * 255f).roundToInt().coerceAtMost(255)) }
            ring(if (plain) 1f else 0f, width, stroke(Color.WHITE, width).apply {
                shader = LinearGradient(0f, r.top, 0f, r.bottom, colors, GLOW_AT, Shader.TileMode.CLAMP)
            })
        }
    }

    /** One of the toggles' own icons, on a 24 grid, [size] across and centred on [cx],[cy]. */
    internal fun glyph(key: String, value: Int, cx: Float, cy: Float, size: Float, ink: Int) {
        val g = GLYPHS["$key$value"] ?: GLYPHS["${key}0"] ?: return
        val r = size / 24f
        // A cut line needs the icon on its own layer, so it cuts the icon and not the button.
        val area = RectF(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f)
        c.saveLayer(area, null)
        c.translate(area.left, area.top)
        c.scale(r, r)
        g.solid?.let {
            shape.color = ink
            c.drawPath(it, shape)
            if (g.round > 0f) c.drawPath(it, stroke(ink, g.round))
        }
        g.line?.let { c.drawPath(it, stroke(ink, g.width)) }
        g.slash?.let { l ->
            val cut = Path().apply { moveTo(l.x0 - l.aside, l.y0 + l.aside); lineTo(l.x1 - l.aside, l.y1 + l.aside) }
            c.drawPath(cut, stroke(Color.BLACK, l.cut).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
            c.drawPath(Path().apply { moveTo(l.x0, l.y0); lineTo(l.x1, l.y1) }, stroke(ink, l.width))
        }
        c.restore()
    }

    /** What strikes an icon through: a line with a gap [cut] wide along it, which lies [aside] of it. */
    private class Slash(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val width: Float, val cut: Float, val aside: Float = 0f)

    /** [round] rounds the corners of [solid]; the holes in it stay open. [size] is how large it is drawn on its grid. */
    private class Glyph(solid: String? = null, line: String? = null, val width: Float = 2f, val slash: Slash? = null, val round: Float = 0f, size: Float = 1f) {
        val solid: Path? = solid?.let { d ->
            PathParser.createPathFromPathData(d).apply {
                fillType = Path.FillType.EVEN_ODD
                if (size != 1f) transform(android.graphics.Matrix().apply { setScale(size, size, 12f, 12f) })
            }
        }
        val line: Path? = line?.let { PathParser.createPathFromPathData(it) }?.apply { if (size != 1f) transform(android.graphics.Matrix().apply { setScale(size, size, 12f, 12f) }) }
    }

    companion object {
        /** A tile's height in the boards' units: two rows of cells, or one. */
        const val TWO = 288f
        const val ONE = 110f

        /**
         * The type scale. A unit is almost exactly half a dp on the phone, so these are 31, 20, 12,
         * 11.5 and 10.5 dp. Nothing on a board is ever set under [LEAST], 10 dp: it is cut instead.
         */
        private const val HERO = 62f
        private const val MINI = 40f
        private const val TITLE = 24.5f
        private const val BODY = 23f
        private const val SMALL = 21f
        internal const val LEAST = 20f
        /** The least width the one-row sizes keep for the drawing beside the words. */
        private const val CHART = 120f
        private const val TICKS = 60
        private const val CURVE = 0.13f
        /** Where the speed board's middle line runs: more room above it, for the download. */
        private const val SPLIT = 0.62f

        /** How tall a capital is for its size in the phone's own font. */
        internal val CAP: Float by lazy {
            val b = android.graphics.Rect()
            TextPaint().apply { textSize = 200f; typeface = PhoneFonts.plain ?: Typeface.DEFAULT }.getTextBounds("H", 0, 1, b)
            (b.height() / 200f).takeIf { it in 0.5f..0.9f } ?: 0.711f
        }

        private val SKY = mapOf(
            "morning" to (0xFFC9502A.toInt() to 0xFFE58B3A.toInt()),
            "day" to (0xFF1F66E5.toInt() to 0xFF2F8FF0.toInt()),
            "night" to (0xFF16194A.toInt() to 0xFF363C93.toInt()),
        )

        // The icons are drawn to the shapes of ColorOS's control center, measured on the phone.
        private const val WIFI = "M2.6 9.16A13.5 13.5 0 0 1 21.4 9.16L20.37 10.2A12.04 12.04 0 0 0 3.63 10.2zM5.01 11.58A10.09 10.09 0 0 1 18.99 11.58L17.96 12.61A8.63 8.63 0 0 0 6.04 12.61zM7.42 13.99A6.68 6.68 0 0 1 16.58 13.99L15.55 15.02A5.22 5.22 0 0 0 8.45 15.02zM9.84 16.36A3.3 3.3 0 0 1 14.16 16.36L12 18.57z"
        private const val BELL = "M11.17 5V4.4a.83 .83 0 0 1 1.66 0V5zM6.7 9.7C6.7 6.6 9 4.67 12 4.67S17.3 6.6 17.3 9.7C17.3 13.1 17.6 14.1 18.8 15.3C19.5 16 19.8 16.4 19.8 17C19.8 17.5 19.5 17.73 19.1 17.73H4.9C4.5 17.73 4.2 17.5 4.2 17C4.2 16.4 4.5 16 5.2 15.3C6.4 14.1 6.7 13.1 6.7 9.7zM9.62 18.77H14.38C14 19.8 13.1 20.42 12 20.42S10 19.8 9.62 18.77z"
        private const val SHAKEN = "M9.4 5.13H14.8A1.35 1.35 0 0 1 16.15 6.48V17.52A1.35 1.35 0 0 1 14.8 18.87H9.4A1.35 1.35 0 0 1 8.05 17.52V6.48A1.35 1.35 0 0 1 9.4 5.13zM11.57 7.09a.52 .52 0 1 0 1.04 0a.52 .52 0 1 0-1.04 0zM10.9 16.75H13.3A.39 .39 0 0 1 13.3 17.53H10.9A.39 .39 0 0 1 10.9 16.75z"
        private const val TORCH = "M7.1 1.26H16.9A0.77 0.77 0 0 1 17.67 2.03V3.36H6.33V2.03A0.77 0.77 0 0 1 7.1 1.26zM6.33 4.73H17.67V5.26C17.67 5.86 17.4 6.26 17 6.66L15.19 8.36V20.46C15.19 22.16 14 23.16 12 23.16S8.81 22 8.81 20.3V8.36L7 6.66C6.6 6.26 6.33 5.86 6.33 5.26zM10.58 11.48V14.14A1.42 1.42 0 0 0 13.42 14.14V11.48A1.42 1.42 0 0 0 10.58 11.48zM11.23 13.11A0.77 0.77 0 0 1 12.77 13.11V14.11A0.77 0.77 0 0 1 11.23 14.11z"
        private const val SPEAKER = "M4 7.97H7.35L11.4 4A.5 .5 0 0 1 12.3 4.35V19.75A.5 .5 0 0 1 11.4 20.1L7.35 15.97H4A1.3 1.3 0 0 1 2.7 14.67V9.27A1.3 1.3 0 0 1 4 7.97z"

        /** The lines that strike an icon through. A handset lies the way of the first, so it gets the other. */
        private val DOWN = Slash(3.75f, 4.15f, 20.25f, 20.8f, 1.15f, 2.4f, 0.43f)
        private val WIDE_DOWN = Slash(3.4f, 3.6f, 20.4f, 20.6f, 1.24f, 3f, 0.6f)
        private val UP = Slash(19.6f, 4.4f, 4.4f, 19.6f, 2f, 5.4f)
        private const val HANDSET = "M6.62 10.79c1.44 2.83 3.76 5.14 6.59 6.59l2.2-2.2c.27-.27.67-.36 1.02-.24 1.12.37 2.33.57 3.57.57.55 0 1 .45 1 1V20c0 .55-.45 1-1 1-9.39 0-17-7.61-17-17 0-.55.45-1 1-1h3.5c.55 0 1 .45 1 1 0 1.25.2 2.45.57 3.57.11.35.03.74-.25 1.02l-2.2 2.2z"

        /** The contour glow's two rings: how white they are at [GLOW_AT] of the way down. */
        private val GLOW_AT = floatArrayOf(0f, 0.07f, 0.2f, 0.35f, 0.5f, 0.65f, 0.8f, 0.93f, 1f)
        private val GLOW_SHARP = floatArrayOf(0.30f, 0.22f, 0.11f, 0.075f, 0.06f, 0.06f, 0.07f, 0.12f, 0.18f)
        private val GLOW_SOFT = floatArrayOf(0.06f, 0.05f, 0.04f, 0.035f, 0.03f, 0.035f, 0.055f, 0.15f, 0.25f)

        private val GLYPHS by lazy {
            mapOf(
                "media1" to Glyph(SPEAKER, "M14.35 9.35Q15.95 12 14.35 14.65M16.5 7.5Q19.35 12 16.5 16.55M18.65 5.5Q22.9 12 18.65 18.55", 1.24f),
                "media0" to Glyph(SPEAKER, slash = WIDE_DOWN),
                "ring1" to Glyph(HANDSET, "M13.6 3.4a7.4 7.4 0 0 1 7 7M13.6 7.3a3.5 3.5 0 0 1 3.1 3.1"),
                "ring0" to Glyph(HANDSET, slash = UP),
                "wifi0" to Glyph(WIFI, round = 0.4f),
                "bt0" to Glyph(line = "M7.2 7.2L16.5 16.75L12 20.5V3.5L16.5 7.25L7.2 16.8", width = 1.86f),
                "sound0" to Glyph(BELL),
                // Both stand smaller beside the bell there, as they are not the one chosen.
                "sound1" to Glyph(SHAKEN, "M5.72 8.95L7 10.5L5.72 12.05L7 13.6L5.72 15.15M18.46 8.95L17.18 10.5L18.46 12.05L17.18 13.6L18.46 15.15", 0.95f, size = 1.25f),
                "sound2" to Glyph(BELL, slash = DOWN),
                "torch0" to Glyph(TORCH),
            )
        }
    }
}
