package com.widgetlab.app.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.text.TextPaint
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.PathParser
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.render.PhoneFonts
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** How much of the sky shows under the slipped page, in the units it is drawn in: a screen is 390 of them wide. */
internal const val SKY_OPEN = 280f

// The Today widget's own sky and band (see WidgetRenderer.drawSkyDial), at the width of the page.
private val NIGHT = 0xFF16194A.toInt() to 0xFF363C93.toInt()
private val DAWN = 0xFF5A3A80.toInt() to 0xFFDB6F5E.toInt()
private val MORNING = 0xFFEE6B3B.toInt() to 0xFFF6AA4C.toInt()
private val MIDDAY = 0xFF2F78FF.toInt() to 0xFF35A8FF.toInt()
private const val THICK = 44f
private const val KNOB = THICK * 0.46f
private const val EDGE = 20f

private const val HEAD_SIZE = 72f
private const val SIDE_SIZE = 21f
/** The least there is between the year and the words, where the words are long. */
private const val LEAST_GAP = 20f
private const val PILL_HEIGHT = 28f

internal fun part(t: Float, from: Float, to: Float) = ((t - from) / (to - from)).coerceIn(0f, 1f)
private fun out(u: Float) = 1f - (1f - u).pow(3)
internal fun inOut(u: Float) = if (u < 0.5f) 4f * u * u * u else 1f - (-2f * u + 2f).pow(3) / 2f
internal fun spring(u: Float) = if (u <= 0f) 0f else if (u >= 1f) 1f else 1f - exp(-6.2f * u) * cos(7.4f * u) * (1f - u)
private fun white(alpha: Float) = Color.argb((alpha.coerceIn(0f, 1f) * 255).roundToInt(), 255, 255, 255)
private fun faded(color: Int, alpha: Float) = ColorUtils.setAlphaComponent(color, (alpha.coerceIn(0f, 1f) * 255).roundToInt())
private fun blend(a: Pair<Int, Int>, b: Pair<Int, Int>, t: Float) =
    ColorUtils.blendARGB(a.first, b.first, t) to ColorUtils.blendARGB(a.second, b.second, t)

internal enum class Body { MOON, RISING, SUN }

/** One firework: its middle, how wide it opens, and when it does, on the clock it is drawn by. */
internal class Firework(val x: Float, val y: Float, val size: Float, val at: Float) {
    companion object {
        const val LIFE = 1.8f

        /** Those of the show: to the sides of the year and over it, so that it can be read. [head] is the top of its figures. */
        fun show(width: Float, head: Float) = listOf(
            Firework(width / 2f + 110f, head - 12f, 44f, 2.95f), Firework(12f, head + 12f, 30f, 3.6f),
            Firework(width - 10f, head + 4f, 32f, 4.05f), Firework(width / 2f - 30f, head - 36f, 30f, 4.5f),
            Firework(width / 2f + 95f, head - 32f, 26f, 4.85f),
        )

        /** Three of them caught in the air, at [clock] 0, for where nothing moves. */
        fun greeting(width: Float, head: Float) = show(width, head).let { all ->
            listOf(1 to 0.42f, 2 to 0.3f, 3 to 0.36f).map { (i, caught) -> all[i].run { Firework(x, y, size, -caught * LIFE) } }
        }
    }
}

