package com.widgetlab.app.engine.render

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.ceil
import kotlin.math.min

/**
 * How the tall digits stand at one of the Weather clock's sizes, in the numbers of its own card: which
 * set of them it is, the box each is drawn in, how high and wide a zero is in it, and how far apart
 * two digits stand, with the room the colon has. A card's 156 fill a tile, which here are 288, but
 * the pictures these were measured off are at two for one: [CARD] is the difference.
 */
internal data class Tall(
    val set: String, val boxW: Float, val boxH: Float, val high: Float, val wide: Float,
    val step: Float, val colon: Float = 0f, val k: Float = 1f,
) {
    operator fun times(k: Float) = copy(high = high * k, wide = wide * k, step = step * k, colon = colon * k, k = this.k * k)

    companion object {
        /** What a size in one of the Clock app's cards comes to on the phone, against the pictures of them. */
        const val CARD = 0.906f
        val SQUARE = Tall("card4/icon-number", 24f, 47f, 90.8f, 35f, 48f) * CARD
        val WIDE = Tall("card5/icon-number", 30f, 59f, 109.2f, 51.7f, 76f) * CARD
        val HALF = Tall("card5/icon-number-duoble", 23f, 45f, 85.1f, 32.9f, 46f) * CARD
        val PLATE = Tall("card4/icon-number-duoble", 15f, 23f, 41.4f, 21.6f, 27.6f, 18f) * CARD
        val ROW = Tall("card6/icon-number", 12f, 28f, 45.4f, 17.5f, 23.6f, 11.6f) * CARD
        val SMALL = Tall("card6/icon-number-duoble", 9f, 15f, 26.2f, 14f, 18f, 13.2f) * CARD
    }
}

/** The tall narrow digits of ColorOS's Weather clock, as our own shapes, for a phone whose Clock app has none. */
internal object ClockDigits {
    /** How wide a digit is for its height, how far apart two stand, and how thick the line is. */
    const val WIDE = 0.385f
    const val GAP = 0.13f
    const val LINE = 0.118f
    private const val K = 0.6f

    /** One digit with its middle at [cx], as wide as a zero of [w]. */
    fun one(c: Canvas, ch: Char, cx: Float, y: Float, w: Float, h: Float, color: Int) {
        c.save()
        c.scale(w / (h * WIDE), 1f, cx, 0f)
        pair(c, ch.toString(), cx - h * WIDE / 2, y, h, color)
        c.restore()
    }

    fun pairWidth(h: Float) = h * (2 * WIDE + GAP)

