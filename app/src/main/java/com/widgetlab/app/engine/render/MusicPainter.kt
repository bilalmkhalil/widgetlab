package com.widgetlab.app.engine.render

import com.widgetlab.app.engine.trAbout
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LightingColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.text.TextUtils
import android.util.Base64
import androidx.core.graphics.PathParser
import com.widgetlab.app.engine.data.CoverColors
import com.widgetlab.app.engine.data.MusicData
import com.widgetlab.app.engine.render.BoardPainter.Companion.CAP
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import java.util.Locale

/**
 * Where everything on the Music widget goes, in the boards' own units. Shared by the drawing and
 * by the Home screen, which lays the moving parts and the tappable views over it.
 *
 * On two rows, three cells wide or more, these are ColorOS 17's music alert's own measures, taken
 * from a recording of one: 288 units are 506 of the phone's px, the height of both.
 *
 * [d] is what plays: from an hour on its times take more room, and the bar is that much shorter.
 */
internal class MusicLayout(val w: Float, val two: Boolean, d: MusicData? = null) {
    /** A button: what it does, its middle, how far from there it still takes the tap, and how large its icon is, of the alert's. */
    class Spot(val key: String, val x: Float, val y: Float, val reach: Float, val size: Float = 1f)

    private val wide = w >= 520f
    private val narrow = w < 400f
    /** Laid out as the alert is. */
    val full = two && !narrow
    /** The 2x2, laid out as the music tile of ColorOS's control panel: no bar, and no disc round Play. */
    val panel = two && narrow
    /** The bar shows from three cells on two rows and four on one; the smaller ones have the song alone (the user's choice). */
    val bar = full || !two && wide

    val h = if (two) BoardPainter.TWO else BoardPainter.ONE
    val pad = when { full -> 31.3f; two -> 27.3f; else -> 16f }

    /** The cover's side, or 0 on the 2x1, where the cover is the button instead. */
    val cover = when { full -> 87.7f; two -> 82.7f; narrow -> 0f; else -> 78f }
    val coverR = if (two) 20f else 18f
    /** The player's own icon, in the far corner. */
    val badge = if (full) 47.8f else 0f
    val badgeR = 12.5f
    /** The round button's radius. */
    val r = if (full) 41.8f else 38f
    val buttons: List<Spot> = when {
        full -> (if (wide) 125f else 100f).let { d ->
            listOf(
                Spot("play", w / 2f, 217.2f, r), Spot("prev", w / 2f - d, 217.2f, 40f), Spot("next", w / 2f + d, 217.2f, 40f),
                Spot("out", w - if (wide) 74.3f else 53f, 217.2f, if (wide) 40f else 32f),
            )
        }
        two -> listOf(
            Spot("play", w / 2f, 239f, 42f, 0.85f), Spot("prev", 50.5f, 239f, 42f, 0.95f), Spot("next", w - 50.5f, 239f, 42f, 0.95f),
            Spot("out", w - 51.5f, 50f, 34f),
        )
        wide -> listOf(Spot("play", w - 104f, 55f, r, 0.92f), Spot("prev", w - 173f, 55f, 31f, 0.92f), Spot("next", w - 35f, 55f, 31f, 0.92f))
        else -> listOf(Spot("play", w - pad - r, 55f, r, 0.92f))
    }

    val textX = when { full -> 131.2f; panel -> pad; cover > 0f -> pad + cover + 16f; else -> 24f }
    /** Where the song's name has to end. */
    val textEnd = when {
        full -> w - pad - badge - 12f
        two -> w - pad
        else -> buttons.minOf { it.x - if (it.key == "play") r else 16f } - 14f
    }
    /** Title, artist: how large, and the lines they stand on. */
    val title = when { full -> 32.6f; panel -> 29.3f; wide -> 25f; else -> 24f }
    val artist = when { full -> 28.4f; panel -> 25.8f; wide -> 22f; else -> 21f }
    val titleY = when { full -> 66.6f; panel -> 159.5f; bar -> 37.5f; else -> 48.5f }
    val artistY = when { full -> 113.3f; panel -> 195.5f; bar -> 66f; else -> 77f }
    /** With nothing playing there is one line, as large as the title, in the middle of where the two stand. */
    val idleY = when { full -> 86.8f; panel -> 176f; bar -> 52f; else -> 63.6f }

