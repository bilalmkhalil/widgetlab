package com.widgetlab.app.engine.render

import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.tr
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import com.widgetlab.app.engine.data.ClocksData
import com.widgetlab.app.engine.data.DialCity
import com.widgetlab.app.engine.data.SkyNow
import com.widgetlab.app.engine.model.Brand
import com.widgetlab.app.engine.model.GraphicKind
import com.widgetlab.app.engine.render.BoardPainter.Companion.CAP
import com.widgetlab.app.engine.render.BoardPainter.Companion.LEAST
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * ColorOS 17's clocks on [BoardPainter]'s canvas and in its units, measured off the pictures in its
 * own Clock app: City clock, the five styles of Clock and the three of Weather clock, each at every
 * size a widget can be dragged to.
 *
 * The hands are apart from the rest ([dials]). In a preview they are drawn at the time it is; on the
 * Home screen they are left out and Android's own clock view turns them, so they move by themselves.
 *
 * What stands behind the hands steps back on a dark tile and on live blur, where both are white.
 */
internal class ClockPainter(private val b: BoardPainter, private val d: ClocksData, private val kind: GraphicKind) {
    private val c = b.c
    private val w = b.w
    private val h = b.h
    private val two = b.two
    private val wide = w >= 520f
    private val small = w < 400f
    private val mid = w / 2f
    /** The Weather clock's dial where it is one row high. */
    private val rowR = if (small) ROW_R * Tall.CARD else ROW_R

    private val sky = kind == GraphicKind.WEATHER_CLOCK_SKY
    /** Blue as a sky is. In Dynamic Color it is a sky of the palette, with the palette's words on it. */
    private val blue = sky && b.tones == null
    /** All white: on live blur, and on a sky of its own. */
    private val white = b.clear || blue
    private val fg = if (white) Color.WHITE else b.fg
    private val fg2 = if (white) 0xD9FFFFFF.toInt() else b.fg2
    /** The Solid look, not in the colours of a wallpaper: there every colour is the one ColorOS's own clocks have, sampled in both modes. */
    private val solid = !white && b.pal.accent == parseColor(if (b.light) Brand.BLUE_LIGHT else Brand.BLUE, 0)
    private fun own(dark: Long, light: Long, other: Int) = if (!solid) other else (if (b.light) light else dark).toInt()
    private val acc = if (white) Color.WHITE else own(0xFF247CFF, 0xFF0066FF, b.pal.accent)
    private val clearDay = blue && !b.clear && d.sky?.day != false && (d.sky?.code ?: 0) <= 1
    /** The Weather clock on anything but white: bright digits behind hands of glass. */
    private val glass = (kind == GraphicKind.WEATHER_CLOCK || kind == GraphicKind.WEATHER_CLOCK_TWO) && (b.clear || !b.light)
    private val behind = when {
        clearDay -> 0xC7A6E0FF.toInt()
        glass -> b.tones?.fg ?: 0xFFEAEAEA.toInt()
        white || !b.light -> b.fade(fg, 0.56f)
        else -> own(0, 0xFF181818, fg)
    }
    private val faint = b.fade(fg, if (white) 0.42f else if (b.light) 0.24f else 0.19f)
    private val shadow = when { white -> 0x4D0A1830; b.light -> 0x3D151C30; else -> 0x99000000.toInt() }
    private val ink = secondHand().let {
        // Marks has slate hands on white, the others black ones.
        val hand = if (kind == GraphicKind.CLOCK_MARKS) own(0xFFFFFFFF, 0xFF30303C, fg) else fg
        HandInk(hand, it, if (blue) 0xFF2D5F8F.toInt() else ColorUtils.blendARGB(it, Color.BLACK, if (b.light) 0.37f else 0.45f), shadow, glass)
    }
    /** Blue, as ColorOS has it, on live blur too; only a sky, blue itself, has it white. */
    private fun secondHand() = if (blue) Color.WHITE else if (b.clear) 0xFF247CFF.toInt() else acc
    private val icons = if (b.tones != null) SkyIcon(c, b.tones.accent, b.tones.beside) else if (glass) SkyIcon(c, 0xFF5D9EFF.toInt())
    else if (white) SkyIcon(c, 0xFFE8F1F8.toInt())
    else SkyIcon(c, if (kind == GraphicKind.CLOCK_MARKS && !b.light) 0xFFBEBEBE.toInt() else 0xFF5D9EFF.toInt())

    private val cities = when {
        kind == GraphicKind.WEATHER_CLOCK_TWO -> d.cities.take(2)
        two -> d.cities.take(if (wide) 4 else if (small) 1 else 3)
        else -> d.cities.take(if (small) 1 else 2)
    }

    /** Where the weather was drawn, for the Home screen to take taps on it. Filled by [draw]. */
    val skies = ArrayList<RectF>()
    private fun saw(x: Float, base: Float, width: Float, cap: Float) { skies += RectF(x, base - cap, x + width, base) }

