package com.widgetlab.app.engine.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.widgetlab.app.R
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The moon as a lit 3D sphere, from NASA's Lunar Reconnaissance Orbiter maps (CGI Moon Kit,
 * NASA's Scientific Visualization Studio, public domain): a colour map for the surface and a
 * height map for relief. Only the side facing Earth is bundled (longitudes -100..100).
 *
 * Lighting follows the Lommel-Seeliger law, which is why the full moon looks flat instead of a
 * shaded ball. Craters near the shadow line catch light and cast shade from the height map, and
 * the night side keeps a faint bluish earthshine.
 */
object MoonGlobe {
    private const val LON0 = -100.0
    private const val LON1 = 100.0
    private const val BUMP = 6.0

    private class Maps(val color: IntArray, val cw: Int, val ch: Int, val height: FloatArray, val hw: Int, val hh: Int)

    @Volatile private var maps: Maps? = null
    private val cache = LruCache<String, Bitmap>(12)

    /** sRGB byte -> linear. */
    private val toLinear = FloatArray(256) { (it / 255.0).pow(2.2).toFloat() }
    /** linear (0..1 in 4096 steps) -> sRGB byte. */
    private val toSrgb = IntArray(4097) { (255.0 * (it / 4096.0).pow(1 / 2.2)).roundToInt().coerceIn(0, 255) }

    private fun maps(ctx: Context): Maps = maps ?: synchronized(this) {
        maps ?: run {
            val opts = BitmapFactory.Options().apply { inScaled = false }
            val c = ctx.resources.openRawResource(R.raw.moon_color).use { BitmapFactory.decodeStream(it, null, opts)!! }
            val h = ctx.resources.openRawResource(R.raw.moon_height).use { BitmapFactory.decodeStream(it, null, opts)!! }
            val color = IntArray(c.width * c.height).also { c.getPixels(it, 0, c.width, 0, 0, c.width, c.height) }
            val hp = IntArray(h.width * h.height).also { h.getPixels(it, 0, h.width, 0, 0, h.width, h.height) }
            val height = FloatArray(hp.size) { (hp[it] and 0xFF) / 255f }
            Maps(color, c.width, c.height, height, h.width, h.height).also {
                c.recycle(); h.recycle()
                maps = it
            }
        }
    }

    /**
     * The moon [size] px across at [phase] (0 new, 0.25 first quarter, 0.5 full, 0.75 last
     * quarter; lit from the right while waxing, as seen from the north). Transparent outside.
     */
    fun bitmap(ctx: Context, size: Int, phase: Double): Bitmap {
        val p = ((phase % 1.0) + 1.0) % 1.0
        val key = "$size/${(p * 1000).roundToInt()}"
        cache.get(key)?.let { return it }
        val bmp = render(maps(ctx.applicationContext), max(2, size), p)
        cache.put(key, bmp)
        return bmp
    }

