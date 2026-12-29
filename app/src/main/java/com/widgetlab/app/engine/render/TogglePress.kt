package com.widgetlab.app.engine.render

import com.widgetlab.app.engine.tr
import android.graphics.Bitmap
import android.graphics.Canvas
import com.widgetlab.app.engine.data.TogglesData
import com.widgetlab.app.engine.render.LiveDrawing.Companion.FINGER_X
import com.widgetlab.app.engine.render.LiveDrawing.Companion.FINGER_Y
import com.widgetlab.app.engine.render.LiveDrawing.Companion.LONG
import com.widgetlab.app.engine.render.LiveDrawing.Companion.n
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * The Toggles widget's round buttons, at every size, as one drawing the launcher plays by itself
 * (see [LiveDrawing]), so they answer a finger as those of ColorOS's control center do: a button
 * sinks and lights up as it is touched, springs back a little too far and settles, and changes its
 * colour as the finger lets go. All of it was measured on the phone, frame by frame.
 *
 * It knows by itself what a tap makes of a button and shows that at once; the helper then does it,
 * and tells it how things really are (see [switches]).
 *
 * Unlike the sliders it does not hold on to a finger (see [SlideHold]): one that goes sideways turns
 * the launcher's page, and the button lets go without having been tapped.
 */
internal object TogglePress {
    /** The buttons, in the order of the views that tell of them. The drawing calls [ACTION] and as many more. */
    val KEYS = listOf("wifi", "bt", "sound", "torch")
    const val ACTION = 7111

    /** How far a button sinks, of its size, and how long that takes, in seconds. */
    private const val SINKS = 0.068f
    private const val SINKING = 0.13f
    /** How long it takes to come back, and to go from one state to the other. */
    private const val RISING = 0.47f
    private const val FADE = 0.22f
    /** How white a button gets under a finger. */
    private const val LIT = 0.1f
    /** How far past its edge a finger still is on a button, in units. */
    private const val REACH = 8f
    /** See the same in [ToggleSlide]. */
    private const val APART = 0.25f

    private const val STATES = 24
    /** No number at all, see [SlideHold.press]. */
    const val NONE = 2 * STATES + 4

    /** How all of them are, as one number. [again] has to turn every time, or being told the same twice would go unnoticed. */
    fun switches(values: Map<String, Int>, again: Boolean): Int {
        fun on(key: String) = if ((values[key] ?: 0) > 0) 1 else 0
        return 1 + on("wifi") + 2 * on("bt") + 4 * on("torch") + 8 * (values["sound"] ?: 0).coerceIn(0, 2) + if (again) STATES else 0
    }