    fun draw(hands: Boolean) {
        when (kind) {
            GraphicKind.CITY_CLOCK -> city()
            GraphicKind.CLOCK_MARKS -> marks()
            GraphicKind.CLOCK_ROMAN -> roman()
            GraphicKind.CLOCK_DIGITS -> digits()
            GraphicKind.CLOCK_ALARM -> alarm()
            GraphicKind.WEATHER_CLOCK_TWO -> pair()
            else -> { if (sky) background(); weatherClock() }
        }
        if (hands) dials().let { all ->
            val s = if (d.second >= 0) d.second else LocalTime.now().second
            all.forEach { ClockHands.draw(c, it, s) }
        }
    }

    // ---------------------------------------------------------------- where the dials are

    fun dials(): List<Dial> = when (kind) {
        GraphicKind.CITY_CLOCK -> faces().map { (k, x, y, r) ->
            Dial(x, y, (if (r > 80f) CITY * (r / 119.3f) else SMALL_FACE * (r / 59.7f)), faceInk(k), k.hour, k.minute, k.zone)
        }
        GraphicKind.CLOCK_DIGITS, GraphicKind.CLOCK_ALARM -> emptyList()
        GraphicKind.WEATHER_CLOCK_TWO -> if (two && wide) cities.mapIndexed { i, k -> Dial(halfAt(i), h / 2f, WEATHER * (0.92f * Tall.CARD), ink, k.hour, k.minute, k.zone) } else emptyList()
        GraphicKind.CLOCK_MARKS -> if (two) listOf(here(mid, h / 2f, if (small) CARD.copy(out = 127.5f) else CARD)) else listOf(here(EDGE + ROW_R, h / 2f, ROW))
        GraphicKind.CLOCK_ROMAN -> if (two) listOf(here(mid, h / 2f, CARD)) else listOf(here(EDGE + ROW_R, h / 2f, ROW))
        else -> if (two) listOf(here(mid, h / 2f, if (wide) (WEATHER * (1.014f * Tall.CARD)).copy(cap = WEATHER.cap, core = WEATHER.core, back = WEATHER.back, out = WEATHER.out, thin = WEATHER.thin, fat = WEATHER.fat) else WEATHER)) else listOf(here(w - EDGE - rowR, h / 2f, ROW * (rowR / ROW_R)))
    }

    private fun here(x: Float, y: Float, s: HandSpec) = Dial(x, y, s, ink, d.hour, d.minute)

    // ---------------------------------------------------------------- pieces

    /** How far from the middle to the edge of a rounded rectangle, [hx]x[hy] from its middle, along [a]. */
    private fun reach(a: Double, hx: Float, hy: Float, r: Float): Float {
        val dx = abs(sin(a)).toFloat()
        val dy = abs(cos(a)).toFloat()
        var t = min(if (dx > 1e-6f) hx / dx else 1e9f, if (dy > 1e-6f) hy / dy else 1e9f)
        val cx = hx - r
        val cy = hy - r
        if (t * dx > cx && t * dy > cy) {
            val m = dx * cx + dy * cy
            t = m + sqrt(max(m * m - (cx * cx + cy * cy - r * r), 0f))
        }
        return t
    }

    /**
     * The marks along the inside of an outline round [x],[y]: twelve long ones [long] across and
     * [longY] down, and [n] - 12 short ones between them, where there are any.
     */
    private fun ticks(
        x: Float, y: Float, hx: Float, hy: Float, r: Float, long: Float, short: Float, thick: Float = 2.1f,
        n: Int = 60, longY: Float = long, major: Int = fg, minor: Int = faint,
    ) {
        for (i in 0 until n) {
            val one = i % (n / 12) == 0
            val a = 2 * Math.PI * i / n
            val lx = if (one) long else short
            val ly = if (one) longY else short
            val from = reach(a, hx, hy, r) - thick / 2
            val to = reach(a, hx - lx, hy - ly, max(r - max(lx, ly), 0.01f)) + thick / 2
            val s = sin(a).toFloat()
            val k = -cos(a).toFloat()
            c.drawLine(x + s * from, y + k * from, x + s * to, y + k * to, b.stroke(if (one) major else minor, thick))
        }
    }

    /** The marks round the tile itself, [m] inside its edge. */
    private fun rimTicks(m: Float, long: Float, short: Float, n: Int = 60, longY: Float = long, thick: Float = 2.1f) =
        ticks(mid, h / 2f, mid - m, h / 2f - m, max(b.corner - m, 12f), long, short, thick, n, longY)

    private val pen = Paint(Paint.ANTI_ALIAS_FLAG)

    /** The tall digits of [s], the first one's middle at [x] and all of them round [cy]. */
    private fun tallRun(s: String, x: Float, cy: Float, t: Tall, color: Int) {
        val own = PhoneFonts.tall(t.set)
        pen.color = color
        s.forEachIndexed { i, ch ->
            val at = x + i * t.step - if (i > 2) t.step - t.colon else if (i == 2 && s.length > 2) (t.step - t.colon) / 2f else 0f
            when {
                own != null -> {
                    c.save()
                    c.translate(at, cy)
                    c.scale(2f * t.k, 2f * t.k)
                    c.translate(-t.boxW / 2f, -t.boxH / 2f)
                    c.drawPath(own.getValue(ch), pen)
                    c.restore()
                }
                ch == ':' -> for (k in floatArrayOf(-0.2f, 0.18f)) b.dot(at, cy + t.high * k, t.high * 0.076f, color)
                else -> ClockDigits.one(c, ch, at, cy - t.high / 2f, t.wide, t.high, color)
            }
        }
    }