    /** The bar: its middle, its two ends, and the times, which stand on [timeY] at the tile's own padding. */
    val barY = when { full -> 149.7f; else -> 86f }
    val time = 20.6f
    // The alert's own places are for times under an hour. A song's bar has the room for its last
    // second from the start, as it can't move while the song runs; a stream's has it for the time now.
    val barX = when { full -> 95f + more(d?.run { if (length > 0) length else at } ?: 0); else -> textX }
    val barEnd = when { full -> w - 95f - more(d?.length ?: 0); else -> textEnd }
    val timeY = 157.2f
    /** How large the light behind the bar is, of COUI-Kit's. */
    val light = if (two) 1f else 0.62f

    /** How much wider the time [s] is than one under an hour, whatever its digits. */
    private fun more(s: Int): Float {
        if (s < HOUR) return 0f
        val p = Paint().apply {
            // Measured large: font measures come in whole px.
            textSize = time * 10f
            typeface = Typeface.create(Typeface.DEFAULT, 400, false)
        }
        fun wide(s: Int) = p.measureText(clock(s).replace(Regex("\\d"), "0")) / 10f
        return wide(s) - wide(0)
    }

    companion object {
        private const val HOUR = 3600
        /** The next time after [s], in seconds, that is a digit longer. */
        fun longer(s: Int) = if (s < HOUR) HOUR else generateSequence(HOUR * 10) { it * 10 }.first { it > s }

        fun clock(s: Int): String =
            if (s >= 3600) "%d:%02d:%02d".format(Locale.US, s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(Locale.US, s / 60, s % 60)

        fun end(d: MusicData) = if (d.length > 0 || d.idle) clock(d.length) else trAbout("short", "Live")

        /** One of COUI-Kit's px in the boards' units: the phone draws 506 px over 288 of these. */
        const val KIT = 288f / 506f
    }
}

/** The Music widget's colours, on live blur ([clear]), on a dark tile or on a light one, or of Dynamic Color's [tones]. */
internal class MusicInk(clear: Boolean, light: Boolean, colors: CoverColors, tones: Tones? = null, /** Whether it is on live blur, which alone has light along its edges. */ val lit: Boolean = clear) {
    val main = tones?.fg ?: if (light) 0xFF141416.toInt() else Color.WHITE
    val icon = tones?.fg ?: if (light) 0xFF141416.toInt() else 0xFFF0F1F3.toInt()
    /** The artist and the times. */
    val soft = tones?.fg2 ?: when { clear -> 0xA8FFFFFF.toInt(); light -> 0xFF6E6E76.toInt(); else -> 0xFF9A9A9E.toInt() }
    val track = tones?.run { over(accent, 0.24f) } ?: when { clear -> 0x38FFFFFF; light -> 0xFFDCDCE1.toInt(); else -> 0xFF3D3D3D.toInt() }
    /** On live blur a pale grey: the alert blurs what is behind its button once more, and this takes as much from it. */
    val button = tones?.quiet ?: when { clear -> 0x42B9B9BB; light -> 0xFFECECF0.toInt(); else -> 0xFF3A3A3C.toInt() }
    /** The empty player, measured on the control panel's: its words, its cover, and what has nothing to do. */
    val idle = main and 0xFFFFFF or (0x85 shl 24)
    val empty = if (clear) 0x1FFFFFFF else button
    val off = icon and 0xFFFFFF or (0x38 shl 24)
    val bar = tones?.accent ?: if (light) colors.lightBar else colors.bar
    val glow = tones?.shine ?: if (light) colors.lightGlow else colors.glow
    /** The light that spreads under a finger: white, which a white tile would swallow. */
    val touch = tones?.accent ?: if (light) 0xFF9A9AA4.toInt() else Color.WHITE
    /** What the bar runs into at its tip while it plays. */
    val tip = tones?.accent ?: if (light) colors.lightTip else Color.WHITE
    /** Whether the light is added to what is behind it, as COUI-Kit does. On white there would be nothing to see. */
    val adds = !light
}

/**
 * The Music widget, drawn like ColorOS 17's music alert on [BoardPainter]'s canvas: the bar, the
 * light behind its tip and the light along the tile's edge are all in the cover's own colour. The
 * light behind the bar is COUI-Kit's (see [ConicLight]). Paused, it goes out.
 *
 * [still] draws only what never moves. On the Home screen the rest is laid over it as views of
 * their own, so that the phone itself can move them (see MusicViews).
 */
internal class MusicPainter(private val b: BoardPainter, private val d: MusicData, private val still: Boolean = false) {
    private val c = b.c
    private val w = b.w
    private val h = b.h
    private val at = MusicLayout(w, b.two, d)
    private val ink = MusicInk(b.clear, b.light, d.colors, b.tones, b.onBlur)