    private fun render(m: Maps, size: Int, phase: Double): Bitmap {
        val out = IntArray(size * size)
        val r = size / 2.0 - 0.5
        val th = 2 * PI * phase
        val lx = sin(th)
        val lz = -cos(th)
        val du = 1.0 / m.hw
        val dv = 1.0 / m.hh
        val rgb = FloatArray(3)
        for (py in 0 until size) {
            val y = -((py + 0.5) - size / 2.0) / r
            for (px in 0 until size) {
                val x = ((px + 0.5) - size / 2.0) / r
                val d2 = x * x + y * y
                val dist = sqrt(d2)
                val edge = ((1.0 - dist) * r + 0.5).coerceIn(0.0, 1.0)
                if (edge <= 0.0) continue
                val z = sqrt(max(0.0, 1 - d2))
                val lon = atan2(x, z)
                val lat = asin(y.coerceIn(-1.0, 1.0))
                val u = (Math.toDegrees(lon) - LON0) / (LON1 - LON0)
                val v = (90 - Math.toDegrees(lat)) / 180.0

                sampleColor(m, u, v, rgb)
                // The LRO colours are boosted; keep a hint of them.
                val g = (rgb[0] + rgb[1] + rgb[2]) / 3f
                for (i in 0..2) rgb[i] = g + (rgb[i] - g) * 0.35f

                // Relief: tilt the normal by the height slope, less towards the rim.
                val hE = sampleHeight(m, u + du, v) - sampleHeight(m, u - du, v)
                val hN = sampleHeight(m, u, v - dv) - sampleHeight(m, u, v + dv)
                val k = BUMP * min(1.0, z / 0.5).pow(2)
                val sl = sin(lat); val cl = cos(lat); val so = sin(lon); val co = cos(lon)
                var nx = x - k * (hE * co + hN * (-sl * so))
                var ny = y - k * (hN * cl)
                var nz = z - k * (hE * -so + hN * (-sl * co))
                val nl = sqrt(nx * nx + ny * ny + nz * nz)
                nx /= nl; ny /= nl; nz /= nl

                val mu0 = nx * lx + nz * lz
                val mu0g = x * lx + z * lz
                val mu = max(z, 0.05)
                val mu0s = mu0.coerceIn(0.0, 1.0)
                val ls = min(2 * mu0s / (mu0s + mu + 1e-9), 1.25)
                val soft = (mu0 / 0.07).coerceIn(0.0, 1.0) * ((mu0g + 0.02) / 0.06).coerceIn(0.0, 1.0)
                val light = (ls * soft * 1.25).toFloat()
                val r0 = rgb[0] * light + rgb[0] * 0.045f * 0.85f
                val g0 = rgb[1] * light + rgb[1] * 0.045f * 0.92f
                val b0 = rgb[2] * light + rgb[2] * 0.045f * 1.10f
                val a = (edge * 255).roundToInt()
                out[py * size + px] = (a shl 24) or (srgb(r0) shl 16) or (srgb(g0) shl 8) or srgb(b0)
            }
        }
        return Bitmap.createBitmap(out, size, size, Bitmap.Config.ARGB_8888)
    }

    private fun srgb(v: Float) = toSrgb[(v.coerceIn(0f, 1f) * 4096).toInt()]

    private fun sampleColor(m: Maps, u: Double, v: Double, out: FloatArray) {
        val fx = (u.coerceIn(0.0, 1.0) * (m.cw - 1))
        val fy = (v.coerceIn(0.0, 1.0) * (m.ch - 1))
        val x0 = floor(fx).toInt(); val y0 = floor(fy).toInt()
        val x1 = min(x0 + 1, m.cw - 1); val y1 = min(y0 + 1, m.ch - 1)
        val tx = (fx - x0).toFloat(); val ty = (fy - y0).toFloat()
        val c00 = m.color[y0 * m.cw + x0]; val c10 = m.color[y0 * m.cw + x1]
        val c01 = m.color[y1 * m.cw + x0]; val c11 = m.color[y1 * m.cw + x1]
        for (i in 0..2) {
            val sh = 16 - 8 * i
            val a = toLinear[(c00 shr sh) and 0xFF] * (1 - tx) + toLinear[(c10 shr sh) and 0xFF] * tx
            val b = toLinear[(c01 shr sh) and 0xFF] * (1 - tx) + toLinear[(c11 shr sh) and 0xFF] * tx
            out[i] = a * (1 - ty) + b * ty
        }
    }

    private fun sampleHeight(m: Maps, u: Double, v: Double): Double {
        val fx = (u.coerceIn(0.0, 1.0) * (m.hw - 1))
        val fy = (v.coerceIn(0.0, 1.0) * (m.hh - 1))
        val x0 = floor(fx).toInt(); val y0 = floor(fy).toInt()
        val x1 = min(x0 + 1, m.hw - 1); val y1 = min(y0 + 1, m.hh - 1)
        val tx = fx - x0; val ty = fy - y0
        val a = m.height[y0 * m.hw + x0] * (1 - tx) + m.height[y0 * m.hw + x1] * tx
        val b = m.height[y1 * m.hw + x0] * (1 - tx) + m.height[y1 * m.hw + x1] * tx
        return a * (1 - ty) + b * ty
    }
}