    /**
     * Two digits, [h] tall, with their left edge at [x] and their tops at [y]. A see-through colour
     * is laid over them as one, so that there is no darker spot where a digit's lines meet.
     */
    fun pair(c: Canvas, s: String, x: Float, y: Float, h: Float, color: Int) {
        val see = Color.alpha(color) < 255
        if (see) c.saveLayerAlpha(x - h * 0.1f, y - h * 0.1f, x + pairWidth(h) + h * 0.1f, y + h * 1.1f, Color.alpha(color))
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color or (0xFF shl 24)
            strokeWidth = h * LINE
            strokeJoin = Paint.Join.MITER
            strokeMiter = 6f
        }
        s.forEachIndexed { i, ch ->
            val at = x + i * h * (WIDE + GAP)
            pen.style = if (ch == '1' || ch == '4') Paint.Style.FILL else Paint.Style.STROKE
            c.save()
            // A nine is a six on its head.
            if (ch == '9') c.rotate(180f, at + h * WIDE / 2, y + h / 2)
            c.drawPath(digit(ch, at, y, h), pen)
            c.restore()
        }
        if (see) c.restore()
    }

    /** The line a digit is drawn with, or for a 1 and a 4 its outline. */
    private fun digit(ch: Char, x: Float, y: Float, h: Float): Path {
        val w = h * WIDE
        val t = h * LINE
        // The line runs down the middle of its own width.
        val l = x + t / 2
        val r = x + w - t / 2
        val top = y + t / 2
        val bot = y + h - t / 2
        val cx = x + w / 2
        val rx = (r - l) / 2
        val ry = rx * 1.04f
        val mid = y + h * 0.40f
        val p = Path()
        fun up(yy: Float) { p.cubicTo(l, yy - ry * K, cx - rx * K, yy - ry, cx, yy - ry) }
        fun over(yy: Float) { p.cubicTo(cx + rx * K, yy, r, yy + ry * (1 - K), r, yy + ry) }
        fun under() { p.cubicTo(r, bot - ry * (1 - K), cx + rx * K, bot, cx, bot); p.cubicTo(cx - rx * K, bot, l, bot - ry * (1 - K), l, bot - ry) }
        when (ch) {
            '0' -> { p.moveTo(l, top + ry); up(top + ry); over(top); p.lineTo(r, bot - ry); under(); p.close() }
            '2' -> {
                p.moveTo(l, top + ry * 1.25f); p.lineTo(l, top + ry); up(top + ry); over(top)
                p.lineTo(r, top + ry * 1.15f)
                p.cubicTo(r, y + h * 0.44f, x + w * 0.30f, y + h * 0.66f, l + t * 0.12f, bot)
                p.lineTo(x + w, bot)
            }
            '3' -> {
                p.moveTo(x + w * 0.04f, top); p.lineTo(r - t * 0.1f, top); p.lineTo(cx - w * 0.06f, mid)
                p.cubicTo(cx + rx * K, mid, r, mid + ry * (1 - K), r, mid + ry); p.lineTo(r, bot - ry); under(); p.lineTo(l, bot - ry * 1.2f)
            }
            '5' -> {
                p.moveTo(x + w * 0.93f, top); p.lineTo(l + w * 0.09f, top); p.lineTo(l + w * 0.03f, mid + h * 0.055f)
                p.cubicTo(l + w * 0.14f, mid + h * 0.012f, cx - rx * 0.4f, mid, cx, mid); over(mid)
                p.lineTo(r, bot - ry); under(); p.lineTo(l, bot - ry * 1.2f)
            }
            '6', '9' -> {
                p.moveTo(r, top + ry * 1.2f); p.lineTo(r, top + ry); p.cubicTo(r, top + ry * (1 - K), cx + rx * K, top, cx, top)
                p.cubicTo(cx - rx * K, top, l, top + ry * (1 - K), l, top + ry); p.lineTo(l, bot - ry)
                p.cubicTo(l, bot - ry * (1 - K), cx - rx * K, bot, cx, bot); p.cubicTo(cx + rx * K, bot, r, bot - ry * (1 - K), r, bot - ry)
                p.lineTo(r, mid + ry); p.cubicTo(r, mid + ry * (1 - K), cx + rx * K, mid, cx, mid); p.cubicTo(cx - rx * K, mid, l, mid + ry * (1 - K), l, mid + ry)
            }
            '7' -> { p.moveTo(x + w * 0.02f, top); p.lineTo(r, top); p.cubicTo(r - w * 0.16f, y + h * 0.36f, x + w * 0.40f, y + h * 0.62f, x + w * 0.36f, y + h) }
            '8' -> {
                val m = y + h * 0.465f
                val q = min(ry, (m - top) / 2)
                val a = rx * 0.92f
                p.moveTo(cx, top); p.cubicTo(cx + a * K, top, cx + a, top + q * (1 - K), cx + a, top + q); p.lineTo(cx + a, m - q)
                p.cubicTo(cx + a, m - q * (1 - K), cx + a * K, m, cx, m); p.cubicTo(cx - a * K, m, cx - a, m - q * (1 - K), cx - a, m - q)
                p.lineTo(cx - a, top + q); p.cubicTo(cx - a, top + q * (1 - K), cx - a * K, top, cx, top); p.close()
                p.moveTo(cx, m); over(m); p.lineTo(r, bot - ry); under(); p.lineTo(l, m + ry); p.cubicTo(l, m + ry * (1 - K), cx - rx * K, m, cx, m); p.close()
            }
            // Filled as they are: their ends are cut on the slant.
            '1' -> return Path().apply {
                val n = w * 0.74f
                val a = x + (w - n) / 2 - w * 0.02f
                val b = a + n
                moveTo(b, y); lineTo(b, y + h); lineTo(b - t, y + h); lineTo(b - t, y + 0.47f * n)
                quadTo(a + 0.42f * n, y + 0.65f * n, a + 0.165f * n, y + 0.75f * n); lineTo(a, y + 0.41f * n)
                quadTo(a + 0.36f * n, y + 0.26f * n, a + 0.6f * n, y); close()
            }
            '4' -> return Path().apply {
                val n = w * 1.12f
                val a = x - w * 0.06f
                val yb = y + 0.663f * h
                moveTo(a + 0.35f * n, y); lineTo(a + 0.62f * n, y); quadTo(a + 0.47f * n, y + 0.36f * h, a + 0.245f * n, yb)
                lineTo(a + n, yb); lineTo(a + n, yb + t * 0.88f); lineTo(a, yb + t * 0.88f); lineTo(a, yb); quadTo(a + 0.24f * n, y + 0.33f * h, a + 0.35f * n, y); close()
                op(Path().apply { addRect(a + 0.575f * n, y + 0.336f * h, a + 0.575f * n + t, y + h, Path.Direction.CW) }, Path.Op.UNION)
            }
            else -> Unit
        }
        return p
    }
}