    /**
     * The drawing for [d] on a tile [w] by [h] units, [px] px to the unit. A tap on one of [asks]
     * only asks for an access that is missing, and one on [dead] does nothing, so neither changes.
     * [heard] is the last it was told, which is in [d] already. [paint] makes a painter for a picture.
     */
    fun of(d: TogglesData, w: Float, h: Float, px: Float, vibrates: Boolean, asks: Set<String>, dead: Set<String>, heard: Int, light: Boolean, paint: (Canvas) -> BoardPainter): ByteArray {
        val tall = (h * px).toInt()
        val wide = (w * px).toInt()
        val kind = ToggleLayout.kind(w, h, d.names)
        val doc = LiveDrawing(wide, tall)
        val colors = ToggleColors(d)
        return with(doc) {
            fun yes(s: LiveDrawing.Sum) = s.sign().max(n(0f))
            fun art(wide: Int, high: Int, draw: BoardPainter.() -> Unit): Int {
                val b = Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888)
                val c = Canvas(b)
                c.scale(px, px)
                paint(c).draw()
                return picture(wide, high, ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray())
            }

            follow(FINGER_X, wide.toFloat())
            follow(FINGER_Y, tall.toFloat())
            val known = value(heard.toFloat())
            val said = value(0f)
            val said1 = let(said + 1f)
            val clock = evenly(said + 0f, APART, 0f)
            val heardAgain = let(yes(clock - said + 0.02f))

            val word = let(LONG - tall.toFloat())
            val fresh = let((word - known).abs().sign() * yes(word) * yes(n(2 * STATES + 0.5f) - word))
            val code = let((word - 1f) % STATES.toFloat())
            fun bit(of: Int) = let((code / of.toFloat()).floor() % 2f)

            class Key(val s: ToggleLayout.Spot) {
                val at = KEYS.indexOf(s.key)
                val began = (d.items.firstOrNull { it.key == s.key }?.value ?: 0).coerceIn(0, if (s.key == "sound") 2 else 1)
                val own = value(began.toFloat())
                /** Whether a finger is on it, how many went down there and how many let go, and how deep it was as the last one came. */
                val down = value(0f)
                val downs = value(0f)
                val ups = value(0f)
                val deep = value(0f)
                /** Whether it still has to say what was tapped. */
                val due = value(0f)

                /** Straight from the finger: a touch can be over before it was ever drawn. */
                private fun over(): LiveDrawing.Sum {
                    val (hw, hh) = (s.w / 2f + REACH) * px to (s.h / 2f + REACH) * px
                    val (cx, cy) = (s.x + s.w / 2f) * px to (s.y + s.h / 2f) * px
                    return yes((n(hw) - (FINGER_X - cx).abs()).min(n(hh) - (FINGER_Y - cy).abs()))
                }
                val hit = let(over())
                private val told = when (s.key) {
                    "wifi" -> bit(1)
                    "bt" -> bit(2)
                    "torch" -> bit(4)
                    else -> let((code / 8f).floor())
                }
                /** Told while a tap of its own is not heard yet, it knows better. */
                val now = let(own + (told - own) * fresh * (n(1f) - due) * (n(1f) - down))
                private val next = when {
                    s.key in asks || s.key in dead -> let(now + 0f)
                    s.key != "sound" -> let(n(1f) - now)
                    vibrates -> let((now + 1f) % 3f)
                    else -> let(n(2f) - now)
                }
                private val change = let(next - now)
                val own1 = let(now + change * down * over())
                val due1 = let(due.max(down * over() * if (s.key in dead) 0f else 1f))
                val downs1 = let(downs + over())
                val ups1 = let(ups + down)
                /** The finger left it, which is not a tap. */
                val leaves = let(down * (n(1f) - hit))

                private val sinks = let((n(1f) - (downs - slowly(downs + 0f, SINKING, 0f))).within(0f, 1f))
                private val rises = let((n(1f) - (ups - swinging(ups + 0f, RISING, 0f))).within(0f, 1.5f))
                /** How deep it is, from 0 to 1, and less than nothing as it swings over. */
                val depth = let((deep + (n(1f) - deep) * sinks) * (n(1f) - rises * (n(1f) - down)))
                val deep1 = let(deep + (depth - deep) * over())
                val scale = let(n(1f) - depth * SINKS)
                val lit = let(slowly(down + 0f, SINKING, 0f) * LIT)

                val on = if (colors.lit(s.key, 0)) let(n(1f)) else slowly(now.sign(), FADE, if (began > 0) 1f else 0f, LiveDrawing.STANDARD)
                val off = let(n(1f) - on)
                /** Each icon there is, and how much of it shows. */
                val faces = if (s.key == "sound") List(3) { v ->
                    slowly(n(1f) - (now - v.toFloat()).abs().min(n(1f)), FADE, if (v == began) 1f else 0f)
                } else {
                    // Switched on, the icon follows the circle; switched off, it is there before it.
                    val to = let(now.sign())
                    val lead = let(to * ((on - 0.35f) / 0.6f).within(0f, 1f) + (n(1f) - to) * ((on - 0.85f) / 0.15f).within(0f, 1f))
                    listOf(let(n(1f) - lead), lead)
                }
            }
            val keys = ToggleLayout.spots(d, w, h).filter { it.key in KEYS }.map(::Key)
            // Said as it is drawn next: by then it is worked out what the finger left behind. One after the other, should more be due.
            val lasts = keys.mapIndexed { i, k -> let(keys.take(i).fold(k.due * heardAgain) { sum, o -> sum * (n(1f) - o.due) }) }
            val told = keys.map { text(let((it.own + 0.5f).floor()), 1) }
            val word1 = let(word + 0f)
            val known1 = let(known + (word - known) * fresh)
            val now1 = keys.map { let(it.now + 0f) }

            // ---- the pictures: one plain circle does for all of them, and a lit one for each colour
            val size = ((keys.firstOrNull()?.s?.d ?: 1f) * px).roundToInt()
            val u = size / px
            fun circle(on: Boolean, key: String) = art(size, size) { pane(android.graphics.RectF(0f, 0f, u, u), on, key) }
            val plain = circle(false, "")
            val lit = keys.map { it.s.key }.let { all -> if (d.colorful) all.map { circle(true, it) } else circle(true, "").let { one -> all.map { one } } }
            val icons = keys.map { k -> k.faces.indices.map { v -> art(size, size) { face(k.s.key, v, u / 2f, u / 2f, u) } } }
            val names = if (kind != ToggleLayout.Kind.SIDE) emptyList() else keys.map { k ->
                val now = d.items.first { it.key == k.s.key }
                k.faces.indices.map { v ->
                    art((k.s.w * px).roundToInt(), (k.s.h * px).roundToInt()) {
                        val s = k.s
                        state(ToggleLayout.Spot(s.key, 0f, 0f, s.w, s.h, s.cx - s.x, s.cy - s.y, s.d), if (v == now.value) now.state else if (s.key == "sound") listOf(tr("Ring"), tr("Vibrate"), tr("Silent"))[v] else listOf(tr("Off"), tr("On"))[v])
                    }
                }
            }

            canvas(touch = {
                down {
                    for (k in keys) {
                        set(k.deep, k.deep1)
                        set(k.downs, k.downs1)
                        set(k.down, k.hit)
                    }
                }
                up {
                    // What it was told until now is its own from here on.
                    for (k in keys) {
                        set(k.own, k.own1)
                        set(k.due, k.due1)
                        set(k.ups, k.ups1)
                        set(k.down, 0f)
                    }
                    set(known, known1)
                }
                cancel {
                    for (k in keys) {
                        set(k.ups, k.ups1)
                        set(k.down, 0f)
                    }
                }
            }) {
                for (k in keys) under(k.leaves, 0.5f, not = true) {
                    now {
                        set(k.ups, k.ups1)
                        set(k.down, 0f)
                    }
                }
                keys.forEachIndexed { i, k ->
                    under(lasts[i], 0.5f, not = true) {
                        now {
                            tell(ACTION + k.at, told[i])
                            set(k.due, 0f)
                            set(said, said1)
                        }
                    }
                }
                under(fresh, 0.5f, not = true) {
                    now {
                        keys.zip(now1).forEach { (k, to) -> set(k.own, to) }
                        set(known, word1)
                    }
                }
                keys.forEachIndexed { i, k ->
                    val half = let(k.scale * (size / 2f))
                    val (cx, cy) = k.s.cx * px to k.s.cy * px
                    val (x0, x1) = let(n(cx) - half) to let(half + cx)
                    val (y0, y1) = let(n(cy) - half) to let(half + cy)
                    fun layer(picture: Int, share: LiveDrawing.Sum) = under(share, 0.004f, not = true) {
                        alpha(share)
                        picture(picture, x0, y0, x1, y1)
                    }
                    color(0xFF shl 24)
                    layer(plain, k.off)
                    layer(lit[i], k.on)
                    under(k.lit, 0.004f, not = true) {
                        color(if (light) 0xFF shl 24 else -1)
                        alpha(k.lit)
                        bar(x0, y0, x1, y1, half)
                        color(0xFF shl 24)
                    }
                    k.faces.forEachIndexed { v, share -> layer(icons[i][v], share) }
                    names.getOrNull(i)?.forEachIndexed { v, name ->
                        under(k.faces[v], 0.004f, not = true) {
                            alpha(k.faces[v])
                            val (x, y) = (k.s.x * px).roundToInt().toFloat() to (k.s.y * px).roundToInt().toFloat()
                            picture(name, n(x), n(y), n(x + (k.s.w * px).roundToInt()), n(y + (k.s.h * px).roundToInt()))
                        }
                    }
                    alpha(n(1f))
                }
            }
            done()
        }
    }
}
