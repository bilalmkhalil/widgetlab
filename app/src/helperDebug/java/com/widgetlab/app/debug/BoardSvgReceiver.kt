package com.widgetlab.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.*
import com.widgetlab.app.engine.data.BoardJson
import com.widgetlab.app.engine.data.ClocksData
import com.widgetlab.app.engine.data.ClocksProvider
import com.widgetlab.app.engine.data.TogglesData
import com.widgetlab.app.engine.model.Element
import com.widgetlab.app.engine.model.GraphicKind
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.render.BoardPainter
import com.widgetlab.app.engine.render.PhoneFonts
import com.widgetlab.app.engine.render.ResolvedPalette
import com.widgetlab.app.engine.render.WidgetRenderer
import java.io.File
import java.util.Locale

/**
 * Debug builds only: writes what [BoardPainter] draws as SVG, in files/svg, so the design canvas
 * can show the app's own drawing rather than a copy of it that drifts. Run it after any change to
 * the boards and rebuild the canvas from the files (tools/build_boards.py).
 */
class BoardSvgReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            val dir = File(context.filesDir, "svg").apply { mkdirs() }
            try {
                val kinds = mapOf(
                    "hours" to GraphicKind.HOURS, "countdown" to GraphicKind.COUNTDOWN, "next_up" to GraphicKind.NEXT_UP,
                    "data_usage" to GraphicKind.DATA_USAGE, "net_speed" to GraphicKind.NET_SPEED,
                    "world_clock" to GraphicKind.WORLD_CLOCK, "toggles" to GraphicKind.TOGGLES, "month_dots" to GraphicKind.MONTH, "month_flip" to GraphicKind.MONTH_FLIP,
                )
                for ((id, samples) in BoardSheetReceiver.samples()) if (id in kinds) (if (id == "toggles") switches(samples) else samples.map { it.second }).forEachIndexed { i, json ->
                    for (mode in listOf("dark", "light", "blur")) for ((size, px) in listOf("4x2" to 1050f, "2x2" to 478f)) {
                        val name = "${id}_${i}_${mode}_$size"
                        val w = px / 506f * BoardPainter.TWO
                        val c = SvgCanvas(name)
                        val pal: ResolvedPalette = WidgetRenderer.boardPalette(context, id, mode)
                        BoardPainter(c, w, BoardPainter.TWO, pal, mode == "blur", oneRow = false).draw(kinds.getValue(id), json)
                        File(dir, "$name.svg").writeText(c.svg(w, BoardPainter.TWO))
                    }
                }
                // Month at the sizes in between too: its events come and go with the width.
                val month = BoardSheetReceiver.samples().getValue("month_dots").first().second
                for ((id, kind) in listOf("month_dots" to GraphicKind.MONTH, "month_flip" to GraphicKind.MONTH_FLIP)) for (mode in listOf("dark", "light", "blur")) for ((size, w, row) in listOf(Triple("3x2", 434.84f, false), Triple("4x1", 597.63f, true), Triple("3x1", 434.84f, true), Triple("2x1", 272.06f, true))) {
                    val name = "${id}_0_${mode}_$size"
                    val h = if (row) BoardPainter.ONE else BoardPainter.TWO
                    val c = SvgCanvas(name)
                    BoardPainter(c, w, h, WidgetRenderer.boardPalette(context, id, mode), mode == "blur", oneRow = row).draw(kind, month)
                    File(dir, "$name.svg").writeText(c.svg(w, h))
                }
                // Network speed's other styles the same way: moving fast, and with nothing to connect to.
                val speeds = BoardSheetReceiver.samples().getValue("speed_hud")
                for ((_, design) in Presets.speedStyles.drop(1)) for ((i, json) in listOf(speeds.first(), speeds.last()).map { it.second }.withIndex()) for (mode in listOf("dark", "light", "blur"))
                    for ((size, w, row) in listOf(Triple("4x2", 597.63f, false), Triple("3x2", 434.84f, false), Triple("2x2", 272.06f, false), Triple("4x1", 597.63f, true), Triple("3x1", 434.84f, true), Triple("2x1", 272.06f, true))) {
                        val name = "${design.id}_${i}_${mode}_$size"
                        val h = if (row) BoardPainter.ONE else BoardPainter.TWO
                        val c = SvgCanvas(name)
                        BoardPainter(c, w, h, WidgetRenderer.boardPalette(context, design.id, mode), mode == "blur", oneRow = row)
                            .draw((design.root as Element.Column).children.filterIsInstance<Element.Graphic>().first().kind, json)
                        File(dir, "$name.svg").writeText(c.svg(w, h))
                    }
                val clocks = (Presets.clockStyles + Presets.weatherClockStyles).map { it.second } + Presets.find("city_clock")!!
                for (design in clocks) for (mode in listOf("dark", "light", "blur")) for ((size, px) in listOf("4x2" to 1050f, "2x2" to 478f)) {
                    val name = "${design.id}_0_${mode}_$size"
                    val w = px / 506f * BoardPainter.TWO
                    val c = SvgCanvas(name)
                    val painter = BoardPainter(c, w, BoardPainter.TWO, WidgetRenderer.boardPalette(context, design.id, mode), mode == "blur", oneRow = false)
                    painter.draw((design.root as Element.Column).children.filterIsInstance<Element.Graphic>().first().kind, ClocksData.sampleValues.getValue(ClocksProvider.KEY))
                    File(dir, "$name.svg").writeText(c.svg(w, BoardPainter.TWO))
                }
                File(dir, "done.txt").writeText("ok")
            } catch (t: Throwable) {
                File(dir, "done.txt").writeText(t.stackTraceToString())
            } finally {
                pending.finish()
            }
        }.start()
    }
}

