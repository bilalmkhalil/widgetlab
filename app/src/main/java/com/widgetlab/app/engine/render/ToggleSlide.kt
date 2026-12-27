package com.widgetlab.app.engine.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import com.widgetlab.app.engine.data.TogglesData
import com.widgetlab.app.engine.render.LiveDrawing.Companion.FINGER_X
import com.widgetlab.app.engine.render.LiveDrawing.Companion.FINGER_Y
import com.widgetlab.app.engine.render.LiveDrawing.Companion.LONG
import com.widgetlab.app.engine.render.LiveDrawing.Companion.n
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * The Toggles widget's 4x2 as one drawing the launcher plays by itself (see [LiveDrawing]), so that
 * its two sliders go with the finger: the launcher holds back whatever a widget is sent for a second
 * and a half. They move as COUI-Kit's do: thicker while held, leaning a little after the finger,
 * pulled past their end and springing back. The phone hears of every step as the finger passes it.
 *
 * The circles are in it for the same reason: a switch thrown, here or anywhere else, shows at once.
 * Their taps are not. Those stay views of their own, so that a finger that begins on the left half
 * still turns the launcher's page.
 *
 * It lies on its side, like the Music widget's (see [SlideHold]).
 */
internal object ToggleSlide {
    /** What the drawing calls. With it comes which slider, times ten thousand, and how loud, in thousandths. */
    const val ACTION = 7101
    /** A finger is passing by there. */
    const val MEDIA = 1
    const val RING = 2
    /** And there it let go. */
    const val MEDIA_END = 3
    const val RING_END = 4

    // What it can be told, as one number: how loud both are, or which switches are on.
    private const val FINE = 32
    private const val RINGS = 16
    private const val LEVELS = (FINE + 1) * (RINGS + 2)
    /** No number at all, see [SlideHold.fill]. */
    const val NONE = 660

    /** How loud both are, from 0 to 1. A phone that does not ring either vibrates or is [silent]. */
    fun levels(media: Float, ring: Float, silent: Boolean): Int {
        // Barely there is not nothing.
        fun step(v: Float, of: Int) = (v * of).roundToInt().coerceIn(if (v > 0f) 1 else 0, of)
        return 1 + step(media, FINE) + (FINE + 1) * if (silent) RINGS + 1 else step(ring, RINGS)
    }
    fun switches(wifi: Boolean, bt: Boolean, torch: Boolean) =
        1 + LEVELS + (if (wifi) 1 else 0) + (if (bt) 2 else 0) + (if (torch) 4 else 0)

    /** How much a slider grows above and below while it is held, how far it leans at most, and how far it can be pulled, in units. */
    private const val THICKER = 3f
    private const val LEANS = 8f
    private const val PULLS = 9f
    /** ColorOS's launcher takes no word from a widget within 200 ms of the last, so it waits this long, in seconds, and says the newest then. */
    private const val APART = 0.25f
    /** How many places there are to tell of, from end to end. */
    private const val STEPS = 50

    /** The part of the tile that is handed the finger, in units: from halfway to the circles to the edges. */
    fun zone(w: Float, h: Float) = RectF(ToggleLayout.sliders(w, h)[0].left - ToggleLayout.GAP / 2f, 0f, w, h)