    fun draw() {
        if (!still) {
            if (!d.idle && ink.lit) {
                val light = MusicLight.edge(w, h, b.corner, b.u, d.playing)
                c.drawBitmap(light, null, RectF(0f, 0f, w, h), Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = LightingColorFilter(ink.glow, 0) })
            }
            if (at.bar) progress()
            song()
        }
        if (at.badge > 0f && d.player.isNotEmpty()) {
            picture(c, d.player, RectF(w - at.pad - at.badge, at.pad, w - at.pad, at.pad + at.badge), at.badgeR) {}
        }
        controls()
    }

    private fun progress() {
        val y = at.barY
        val tp = b.paint(at.time, 400, if (d.idle) ink.idle else ink.soft)
        if (at.full) {
            c.drawText(MusicLayout.clock(d.at), at.pad, at.timeY, tp)
            tp.textAlign = Paint.Align.RIGHT
            c.drawText(MusicLayout.end(d), w - at.pad, at.timeY, tp)
        }
        val x0 = at.barX
        val x1 = at.barEnd
        val long = x1 - x0
        val tip = x0 + long * d.part
        if (d.playing && d.part > 0f) ConicLight.draw(c, tip, y, ink.glow, long * d.part, MusicLayout.KIT * at.light, b.u, ink.adds)
        b.box(x0, y - 4f, long, 8f, 4f, ink.track)
        if (d.part <= 0f) return
        c.save()
        c.clipPath(Path().apply { addRoundRect(RectF(x0, y - 4f, x1, y + 4f), 4f, 4f, Path.Direction.CW) })
        // Pushed out from the left: its tip is flat at first and round once it is as long as it is thick.
        val done = RectF(min(x0, tip - 8f), y - 4f, tip, y + 4f)
        val r = min(1f, (tip - x0) / 8f).let { it * it * 4f }
        c.drawRoundRect(done, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink.bar })
        if (d.playing) {
            // As COUI-Kit's bar has it: the last fifth of its whole length runs into the light.
            val lit = long * min(d.part, LIT)
            c.drawRoundRect(done, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(tip - lit, 0f, tip, 0f, b.fade(ink.tip, 0f), ink.tip, Shader.TileMode.CLAMP)
            })
        }
        c.restore()
    }

    private fun song() {
        if (at.cover > 0f) cover(c, d, RectF(at.pad, at.pad, at.pad + at.cover, at.pad + at.cover), at.coverR, ink)
        if (d.idle) return line(d.artist, at.idleY, at.title, 400, ink.idle)
        line(d.title, at.titleY, at.title, 500, ink.main)
        line(d.artist, at.artistY, at.artist, 400, ink.soft)
    }

    /** One line of words. Too long, it runs out at its end instead of being cut. */
    private fun line(s: String, base: Float, size: Float, weight: Int, color: Int) {
        if (s.isEmpty()) return
        val tp = b.paint(size, weight, color, SPACING)
        val x = at.textX
        val end = at.textEnd
        if (tp.measureText(s) <= end - x) {
            c.drawText(s, x, base, tp)
            return
        }
        if (at.panel) {
            c.drawText(TextUtils.ellipsize(s, tp, end - x, TextUtils.TruncateAt.END).toString(), x, base, tp)
            return
        }
        val area = RectF(x - 4f, base - size * 1.2f, end, base + size * 0.5f)
        c.saveLayer(area, null)
        c.drawText(s, x, base, tp)
        c.drawRect(area, Paint().apply {
            shader = LinearGradient(end - 34f, 0f, end, 0f, Color.WHITE, 0x00FFFFFF, Shader.TileMode.CLAMP)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        })
        c.restore()
    }

    private fun controls() {
        for (s in at.buttons) when (s.key) {
            "prev" -> if (!still) glyph(MusicGlyphs.SKIP, s, if (d.idle) ink.off else ink.icon, mirrored = true)
            "next" -> if (!still) glyph(MusicGlyphs.SKIP, s, if (d.idle) ink.off else ink.icon)
            "out" -> if (!still) glyph(MusicGlyphs.out(d), s, if (d.idle) ink.off else ink.icon)
            else -> {
                val disc = RectF(s.x - at.r, s.y - at.r, s.x + at.r, s.y + at.r)
                val plain = {
                    b.dot(s.x, s.y, at.r, ink.button)
                    // Flat on a tile; on live blur with the alert's own light round it.
                    if (ink.lit) shine(c, s.x, s.y, at.r)
                }
                if (at.panel) Unit else if (at.cover > 0f || d.cover.isEmpty()) plain() else {
                    picture(c, d.cover, disc, at.r, plain)
                    b.dot(s.x, s.y, at.r, 0x75000000)
                }
                if (!still) glyph(if (d.playing) MusicGlyphs.PAUSE else MusicGlyphs.PLAY, s, onDisc(at, d, ink))
            }
        }
    }

    private fun glyph(g: MusicGlyphs.Glyph, s: MusicLayout.Spot, color: Int, mirrored: Boolean = false) =
        MusicGlyphs.draw(c, g, s.x, s.y, s.size, color, mirrored)

    companion object {
        const val SPACING = -0.0125f
        /** How much of the bar's whole length runs into the light at its tip. */
        const val LIT = 0.2f

        /**
         * The light on the live alert's round button, measured on the phone: a line of 3 px along its
         * edge, brightest at the top and the bottom and gone at the sides, and a glow inside that
         * grows towards the edge everywhere but at the top.
         */
        fun shine(c: Canvas, x: Float, y: Float, r: Float) {
            fun white(a: Float) = (a * 255f).roundToInt() shl 24 or 0xFFFFFF
            val box = RectF(x - r, y - r, x + r, y + r)
            c.saveLayer(box, null)
            val steps = FloatArray(9) { it / 8f }
            // So faint that its steps would show as rings.
            c.drawCircle(x, y, r, Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                shader = RadialGradient(x, y, r, IntArray(9) { white(0.10f * ((steps[it] - 0.4f) / 0.6f).coerceAtLeast(0f).pow(1.6f)) }, steps, Shader.TileMode.CLAMP)
            })
            c.drawRect(box, Paint(Paint.DITHER_FLAG).apply {
                shader = LinearGradient(0f, y - r, 0f, y + r, intArrayOf(0x00FFFFFF, 0x99FFFFFF.toInt(), Color.WHITE), floatArrayOf(0.05f, 0.5f, 1f), Shader.TileMode.CLAMP)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            })
            c.restore()
            // Clockwise from the right, every 30 degrees.
            val round = floatArrayOf(0.015f, 0.05f, 0.155f, 0.175f, 0.155f, 0.05f, 0.015f, 0.01f, 0.09f, 0.2f, 0.09f, 0.01f, 0.015f)
            val wide = 3f * MusicLayout.KIT
            c.drawCircle(x, y, r - wide / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = wide
                shader = SweepGradient(x, y, IntArray(round.size) { white(round[it]) }, null)
            })
        }

        /** The round button's icon: white on the 2x1, where the button is the cover itself; faint with nothing to play. */
        fun onDisc(at: MusicLayout, d: MusicData, ink: MusicInk) = if (d.idle) ink.off else if (at.cover > 0f || d.cover.isEmpty()) ink.icon else Color.WHITE

        /** The cover, or a note where a song has none. */
        fun cover(c: Canvas, d: MusicData, box: RectF, r: Float, ink: MusicInk) = picture(c, d.cover, box, r) {
            c.drawPath(Path().apply { OplusSmooth.addSmoothRoundRect(this, box, r) }, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink.empty })
            MusicGlyphs.draw(c, MusicGlyphs.NOTE, box.centerX(), box.centerY(), box.width() / 44f, ink.off)
        }

        private fun picture(c: Canvas, data: String, box: RectF, r: Float, orElse: () -> Unit) {
            val bmp = if (data.isEmpty()) null else decoded(data)
            if (bmp == null) return orElse()
            c.drawPath(
                Path().apply { if (r >= box.width() / 2f) addOval(box, Path.Direction.CW) else OplusSmooth.addSmoothRoundRect(this, box, r) },
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    shader = android.graphics.BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                        setLocalMatrix(Matrix().apply { setRectToRect(RectF(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat()), box, Matrix.ScaleToFit.FILL) })
                    }
                },
            )
        }

        /** The pictures of the last few songs, unpacked. */
        private val unpacked = object : LinkedHashMap<String, Bitmap?>(8, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap?>) = size > 8
        }

        private fun decoded(data: String): Bitmap? = synchronized(unpacked) {
            unpacked.getOrPut(data) {
                runCatching { Base64.decode(data, Base64.NO_WRAP).let { BitmapFactory.decodeByteArray(it, 0, it.size) } }.getOrNull()
            }
        }
    }
}