/** The weather as ColorOS pictures it: a round cloud with the sun behind it, and what falls from it. */
/** In [cloud], with the sun and the moon in [light], or in their own yellow. */
internal class SkyIcon(private val c: Canvas, private val cloud: Int, light: Int? = null) {
    /** The sun and the moon: alone in the sky, and the deeper one behind a cloud. */
    private val clear = light ?: 0xFFFFC82C.toInt()
    private val sun = light ?: 0xFFFFB000.toInt()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Its cloud [tall] units high with the middle at [cy], from [x] on; rain hangs a little under it. */
    fun draw(code: Int, day: Boolean, x: Float, cy: Float, tall: Float) {
        val falls = code >= 45
        val alone = code <= 1
        val k = scale(code, tall)
        c.save()
        c.translate(x, if (alone) cy - 30.5f * k else cy - tall * 0.595f)
        c.scale(k, k)
        when {
            alone && day -> {
                fill.color = clear
                c.drawCircle(30.5f, 30.5f, 16.5f, fill)
                val ray = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = clear; style = Paint.Style.STROKE; strokeWidth = 5f; strokeCap = Paint.Cap.ROUND }
                for (i in 0 until 8) { c.save(); c.rotate(i * 45f, 30.5f, 30.5f); c.drawLine(30.5f, 3f, 30.5f, 6.5f, ray); c.restore() }
            }
            alone -> {
                fill.color = clear
                c.drawPath(crescent(28.6f, 34.1f, 26.6f, 42.6f, 19.6f, 19.5f), fill)
                star(41.3f, 8.8f, 8.4f)
                star(54.7f, 22.2f, 4.4f)
            }
            else -> {
                if (code == 2) {
                    if (day) {
                        val disc = Path().apply { addCircle(65f, 20f, 20f, Path.Direction.CW) }
                        disc.op(GAP, Path.Op.DIFFERENCE)
                        fill.color = sun
                        c.drawPath(disc, fill)
                    } else {
                        val m = crescent(70.9f, 13f, 20.5f, 87.7f, -2f, 19.2f)
                        m.op(GAP, Path.Op.DIFFERENCE)
                        fill.color = sun
                        c.drawPath(m, fill)
                    }
                }
                fill.color = cloud
                c.save()
                if (falls) c.translate(0f, -7f)
                c.drawPath(CLOUD, fill)
                c.restore()
                if (falls) under(code)
            }
        }
        c.restore()
    }

    /** A disc round [x],[y] with another taken out of it. */
    private fun crescent(x: Float, y: Float, r: Float, bx: Float, by: Float, br: Float) = Path().apply {
        addCircle(x, y, r, Path.Direction.CW)
        op(Path().apply { addCircle(bx, by, br, Path.Direction.CW) }, Path.Op.DIFFERENCE)
    }

    private fun star(x: Float, y: Float, r: Float) {
        val q = r * 0.2f
        c.drawPath(Path().apply {
            moveTo(x, y - r); quadTo(x + q, y - q, x + r, y); quadTo(x + q, y + q, x, y + r)
            quadTo(x - q, y + q, x - r, y); quadTo(x - q, y - q, x, y - r); close()
        }, fill)
    }

    private fun under(code: Int) {
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cloud; style = Paint.Style.STROKE; strokeWidth = 5.5f; strokeCap = Paint.Cap.ROUND }
        when (code) {
            in 45..48 -> { c.drawLine(12f, 63f, 73f, 63f, line); c.drawLine(24f, 74f, 61f, 74f, line) }
            in 71..77, 85, 86 -> for ((x, y) in listOf(26f to 64f, 43f to 73f, 60f to 64f)) { fill.color = cloud; c.drawCircle(x, y, 4.6f, fill) }
            in 95..99 -> {
                fill.color = sun
                c.drawPath(Path().apply { moveTo(46f, 56f); lineTo(31f, 69f); lineTo(41f, 69f); lineTo(36f, 79f); lineTo(53f, 65f); lineTo(43f, 65f); lineTo(49f, 56f); close() }, fill)
            }
            else -> { c.drawLine(28f, 62f, 24.5f, 70f, line); c.drawLine(44f, 62f, 38.5f, 74f, line); c.drawLine(58f, 62f, 54.5f, 70f, line) }
        }
    }

    companion object {
        private fun scale(code: Int, tall: Float) = tall / 61f * if (code >= 45) 0.94f else if (code <= 1) 1.38f else 1f

        fun width(code: Int, tall: Float) = (if (code <= 1) 61f else 85f) * scale(code, tall)

        private fun cloud(more: Float) = Path().apply {
            for ((x, y, r) in listOf(Triple(44f, 31f, 24f), Triple(18.5f, 43f, 18f), Triple(64f, 44f, 17f))) addCircle(x, y, r + more, Path.Direction.CW)
            addRect(18.5f, 34f, 64f, 61f + more, Path.Direction.CW)
        }.also { it.op(Path(), Path.Op.UNION) }

        private val CLOUD = cloud(0f)
        /** The bit of air between the cloud and what is behind it. */
        private val GAP = cloud(4.5f)
    }
}

