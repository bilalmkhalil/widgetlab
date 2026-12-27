package com.widgetlab.app.engine.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LightingColorFilter
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.widgetlab.app.engine.data.MusicData
import com.widgetlab.app.engine.render.LiveDrawing.Companion.FINGER_X
import com.widgetlab.app.engine.render.LiveDrawing.Companion.FINGER_Y
import com.widgetlab.app.engine.render.LiveDrawing.Companion.HOUR
import com.widgetlab.app.engine.render.LiveDrawing.Companion.LONG
import com.widgetlab.app.engine.render.LiveDrawing.Companion.STANDARD
import com.widgetlab.app.engine.render.LiveDrawing.Companion.n
import java.io.ByteArrayOutputStream
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The Music widget's bar with its two times, and its Back, Play and Next, as one drawing the
 * launcher plays by itself (see [LiveDrawing]). ColorOS's launcher holds back whatever a widget is
 * sent for a second and a half, so nothing that has to answer a finger at once can come from here:
 * the drawing does it alone, and tells the app after. That is also why the buttons are in it: only
 * so can a tap on Pause stop the bar and the time.
 *
 * As in ColorOS's music alert the time and the bar go with the finger, the bar is thicker and the
 * light is out while it is down, and the whole row leans a little after it and springs back.
 *
 * It lies on its side, its start at the top, because the only list that leaves a sideways finger to
 * what is in it stands upright (see MusicViews).
 */
internal object MusicSlide {
    /** What the drawing calls when a finger lets go: the place on the bar, in ten thousandths, or one of those below. */
    const val ACTION = 7001
    const val PAUSE = 20_000
    const val PLAY = 20_001
    const val PREV = 30_000
    const val NEXT = 40_000
    /** Let go of beside everything there is. */
    private const val NOTHING = 50_000

    /**
     * What it can be told while it is on show, for what happened elsewhere, the player or earbuds
     * say: 0 for nothing, else what it was and in which [second], by the phone's clock, which may be
     * three to come or sixteen gone. Until a finger does something after that, it goes by this.
     * [song] is another number, 0 to 2, for every song: one that isn't its own, and it leaves out its length.
     */
    fun word(playing: Boolean, anew: Boolean, second: Long, song: Int) = 1 + song * 80 + (if (playing) 20 else 0) + (if (anew) 40 else 0) + Math.floorMod(second, 20L).toInt()
    /** Which song a [word] was about. */
    fun song(word: Int) = (word - 1).coerceAtLeast(0) / 80
    /** Whether a [word] sent the bar to the start. */
    fun anew(word: Int) = word > 0 && (word - 1) % 80 >= 40
    private const val WORDS = 240f

    /** How much thicker the bar is under a finger, as in COUI-Kit and on the alert. */
    private const val THICKER = 0.5f

    /** How far the row leans after a finger, of the way that has gone. Measured on the alert. */
    private const val LEAN = 0.04f
    /** How long the light takes to come back and the row to spring back, in seconds. */
    private const val BACK = 0.45f

    /** In how many steps the light grows. */
    private const val GROWS = 5

    private val KEYS = listOf("prev", "play", "next")
    private fun spots(at: MusicLayout) = KEYS.map { key -> at.buttons.first { it.key == key } }

    /** Where a finger on the bar is felt: from end to end, and as much above and below as is free there. */
    private fun bar(at: MusicLayout) = (if (at.two) 22f else 15f).let { RectF(at.barX, at.barY - it, at.barEnd, at.barY + it) }

    /** Everything that feels a finger, in the boards' units. */
    private fun felt(at: MusicLayout) = spots(at).map { RectF(it.x - it.reach, it.y - it.reach, it.x + it.reach, it.y + it.reach) } + bar(at)

    /** The part of the tile that has to be handed the finger: all of [felt]. */
    fun zone(at: MusicLayout) = RectF().apply { felt(at).forEach(::union) }

    /** What of [zone] nothing is on. Left to the launcher, a finger can turn its page there. */
    fun free(at: MusicLayout): List<RectF> {
        val all = felt(at)
        val zone = zone(at)
        return all.flatMap { listOf(it.top, it.bottom) }.distinct().sorted().zipWithNext().filter { (a, b) -> b - a > 6f }.flatMap { (top, bottom) ->
            var x = zone.left
            val gaps = all.filter { it.top < bottom && it.bottom > top }.sortedBy { it.left }.map { r -> RectF(x, top, r.left, bottom).also { x = max(x, r.right) } }
            (gaps + RectF(x, top, zone.right, bottom)).filter { it.width() > 8f }
        }
    }