/**
 * The alert's own icons, redrawn from a recording of it to the px. The same shapes are in the
 * helper's `ic_music_*` drawables, for the ones that move.
 */
internal object MusicGlyphs {
    /** [fill] is filled and gone round with a line [round] wide, which rounds its corners; [lines] are drawn [stroke] wide, and [faint] shows through. */
    class Glyph(fill: String?, val round: Float, lines: String? = null, val stroke: Float = 0f, faint: String? = null) {
        val faint: Path? by lazy { faint?.let(PathParser::createPathFromPathData) }
        val fill: Path? by lazy { fill?.let(PathParser::createPathFromPathData) }
        val lines: Path? by lazy { lines?.let(PathParser::createPathFromPathData) }
    }

    val PLAY = Glyph("M-12.2 -14.6L14.8 0L-12.2 14.6Z", 4f)
    val PAUSE = Glyph("M-14.3 -17.1H-6.5V17.1H-14.3ZM6.5 -17.1H14.3V17.1H6.5Z", 2.6f)
    val SKIP = Glyph("M-13.15 -11.7L5.5 0L-13.15 11.7ZM12.3 -13.2H14.05V13.2H12.3Z", 3.2f)
    val OUT = Glyph(
        "M0 9.4L9.8 17.2Q5.4 20 0 20Q-5.4 20 -9.8 17.2Z", 3f,
        "M-14.63 13.64A20 20 0 1 1 14.63 13.64M-8.78 8.18A12 12 0 1 1 8.78 8.18M3.95 0A3.95 3.95 0 1 1 -3.95 0A3.95 3.95 0 1 1 3.95 0Z", 2.9f,
    )
    /** Earbuds, as the control panel shows them while they are what is heard. */
    val BUDS = Glyph(
        "M-6.07 -19.2A8.7 8.7 0 1 0 -15 -4.3A10 10 0 0 1 -6.07 -19.2ZM-11.73 -12.45A6.5 7.7 30 1 1 -0.47 -5.95A6.5 7.7 30 1 1 -11.73 -12.45ZM-6.27 -9.14A2 3.7 28 1 0 -2.73 -7.26A2 3.7 28 1 0 -6.27 -9.14ZM6 -9.3A8.7 8.7 0 1 1 14.7 5.4A10 10 0 0 0 6 -9.3ZM0.37 3.99A6.5 7.7 -30 1 1 11.63 -2.51A6.5 7.7 -30 1 1 0.37 3.99ZM2.53 2.84A2 3.7 -28 1 0 6.07 0.96A2 3.7 -28 1 0 2.53 2.84Z",
        0f, faint = "M-17.2 -2.2Q-13 0.4 -8.4 0.2V8.3A4.4 4.4 0 0 1 -17.2 8.3ZM8.4 10.2Q13 9.6 17.1 7.7V18.2A4.35 4.35 0 0 1 8.4 18.2Z",
    )
    val PHONES = Glyph("M-17 5H-12.5V14H-17ZM12.5 5H17V14H12.5Z", 4f, "M-16.4 6V-1.5A16.4 16.4 0 0 1 16.4 -1.5V6", 3f)
    /** What the sound comes from: earbuds, headphones, or the circles of the phone's own speaker. */
    fun out(d: MusicData) = when (d.out) {
        "buds" -> BUDS
        "phones" -> PHONES
        else -> OUT
    }
    /** The control panel's, on a cover 44 wide. */
    val NOTE = Glyph(
        "M-4.79 -7.4Q-4.79 -8.2 -4 -8.46L8 -12.7Q9.03 -13 9.03 -11.9V4.14H7.23V-6.6L-2.94 -3.24V8.13H-4.79Z" +
            "M-11.52 8.13A4.29 4.29 0 1 1 -2.94 8.13A4.29 4.29 0 1 1 -11.52 8.13ZM0.45 4.14A4.29 4.29 0 1 1 9.03 4.14A4.29 4.29 0 1 1 0.45 4.14Z",
        0f,
    )