    /**
     * The drawing for [d] on a tile [w] units wide, [px] px to the unit. A finger slides once it has
     * gone [slop] px. [mediaMax] and [ringMax] are the phone's own steps, [vibrates] whether it can,
     * and [heard] the last it was told, which is in [d] already. [paint] makes a painter for a picture.
     */
    fun of(d: TogglesData, w: Float, px: Float, slop: Float, mediaMax: Int, ringMax: Int, vibrates: Boolean, heard: Int, paint: (Canvas) -> BoardPainter): ByteArray {
        val h = BoardPainter.TWO
        val tall = (h * px).toInt()
        val long = (w * px).toInt()
        val bars = ToggleLayout.sliders(w, h)
        fun value(key: String) = d.items.firstOrNull { it.key == key }?.value ?: 0
        val quiet = value("sound")
        val levels = listOf(d.media, if (quiet > 0) 0f else d.ring)

        val doc = LiveDrawing(tall, long)
        return with(doc) {
            fun yes(s: LiveDrawing.Sum) = s.sign().max(n(0f))
            fun art(wide: Int, high: Int, draw: BoardPainter.() -> Unit): Int {
                val b = Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888)
                val c = Canvas(b)
                c.scale(px, px)
                paint(c).draw()
                return picture(wide, high, ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray())
            }

            val downU = value(0f)
            /** Which way the finger went once it slid; 0 until then. */
            val gone = value(0f)
            val known = value(heard.toFloat())
            /** What there is when it does not ring: 1 vibrates, 2 is silent. */
            val hush = value(if (quiet > 0) quiet.toFloat() else if (vibrates) 1f else 2f)
            val switches = listOf("wifi", "bt", "torch").map { value(value(it).coerceIn(0, 1).toFloat()) }

            val u = FINGER_Y
            follow(u, long.toFloat())
            val far = let(u - downU)
            val way = let(gone + (n(1f) - gone.abs()) * far.sign() * yes(far.abs() - slop))

            /** What there is of one slider before it is drawn. */
            class Bar(val i: Int, val top: Boolean) {
                val left = (bars[i].left * px).roundToInt().toFloat()
                val wide = (bars[i].width() * px).roundToInt()
                val y0 = (bars[i].top * px).roundToInt().toFloat()
                val high = (bars[i].height() * px).roundToInt()
                val steps = if (top) STEPS else ringMax
                val held = value(0f)
                val own = value(levels[i])
                val touches = value(0f)
                val wasThick = value(0f)
                val ups = value(0f)
                val lean0 = value(0f)
                val pull0 = value(0f)
                val told = value(0f)
                /** Whether it still has to say where the finger let go. */
                val due = value(0f)
                /** Whether a finger goes down on it: the tile is halved between the two. */
                val hit = let(yes((n(tall / 2f) - (n(tall.toFloat()) - FINGER_X)) * (if (top) 1f else -1f)))
            }
            val media = Bar(0, true)
            val ring = Bar(1, false)
            val both = listOf(media, ring)
            val any = let(media.held + ring.held)
            /** How often it has said something, and whether the launcher would listen again. */
            val said = value(0f)
            val said1 = let(said + 1f)
            val clock = evenly(said + 0f, APART, 0f)
            val heardAgain = let(yes(clock - said + 0.02f))

            // What it is told, once and not under a finger.
            val word = let(LONG - long.toFloat())
            val fresh = let((word - known).abs().sign() * yes(word) * yes(n(LEVELS + 8.5f) - word) * (n(1f) - any))
            val loud = let(fresh * yes(n(LEVELS + 0.5f) - word))
            val thrown = let(fresh * yes(word - (LEVELS + 0.5f)))
            val mediaTold = let(((word - 1f) % (FINE + 1f)) / FINE.toFloat())
            val ringAt = let(((word - 1f) / (FINE + 1f)).floor())
            val silent = let(yes(ringAt - (RINGS + 0.5f)))
            val ringTold = let(ringAt * (n(1f) - silent) / RINGS.toFloat())
            // It is told in coarser steps than it stands at: as good as there already, it stays.
            fun now(b: Bar, told: LiveDrawing.Sum) =
                let(b.own + (told - b.own) * loud * yes((told - b.own).abs() - 0.024f).max((told.sign() - b.own.sign()).abs()))
            val cur = listOf(now(media, mediaTold), now(ring, ringTold))
            val rings = let(cur[1].sign())
            val hushNow = let(hush * (n(1f) - rings) + rings * if (vibrates) 1f else 2f)
            val hushed = let(hushNow + (silent + 1f - hushNow) * loud * (n(1f) - rings))
            val bits = let(word - (LEVELS + 1f))
            val thrownNow = switches.mapIndexed { i, s -> let(s + ((bits / (1 shl i).toFloat()).floor() % 2f - s) * thrown) }

            /** Where a slider is and how it looks, by what the finger does. */
            class Moves(val b: Bar) {
                val now = cur[b.i]
                /** As far as the finger has taken it, which can be past its end. */
                val at = let(now + (far - way * slop) * way.abs() / b.wide.toFloat())
                val slid = let(at.within(0f, 1f))
                /** What is set when the finger lets go: there, or where it tapped. Always one of the phone's own steps. */
                private val most = (if (b.top) mediaMax else ringMax).toFloat()
                val stops = let((slid * most + 0.5f).floor() / most)
                private val slides = let(b.held * way.abs())
                // Straight from the finger: a touch can be over before it was ever drawn.
                private val taps = ((u - b.left) / b.wide.toFloat()).within(0f, 1f) * most + 0.5f
                /** What it is once the finger is up; the other one stays as it is. */
                val ends = let(b.held * (slides * stops + (n(1f) - slides) * (taps.floor() / most)) + (n(1f) - b.held) * now)
                val goal = let(b.held * slid + (n(1f) - b.held) * now)
                private val glides = slowly(goal + 0f, 0.3f, levels[b.i])
                val shown = let((b.held * way.abs() * goal + (n(1f) - b.held * way.abs()) * glides).within(0f, 1f))

                private val along = let((far - way * slop) * way.abs() * (LEAN / px))
                private val over = let((at - slid) * (b.wide / px))
                private val back = let(b.ups - bouncy(b.ups + 0f, 0f))
                val lean = let(b.held * (along * LEANS / (along.abs() + LEANS)) + (n(1f) - b.held) * b.lean0 * back)
                val pull = let(b.held * (over * PULLS / (over.abs() + 42f)) + (n(1f) - b.held) * b.pull0 * back)
                private val rest = let(b.touches - springy(b.touches + 0f, 0f))
                val thick = let(b.held + (b.wasThick - b.held) * rest)
                val touches1 = let(b.touches + 1f)
                val ups1 = let(b.ups + 1f)
                val step = let((slid * b.steps.toFloat() + 0.5f).floor())
                val step0 = let((now * b.steps.toFloat() + 0.5f).floor())
                val passes = let(b.held * way.abs() * (step - b.told).abs().sign() * heardAgain * (n(1f) - media.due - ring.due))
                val due1 = let(b.due.max(b.held))
                val live = let(step * (1000f / b.steps) + (if (b.top) MEDIA else RING) * 10_000f)
                val now1 = let(now + 0f)
                val lean1 = let(lean + 0f)
                val pull1 = let(pull + 0f)
                val thick1 = let(thick + 0f)

                // In px, from here on.
                val x0 = let((lean + pull.min(n(0f))) * px + b.left)
                val x1 = let((lean + pull.max(n(0f))) * px + (b.left + b.wide))
                private val grow = let((thick * THICKER - pull.abs() * 0.35f) * px)
                val y0 = let(n(b.y0) - grow)
                val y1 = let(grow + (b.y0 + b.high))
                val to = let(x0 + (x1 - x0) * shown)
                val heard = let(goal.sign())
            }
            val moves = both.map(::Moves)
            // Said as it is drawn next: by then it is worked out what the finger left behind.
            val ends = both.map { b -> text(let((b.own * 1000f + (if (b.top) MEDIA_END else RING_END) * 10_000f + 0.5f).floor()), 5) }
            // One after the other, should both be due.
            val lasts = listOf(let(media.due * heardAgain), let(ring.due * heardAgain * (n(1f) - media.due)))
            val passing = moves.map { text(let((it.live + 0.5f).floor()), 5) }
            val slides = let(any * way.abs() * (n(1f) - gone.abs()))
            val u1 = let(u + 0f)
            val way1 = let(way + 0f)
            val word1 = let(word + 0f)
            val hush1 = let(hushed + 0f)
            val thrown1 = thrownNow.map { let(it + 0f) }
            val stops = moves.map { m -> let(m.b.held * m.stops + (n(1f) - m.b.held) * m.now) }

            // ---- the pictures
            val pills = listOf(false, true).map { on -> art(media.wide, media.high) { pane(RectF(0f, 0f, media.wide / px, media.high / px), on) } }
            val iconPx = (ToggleLayout.ICON * px).roundToInt().let { it + (it xor media.high and 1) }
            fun icon(key: String, some: Boolean, on: Boolean) = art(iconPx, iconPx) {
                val s = iconPx / px
                // As it lies in a slider whose round end is as tall as the icon is.
                speaker(key, if (some) 1f else 0f, RectF(0f, 0f, s, s), on)
            }
            val icons = listOf("media", "ring").map { Triple(icon(it, true, false), icon(it, false, false), icon(it, true, true)) }
            // Each keeps its place at the near end, whatever its slider does.
            val icons0 = moves.map { m -> let(m.x0 + (m.b.high - iconPx) / 2f).let { it to let(it + iconPx.toFloat()) } }
            class Face(val picture: Int, val x: Float, val y: Float, val size: Float, val share: LiveDrawing.Sum)
            val spots = ToggleLayout.spots(d, w, h)
            val ringing = let(moves[1].goal.sign())
            val faces = spots.flatMap { s ->
                val size = (s.d * px).roundToInt()
                val x = (s.x * px).roundToInt().toFloat()
                val y = (s.y * px).roundToInt().toFloat()
                val at = listOf("wifi", "bt", "torch").indexOf(s.key)
                val shares = if (at >= 0) {
                    val on = slowly(thrownNow[at] + 0f, FADE, value(s.key).coerceIn(0, 1).toFloat())
                    listOf(let(n(1f) - on), on)
                } else listOf(ringing, let((n(1f) - ringing) * (n(2f) - hushed)), let((n(1f) - ringing) * (hushed - 1f))).mapIndexed { i, it ->
                    slowly(it + 0f, FADE, if (i == quiet) 1f else 0f)
                }
                shares.mapIndexed { v, share -> Face(art(size, size) { circle(s.key, v, size / px / 2f, size / px / 2f, size / px) }, x, y, size.toFloat(), share) }
            }

            fun lets(go: Boolean) {
                for (m in moves) {
                    set(m.b.due, m.due1)
                    set(m.b.lean0, m.lean1)
                    set(m.b.pull0, m.pull1)
                    set(m.b.wasThick, m.thick1)
                }
                set(hush, hush1)
                switches.zip(thrown1).forEach { (s, t) -> set(s, t) }
                for ((m, to) in moves.zip(if (go) moves.map { it.ends } else stops)) set(m.b.own, to)
                set(known, word1)
                for (m in moves) {
                    set(m.b.touches, m.touches1)
                    set(m.b.ups, m.ups1)
                    set(m.b.held, 0f)
                }
                set(gone, 0f)
            }
            canvas(touch = {
                down {
                    set(downU, u1)
                    set(gone, 0f)
                    // What it was told until now is its own from here on.
                    set(hush, hush1)
                    switches.zip(thrown1).forEach { (s, t) -> set(s, t) }
                    for (m in moves) {
                        set(m.b.wasThick, m.thick1)
                        set(m.b.told, m.step0)
                        set(m.b.own, m.now1)
                    }
                    set(known, word1)
                    for (m in moves) {
                        set(m.b.touches, m.touches1)
                        set(m.b.held, m.b.hit)
                    }
                }
                up { lets(go = true) }
                cancel { lets(go = false) }
            }) {
                // Once it has slid it goes on sliding, back over where it began too.
                under(slides, 0.5f, not = true) { now { set(gone, way1) } }
                moves.forEachIndexed { i, m ->
                    under(m.passes, 0.5f, not = true) {
                        now {
                            tell(ACTION, passing[i])
                            set(m.b.told, m.step)
                            set(said, said1)
                        }
                    }
                }
                both.forEachIndexed { i, b ->
                    under(lasts[i], 0.5f, not = true) {
                        now {
                            tell(ACTION, ends[i])
                            set(b.due, 0f)
                            set(said, said1)
                        }
                    }
                }
                // What it is told is its own as soon as it shows, so the next thing need not say it again.
                under(fresh, 0.5f, not = true) {
                    now {
                        set(hush, hush1)
                        switches.zip(thrown1).forEach { (s, t) -> set(s, t) }
                        for (m in moves) set(m.b.own, m.now1)
                        set(known, word1)
                    }
                }
                save {
                    move(n(tall.toFloat()), n(0f))
                    turn(90f)
                    color(0xFF shl 24)
                    for (f in faces) under(f.share, 0.004f, not = true) {
                        alpha(f.share)
                        picture(f.picture, n(f.x), n(f.y), n(f.x + f.size), n(f.y + f.size))
                    }
                    alpha(n(1f))
                    for ((m, art) in moves.zip(icons)) {
                        val (ix, ix1) = icons0[m.b.i]
                        val iy = n(m.b.y0 + (m.b.high - iconPx) / 2f)
                        val iy1 = n(m.b.y0 + (m.b.high + iconPx) / 2f)
                        picture(pills[0], m.x0, m.y0, m.x1, m.y1)
                        under(m.heard, 0.5f, not = true) { picture(art.first, ix, iy, ix1, iy1) }
                        under(m.heard, 0.5f) { picture(art.second, ix, iy, ix1, iy1) }
                        save {
                            clip(m.x0, m.y0, m.to, m.y1)
                            picture(pills[1], m.x0, m.y0, m.x1, m.y1)
                            picture(art.third, ix, iy, ix1, iy1)
                        }
                    }
                }
            }
            done()
        }
    }

    /** How far a slider leans after the finger, of the way that has gone. */
    private const val LEAN = 0.04f
    /** How long a circle takes from one state to the other, in seconds. */
    private const val FADE = 0.18f
}