    /** Two of them round [cx]. */
    private fun tall(s: String, cx: Float, cy: Float, t: Tall, color: Int = behind) = tallRun(s, cx - t.step / 2f, cy, t, color)

    /** The whole time in the tall digits, a zero's left edge at [x]. Returns how wide it is. */
    private fun tallTime(hh: String, mm: String, x: Float, cy: Float, t: Tall, color: Int): Float {
        tallRun("$hh:$mm", x + t.wide / 2f, cy, t, color)
        return 3 * t.step + t.colon + t.wide
    }

    /** Bold digits [cap] high round [cx], set narrower where [room] is short. */
    private fun bold(s: String, cx: Float, base: Float, cap: Float, room: Float, color: Int) {
        val p = b.paint(cap / CAP, 700, color).apply {
            textAlign = Paint.Align.CENTER
            // Its shadow would show through it.
            if (Color.alpha(color) < 255) clearShadowLayer()
        }
        val full = p.measureText(s)
        if (full > room) p.textScaleX = room / full
        c.drawText(s, cx, base, p)
    }

    /** Words of two colours, one after the other, round [cx]. */
    private fun words(a: String, z: String, cx: Float, base: Float, size: Float, ca: Int, cz: Int, room: Float) {
        var s = size
        val gap = size * 0.26f
        fun all() = b.width(a, s, 600) + gap + b.width(z, s, 600)
        if (all() > room) s = max(LEAST, s * room / all())
        val x = cx - all() / 2f
        val n = b.text(a, x, base, s, ca, 600)
        b.text(z, x + n + gap, base, s, cz, 600)
    }

    private fun date(cx: Float, base: Float, size: Float, room: Float) = words(d.weekday, d.date, cx, base, size, if (blue) fg2 else acc, if (blue) fg2 else fg, room)

    private fun degrees(s: SkyNow) = "${s.temp}°".replace('-', '−')

    /** The weather's picture and figure from [x]; the picture is as high as the letters and a bit. Returns the width. */
    private fun weather(s: SkyNow, x: Float, base: Float, size: Float, color: Int, words: Boolean = false, room: Float = 1e4f, draw: Boolean = true, weight: Int = 600,
        // Smaller beside the lighter words of a city's row, as in the original.
        tall: Float = size * CAP * if (weight < 600) 1.05f else 1.32f,
    ): Float {
        val cap = size * CAP
        var pic = SkyIcon.width(s.code, tall)
        var gap = size * 0.3f
        var says = if (words) "${s.word} ${degrees(s)}" else degrees(s)
        if (words && b.width(says, size, weight) > room - pic - gap) says = degrees(s)
        // A figure is never cut: it is set smaller, and then goes without its picture.
        var fit = size
        if (b.width(says, fit, weight) > room - pic - gap) fit = min(size, TINY)
        if (b.width(says, fit, weight) > room - pic - gap) { pic = 0f; gap = 0f }
        if (draw) {
            if (pic > 0f) icons.draw(s.code, s.day, x, base - cap / 2f, tall)
            b.text(says, x + pic + gap, base, fit, color, weight)
            saw(x, base, pic + gap + b.width(says, fit, weight), cap)
        }
        return pic + gap + b.width(says, fit, weight)
    }

    /** The weather under a dial's middle: the picture on one side of the second hand and the figure on the other. */
    private fun weatherUnder(s: SkyNow?, cx: Float, base: Float, size: Float, words: Boolean, room: Float, color: Int = fg) {
        s ?: return
        if (words) {
            // Beside small words the picture stays the size it is.
            val tall = TEXT * CAP * 1.32f
            val n = weather(s, cx, base, size, color, true, room, draw = false, tall = tall)
            weather(s, cx - n / 2f, base, size, color, true, room, tall = tall)
        } else {
            val cap = size * CAP
            val pic = SkyIcon.width(s.code, cap * 1.4f)
            icons.draw(s.code, s.day, cx - 3f - pic, base - cap / 2f, cap * 1.4f)
            val n = b.text(degrees(s), cx + 6.3f, base, size, color, 600)
            saw(cx - 3f - pic, base, pic + 9.3f + n, cap)
        }
    }

    // ---------------------------------------------------------------- the weather clock

    private fun weatherClock() {
        if (!two) return weatherRow()
        // Measured on the phone, beside ColorOS's own.
        val m = if (wide) 15.6f else 8f
        val long = own(0xFFEAEAEA, 0xFF181818, fg)
        if (wide) ticks(mid, h / 2f, mid - m, h / 2f - m, 41f, 35.6f, 19.2f, 1.9f, longY = 31f, major = long)
        else ticks(mid, h / 2f, mid - m, h / 2f - m, 41f, if (small) 19.3f else 24f, if (small) 9.7f else 12f, 1.9f, longY = if (small) 19.3f else 22f, major = long)
        val t = if (wide) Tall.WIDE else Tall.SQUARE
        val off = if (wide) 157f else mid - w / 4f - 6f
        tall(d.hh, mid - off, h / 2f, t)
        tall(d.mm, mid + off - if (wide) 0f else 1.5f, h / 2f, t)
        val room = if (wide) 200f else if (small) 176f else w - 140f
        val plain = own(if (wide) 0xFFD3D3D3 else 0xFFBCBDC2, 0xFF323233, fg)
        words("${d.dateLong},", d.weekday, mid, if (wide) 82f else 63.4f, TEXT, plain, if (glass) secondHand() else acc, room)
        weatherUnder(d.sky, mid, if (wide) 219.4f else 242.7f, if (wide) 18.2f else TEXT, words = !small, room = if (wide) 200f else 190f, color = plain)
    }