    fun draw(c: Canvas, g: Glyph, x: Float, y: Float, k: Float, color: Int, mirrored: Boolean = false) {
        // In one piece: the line round a shape lies half over it, which would show through a see-through ink.
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
        c.save()
        c.translate(x, y)
        c.scale(if (mirrored) -k else k, k)
        g.fill?.let {
            p.style = if (g.round > 0f) Paint.Style.FILL_AND_STROKE else Paint.Style.FILL
            p.strokeWidth = g.round
            c.drawPath(it, p)
        }
        g.faint?.let {
            p.style = Paint.Style.FILL
            p.alpha = p.alpha / 4
            c.drawPath(it, p)
        }
        g.lines?.let {
            p.style = Paint.Style.STROKE
            p.strokeWidth = g.stroke
            c.drawPath(it, p)
        }
        c.restore()
    }
}

/**
 * The light along the tile's edge, as the alert has it: at the top no more than a thin line on the
 * outline, nearly gone down the sides, and at the bottom that line together with a glow that
 * rises behind the content. White, to be given the cover's colour, and at half the tile's size,
 * which is plenty for something this soft.
 */
internal object MusicLight {
    private const val SIZE = 0.5f

    private data class Key(val w: Int, val h: Int, val corner: Int, val playing: Boolean)