/** Every state each switch can be in, plain (0 to 2) then with names under the circles (3 to 5). */
private fun switches(samples: List<Pair<String, String>>): List<String> {
    val s = TogglesData.serializer()
    val base = BoardJson.decodeFromString(s, samples.first().second)
    return listOf(false, true).flatMap { names ->
        (0..2).map { v ->
            val items = base.items.map { t ->
                val value = if (t.key == "sound") v else minOf(v, 1)
                t.copy(value = value, state = (if (t.key == "sound") listOf("Ring", "Vibrate", "Silent") else listOf("Off", "On"))[value])
            }
            BoardJson.encodeToString(s, base.copy(items = items, names = names))
        }
    }
}

/** A canvas that writes down the few things the boards draw with, as SVG. */
private class SvgCanvas(private val id: String) : Canvas(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)) {
    private class Level { val out = StringBuilder(); var opens = 0; var mark = 0; var soft = false }

    private val levels = ArrayDeque<Level>().apply { add(Level()) }
    private val defs = StringBuilder()
    private var n = 0

    private val out get() = levels.last().out
    private fun next() = "${id.replace('_', '-')}-${n++}"
    private fun f(v: Float) = String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.').let { if (it == "-0") "0" else it }
    private fun hex(c: Int) = String.format("#%06X", c and 0xFFFFFF)
    private fun alpha(c: Int, name: String) = Color.alpha(c).let { if (it == 255) "" else " $name=\"${f(it / 255f)}\"" }

    fun svg(w: Float, h: Float) = "<svg width=\"${f(w)}\" height=\"${f(h)}\" viewBox=\"0 0 ${f(w)} ${f(h)}\" style=\"display: block\" font-family=\"Roboto, sans-serif\" aria-hidden=\"true\">" +
        (if (defs.isEmpty()) "" else "<defs>$defs</defs>") + levels.first().out + "</svg>"

    private fun open(tag: String) = levels.last().run { out.append(tag); opens++; mark = out.length }

    override fun save(): Int { levels.add(Level()); return super.save() }
    override fun saveLayer(bounds: RectF?, paint: Paint?): Int { levels.add(Level()); return super.save() }
    override fun saveLayerAlpha(l: Float, t: Float, r: Float, b: Float, alpha: Int): Int {
        levels.add(Level())
        open("<g opacity=\"${f(alpha / 255f)}\">")
        return super.save()
    }
    override fun saveLayerAlpha(bounds: RectF?, alpha: Int): Int = saveLayerAlpha(0f, 0f, 0f, 0f, alpha)
    override fun restore() {
        val l = levels.removeLast()
        repeat(l.opens) { l.out.append("</g>") }
        if (l.soft) {
            val k = next()
            defs.append("<filter id=\"$k\" filterUnits=\"userSpaceOnUse\" x=\"-50\" y=\"-50\" width=\"900\" height=\"500\"><feGaussianBlur stdDeviation=\"6\"></feGaussianBlur></filter>")
            out.append("<g filter=\"url(#$k)\">").append(l.out).append("</g>")
        } else out.append(l.out)
        super.restore()
    }
    override fun translate(dx: Float, dy: Float) { open("<g transform=\"translate(${f(dx)} ${f(dy)})\">"); super.translate(dx, dy) }
    override fun scale(sx: Float, sy: Float) { if (sx != 1f || sy != 1f) open("<g transform=\"scale(${String.format(Locale.US, if (sx == sy) "%.4f" else "%.4f %.4f", sx, sy)})\">"); super.scale(sx, sy) }
    override fun rotate(degrees: Float) { open("<g transform=\"rotate(${f(degrees)})\">"); super.rotate(degrees) }
    override fun clipRect(l: Float, t: Float, r: Float, b: Float): Boolean {
        val k = next()
        defs.append("<clipPath id=\"$k\"><rect x=\"${f(l)}\" y=\"${f(t)}\" width=\"${f(r - l)}\" height=\"${f(b - t)}\"></rect></clipPath>")
        open("<g clip-path=\"url(#$k)\">")
        return true
    }

