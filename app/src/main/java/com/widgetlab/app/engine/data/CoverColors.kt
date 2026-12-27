package com.widgetlab.app.engine.data

import android.graphics.Bitmap
import kotlinx.serialization.Serializable
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The colours an album cover gives the Music widget. [bar] and [glow] are for the dark tile and
 * for live blur; [lightBar], [lightGlow] and [lightTip] for the light one, where the bar runs into
 * a darker tip instead of a white one.
 */
@Serializable
data class CoverColors(val bar: Int, val glow: Int, val lightBar: Int, val lightGlow: Int, val lightTip: Int) {
    companion object {
        /** Silver, as for a grey cover: what a song without a cover gets. */
        val NONE = of(0f, 0f)

        /**
         * The soft colour ColorOS's music alert gives the same cover, measured on three of them:
         * the tone most of the cover has, however pale, and not the loudest patch on it; always
         * equally light; and never paler than a pastel. A cover without any colour gives silver.
         */
        fun of(cover: Bitmap): CoverColors {
            val all = clusters(cover)
            val whole = all.sumOf { it.count.toDouble() }.toFloat()
            var best = 0f
            var a = 0f
            var b = 0f
            for (c in all) {
                val own = hypot(c.a, c.b)
                if (own < GREY) continue
                // Everything near it in hue counts as one colour: its light and dark parts too.
                val like = all.filter { o ->
                    val chroma = hypot(o.a, o.b)
                    chroma > GREY * 0.7f && o.a * c.a + o.b * c.b > cos(ALIKE) * chroma * own
                }
                val share = like.sumOf { (it.count * seen(it.l)).toDouble() }.toFloat()
                if (share <= 0f) continue
                val x = like.sumOf { (it.count * seen(it.l) * it.a).toDouble() }.toFloat() / share
                val y = like.sumOf { (it.count * seen(it.l) * it.b).toDouble() }.toFloat() / share
                val score = share * (hypot(x, y) + 0.004f)
                if (score > best) { best = score; a = x; b = y }
            }
            // A speck of colour on a grey cover is not the cover's colour.
            return if (best < whole * 0.001f) NONE else of(hypot(a, b), atan2(b, a))
        }

        private const val GREY = 0.012f
        private const val ALIKE = 0.65f

        /** How much of a colour this light gets through: near black and near white carry a hue nobody sees. */
        private fun seen(l: Float) = ((l - 0.32f) / 0.2f).coerceIn(0f, 1f) * if (l < 0.95f) 1f else 0.25f

        private fun of(chroma: Float, hue: Float): CoverColors {
            // The least a pastel has. The eye asks more of a peach than of a pale blue.
            val pastel = 0.060f + 0.014f * cos(hue - 0.98f)
            val c = if (chroma <= 0f) 0f else ((chroma - 0.02f) * 2.6f).coerceIn(pastel, 0.146f)
            return CoverColors(
                bar = color(80f, c, hue),
                glow = color(80f, c, hue),
                lightBar = color(64f, c * 1.1f, hue),
                lightGlow = color(76f, c * 1.1f, hue),
                lightTip = color(46f, c * 1.1f, hue),
            )
        }

        // -------------------------------------------------------- the cover, in a dozen colours

        private data class Cluster(val count: Float, val l: Float, val a: Float, val b: Float)

        private const val SIDE = 32
        private const val COLORS = 12
        private const val ROUNDS = 8

        private fun clusters(cover: Bitmap): List<Cluster> {
            val small = Bitmap.createScaledBitmap(cover, SIDE, SIDE, true)
            val px = IntArray(SIDE * SIDE)
            // A hardware bitmap has no pixels to read until it is copied.
            val soft = if (small.config == Bitmap.Config.HARDWARE) small.copy(Bitmap.Config.ARGB_8888, false) else small
            soft.getPixels(px, 0, SIDE, 0, 0, SIDE, SIDE)
            val lab = px.map(::lab).sortedBy { it[0] }
            // Starting from evenly spaced ones, so the same cover always gives the same colours.
            var mid = List(COLORS) { lab[(it * 2 + 1) * lab.size / (COLORS * 2)] }
            var out = emptyList<Cluster>()
            repeat(ROUNDS) {
                val sum = Array(COLORS) { FloatArray(4) }
                for (p in lab) {
                    val at = mid.indices.minBy { i ->
                        val m = mid[i]
                        (m[0] - p[0]).pow(2) + (m[1] - p[1]).pow(2) + (m[2] - p[2]).pow(2)
                    }
                    sum[at][0] += 1f
                    for (i in 0..2) sum[at][i + 1] += p[i]
                }
                mid = sum.mapIndexed { i, s -> if (s[0] == 0f) mid[i] else FloatArray(3) { s[it + 1] / s[0] } }
                out = sum.mapIndexedNotNull { i, s -> if (s[0] == 0f) null else Cluster(s[0], mid[i][0], mid[i][1], mid[i][2]) }
            }
            return out
        }

        // -------------------------------------------------------- OKLab

        private fun lin(v: Int): Float = (v / 255f).let { if (it <= 0.04045f) it / 12.92f else ((it + 0.055f) / 1.055f).pow(2.4f) }

        private fun lab(argb: Int): FloatArray {
            val r = lin(argb shr 16 and 255)
            val g = lin(argb shr 8 and 255)
            val b = lin(argb and 255)
            val l = cbrt(0.41222147f * r + 0.53633254f * g + 0.05144599f * b)
            val m = cbrt(0.2119035f * r + 0.68069955f * g + 0.10739696f * b)
            val s = cbrt(0.08830246f * r + 0.28171884f * g + 0.6299787f * b)
            return floatArrayOf(
                0.21045426f * l + 0.7936178f * m - 0.004072047f * s,
                1.9779985f * l - 2.4285922f * m + 0.4505937f * s,
                0.025904037f * l + 0.78277177f * m - 0.80867577f * s,
            )
        }

        /** How light a colour looks, from 0 for black to 100 for white. */
        private fun tone(rgb: FloatArray): Float {
            val y = 0.2126f * rgb[0] + 0.7152f * rgb[1] + 0.0722f * rgb[2]
            return if (y > 0.008856f) 116f * cbrt(y) - 16f else y * 903.3f
        }

        private fun linear(l: Float, chroma: Float, hue: Float): FloatArray {
            val a = chroma * cos(hue)
            val b = chroma * sin(hue)
            val x = (l + 0.39633778f * a + 0.21580376f * b).pow(3)
            val y = (l - 0.105561346f * a - 0.06385417f * b).pow(3)
            val z = (l - 0.08948418f * a - 1.2914855f * b).pow(3)
            return floatArrayOf(
                4.0767417f * x - 3.3077116f * y + 0.23096994f * z,
                -1.268438f * x + 2.6097574f * y - 0.34131938f * z,
                -0.0041960863f * x - 0.7034186f * y + 1.7076147f * z,
            )
        }

        /** The colour that looks this light, at this colourfulness and hue; less colourful if a screen has no such one. */
        private fun color(tone: Float, chroma: Float, hue: Float): Int {
            var c = chroma
            while (true) {
                var low = 0f
                var high = 1f
                repeat(16) {
                    val l = (low + high) / 2f
                    if (tone(linear(l, c, hue)) < tone) low = l else high = l
                }
                val rgb = linear(low, c, hue)
                if (c <= 0f || rgb.all { it in -0.001f..1.001f }) {
                    fun gamma(v: Float) = v.coerceIn(0f, 1f).let { if (it <= 0.0031308f) 12.92f * it else 1.055f * it.pow(1 / 2.4f) - 0.055f }
                    return android.graphics.Color.rgb(
                        (gamma(rgb[0]) * 255).roundToInt(), (gamma(rgb[1]) * 255).roundToInt(), (gamma(rgb[2]) * 255).roundToInt(),
                    )
                }
                c = max(0f, c - 0.004f)
            }
        }
    }
}