    private fun weatherRow() {
        val x = 22f
        val n = tallTime(d.hh, d.mm, x, h / 2f, if (small) Tall.ROW else Tall.ROW * 1.25f, if (clearDay) behind else fg)
        val dial = w - EDGE - 2 * rowR
        ticks(w - EDGE - rowR, h / 2f, rowR, rowR, rowR, 10f * rowR / ROW_R, 0f, 2.1f, n = 12)
        val from = x + n
        val room = dial - from
        if (small) d.sky?.let { s ->
            val cx = from + room / 2f - 1f
            val tall = 21f * Tall.CARD
            icons.draw(s.code, s.day, cx - SkyIcon.width(s.code, tall) / 2f, h / 2f - 15f, tall)
            b.text(degrees(s), cx + 2f, h / 2f + 14f + 15f * 0.72f, TINY, fg2, 500, Paint.Align.CENTER, room = room - 8f)
            saw(from, h / 2f + 25f, room, 50f)
        } else {
            val cx = from + room / 2f
            val s = d.sky
            date(cx, if (s == null) h / 2f + 9f else h / 2f - 11f, TEXT, room - 24f)
            s?.let {
                val t = weather(it, 0f, 0f, 24f, fg2, true, room - 24f, draw = false)
                weather(it, cx - t / 2f, h / 2f + 11f + 24f * CAP, 24f, fg2, true, room - 24f)
            }
        }
    }

