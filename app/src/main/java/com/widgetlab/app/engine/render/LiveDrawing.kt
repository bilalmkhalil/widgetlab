package com.widgetlab.app.engine.render

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/**
 * Writes a drawing that a launcher plays by itself (Android's RemoteCompose, handed over as
 * `RemoteViews.DrawInstructions`): it has values of its own, does sums with them, knows the time
 * and feels a finger, all without asking the app that made it. Android has no public way to write
 * one, so this is the little of the format the Music widget's bar needs, as Android 17 reads it.
 */
internal class LiveDrawing(private val width: Int, private val height: Int) {
    private val bytes = ByteArrayOutputStream()
    private val out = DataOutputStream(bytes)
    private var ids = 100

    /** A number that is worked out where the drawing plays: what a sum is made of, in the order a stack takes it. */
    class Sum internal constructor(internal val bits: IntArray) {
        private fun with(o: Sum, op: Int) = Sum(bits + o.bits + (NAN or OPS + op))
        operator fun plus(o: Sum) = with(o, 1)
        operator fun minus(o: Sum) = with(o, 2)
        operator fun times(o: Sum) = with(o, 3)
        operator fun div(o: Sum) = with(o, 4)
        operator fun rem(o: Sum) = with(o, 5)
        operator fun plus(v: Float) = this + n(v)
        operator fun minus(v: Float) = this - n(v)
        operator fun times(v: Float) = this * n(v)
        operator fun div(v: Float) = this / n(v)
        operator fun rem(v: Float) = this % n(v)
        fun min(o: Sum) = with(o, 6)
        fun max(o: Sum) = with(o, 7)
        fun within(from: Float, to: Float) = max(n(from)).min(n(to))
        fun abs() = Sum(bits + (NAN or OPS + 10))
        fun floor() = Sum(bits + (NAN or OPS + 14))
        /** 1 above nothing, 0 at nothing, -1 below it. */
        fun sign() = Sum(bits + (NAN or OPS + 11))
        internal val one get() = bits.single()
        internal val id get() = one and 0x3FFFFF
    }

    init {
        op(0)
        ints(0x048C0001, 1, 0, 3)
        // Its size, and that it is one for a widget.
        for ((key, v) in listOf(5 to width, 6 to height, 14 to 256)) {
            out.writeShort(key)
            out.writeShort(4)
            out.writeInt(v)
        }
    }

    private fun op(code: Int) = out.writeByte(code)
    private fun ints(vararg v: Int) = v.forEach(out::writeInt)
    private fun nums(vararg v: Sum) = v.forEach { out.writeInt(it.one) }
    private fun ref(id: Int) = Sum(intArrayOf(NAN or id))

    /** A value that starts as [v] and that a touch can change (see [set]). */
    fun value(v: Float): Sum = ref(ids++).also { op(80); ints(it.id); nums(n(v)) }

    /** Gives a sum a name. */
    fun let(s: Sum): Sum {
        check(s.bits.size <= 32) { "a sum too long: ${s.bits.size}" }
        return ref(ids++).also { op(81); ints(it.id, s.bits.size, *s.bits) }
    }

    /** Follows [s] over [seconds], slower and slower or as [ease] has it, and begins at [from]. While it does, the drawing is drawn anew for every frame. */
    fun slowly(s: Sum, seconds: Float, from: Float, ease: Int = SLOWING): Sum = ref(ids++).also {
        op(81)
        ints(it.id, s.bits.size or (3 shl 16), *s.bits)
        nums(n(seconds))
        ints(ease or (HAS_START shl 8))
        nums(n(from))
    }

    /**
     * Follows [s] from [from] as COUI-Kit's spring does, the one that comes to rest without swinging
     * in half a second. The player has springs of its own, but after a rest they fly off.
     */
    // Fitted to 1 - (1 + wt)e^-wt with w = 2 pi / 0.5 s, within 2 %.
    fun springy(s: Sum, from: Float): Sum = curved(s, 0.55f, from, 0.25f, 0.25f, 0.2f, 1f)