/**
 * The hands of one dial, in the units of the board it is on. The same shapes are drawn into a
 * preview and made into a picture each for the Home screen, where Android's own clock view turns them.
 */
internal data class HandSpec(
    val hourLong: Float, val minuteLong: Float, val hourWide: Float, val minuteWide: Float,
    val hub: Float, val cap: Float, val core: Float,
    /** The second hand: how far it reaches back past the middle, and how far out. */
    val back: Float, val out: Float, val thin: Float, val fat: Float,
    // The thin part between the hub and the thick one, in hubs from the middle: where the thick part
    // of either hand ends, over how much it narrows, and half the width it narrows to.
    val hourFrom: Float = 1.87f, val minuteFrom: Float = 1.74f, val slope: Float = 0.34f, val neck: Float = 0.23f,
    /** How wide the hands still are at the tip. */
    val tip: Float = 1f,
    /** How far back the second hand's tail gets thick; 0 for right from the hub. */
    val tail: Float = 0.6f,
) {
    /** The same hands [k] times as large. */
    operator fun times(k: Float) = copy(
        hourLong = hourLong * k, minuteLong = minuteLong * k, hourWide = hourWide * k, minuteWide = minuteWide * k,
        hub = hub * k, cap = cap * k, core = core * k, back = back * k, out = out * k, thin = thin * k, fat = fat * k,
    )
}

/** What a dial's hands are coloured in. */
internal data class HandInk(
    val hand: Int, val second: Int, val core: Int, val shadow: Int,
    /** The hour and minute hands see-through with a brighter edge, so that the digits show behind them. */
    val glass: Boolean = false,
)

/** A dial of a drawing: where its middle is, whose hands it has, and the time in [zone], or here where that is null. */
internal data class Dial(val cx: Float, val cy: Float, val spec: HandSpec, val ink: HandInk, val hour: Int, val minute: Int, val zone: String? = null)

internal object ClockHands {
    enum class Hand { HOUR, MINUTE, SECOND }

    /** The right half of an outline, and the same again on the left. */
    private fun both(half: Path.() -> Unit) = Path().apply {
        half()
        close()
        op(Path(this).apply { transform(Matrix().apply { setScale(-1f, 1f) }) }, Path.Op.UNION)
    }

    /** From a strip [half] as wide, coming down on a disc of [r], into its edge without a corner. */
    private fun Path.into(r: Float, half: Float) {
        lineTo(half, -1.18f * r)
        quadTo(half, -0.98f * r, 0.45f * r, -0.893f * r)
        lineTo(0f, -0.6f * r)
    }