    /** The sky as it is, light at the horizon. On live blur it is only a tint, and the wallpaper shows. */
    private fun background() {
        val s = d.sky
        val day = s?.day ?: (d.hour in 7..18)
        val colors = b.tones?.sky(s?.code ?: 0, day) ?: SkyTones.of(s?.code ?: 0, day)
        val see = if (b.clear) 0.52f else 1f
        c.drawRect(0f, 0f, w, h, Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, h, IntArray(4) { b.fade(colors[it], see) }, floatArrayOf(0f, 0.32f, 0.84f, 1f), Shader.TileMode.CLAMP)
        })
    }

    // ---------------------------------------------------------------- the weather clock with two cities

    private val halfHx = (w - 2 * 24f - 32f) / 4f
    private fun halfAt(i: Int) = 24f + halfHx + i * (2 * halfHx + 32f)

    private fun pair() {
        if (two && wide) {
            cities.forEachIndexed { i, k ->
                val x = halfAt(i)
                ticks(x, h / 2f, halfHx, h / 2f - 24f, 20f, 17f, 9f, longY = 19f)
                tall(ClocksData.digits(k.hour, d.h24), x - 70f, h / 2f, Tall.HALF)
                tall(minutes(k), x + 69f, h / 2f, Tall.HALF)
                b.text(k.name, x, 71f, TEXT, fg, 600, Paint.Align.CENTER, room = 2 * halfHx - 84f)
                weatherUnder(k.sky, x, 233f, TEXT, false, 0f)
            }
            return
        }
        val m = if (two) 14.5f else 11f
        val gap = if (two) 11f else 7.2f
        val pw = if (two) w - 2 * m else (w - 2 * m - gap) / 2f
        val ph = if (two) (h - 2 * m - gap) / 2f else h - 2 * m
        cities.forEachIndexed { i, k ->
            plate(k, if (two) m else m + i * (pw + gap), if (two) m + i * (ph + gap) else m, pw, ph, max(b.corner - m, 18f))
        }
    }

    private fun minutes(k: DialCity) = "%02d".format(java.util.Locale.US, k.minute)

    private fun plate(k: DialCity, x: Float, y: Float, pw: Float, ph: Float, r: Float) {
        // Plain, as ColorOS has it: only the widget itself has a lit edge.
        b.box(x, y, pw, ph, r, b.tones?.quiet ?: when { b.clear -> 0x2EFFFFFF; b.light -> 0x14000000; else -> 0x26FFFFFF })
        val hh = ClocksData.digits(k.hour, d.h24)
        when {
            // Side by side where there is the width for it.
            pw >= 190f && (!two || pw > 300f) -> {
                val in_ = if (two) 26f else 17f
                val n = tallTime(hh, minutes(k), x + in_, y + ph / 2f, Tall.PLATE * if (two) 1.65f else if (pw > 240f) 1.17f else 0.84f, fg)
                val at = x + in_ + n + if (two) 34f else if (pw > 240f) 16f else 12f
                val room = x + pw - 12f - at
                val size = if (two) 26f else if (pw > 240f) 22f else LEAST
                val air = if (two) 11f else 8f
                val base = if (k.sky == null) y + ph / 2f + size * CAP / 2f else y + ph / 2f - air
                b.text(k.name, at, base, size, fg, 600, room = room)
                k.sky?.let { weather(it, at, y + ph / 2f + air + size * CAP, size, fg2, two, room) }
            }
            two -> {
                tallTime(hh, minutes(k), x + 18f, y + 44f, Tall.PLATE, fg)
                val base = y + ph - 22f
                val t = k.sky?.let { weather(it, 0f, 0f, WORDS, fg2, draw = false, weight = 500) } ?: 0f
                val n = b.text(k.name, x + 18f, base, WORDS, fg2, 500, room = pw - 36f - if (t > 0) t + 14f else 0f)
                k.sky?.let { weather(it, x + 18f + n + 14f, base, WORDS, fg2, weight = 500) }
            }
            else -> {
                tallTime(hh, minutes(k), x + 14.5f, y + 29f, Tall.SMALL, fg)
                val base = y + ph - 17f
                val pic = k.sky?.let { SkyIcon.width(it.code, 14f) } ?: 0f
                b.text(k.name, x + 14.5f, base, TINY, fg2, 500, room = pw - 26f - if (pic > 0) pic + 6f else 0f)
                k.sky?.let { icons.draw(it.code, it.day, x + pw - 11.5f - pic, base - 6.5f, 14f); saw(x + pw - 11.5f - pic, base, pic, 14f) }
            }
        }
    }

    // ---------------------------------------------------------------- the clock cards

    /** Twelve marks and the weather. */
    private fun marks() {
        if (!two) return dialRow(false)
        // On the square they are in a ring, not along the tile. Measured on the phone beside ColorOS's own.
        if (small) (min(mid, h / 2f) - 10f).let { ticks(mid, h / 2f, it, it, it, 33.4f, 0f, 2.3f, n = 12) }
        else rimTicks(12.3f, 40f, 0f, n = 12, longY = 34f, thick = 2.3f)
        weatherUnder(d.sky, mid, 205f, TEXT, words = !small, room = 220f, color = own(0xFFBBBBBE, 0xFF4C4C4C, fg))
    }

    /** Roman numbers and two marks a minute. */
    private fun roman() {
        if (!two) return dialRow(true)
        val m = 8.2f
        val long = if (small) 24.6f else 30f
        rimTicks(m, long, if (small) 11.4f else 14f, n = 120, longY = 24.6f, thick = 1.9f)
        // Measured on the phone, beside ColorOS's own.
        val cap = 20.2f
        // Each as wide for its height as ColorOS draws it, the letters touching. Placed by the ink.
        fun put(s: String, across: Float, base: Float, left: (Float) -> Float) {
            val p = b.paint(1000f, 700, fg, -0.03f).apply { typeface = PhoneFonts.roman }
            val ink = Rect().also { p.getTextBounds(s, 0, s.length, it) }
            p.textSize = 1000f * cap / ink.height()
            p.textScaleX = across * ink.height() / ink.width()
            c.drawText(s, left(across * cap) - ink.left * across * cap / ink.width(), base, p)
        }
        put("XII", 2.18f, m + 24.6f + 7f + cap) { mid - it / 2f }
        put("VI", 1.61f, h - m - 24.6f - 7f) { mid - it / 2f }
        put("III", 1.58f, h / 2f + cap / 2f) { w - m - long - 4.6f - it }
        put("IX", 1.68f, h / 2f + cap / 2f) { m + long + 4.6f }
    }

    /** One row high: a round dial, and beside it what the style is about. */
    private fun dialRow(roman: Boolean) {
        val x = EDGE + ROW_R
        ticks(x, h / 2f, ROW_R, ROW_R, ROW_R, 10f, if (roman) 5f else 0f, 2.1f, n = if (roman) 60 else 12)
        val at = EDGE * 2 + 2 * ROW_R + if (small) 7f else 16f
        val room = w - 16f - at
        if (roman) {
            val n = b.text("${d.hh}:${d.mm}", at, h / 2f - 5f + 4f, 41f, fg, 700, spacing = -0.02f, room = room)
            if (small) b.text("${d.weekday}, ${d.date}", at, h / 2f + 14f + 22f * CAP, 22f, fg2, 500, room = room)
            else {
                b.text("${d.weekday}, ${d.date}", at, h / 2f + 14f + 23f * CAP, 23f, fg2, 500, room = room)
                d.sky?.takeIf { room - n > 170f }?.let { s ->
                    val t = weather(s, 0f, 0f, 24f, fg, wide, room - n - 30f, draw = false)
                    weather(s, w - 26f - t, h / 2f + 24f * CAP / 2f, 24f, fg, wide, room - n - 30f)
                }
            }
        } else {
            val s = d.sky
            val base = if (s == null || !small) h / 2f + 26f * CAP / 2f else h / 2f - 10f
            val n = b.text(d.weekday, at, base, 26f, acc, 600)
            val m = b.text(d.date, at + n + 7f, base, 26f, fg, 600, room = room - n - 7f)
            s?.let {
                val left = w - 26f - (at + n + 7f + m + 18f)
                if (small) weather(it, at, h / 2f + 11f + 24f * CAP, 24f, fg2, true, room)
                else weather(it, w - 26f - weather(it, 0f, 0f, 24f, fg, true, left, draw = false), h / 2f + 24f * CAP / 2f, 24f, fg, true, left)
            }
        }
    }

    /** Big digits with marks round the edge, and no hands. */
    private fun digits() {
        val digit = own(0xFFFFFFFF, 0xFF313131, fg)
        if (two && small) {
            // Measured on the phone, beside ColorOS's own.
            ticks(mid, h / 2f, mid - 8f, h / 2f - 8f, 30f, 25.2f, 11f, 2f)
            val cap = 112f * CAP * Tall.CARD
            // The gap between the two is the one above and below them.
            val gap = 24.6f
            bold(d.hh, mid, h / 2f - gap / 2f, cap, 150f, digit)
            bold(d.mm, mid, h / 2f + gap / 2f + cap, cap, 150f, digit)
            return
        }
        if (two) rimTicks(8.2f, if (wide) 33f else 26f, if (wide) 18f else 12f, longY = if (wide) 30f else 24f)
        else rimTicks(7f, 10f, 5f, n = if (small) 48 else 60, thick = 1.9f)
        val cap = if (wide && two) 112f else if (two) 92f else 50f
        bold("${d.hh}:${d.mm}", mid, h / 2f + cap / 2f, cap, w - 2 * if (two) 58f else 34f, digit)
    }

    // ---------------------------------------------------------------- the alarm

    private fun alarm() {
        val a = d.alarm
        val time = a?.time ?: tr("No alarm")
        val left = a?.left ?: if (!two && small) tr("Set one in Clock") else tr("Set one in your clock app")
        val color = if (a == null) fg2 else fg
        fun time(x: Float, base: Float, size: Float, room: Float) {
            val half = a?.half.orEmpty()
            val tail = if (half.isEmpty()) 0f else 5f + b.width(half, max(LEAST, size * 0.5f), 500)
            val n = b.text(time, x - size * 0.04f, base, if (a == null) size * 0.62f else size, color, 600, room = room - tail, spacing = -0.02f)
            if (half.isNotEmpty()) b.text(half, x + n + 4f, base, max(LEAST, size * 0.5f), color, 500)
        }
        if (!two) {
            val r = 21f
            val x = 25f
            bell(w - 27f - r, h / 2f, r)
            val room = w - 27f - 2 * r - 14f - x
            time(x, h / 2f + 0f, 40f, room)
            val under = if (small || a == null) left else "${a.day}, ${left.replaceFirstChar { it.lowercase(Lang.locale) }}"
            b.text(under, x, h / 2f + 14f + 24f * CAP, 24f, fg2, 500, room = room)
            return
        }
        val p = 25f
        val r = 34f
        bell(p + r, p + r, r)
        a?.let { b.text(it.day, w - p, p + r + 24.5f * CAP / 2f, 24.5f, acc, 600, Paint.Align.RIGHT, room = w - 2 * p - 2 * r - 14f) }
        val base = h - p
        b.text(left, p, base, 24f, fg2, 500, room = w - 2 * p)
        val size = if (small) 74f else 92f
        time(p, base - 24f * CAP - 20f, size, w - 2 * p)
    }

    /** ColorOS's own alarm clock, [r] round the face. */
    private fun bell(cx: Float, cy: Float, r: Float) {
        val body = if (d.alarm == null) fg else acc
        val face = when { white -> 0xFF17345C.toInt(); else -> b.onAcc }
        val k = r / 29f
        if (d.alarm == null) c.saveLayerAlpha(cx - 1.4f * r, cy - 1.4f * r, cx + 1.4f * r, cy + 1.4f * r, 97) else c.save()
        c.translate(cx - 30f * k, cy - 33f * k)
        c.scale(k, k)
        pen.color = body
        for (flip in listOf(false, true)) {
            c.save()
            if (flip) c.scale(-1f, 1f, 30f, 0f)
            c.drawPath(Path().apply { moveTo(1.5f, 15f); cubicTo(0.6f, 6f, 9f, -0.6f, 18f, 4f); quadTo(8f, 8f, 3f, 16.5f); quadTo(1.2f, 17f, 1.5f, 15f); close() }, pen)
            c.drawLine(13f, 50f, 7f, 59f, b.stroke(body, 6f))
            c.restore()
        }
        c.drawCircle(30f, 33f, 29f, pen)
        c.drawPath(Path().apply { moveTo(30.5f, 20.5f); lineTo(30f, 34f); lineTo(24.5f, 40.5f) }, b.stroke(face, 4.2f))
        c.restore()
    }

    // ---------------------------------------------------------------- the cities

    private data class Face(val city: DialCity, val x: Float, val y: Float, val r: Float)

    /** Dark where it is night, one city or several. */
    private fun dark(k: DialCity) = !k.day

    /** The second hand is in the accent chosen on the phone, as ColorOS's own is. */
    private fun faceInk(k: DialCity): HandInk {
        val night = dark(k)
        // An accent that would sink into the dial gives way to ColorOS's blue.
        val seen = d.accent != 0 && ColorUtils.calculateContrast(d.accent, if (night) DARK_DIAL else Color.WHITE) >= 2.0
        val blue = b.tones?.let { toned(it.accent, if (night) 78f else 42f) } ?: if (seen) d.accent else (if (night) 0xFF247CFF else 0xFF0066FF).toInt()
        return HandInk(b.tones?.run { dial(night).second } ?: if (night) (if (cities.size > 1) 0xFFEDEDED else 0xFFFFFFFF).toInt() else 0xFF2F313D.toInt(), blue, ColorUtils.blendARGB(blue, Color.BLACK, 0.45f), if (night) 0x80000000.toInt() else 0x3D151C30)
    }

    private fun faces(): List<Face> {
        if (cities.isEmpty()) return emptyList()
        val n = cities.size
        if (!two) {
            val cell = w / n
            return cities.mapIndexed { i, k -> Face(k, i * cell + EDGE + ROW_R, h / 2f, ROW_R) }
        }
        if (n == 1) return listOf(Face(cities[0], if (small) mid else 24f + 117f, h / 2f, min(117f, mid - 20f)))
        // As much air between the dials as at the edges.
        val r = min(56.6f, (w - (n + 1) * 14f) / (2 * n))
        val gap = (w - 2 * r * n) / (n + 1)
        return cities.mapIndexed { i, k -> Face(k, gap + r + i * (2 * r + gap), 32.4f + r, r) }
    }

    private fun city() {
        val all = faces()
        for (f in all) face(f)
        val n = all.size
        if (!two) {
            val cell = w / n
            all.forEach { (k, x, _, r) ->
                val at = x + r + 13f
                val room = x - r - EDGE + cell - 12f - at
                b.text(k.name, at, h / 2f - 8f, 26f, fg, 600, room = room)
                // The hours alone where there is no room for the day too.
                val all = "${k.date}, ${k.off}"
                b.text(if (b.width(all, LEAST, 500) > room) k.off else all, at, h / 2f + 13f + 21.5f * CAP, 21.5f, fg2, room = room)
            }
            return
        }
        if (n == 1) {
            // Wider than it is high with a single city: its words go beside it.
            if (!small) all[0].let { (k, x, y, r) ->
                val at = x + r + 26f
                b.text(k.name, at, y - 8f, 31f, fg, 600, room = w - 20f - at)
                b.text("${k.date}, ${k.off}", at, y + 14f + 23f * CAP, 23f, fg2, room = w - 20f - at)
            }
            return
        }
        for ((k, x) in all) {
            val room = w / n - 10f
            b.text(k.name, x, 185.7f, 23.7f, own(0xFFEAEAEA, 0xFF181818, fg), 500, Paint.Align.CENTER, room = room)
            b.text(k.date, x, 220.3f, 21f, own(0x99FFFFFF, 0x8A000000, fg2), align = Paint.Align.CENTER, room = room)
            b.text(k.off, x, 250f, 21f, own(0x99FFFFFF, 0x8A000000, fg2), align = Paint.Align.CENTER, room = room)
        }
    }

    private fun face(f: Face) {
        val (k, x, y, r) = f
        val night = dark(k)
        // Solid and plain on every tile, live blur too: only the widget itself has a lit edge.
        b.dot(x, y, r, b.tones?.run { dial(night).first } ?: if (night) DARK_DIAL else Color.WHITE)
        val big = r > 80f
        // A dark line round a dark dial, but on a white tile only the faintest light one.
        if (night && b.light) c.drawCircle(x, y, r + 0.3f, b.stroke(0x1A000000, 0.7f))
        else if (night) (if (big) 1.1f else 0.8f).let { c.drawCircle(x, y, r - it / 2f, b.stroke(if (big) 0xC4000000.toInt() else 0x73000000, it)) }
        // White on a white tile: a line keeps the dial in sight.
        if (b.light && !night) c.drawCircle(x, y, r - 0.5f, b.stroke(0x1F000000, 1f))
        val ink = b.tones?.run { dial(night).second } ?: if (night) Color.WHITE else 0xFF1A1A1A.toInt()
        // Measured on the phone, beside ColorOS's own.
        if (big) (r - 5.4f).let {
            ticks(x, y, it, it, it, 12.8f, 8f, 1.9f, major = if (night && b.tones == null) 0xFF9E9E9E.toInt() else b.fade(ink, 0.62f), minor = if (night && b.tones == null) 0xFF515357.toInt() else b.fade(ink, 0.16f))
        }
        else if (r < 50f) {
            ticks(x, y, r - 5f, r - 5f, r - 5f, 7f, 0f, 2.1f, n = 12, major = ink)
            return
        }
        val size = if (big) LEAST else 14f * r / 60f
        val num = b.paint(size, 600, ink).apply { textAlign = Paint.Align.CENTER; clearShadowLayer() }
        val round = r * if (big) 0.733f else 0.79f
        for (i in 1..12) {
            val a = i * Math.PI / 6
            c.drawText("$i", x + round * sin(a).toFloat(), y - round * cos(a).toFloat() + size * CAP / 2f, num)
        }
        if (big) {
            // Between the 10 and the 2: a long name is set narrower first, and shortened only then.
            val p = b.paint(LEAST, 500, if (b.tones != null) b.fade(ink, 0.8f) else if (night) 0xFFEAEAEA.toInt() else 0xFF6F7072.toInt()).apply { textAlign = Paint.Align.CENTER; clearShadowLayer() }
            var says = k.name
            val room = r * 0.94f
            while (says.length > 3 && p.measureText(says) * 0.84f > room) says = says.dropLast(if (says.endsWith("…")) 2 else 1).trimEnd() + "…"
            p.textScaleX = min(1f, room / p.measureText(says))
            c.drawText(says, x, y - 0.314f * r, p)
        }
    }

    companion object {
        /** The size of every date, city and weather in the cards, and of the smaller words in them: 13, 12 and 10 of their units. */
        private const val TEXT = 26f * Tall.CARD
        private const val WORDS = 24f * Tall.CARD
        private const val TINY = 20f * Tall.CARD
        private const val DARK_DIAL = 0xFF393A3C.toInt()

        val KINDS = setOf(
            GraphicKind.CITY_CLOCK, GraphicKind.CLOCK_MARKS, GraphicKind.CLOCK_ROMAN, GraphicKind.CLOCK_DIGITS,
            GraphicKind.CLOCK_ALARM, GraphicKind.WEATHER_CLOCK, GraphicKind.WEATHER_CLOCK_TWO, GraphicKind.WEATHER_CLOCK_SKY,
        )

        /** One row high: the dial's distance from the edge, and its radius. */
        private const val EDGE = 13f
        private const val ROW_R = 42f

        // Measured off ColorOS's own pictures and brought to a tile 288 high.
        private val WEATHER = HandSpec(85.5f, 112.7f, 10.8f, 9.8f, 11.2f, 8f, 4.4f, 31.5f, 128.4f, 3.4f, 5.8f, hourFrom = 1.97f, minuteFrom = 1.94f, slope = 0.48f, neck = 0.21f, tip = 0.76f, tail = 0f)
        private val CARD = HandSpec(69f, 89.6f, 8.7f, 8.5f, 9.7f, 7.2f, 4f, 31.4f, 132f, 2.3f, 5f)
        private val ROW = HandSpec(25.8f, 29.5f, 3.9f, 3.9f, 4.8f, 3.4f, 1.8f, 15.4f, 41f, 1.5f, 3.1f, hourFrom = 1.82f, minuteFrom = 1.8f, slope = 0.3f, neck = 0.25f)
        private val CITY = HandSpec(77.8f, 99.8f, 9.9f, 7.8f, 11.3f, 7.1f, 3.7f, 31.5f, 113.6f, 2.45f, 4.9f, hourFrom = 2.03f, minuteFrom = 2.05f, slope = 0.52f, neck = 0.2f, tail = 0.65f)
        private val SMALL_FACE = HandSpec(37.3f, 47.9f, 4.9f, 4.4f, 5.1f, 3.1f, 1.8f, 14.9f, 57.3f, 1.25f, 2.5f, hourFrom = 2.2f, minuteFrom = 2.19f, slope = 0.58f, neck = 0.21f, tail = 0.62f)
    }
}