    /** Everything drawn on this level so far, seen only through [inner]. */
    private fun mask(inner: String) {
        val k = next()
        defs.append("<mask id=\"$k\" maskUnits=\"userSpaceOnUse\" x=\"-50\" y=\"-50\" width=\"900\" height=\"500\">$inner</mask>")
        levels.last().run { out.insert(mark, "<g mask=\"url(#$k)\">"); out.append("</g>") }
    }

    private fun field(o: Any, name: String): Any? = o.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(o)

    private fun gradient(s: LinearGradient): String {
        val k = next()
        val colors = (field(s, "mColorLongs") as LongArray).map { Color.toArgb(it) }
        val stops = field(s, "mPositions") as FloatArray? ?: FloatArray(colors.size) { it / (colors.size - 1f) }
        fun at(name: String) = f(field(s, name) as Float)
        fun stop(o: Float, c: Int) = "<stop offset=\"${f(o)}\" stop-color=\"${hex(c)}\"${alpha(c, "stop-opacity")}></stop>"
        defs.append("<linearGradient id=\"$k\" gradientUnits=\"userSpaceOnUse\" x1=\"${at("mX0")}\" y1=\"${at("mY0")}\" x2=\"${at("mX1")}\" y2=\"${at("mY1")}\">${colors.indices.joinToString("") { stop(stops[it], colors[it]) }}</linearGradient>")
        return "url(#$k)"
    }