    /** The same with a bounce of 0.3: it swings over by a twentieth once. Fitted within 2.5 %. */
    fun bouncy(s: Sum, from: Float): Sum = curved(s, 0.55f, from, 0.3f, 0.4f, 0.2f, 1.3f)

    /** Lets go as a button of ColorOS's control center does: a quarter too far at two thirds of the way, and back. Fitted within 4 %. */
    fun swinging(s: Sum, seconds: Float, from: Float): Sum = curved(s, seconds, from, 0.4f, 0.73f, 0.26f, 1.69f)

    /** Follows [s] at an even pace, so it is there [seconds] later: a clock that runs only while something is awaited. */
    fun evenly(s: Sum, seconds: Float, from: Float): Sum = curved(s, seconds, from, 1 / 3f, 1 / 3f, 2 / 3f, 2 / 3f)

    private fun curved(s: Sum, seconds: Float, from: Float, vararg curve: Float): Sum = ref(ids++).also {
        op(81)
        ints(it.id, s.bits.size or (7 shl 16), *s.bits)
        nums(n(seconds))
        ints(CURVE or (HAS_START shl 8) or (4 shl 16))
        nums(*curve.map(::n).toTypedArray(), n(from))
    }

    /** Has the drawing drawn anew whenever a finger on it moves along [at]. */
    fun follow(at: Sum, max: Float): Sum = ref(ids++).also {
        op(157)
        ints(it.id)
        nums(n(0f), n(0f), n(max), n(0f))
        // Stops where the finger does.
        ints(0, at.bits.size, *at.bits, 1 shl 16, 0)
    }

    fun text(s: String): Int = (ids++).also { op(102); ints(it); s.toByteArray().let { b -> ints(b.size); out.write(b) } }
    /** [s] in [digits] figures, with noughts in front. */
    fun text(s: Sum, digits: Int): Int = (ids++).also { op(135); ints(it, s.one, digits shl 16, 12) }
    fun join(a: Int, b: Int): Int = (ids++).also { op(136); ints(it, a, b) }

    fun picture(w: Int, h: Int, png: ByteArray): Int = (ids++).also { op(101); ints(it, w, h, png.size); out.write(png) }

    /** A shape with round corners, from [x0] to [x1] and as far above and below [mid] as [half] says; [r] is how round. All may change while it plays. */
    fun rounded(x0: Float, x1: Float, mid: Float, half: Sum, r: Sum): Int {
        fun at(s: Sum) = let(s).one
        fun v(f: Float) = f.toRawBits()
        val (y0, y1) = at(n(mid) - half) to at(half + mid)
        val (a0, a1) = at(r + x0) to at(n(x1) - r)
        val (b0, b1) = at(n(mid) - half + r) to at(half + mid - r)
        // Where the curve of a corner is held: this much of its radius short of the corner itself.
        val c = 1f - 0.5523f
        val (c0, c1) = at(r * c + x0) to at(n(x1) - r * c)
        val (d0, d1) = at(n(mid) - half + r * c) to at(half + mid - r * c)
        fun line(x: Int, y: Int) = intArrayOf(NAN or 11, 0, 0, x, y)
        fun curve(vararg p: Int) = intArrayOf(NAN or 14, 0, 0) + p
        val path = intArrayOf(NAN or 10, a0, y0) + line(a1, y0) + curve(c1, y0, v(x1), d0, v(x1), b0) +
            line(v(x1), b1) + curve(v(x1), d1, c1, y1, a1, y1) + line(a0, y1) + curve(c0, y1, v(x0), d1, v(x0), b1) +
            line(v(x0), b0) + curve(v(x0), d0, c0, y0, a0, y0) + intArrayOf(NAN or 15)
        return (ids++).also { op(123); ints(it, path.size, *path) }
    }

    /** What is seen and touched, over the whole of the drawing. */
    fun canvas(touch: () -> Unit, draw: () -> Unit) {
        op(200); ints(-2)
        op(205); ints(-3, -1)
        op(16); ints(0); nums(n(width.toFloat()))
        op(67); ints(0); nums(n(height.toFloat()))
        // Its size is there at once: left alone, the player lets it grow.
        op(14); ints(0); nums(n(0f)); ints(1); nums(n(0f)); ints(1, 0, 0)
        touch()
        op(201); ints(-4)
        op(207); ints(-5)
        draw()
        repeat(4) { end() }
    }