/** The colours of the sky by its weather, top to bottom, all dark enough for white to be read on. */
internal object SkyTones {
    fun of(code: Int, day: Boolean): IntArray = when (code) {
        in 0..1 -> if (day) CLEAR else NIGHT
        2, 3 -> if (day) CLOUDS else CLOUDS_NIGHT
        45, 48 -> if (day) FOG else CLOUDS_NIGHT
        in 71..77, 85, 86 -> if (day) SNOW else SNOW_NIGHT
        in 95..99 -> STORM
        else -> if (day) RAIN else RAIN_NIGHT
    }

    private fun tones(vararg c: Long) = IntArray(c.size) { c[it].toInt() }
    private val CLEAR = tones(0xFF0062DA, 0xFF0A78E0, 0xFF3C97D3, 0xFFE8D0B0)
    private val NIGHT = tones(0xFF0B1030, 0xFF182154, 0xFF343A78, 0xFF6B5C92)
    private val CLOUDS = tones(0xFF2F6BB0, 0xFF4A82BE, 0xFF6F9ABF, 0xFFD5CFC4)
    private val CLOUDS_NIGHT = tones(0xFF151B2C, 0xFF242D43, 0xFF3A445E, 0xFF5D647B)
    private val RAIN = tones(0xFF2C4661, 0xFF3E5D7A, 0xFF587892, 0xFF93A5B0)
    private val RAIN_NIGHT = tones(0xFF0F1520, 0xFF1A2534, 0xFF2B3A4E, 0xFF485869)
    private val SNOW = tones(0xFF4A74A3, 0xFF5F8AB5, 0xFF7D9FBE, 0xFFD3DEE8)
    private val SNOW_NIGHT = tones(0xFF1B2540, 0xFF2D3A5A, 0xFF4A5979, 0xFF8390A9)
    private val FOG = tones(0xFF56656F, 0xFF6A7983, 0xFF82909A, 0xFFB5BBBE)
    private val STORM = tones(0xFF1E2640, 0xFF313A5B, 0xFF4A5375, 0xFF7B7793)
}