    private fun radial(s: RadialGradient): String {
        val k = next()
        val colors = (field(s, "mColorLongs") as LongArray).map { Color.toArgb(it) }
        val stops = field(s, "mPositions") as FloatArray? ?: FloatArray(colors.size) { it / (colors.size - 1f) }
        fun at(name: String) = f(field(s, name) as Float)
        defs.append("<radialGradient id=\"$k\" gradientUnits=\"userSpaceOnUse\" cx=\"${at("mX")}\" cy=\"${at("mY")}\" r=\"${at("mRadius")}\">${colors.indices.joinToString("") { "<stop offset=\"${f(stops[it])}\" stop-color=\"${hex(colors[it])}\"${alpha(colors[it], "stop-opacity")}></stop>" }}</radialGradient>")
        return "url(#$k)"
    }

    private fun style(p: Paint): String {
        val s = p.shader
        // A light thrown by a shape is drawn in a layer of its own, which is blurred as one.
        if (p.maskFilter != null) levels.last().soft = true
        if (s is RadialGradient) return " fill=\"${radial(s)}\""
        if (s is LinearGradient) return gradient(s).let {
            if (p.style == Paint.Style.STROKE) " fill=\"none\" stroke=\"$it\" stroke-width=\"${f(p.strokeWidth)}\"" else " fill=\"$it\""
        }
        return if (p.style == Paint.Style.STROKE) " fill=\"none\" stroke=\"${hex(p.color)}\"${alpha(p.color, "stroke-opacity")} stroke-width=\"${f(p.strokeWidth)}\" stroke-linecap=\"${p.strokeCap.name.lowercase()}\" stroke-linejoin=\"${p.strokeJoin.name.lowercase()}\""
        else " fill=\"${hex(p.color)}\"${alpha(p.color, "fill-opacity")}"
    }

    private fun data(path: Path): String {
        val d = StringBuilder()
        val q = FloatArray(8)
        val it = path.pathIterator
        while (it.hasNext()) when (it.next(q, 0)) {
            PathIterator.VERB_MOVE -> d.append("M${f(q[0])} ${f(q[1])}")
            PathIterator.VERB_LINE -> d.append("L${f(q[2])} ${f(q[3])}")
            PathIterator.VERB_QUAD -> d.append("Q${f(q[2])} ${f(q[3])} ${f(q[4])} ${f(q[5])}")
            PathIterator.VERB_CONIC -> {
                val m = 4f / 3f * q[6] / (1 + q[6])
                fun to(i: Int, e: Int) = f(q[e] + m * (q[i] - q[e]))
                d.append("C${to(2, 0)} ${to(3, 1)} ${to(2, 4)} ${to(3, 5)} ${f(q[4])} ${f(q[5])}")
            }
            PathIterator.VERB_CUBIC -> d.append("C${f(q[2])} ${f(q[3])} ${f(q[4])} ${f(q[5])} ${f(q[6])} ${f(q[7])}")
            PathIterator.VERB_CLOSE -> d.append("Z")
        }
        return d.toString()
    }

    override fun drawPath(path: Path, paint: Paint) {
        if (paint.xfermode != null) {
            return mask("<rect x=\"-50\" y=\"-50\" width=\"900\" height=\"500\" fill=\"#FFFFFF\"></rect><path d=\"${data(path)}\" fill=\"none\" stroke=\"#000000\" stroke-width=\"${f(paint.strokeWidth)}\" stroke-linecap=\"round\"></path>")
        }
        if (paint.pathEffect != null) {
            // The dashes themselves, as shapes: a dash pattern cannot be read back off a paint.
            val dashes = Path().also { paint.getFillPath(path, it) }
            out.append("<path d=\"${data(dashes)}\" fill=\"${hex(paint.color)}\"${alpha(paint.color, "fill-opacity")}></path>")
        } else out.append("<path d=\"${data(path)}\"${style(paint)}></path>")
    }
    override fun drawLine(x0: Float, y0: Float, x1: Float, y1: Float, paint: Paint) = drawPath(Path().apply { moveTo(x0, y0); lineTo(x1, y1) }, paint)
    override fun drawArc(oval: RectF, start: Float, sweep: Float, center: Boolean, paint: Paint) = drawPath(Path().apply { arcTo(oval, start, sweep, true) }, paint)
    override fun drawCircle(x: Float, y: Float, r: Float, paint: Paint) { out.append("<circle cx=\"${f(x)}\" cy=\"${f(y)}\" r=\"${f(r)}\"${style(paint)}></circle>") }
    override fun drawRoundRect(r: RectF, rx: Float, ry: Float, paint: Paint) { out.append("<rect x=\"${f(r.left)}\" y=\"${f(r.top)}\" width=\"${f(r.width())}\" height=\"${f(r.height())}\" rx=\"${f(rx)}\"${style(paint)}></rect>") }
    override fun drawRect(r: RectF, paint: Paint) = drawRect(r.left, r.top, r.right, r.bottom, paint)
    override fun drawRect(l: Float, t: Float, r: Float, b: Float, paint: Paint) {
        val rect = "<rect x=\"${f(l)}\" y=\"${f(t)}\" width=\"${f(r - l)}\" height=\"${f(b - t)}\"${style(paint)}></rect>"
        if (paint.xfermode != null) mask(rect) else out.append(rect)
    }
    override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
        val anchor = when (paint.textAlign) { Paint.Align.CENTER -> " text-anchor=\"middle\""; Paint.Align.RIGHT -> " text-anchor=\"end\""; else -> "" }
        val ls = if (paint.letterSpacing != 0f) " letter-spacing=\"${f(paint.letterSpacing * paint.textSize)}\"" else ""
        val s = text.replace("&", "&amp;").replace("<", "&lt;")
        // Set narrower, round the point it is drawn from.
        val thin = if (paint.textScaleX != 1f) " transform=\"translate(${f(x)} 0) scale(${f(paint.textScaleX)} 1) translate(${f(-x)} 0)\"" else ""
        val mono = paint.typeface === PhoneFonts.mono
        val face = if (mono) " font-family=\"Roboto Mono, monospace\"" else if (paint.typeface === PhoneFonts.roman) " font-family=\"Noto Serif, serif\"" else ""
        // It has one weight; the line round its letters says which it stands for.
        val weight = if (!mono) paint.typeface?.weight ?: 400 else if (paint.strokeWidth > paint.textSize * 0.03f) 700 else 500
        out.append("<text$thin$face x=\"${f(x)}\" y=\"${f(y)}\" font-size=\"${f(paint.textSize)}\" font-weight=\"$weight\"$anchor$ls${style(paint)}>$s</text>")
    }
}