    /**
     * The drawing for [d] at [px] px to the unit, as large as the tile, whose corners are [corner]
     * units round. [from] is where the bar comes from, of its length, when it should glide to its
     * place, and [lit] whether its light was on before. [dp] is one of the phone's dp in px. A song
     * that is skipped to begins [lag] seconds later, and a player that stood still then plays if it [starts].
     * It counts from the second [start] at [hour], the second of the hour.     * [heard] is the last [word] it was told, which is in all this already.
     */
    fun of(at: MusicLayout, d: MusicData, ink: MusicInk, px: Float, from: Float?, lit: Boolean, slop: Float, dp: Float, corner: Float, lag: Float = 0f, starts: Boolean = false, start: Float, hour: Int, heard: Int = 0): ByteArray {
        val tall = at.h * px
        val x0 = at.barX * px
        val long = (at.barEnd - at.barX) * px
        val mid = at.barY * px
        val thin = 4f * px
        val len = d.length.toFloat()
        val size = MusicLayout.KIT * at.light * px
        val doc = LiveDrawing(tall.toInt(), (at.w * px).toInt())
        return with(doc) {
            // Counted by the clock, so that it doesn't matter how late this arrives.
            val held = value(0f)
            val downU = value(0f)
            val base = value(0f)
            val on = value(if (d.playing) 1f else 0f)
            val at0 = value(start)
            val t0 = value(hour.toFloat())
            // What it is told, but for what it knows: whether anything, then which, and how many seconds ago.
            val known = value(heard.toFloat())
            val word = let(LONG - (at.w * px).toInt().toFloat())
            val told0 = let(word.sign().max(n(0f)) * (n(WORDS + 0.5f) - word).sign().max(n(0f)))
            val fresh = let((word - known).abs().sign() * told0)
            val kind = let((((word - 1f) % 80f) / 20f).floor())
            val other = let((((word - 1f) / 80f).floor() - song(heard).toFloat()).abs() * told0)
            val anew = let(fresh * (kind - 1.5f).sign().max(n(0f)))
            val plays = let(on * (n(1f) - fresh) + fresh * (kind % 2f))
            val ago = let(((HOUR % 20f - (word - 1f) % 20f + 23f) % 20f - 3f).max(n(0f)) * fresh)
            // How far the drawing has gone over to it.
            val over = let(slowly(fresh + 0f, BACK, 0f) * fresh)
            val moves = from != null || lit != d.playing
            val ups = value(1f)
            val lean = value(0f)
            val glide = value(((from ?: d.part) - d.part) * len)
            // How bright the light behind the bar and its tip were before the last change.
            val was = value(if (lit) 1f else 0f)
            val tipWas = value(if (lit) 1f else 0f)

            val u = FINGER_Y
            /** 1 while the finger is within [r] of the boards. Straight from the finger: as it goes down nothing in between is worked out yet. */
            fun hit(r: RectF): LiveDrawing.Sum {
                fun within(a: LiveDrawing.Sum, from: Float, to: Float) = (n((to - from) / 2f * px) - (a - n((from + to) / 2f * px)).abs()).sign().max(n(0f))
                return let(within(u, r.left, r.right) * within(n(tall) - FINGER_X, r.top, r.bottom))
            }
            val keys = spots(at).map { Key(this, it, hit(RectF(it.x - it.reach, it.y - it.reach, it.x + it.reach, it.y + it.reach))) }
            val (prev, play, next) = keys
            val onBar = hit(bar(at))
            val skips = let(prev.press + next.press)

            val until = let(at0 + on * ((HOUR - t0 + 3600f) % 3600f - ago).max(n(0f)))
            val run = let((until * (n(1f) - anew) + plays * ago).within(0f, len))
            // A new song's bar goes to its start from where the last one was.
            val still0 = let((until.within(0f, len) - run) * anew * (n(1f) - over))
            // Under a finger: from where it was, as far as that has gone. A short touch goes there itself.
            val far = let(u - downU)
            val slid = let((base + far * (len / long)).within(0f, len))
            val there = let(((u - n(x0)) * (len / long)).within(0f, len))
            val still = let((n(slop) - far.abs()).sign().max(n(0f)))
            // Where to end up. A touch over before it was ever drawn moves nothing.
            val seen = let(held + 0f)
            val unseen = let(n(1f) - held)
            val goal = let((there * still + slid * (n(1f) - still)) * seen + run * unseen)
            // Let go: 1 at first, and 0 once everything is back.
            val left = let((ups - slowly(ups, BACK, if (moves) 0f else 1f)).within(0f, 1f))
            follow(u, at.w * px)
            val place = let((slid * held + (run + glide * left + still0) * unseen).within(0f, len))
            val shift = let(far * held * LEAN + lean * left * unseen)
            // How far the bar has thickened: on its way since the last touch or letting go, from where it was then.
            val touches = value(0f)
            val wasThick = value(0f)
            val rest = let(touches - springy(touches + 0f, 0f))
            val thick = let(held + (wasThick - held) * rest)
            val half = let((thick * THICKER + 1f) * thin)

            val tip = let(place * (long / len) + x0)
            // On, off, or on its way from one to the other; out at once under a finger.
            fun gone(from: LiveDrawing.Sum) = let(on + (from - on) * left).let { it + (plays - it) * over }
            val bright = let(gone(was) * unseen)
            val tipLit = let(gone(tipWas))

            // What a finger changes, each worked out as it goes down or up.
            val ups1 = let(ups + 1f)
            val touches1 = let(touches + 1f)
            val u1 = let(u + 0f)
            val hour1 = let(HOUR + 0f)
            val word1 = let(word + 0f)
            val lean1 = let(far * LEAN * seen + lean * left * unseen)
            // Another song begins at its start, and the bar goes there from where it is. Short of the start it waits there.
            val at1 = let(goal * (n(1f) - skips) - skips * lag)
            val from1 = let((slid - there) * still * seen + (place * skips + glide * left * (n(1f) - skips)) * unseen)
            val stay1 = let(glide * left * unseen)
            val on1 = let(if (starts) (plays - play.press).abs().max(skips) else (plays - play.press).abs())
            val code = let(n(NOTHING.toFloat()) - prev.press * (NOTHING - PREV).toFloat() - next.press * (NOTHING - NEXT).toFloat() - play.press * (plays + (NOTHING - PLAY).toFloat()))
            val told = text(let((goal * (10_000f / len)).floor() * seen + code * unseen), 5)

            // The light keeps to what is played, see [ConicLight.grown], and changes its form as it grows:
            // each of its sizes is a picture, and in between two of them run into each other.
            val glows = ConicLight.steps(GROWS, size).map { sent(tinted(it, ink.glow)) }
            val grown = let((place * (long / len) / ConicLight.span(size)).within(0f, 1f))
            val shares = glows.indices.map { k -> let((n(1f) - (grown * GROWS.toFloat() - (k + 1f)).abs()).max(n(0f)) * bright) }
            val glowX = let(tip - grown * (ConicLight.REACH * size))
            val glowTop = let(n(mid) - grown * (ConicLight.HALF * size))
            val glowEnd = let(grown * (ConicLight.HALF * size) + mid)
            val fade = let(tip - n(MusicPainter.LIT * long).min(place * (long / len)))
            val bar0 = let((tip - half * 2f).min(n(x0)))
            val top = let(n(mid) - half)
            val foot = let(half + mid)
            // Its front is flat at first and round once it is as long as it is thick, as in the live alert.
            val full = let((place * (long / len) / (half * 2f)).within(0f, 1f))
            val front = let(full * full * half)
            val any = let(place.sign())
            val tipShare = let(tipLit * any)

            // The buttons, each as it was as a view of its own (tools/gen_music_views.py has the same numbers).
            val light = sent(tinted(LIGHT, ink.touch))
            val lights = keys.map { k ->
                shown(light, k.at.x * px, k.at.y * px, if (k === play) at.r * PLAY_LIGHT * px else LIGHT_DP / 2f * dp, k.wide, k.shine)
            }
            // Sent for a press from elsewhere, it turns as it does under a finger.
            val start0 = if (lit) 1f else 0f
            val leaves = slowly(plays + 0f, 0.17f, start0, STANDARD)
            val come = slowly(plays + 0f, 0.29f, start0, STANDARD)
            // How much of each there is: one leaves a little before the other has come.
            val playShare = let(n(1f) - plays * leaves - (n(1f) - plays) * come)
            val pauseShare = let(plays * come + (n(1f) - plays) * leaves)
            val icons = listOf(
                glyph(MusicGlyphs.SKIP, prev.at, px, ink.icon, prev.big, prev.clear, prev.back * (COMES * dp), mirrored = true),
                glyph(MusicGlyphs.SKIP, next.at, px, ink.icon, next.big, next.clear, next.back * (-COMES * dp)),
                glyph(MusicGlyphs.PLAY, play.at, px, MusicPainter.onDisc(at, d, ink), let(playShare * 0.65f + 0.35f), playShare),
                glyph(MusicGlyphs.PAUSE, play.at, px, MusicPainter.onDisc(at, d, ink), let(pauseShare * 0.65f + 0.35f), pauseShare),
            )

            val track = rounded(x0, x0 + long, mid, half, half)
            val tile = rounded(0f, at.w * px, tall / 2f, n(tall / 2f), n(corner * px))
            val sec = let(place.floor())
            val colon = text(":")
            val ss = text(let(sec % 60f), 2)
            val mm = text(let((sec / 60f).floor() % 60f), 2)
            val short = join(join(mm, colon), ss)
            // The length stands at the far end, and goes with the finger like the time.
            val end = MusicLayout.end(d)
            val endX = (at.w - at.pad) * px - Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = at.time * px
                typeface = Typeface.create(Typeface.DEFAULT, 400, false)
            }.measureText(end)
            val whole = text(end)
            val hours = if (d.length >= 3600) join(join(text(let((sec / 3600f).floor()), 1), colon), short) else null

            canvas(touch = {
                down {
                    set(downU, u1)
                    set(base, run)
                    set(wasThick, thick)
                    set(touches, touches1)
                    set(held, onBar)
                    keys.forEach { set(it.down, it.hit) }
                }
                up {
                    tell(ACTION, told)
                    set(glide, from1)
                    set(lean, lean1)
                    set(at0, at1)
                    set(t0, hour1)
                    set(was, bright)
                    set(tipWas, tipLit)
                    set(wasThick, thick)
                    set(touches, touches1)
                    set(on, on1)
                    set(known, word1)
                    keys.forEach {
                        set(it.size, it.size1)
                        set(it.taps, it.taps1)
                        set(it.down, 0f)
                    }
                    set(ups, ups1)
                    set(held, 0f)
                }
                cancel {
                    set(glide, stay1)
                    set(lean, lean1)
                    set(was, bright)
                    set(tipWas, tipLit)
                    set(wasThick, thick)
                    set(touches, touches1)
                    set(ups, ups1)
                    set(held, 0f)
                    keys.forEach { set(it.down, 0f) }
                }
            }) {
                save {
                    move(n(tall), n(0f))
                    turn(90f)
                    save {
                        clip(tile)
                        lights.forEach { it() }
                    }
                    icons.forEach { it() }
                    // The row leans as one: the times, the bar and its light.
                    move(shift, n(0f))
                    color(0xFF shl 24)
                    asLight(ink.adds)
                    glows.forEachIndexed { k, glow ->
                        alpha(shares[k])
                        picture(glow, glowX, glowTop, tip, glowEnd)
                    }
                    asLight(false)
                    save {
                        clip(track)
                        color(ink.track)
                        bar(n(x0), top, n(x0 + long), foot, half)
                        // Pushed out from the left: at the very start there is nothing, not even a dot.
                        color(ink.bar)
                        alpha(any)
                        bar(bar0, top, tip, foot, front)
                        shade(fade, ink.tip and 0xFFFFFF, tip, ink.tip)
                        alpha(tipShare)
                        bar(bar0, top, tip, foot, front)
                    }
                    if (at.full) {
                        val base1 = mid + (at.timeY - at.barY) * px
                        font(at.time * px, 400, ink.soft)
                        under(other, 0.5f) { write(whole, endX, base1) }
                        if (hours == null) write(short, at.pad * px, base1)
                        else {
                            under(sec, 3600f) { write(short, at.pad * px, base1) }
                            under(sec, 3600f, not = true) { write(hours, at.pad * px, base1) }
                        }
                    }
                }
            }
            done()
        }
    }

    /** Back, Play or Next: what a finger does to it, and how it looks then. */
    private class Key(doc: LiveDrawing, val at: MusicLayout.Spot, val hit: LiveDrawing.Sum) {
        /** Whether a finger went down on it, and how many times one was let go of there. */
        val down = doc.value(0f)
        val taps = doc.value(0f)
        /** 1 while it is held, and the finger still on it: let go of now it counts. */
        val press = doc.let(down * hit)
        val taps1 = doc.let(taps + press)
        private val sinks = doc.slowly(press + 0f, 0.11f, 0f, STANDARD)
        /** 1 as it is let go of, and 0 once it is back. */
        val back = doc.let(taps - doc.slowly(taps + 0f, 0.26f, 0f, STANDARD))
        private val fades = doc.let(taps - doc.slowly(taps + 0f, 0.5f, 0f, STANDARD))
        val big = doc.let(n(1f) - (sinks * 0.2f).max(back * 0.65f))
        val clear = doc.let(n(1f) - (sinks * 0.25f).max(back * 0.8f))
        /** The light under the finger: how bright, and how large, which goes on from [size] as it is let go of. */
        val shine = doc.let(doc.slowly(press + 0f, 0.09f, 0f, STANDARD).max(fades))
        val size = doc.value(1f)
        val wide = doc.let(press * (doc.slowly(press + 0f, 0.26f, 0f, STANDARD) * 0.65f + 0.35f) + (n(1f) - press) * (size + (n(1f) - fades) * 0.25f))
        val size1 = doc.let(press * wide + (n(1f) - press) * size)
    }

    /** Picture [id] with its middle at [x],[y], [r] px from there to its edge times [size], and [share] of it to be seen. Its sums are made now, and it is drawn when called. */
    private fun LiveDrawing.shown(id: Int, x: Float, y: Float, r: Float, size: LiveDrawing.Sum, share: LiveDrawing.Sum, aside: LiveDrawing.Sum = n(0f)): () -> Unit {
        val x0 = let(aside + x - size * r)
        val x1 = let(aside + x + size * r)
        val y0 = let(n(y) - size * r)
        val y1 = let(size * r + y)
        return {
            color(0xFF shl 24)
            alpha(share)
            picture(id, x0, y0, x1, y1)
        }
    }

    /** One of the icons, as a picture that lies px on px while it stands still. */
    private fun LiveDrawing.glyph(
        g: MusicGlyphs.Glyph, s: MusicLayout.Spot, px: Float, color: Int, size: LiveDrawing.Sum, share: LiveDrawing.Sum, aside: LiveDrawing.Sum = n(0f), mirrored: Boolean = false,
    ): () -> Unit {
        val r = ceil(24f * s.size * px)
        val x = (s.x * px).roundToInt().toFloat()
        val y = (s.y * px).roundToInt().toFloat()
        val b = Bitmap.createBitmap(2 * r.toInt(), 2 * r.toInt(), Bitmap.Config.ARGB_8888)
        MusicGlyphs.draw(Canvas(b), g, r + s.x * px - x, r + s.y * px - y, s.size * px, color, mirrored)
        return shown(sent(b), x, y, r, size, share, aside)
    }

    /** How large the light under a finger is, in dp, and round Play of its radius; and from how far a skipped song's arrow comes back. */
    private const val LIGHT_DP = 150f
    private const val PLAY_LIGHT = 3.26f
    private const val COMES = 14f

    private val LIGHT by lazy {
        Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawCircle(80f, 80f, 80f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(80f, 80f, 80f, intArrayOf(0x4DFFFFFF, 0x26FFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP)
            })
        }
    }

    private fun LiveDrawing.sent(b: Bitmap) =
        picture(b.width, b.height, ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray())

    private fun tinted(b: Bitmap, color: Int): Bitmap = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888).also {
        Canvas(it).drawBitmap(if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b, 0f, 0f, Paint().apply { colorFilter = LightingColorFilter(color, 0) })
    }
}