/** The sky outside, from what the Today widget is told: see Weather's sky.* values. [early] is before the sun has come up. */
internal class HourSky(val colours: Pair<Int, Int>, val body: Body, val at: Float, val early: Boolean = false) {
    companion object {
        val MIDDAY_COLOURS = MIDDAY

        /** By the clock alone, with the hours Today takes where it does not know the sun's. */
        fun by(time: LocalTime): HourSky {
            val h = time.toSecondOfDay() / 3600f
            return when {
                h < 7f -> HourSky(NIGHT, Body.MOON, (h + 7f) / 14f, early = true)
                h < 14f -> HourSky(MORNING, Body.RISING, (h - 7f) / 10f)
                h < 17f -> HourSky(MIDDAY, Body.SUN, (h - 7f) / 10f)
                else -> HourSky(NIGHT, Body.MOON, (h - 17f) / 14f)
            }
        }

        private fun tone(name: String?) = when (name) {
            "morning" -> MORNING
            "midday" -> MIDDAY
            "night" -> NIGHT
            else -> null
        }

        fun of(values: Map<String, String>, time: LocalTime): HourSky? {
            val (from, to, t) = values["sky.tone"]?.split('|')?.takeIf { it.size == 3 } ?: return null
            val a = tone(from) ?: return null
            return HourSky(
                blend(a, tone(to) ?: a, t.toFloatOrNull()?.coerceIn(0f, 1f) ?: 0f),
                when {
                    values["sky.body"] == "moon" -> Body.MOON
                    values["sky.phase"] == "Morning" -> Body.RISING
                    else -> Body.SUN
                },
                values["sky.pos"]?.toFloatOrNull() ?: 0.5f,
                early = values["sky.body"] == "moon" && time.hour < 12,
            )
        }
    }
}

/** All that changes in the sky, at one moment. */
internal class SkyFrame(
    val colours: Pair<Int, Int>,
    val bodies: List<Pair<Body, Float>>,
    /** The pill's icon, or the two of them while one gives way to the next, and how much of each. */
    val icons: List<Pair<Body, Float>>,
    val head: Float = 1f,
    /** The old year's last figures going up, the new one's coming down, and the words beside them. */
    val oldOut: Float = 1f, val newIn: Float = 1f, val words: Float = 1f,
    /** 0 on the old year's last day, 1 on the new one's first, 2 on the day it is. */
    val date: Float = 2f,
    /** How lit the ticks are at midnight, and the light on its way up. */
    val lit: Float = 0f, val rising: Float = 0f,
    /** Seconds into the show, whose own fireworks go by it. */
    val show: Float? = null,
) {
    companion object {
        fun of(hour: HourSky) = SkyFrame(hour.colours, listOf(hour.body to hour.at), listOf(hour.body to 1f))

        /** When the page begins to come back: once the day has run on to [hour], and has been seen there. */
        fun closes(hour: HourSky) = when {
            hour.early -> 7.3f
            hour.body == Body.RISING -> 7.9f
            hour.body == Body.SUN -> 8.4f
            else -> 9.4f
        }

        /** The show at [t]: midnight, and then the first day of the year as far as it has come, which is [hour]. [whole] has the year there from the start. */
        fun at(t: Float, hour: HourSky, whole: Boolean = false): SkyFrame {
            val early = hour.early
            val evening = hour.body == Body.MOON && !early
            // The sky's colours one after the other, each with the time it takes to come.
            val turns = when {
                early -> listOf(Turn(5f, 6.3f, hour.colours))
                evening -> listOf(Turn(5.1f, 5.7f, DAWN), Turn(5.7f, 6.3f, MORNING), Turn(6.4f, 7f, MIDDAY), Turn(7.3f, 8.3f, hour.colours))
                hour.body == Body.SUN -> listOf(Turn(5.1f, 5.8f, DAWN), Turn(5.8f, 6.5f, MORNING), Turn(6.5f, 7.4f, hour.colours))
                else -> listOf(Turn(5.1f, 5.9f, DAWN), Turn(5.9f, 6.7f, hour.colours))
            }
            val midnight = 0.12f + 0.38f * inOut(part(t, 0.8f, 2.3f))
            val leaves = 0.72f * inOut(part(t, 5f, 6.3f))
            return SkyFrame(
                colours = turns.fold(NIGHT) { sky, turn -> blend(sky, turn.to, part(t, turn.from, turn.until)) },
                bodies = when {
                    early -> listOf(Body.MOON to midnight + (hour.at - 0.5f) * inOut(part(t, 5f, 6.5f)))
                    // The sun goes all the way over, and the moon comes up after it.
                    evening -> listOf(
                        Body.MOON to midnight + leaves, Body.RISING to -0.5f + 2f * inOut(part(t, 5.2f, 7.9f)),
                        Body.MOON to -0.5f + (hour.at + 0.5f) * out(part(t, 7.4f, 8.7f)),
                    )
                    else -> listOf(
                        Body.MOON to midnight + leaves,
                        hour.body to -0.5f + (hour.at + 0.5f) * out(part(t, 5.4f, if (hour.body == Body.SUN) 7.6f else 7f)),
                    )
                },
                icons = icons(
                    t, when {
                        early -> emptyList()
                        evening -> listOf(5.6f to Body.RISING, 6.4f to Body.SUN, 7.6f to Body.MOON)
                        hour.body == Body.SUN -> listOf(5.6f to Body.RISING, 6.7f to Body.SUN)
                        else -> listOf(5.6f to Body.RISING)
                    },
                ),
                head = if (whole) 1f else out(part(t, 0.6f, 1.1f)),
                oldOut = part(t, 2.3f, 2.6f), newIn = out(part(t, 3f, 3.5f)), words = out(part(t, 4.2f, 4.8f)),
                date = part(t, 2.25f, 2.7f) + part(t, 5.6f, 6.05f),
                lit = if (t > 2.25f) 1f - part(t, 2.3f, 3.6f) else part(t, 2.1f, 2.25f),
                rising = part(t, 2.42f, 2.97f), show = t,
            )
        }

        private class Turn(val from: Float, val until: Float, val to: Pair<Int, Int>)

        /** The moon of midnight, giving way to each of [next] at its time. */
        private fun icons(t: Float, next: List<Pair<Float, Body>>): List<Pair<Body, Float>> {
            val i = next.indexOfLast { it.first <= t }
            if (i < 0) return listOf(Body.MOON to 1f)
            val turn = part(t, next[i].first, next[i].first + 0.5f)
            return listOf((if (i == 0) Body.MOON else next[i - 1].second) to 1f - turn, next[i].second to turn)
        }
    }
}