    private val made = object : LinkedHashMap<Key, Bitmap>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Bitmap>) = size > 8
    }

    /** For a tile [w] by [h] units with [corner] round corners, drawn at [res] px to the unit. */
    @Synchronized
    fun edge(w: Float, h: Float, corner: Float, res: Float, playing: Boolean): Bitmap {
        val k = res * SIZE
        val key = Key((w * k).roundToInt().coerceAtLeast(1), (h * k).roundToInt().coerceAtLeast(1), (corner * k * 4).roundToInt(), playing)
        return made.getOrPut(key) { draw(key, w, h, corner) }
    }

    private fun draw(key: Key, w: Float, h: Float, corner: Float): Bitmap {
        val strong = if (playing(key)) 1f else 0.5f
        // One row is under half as tall: its glow keeps to the same share of the tile's foot.
        val reach = if (h > 200f) 1f else 0.6f
        val px = IntArray(key.w * key.h)
        for (j in 0 until key.h) {
            val y = (j + 0.5f) / key.h * h
            val low = ((y / h - 0.6f) / 0.4f).coerceIn(0f, 1f).pow(1.6f)
            if (low <= 0f) continue
            for (i in 0 until key.w) {
                val x = (i + 0.5f) / key.w * w
                val from = inside(x, y, w, h, corner)
                if (from < 0f || from > 46f * reach) continue
                val a = 0.40f * low * exp(-(from / (6.9f * reach)).pow(1.3f)) * strong
                px[j * key.w + i] = (a * 255f).roundToInt() shl 24 or 0xFFFFFF
            }
        }
        val soft = Bitmap.createBitmap(px, key.w, key.h, Bitmap.Config.ARGB_8888)
        val out = Bitmap.createBitmap(key.w, key.h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.scale(key.w / w, key.h / h)
        val tile = Path().apply { OplusSmooth.addSmoothRoundRect(this, RectF(0f, 0f, w, h), corner) }
        c.clipPath(tile)
        c.drawBitmap(soft, null, RectF(0f, 0f, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        // The line itself: 3 px of the phone's, and as much again that fades inwards.
        for ((wide, share) in listOf(1.7f to 0.66f, 2.9f to 0.34f)) {
            c.drawPath(tile, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = wide * 2f
                fun a(v: Float) = (v * share * strong.coerceAtLeast(0.7f) * 255f).roundToInt() shl 24 or 0xFFFFFF
                shader = LinearGradient(
                    0f, 0f, 0f, h, intArrayOf(a(0.25f), a(0.22f), a(0.09f), a(0.03f), a(0.05f), a(0.14f)),
                    floatArrayOf(0f, 0.03f, 0.16f, 0.45f, 0.75f, 1f), Shader.TileMode.CLAMP,
                )
            })
        }
        return out
    }

    private fun playing(key: Key) = key.playing

    /** How far inside the tile's outline a point is. */
    private fun inside(x: Float, y: Float, w: Float, h: Float, r: Float): Float {
        val dx = max(r - x, x - (w - r))
        val dy = max(r - y, y - (h - r))
        return if (dx > 0f && dy > 0f) r - hypot(dx, dy) else r - max(dx, dy)
    }
}