    /** [hand] pointing at twelve, its axis at 0,0. */
    fun draw(c: Canvas, s: HandSpec, ink: HandInk, hand: Hand) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun shaded(shape: Path, color: Int) {
            // Straight under it, not to one side: the shadow turns with the hand.
            if (ink.shadow != 0) {
                c.save()
                if (ink.glass) c.clipOutPath(shape)
                c.drawPath(shape, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = ink.shadow
                    maskFilter = BlurMaskFilter(s.hub * 0.42f, BlurMaskFilter.Blur.NORMAL)
                })
                c.restore()
            }
            p.color = color
            if (ink.glass) p.alpha = 168
            c.drawPath(shape, p)
            if (ink.glass) {
                // The edge as bright as ColorOS has it, over what is already there.
                c.save()
                c.clipPath(shape)
                c.drawPath(shape, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = color
                    alpha = 150
                    style = Paint.Style.STROKE
                    strokeWidth = s.hub * 0.16f
                })
                c.restore()
            }
        }
        when (hand) {
            Hand.HOUR, Hand.MINUTE -> {
                val long = if (hand == Hand.HOUR) s.hourLong else s.minuteLong
                val wide = if (hand == Hand.HOUR) s.hourWide else s.minuteWide
                val end = wide / 2
                val top = end * s.tip
                val from = -s.hub * if (hand == Hand.HOUR) s.hourFrom else s.minuteFrom
                val slope = s.hub * s.slope
                val neck = s.hub * s.neck
                val shape = both {
                    moveTo(0f, -long)
                    arcTo(-top, -long, top, -long + 2 * top, -90f, 90f, false)
                    lineTo(end, from)
                    cubicTo(end, from + slope * 0.55f, neck, from + slope * 0.45f, neck, from + slope)
                    into(s.hub, neck)
                }
                // The hub is the later of the two hands', and lies over both.
                if (hand == Hand.MINUTE) shape.op(Path().apply { addCircle(0f, 0f, s.hub, Path.Direction.CW) }, Path.Op.UNION)
                shaded(shape, ink.hand)
                if (ink.glass && hand == Hand.MINUTE) {
                    p.color = ink.hand
                    p.alpha = 170
                    c.drawCircle(0f, 0f, s.hub, p)
                }
            }
            Hand.SECOND -> {
                // The long thin end is the one that points.
                val end = s.thin / 2
                val top = end * if (s.tip < 1f) 0.5f else 1f
                val shape = both {
                    moveTo(0f, -s.out)
                    arcTo(-top, -s.out, top, -s.out + 2 * top, -90f, 90f, false)
                    into(s.cap, end)
                }
                val back = s.fat / 2
                // Drawn upwards as well, and turned round.
                val tail = both {
                    moveTo(0f, -s.back)
                    arcTo(-back, -s.back, back, -s.back + 2 * back, -90f, 90f, false)
                    if (s.tail > 0f) {
                        lineTo(back, -s.back * s.tail)
                        cubicTo(back, -s.back * (s.tail - 0.04f), end, -s.back * (s.tail - 0.06f), end, -s.back * (s.tail - 0.1f))
                    }
                    into(s.cap, if (s.tail > 0f) end else back)
                }.apply { transform(Matrix().apply { setRotate(180f) }) }
                shape.op(tail, Path.Op.UNION)
                shape.op(Path().apply { addCircle(0f, 0f, s.cap, Path.Direction.CW) }, Path.Op.UNION)
                p.color = ink.second
                c.drawPath(shape, p)
                p.color = ink.core
                c.drawCircle(0f, 0f, s.core, p)
            }
        }
    }

    /** All three on [c], as they stand at [hour]:[minute]:[second]. */
    fun draw(c: Canvas, d: Dial, second: Int) {
        val m = d.minute + second / 60f
        for ((hand, turn) in listOf(Hand.HOUR to (d.hour % 12 + m / 60f) * 30f, Hand.MINUTE to m * 6f, Hand.SECOND to second * 6f)) {
            c.save()
            c.translate(d.cx, d.cy)
            c.rotate(turn)
            draw(c, d.spec, d.ink, hand)
            c.restore()
        }
    }

    /** One hand as a picture for Android's clock view, which turns it round its middle. [u] is px per unit. */
    fun picture(s: HandSpec, ink: HandInk, hand: Hand, u: Float, density: Int): Bitmap {
        val room = s.hub * 1.3f
        val long = room + when (hand) { Hand.HOUR -> s.hourLong; Hand.MINUTE -> s.minuteLong; Hand.SECOND -> maxOf(s.out, s.back) }
        val w = ceil((s.hub + room) * u).toInt()
        val h = ceil(long * u).toInt()
        return Bitmap.createBitmap(2 * w, 2 * h, Bitmap.Config.ARGB_8888).also { b ->
            b.density = density
            val c = Canvas(b)
            c.setMatrix(Matrix().apply { setScale(u, u); postTranslate(w.toFloat(), h.toFloat()) })
            draw(c, s, ink, hand)
        }
    }
}