/** Draws the sky of the New Year's page on [day]: the year over the Today widget's band, and its fireworks. */
internal class NewYearSky(day: LocalDate, words: String) {
    private val year = day.year
    private val old = (year - 1).toString()
    private val new = year.toString()
    /** What both years begin with, which stays where it is: 202 of 2026 and 2027, 20 of 2029 and 2030. */
    private val same = new.commonPrefixWith(old)
    private val lines = words.split('\n').let { it.first() to it.drop(1).joinToString(" ") }
    private val dates = DateTimeFormatter.ofPattern("d MMMM", Lang.locale).let {
        listOf(LocalDate.of(year - 1, 12, 31), LocalDate.of(year, 1, 1), day).map { d -> d.format(it) }
    }

    private val head = text(HEAD_SIZE, 300).apply { letterSpacing = -2f / HEAD_SIZE }
    private val side = text(SIDE_SIZE, 600)
    private val small = text(14f, 600)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val light = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN) }

    private fun text(size: Float, weight: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        color = Color.WHITE
        typeface = PhoneFonts.sans(weight)
    }

    private fun cap(p: Paint) = android.graphics.Rect().also { p.getTextBounds("H", 0, 1, it) }.height().toFloat()

    private val tall = cap(head)

    /**
     * One gap, four times: over the year, between it and the band, between the band and the pill, and under
     * the pill. [top] is what the status bar takes first.
     */
    private fun gap(top: Float) = (SKY_OPEN - top - tall - THICK - PILL_HEIGHT) / 4f

    /** The top of the year's figures. */
    fun headTop(top: Float) = top + gap(top)

    /** [unit] pixels to a unit, a sky [w] wide and [h] deep; [sent] go by [clock]. */
    fun draw(target: Canvas, unit: Float, w: Float, h: Float, top: Float, f: SkyFrame, sent: List<Firework> = emptyList(), clock: Float = 0f) {
        if (unit <= 0f) return
        val c = target
        c.save()
        c.scale(unit, unit)
        fill.color = Color.WHITE
        c.drawRect(0f, 0f, w, h, fill.apply { shader = LinearGradient(0f, 0f, 0f, SKY_OPEN, f.colours.first, f.colours.second, Shader.TileMode.CLAMP) })
        fill.shader = null

        val ri = w * 1.3f
        val rm = ri + THICK / 2f
        val gap = gap(top)
        val base = headTop(top) + tall
        val crown = base + gap
        val cy = crown + ri + THICK
        band(c, w, ri, rm, cy, f.lit)
        // One edge's gap in from the sides at either end, as on the widget.
        val lim = acos((EDGE + KNOB - w / 2f) / rm)
        for ((body, at) in f.bodies) {
            val a = lim - at * (2f * lim - PI.toFloat())
            val x = w / 2f + cos(a) * rm
            if (x > -90f && x < w + 90f) body(c, x, cy - sin(a) * rm, body, f.colours.first)
        }

        val own = Firework.show(w, headTop(top))
        val sameWidth = head.measureText(same)
        val year = head.measureText(new)
        // The light goes up from where the old year's last figure stood.
        if (f.rising > 0f && f.rising < 1f) {
            rising(c, (w - year) / 2f + sameWidth + (year - sameWidth) / 2f, base - tall / 2f, own[0].x, own[0].y, f.rising)
        }
        f.show?.let { t ->
            for (s in own) burst(c, s.x, s.y, s.size, (t - s.at) / Firework.LIFE)
        }
        for (s in sent) burst(c, s.x, s.y, s.size, (clock - s.at) / Firework.LIFE)

        heading(c, w, base, f, sameWidth, year)
        pill(c, w, crown + THICK + gap, f)
        c.restore()
    }

    private fun band(c: Canvas, w: Float, ri: Float, rm: Float, cy: Float, lit: Float) {
        val half = w / 2f
        c.drawCircle(half, cy, ri, fill.apply { color = white(0.06f) })
        line.strokeWidth = THICK
        line.shader = LinearGradient(
            0f, 0f, w, 0f, intArrayOf(0x75FFFFFF, 0x42FFFFFF, 0x42FFFFFF, 0x75FFFFFF), floatArrayOf(0f, 0.22f, 0.78f, 1f), Shader.TileMode.CLAMP,
        )
        line.color = Color.WHITE
        c.drawCircle(half, cy, rm, line)
        line.shader = null
        line.strokeWidth = 1f
        line.color = white(0.32f)
        c.drawCircle(half, cy, ri + THICK, line)
        val step = THICK * 0.9f / rm
        line.strokeWidth = THICK * 0.09f
        val many = (half / (rm * step)).toInt() + 1
        for (i in -many..many) {
            val a = PI.toFloat() / 2f + i * step
            val r0 = rm - THICK * 0.22f
            val r1 = rm + THICK * 0.22f
            line.color = white((if (i == 0) 0.5f else 0.26f) + 0.5f * lit * max(0f, 1f - abs(i) * 0.3f))
            c.drawLine(half + cos(a) * r0, cy - sin(a) * r0, half + cos(a) * r1, cy - sin(a) * r1, line)
        }
    }

    /** Light round a bright disc: a tight corona over a wide faint halo, [far] of its radii wide. */
    private fun glow(c: Canvas, x: Float, y: Float, r: Float, far: Float, moon: Boolean, strength: Float) {
        if (strength <= 0f) return
        val near = if (moon) 0xFFF4F6FF.toInt() else 0xFFFFF4D6.toInt()
        val edge = if (moon) 0xFFB8C6FF.toInt() else 0xFFFFB84D.toInt()
        val peak = (if (moon) 170f else 235f) / 255f * strength
        val reach = far - 1f
        fun falls(v: Float) = 0.5f / ((1f + 2.2f * v) * (1f + 2.2f * v)) + 0.5f * exp(-0.85f * v)
        val last = falls(reach)
        val stops = 20
        val colours = IntArray(stops + 2)
        val places = FloatArray(stops + 2)
        colours[0] = faded(near, peak)
        for (i in 0..stops) {
            val v = i / stops.toFloat()
            colours[i + 1] = faded(ColorUtils.blendARGB(near, edge, sqrt(v)), peak * (falls(v * reach) - last) / (1f - last))
            places[i + 1] = (1f + v * reach) / far
        }
        light.shader = RadialGradient(x, y, r * far, colours, places, Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r * far, light)
    }

    private fun body(c: Canvas, x: Float, y: Float, body: Body, sky: Int) {
        val moon = body == Body.MOON
        val r = KNOB
        glow(c, x, y, r, if (moon) 3.2f else 4f, moon, 1f)
        val (face, edge) = when (body) {
            Body.MOON -> 0xFFEEF0FF.toInt() to 0xFFBFC4EE.toInt()
            Body.RISING -> 0xFFFFE7A3.toInt() to 0xFFFFC24D.toInt()
            Body.SUN -> 0xFFFFF0B8.toInt() to 0xFFFFCF5C.toInt()
        }
        fill.color = Color.WHITE
        fill.shader = RadialGradient(
            x - 0.24f * r, y - 0.36f * r, 1.5f * r, intArrayOf(Color.WHITE, face, edge), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP,
        )
        c.drawCircle(x, y, r, fill)
        fill.shader = null
        if (moon) {
            c.save()
            c.clipPath(Path().apply { addCircle(x, y, r, Path.Direction.CW) })
            c.drawCircle(x + 0.55f * r, y - 0.22f * r, r, fill.apply { color = faded(sky, 0.62f) })
            fill.color = 0x295A5F9E
            c.drawCircle(x - 0.38f * r, y - 0.12f * r, 0.2f * r, fill)
            c.drawCircle(x - 0.05f * r, y + 0.42f * r, 0.14f * r, fill)
            c.drawCircle(x - 0.5f * r, y + 0.36f * r, 0.1f * r, fill)
            c.restore()
        }
        line.strokeWidth = 1f
        line.color = white(if (moon) 0.6f else 0.8f)
        c.drawCircle(x, y, r, line)
    }

    /** A firework is a small dial of light: the band's own ticks, opening out. [u] runs from 0 to 1. */
    private fun burst(c: Canvas, x: Float, y: Float, size: Float, u: Float) {
        if (u <= 0f || u >= 1f) return
        val grown = out(min(1f, u * 1.2f))
        val there = if (u < 0.5f) 1f else 1f - inOut((u - 0.5f) / 0.5f)
        val k = sqrt(size / 48f)
        val fall = size * 0.16f * u * u
        glow(c, x, y, size * 0.035f, 26f, true, 0.9f * (1f - u / 0.35f).coerceIn(0f, 1f))
        fun ring(n: Int, far: Float, long: Float, colour: Int, wide: Float, strong: Float, weak: Float, turn: Float) {
            line.strokeWidth = wide * k
            val r1 = size * far * grown
            val r0 = max(0f, r1 - size * long * min(1f, u * 5f) * (1f - 0.55f * u))
            for (i in 0 until n) {
                val a = i / n.toFloat() * 2f * PI.toFloat() + turn
                line.color = faded(colour, there * if (i % 2 == 0) strong else weak)
                c.drawLine(x + sin(a) * r0, y - cos(a) * r0 + fall, x + sin(a) * r1, y - cos(a) * r1 + fall, line)
            }
        }
        ring(20, 1f, 0.3f, Color.WHITE, 3f, 1f, 0.5f, 0f)
        ring(10, 0.5f, 0.2f, 0xFFFFE7A3.toInt(), 2.6f, 1f, 1f, PI.toFloat() / 10f)
    }

    private fun rising(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, u: Float) {
        fun at(v: Float): Pair<Float, Float> {
            val e = 1f - (1f - v.coerceIn(0f, 1f)).pow(2)
            return x0 + (x1 - x0) * e * e to y0 + (y1 - y0) * e
        }
        line.strokeWidth = 3f
        for (i in 1..4) {
            if (u - i * 0.1f <= 0f) break
            val (ax, ay) = at(u - i * 0.1f)
            val (bx, by) = at(u - i * 0.1f - 0.045f)
            line.color = white(0.6f - i * 0.12f)
            c.drawLine(ax, ay, bx, by, line)
        }
        val (x, y) = at(u)
        glow(c, x, y, 4.5f, 5f, false, 1f)
        c.drawCircle(x, y, 4.5f, fill.apply { color = 0xFFFFF0B8.toInt() })
    }

    private fun heading(c: Canvas, w: Float, line: Float, f: SkyFrame, sameWidth: Float, year: Float) {
        if (f.head <= 0f) return
        // The two lines are as tall together as the figures: capitals to capitals, baseline to baseline.
        side.textSize = SIDE_SIZE
        var wide = max(side.measureText(lines.first), side.measureText(lines.second))
        val room = w - year - 3f * LEAST_GAP
        if (wide > room) {
            side.textSize = SIDE_SIZE * room / wide
            wide = room
        }
        // As much to the left of the year as between it and the words, and to the right of them.
        val both = (w - year - wide) / 3f
        val x = both + ((w - year) / 2f - both) * (1f - f.words)
        val base = line + 10f * (1f - f.head)
        fun shown(s: String, at: Float, y: Float, alpha: Float) {
            if (alpha <= 0f) return
            head.alpha = (alpha * f.head * 255).roundToInt()
            c.drawText(s, at, y, head)
        }
        shown(same, x, base, 1f)
        shown(old.drop(same.length), x + sameWidth, base - 26f * f.oldOut * f.oldOut, 1f - f.oldOut)
        shown(new.drop(same.length), x + sameWidth, base - 30f * (1f - f.newIn), f.newIn)
        // Only once the year has made room for them.
        side.alpha = ((f.words * 2.5f - 1.5f).coerceIn(0f, 1f) * 255).roundToInt()
        if (side.alpha > 0) {
            val at = both + year + both
            c.drawText(lines.first, at, line - tall + cap(side), side)
            c.drawText(lines.second, at, line, side)
        }
    }

    private fun pill(c: Canvas, w: Float, y: Float, f: SkyFrame) {
        val i = f.date.toInt().coerceAtMost(1)
        val turn = f.date - i
        val (from, to) = dates[i] to dates[i + 1]
        fun width(s: String) = 13f + 16f + 6f + small.measureText(s) + 13f
        val wide = width(from) + (width(to) - width(from)) * inOut(turn)
        val x = (w - wide) / 2f
        val r = PILL_HEIGHT / 2f
        c.drawRoundRect(x, y, x + wide, y + PILL_HEIGHT, r, r, fill.apply { color = white(0.16f) })
        line.strokeWidth = 1f
        line.color = white(0.24f)
        c.drawRoundRect(x + 0.5f, y + 0.5f, x + wide - 0.5f, y + PILL_HEIGHT - 0.5f, r - 0.5f, r - 0.5f, line)
        for ((body, alpha) in f.icons) icon(c, x + 13f, y + 6f, body, alpha)
        val base = y + r + cap(small) / 2f
        fun day(s: String, alpha: Float) {
            small.alpha = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
            if (small.alpha > 0) c.drawText(s, x + 35f, base, small)
        }
        // On the first the day it is and the new year's first day are one, and nothing turns.
        if (from == to) return day(to, 1f)
        day(from, 1f - turn * 2.4f)
        day(to, turn * 2.4f - 1.4f)
    }

    private fun icon(c: Canvas, x: Float, y: Float, body: Body, alpha: Float) {
        if (alpha <= 0f) return
        c.save()
        c.translate(x, y)
        c.scale(16f / 24f, 16f / 24f)
        line.strokeWidth = 2f
        line.color = white(alpha)
        c.drawPath(ICONS.getValue(body), line)
        c.restore()
    }

    private companion object {
        val ICONS: Map<Body, Path> by lazy {
            mapOf(
                Body.MOON to "M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z",
                Body.RISING to "M12 3v5M8.5 6.5L12 3l3.5 3.5M4 18a8 8 0 0 1 16 0M2 21h20M4.9 11.9l1.4 1.4M19.1 11.9l-1.4 1.4",
                Body.SUN to "M12 7.5a4.5 4.5 0 1 0 0 9a4.5 4.5 0 1 0 0-9M12 2v2M12 20v2M2 12h2M20 12h2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4",
            ).mapValues { PathParser.createPathFromPathData(it.value) }
        }
    }
}