    private fun end() = op(214)
    fun down(what: () -> Unit) { op(219); what(); end() }
    fun up(what: () -> Unit) { op(220); what(); end() }
    fun cancel(what: () -> Unit) { op(225); what(); end() }

    fun set(value: Sum, to: Float) { op(222); ints(value.id); nums(n(to)) }
    /** [to] has to be a sum with a name. Those after it see [value] as it is now. */
    fun set(value: Sum, to: Sum) { op(227); ints(value.id, to.id) }
    /** Tells the app: the tap that the widget has for view [action], with [text] as `remotecompose_metadata`. */
    fun tell(action: Int, text: Int) { op(216); ints(action, text) }

    fun save(what: () -> Unit) { op(130); what(); op(131) }
    fun move(x: Sum, y: Sum) { op(127); nums(x, y) }
    fun turn(degrees: Float) { op(129); nums(n(degrees), n(0f), n(0f)) }
    fun clip(path: Int) { op(38); ints(path) }
    fun clip(x0: Sum, y0: Sum, x1: Sum, y1: Sum) { op(39); nums(x0, y0, x1, y1) }

    private fun paint(vararg v: Int) { op(40); ints(v.size, *v) }
    /** Fills with [color] from here on. */
    fun color(color: Int) = paint(9, 0, 4, color)
    fun alpha(a: Sum) = paint(12, a.one)
    /** Whether what comes is added to what is there, as light is, or laid over it. */
    fun asLight(on: Boolean) = paint(18 or ((if (on) SCREEN else SRC_OVER) shl 16))
    fun font(size: Float, weight: Int, color: Int) = paint(9, 0, 4, color, 1, size.toRawBits(), 16 or (weight shl 16), 0)
    /** Fills with what runs from [c0] at [x0] to [c1] at [x1]. */
    fun shade(x0: Sum, c0: Int, x1: Sum, c1: Int) =
        paint(4, 0xFF shl 24, 11, 2, c0, c1, 0, x0.one, 0, x1.one, 0, 0)

    fun bar(x0: Sum, y0: Sum, x1: Sum, y1: Sum, r: Sum) { op(51); nums(x0, y0, x1, y1, r, r) }
    fun picture(id: Int, x0: Sum, y0: Sum, x1: Sum, y1: Sum) { op(44); ints(id); nums(x0, y0, x1, y1); ints(0) }
    fun write(text: Int, x: Float, y: Float) { op(43); ints(text, 0, -1, 0, 1); nums(n(x), n(y)); out.writeBoolean(false) }
    /** Draws [what] only while [a] is under [b], or only while it is not. */
    fun under(a: Sum, b: Float, not: Boolean = false, what: () -> Unit) {
        op(178)
        out.writeByte(if (not) GTE else LT)
        nums(a, n(b))
        what()
        end()
    }

    /**
     * Does [what], any of [set] and [tell], as the drawing is drawn: inside [under], the moment something
     * comes to be so. It has to end that itself, or it is done anew for every frame.
     */
    fun now(what: () -> Unit) { op(236); what(); end() }

    fun done(): ByteArray = bytes.toByteArray()

    companion object {
        private const val NAN = 0xFF800000.toInt()
        private const val OPS = 0x310000
        private const val SLOWING = 3
        /** Android's fast_out_slow_in. */
        const val STANDARD = 1
        private const val CURVE = 11
        private const val SRC_OVER = 3
        private const val SCREEN = 14
        private const val HAS_START = 2
        private const val LT = 2
        private const val GTE = 5

        fun n(v: Float) = Sum(intArrayOf(v.toRawBits()))
        /** The seconds of the hour, whole; whoever uses it is drawn anew every second. */
        val HOUR = Sum(intArrayOf(NAN or 2))
        /** How tall the view is that it plays in, in px, by which it can be told something (see [SlideHold]). */
        val LONG = Sum(intArrayOf(NAN or 6))
        val FINGER_X = Sum(intArrayOf(NAN or 13))
        val FINGER_Y = Sum(intArrayOf(NAN or 14))
    }
}
