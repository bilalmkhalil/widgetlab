package com.widgetlab.app.engine.render

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.HardwareRenderer
import android.graphics.Color
import android.graphics.LightingColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.media.ImageReader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.graphics.ColorUtils
import kotlin.math.ceil

/**
 * The light that spreads back from the tip of a playing progress bar, as in ColorOS's music alert:
 * COUI-Kit's own (see [ConeShader]), with the numbers its ConicGlowProgressBar plays with.
 *
 * That shader only draws on the GPU and a widget is an ordinary bitmap, so the light is drawn
 * once, white, into a bitmap of its own and kept: a song only colours it. It never reaches past the
 * start of the bar: it grows with what is played until that is as long as the light itself, and is
 * the same size from there on (see [grown]).
 */
internal object ConicLight {
    /** How far back it reaches and how far up and down, in COUI-Kit's px, on a phone's screen. */
    const val REACH = 310f
    const val HALF = 160f
    /** Where it has run out to nothing: COUI-Kit's radius times its "playing" height. */
    private const val SPAN = 500f * 0.6f
    private const val STEPS = 40

    private data class Key(val grown: Int, val w: Int, val h: Int)

    private val made = object : LinkedHashMap<Key, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Bitmap>) = size > 40
    }
    @Volatile private var broken = false
    private var shader: Any? = null

    /** Whether COUI-Kit's light can be drawn here, for the debug build to say so. */
    val real get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !broken

    /**
     * COUI-Kit's measure of how far the light has come, from 0 to 1, behind [played] of a bar, at [k]
     * of the same units to one of its px. It goes up evenly, and there it is full at 0.21 of the bar,
     * whatever its length, so that on a short one it sticks out at the start. Here it is full once as
     * much is played as it reaches back, so that it always ends right where the bar begins.
     */
    fun grown(played: Float, k: Float) = (played / span(k)).coerceIn(0f, 1f)

    /** How far back it reaches at its full size, at [k] units to one of COUI-Kit's px. */
    fun span(k: Float) = SPAN * k

    /**
     * Draws it with its tip at [x],[y], for a bar of which [played] is done. [k] is how many of the
     * canvas's units one of COUI-Kit's px takes, [res] how many real px one of those units is.
     */
    fun draw(c: Canvas, x: Float, y: Float, tint: Int, played: Float, k: Float, res: Float, adds: Boolean) {
        val bmp = light(grown(played, k), k * res) ?: return
        c.drawBitmap(bmp, null, RectF(x - REACH * k, y - HALF * k, x, y + HALF * k), Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = LightingColorFilter(tint, 0)
            if (adds && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) blendMode = BlendMode.SCREEN
        })
    }

    /** The light alone, white, [size] of its full size (see [grown]), at [scale] of COUI-Kit's px; none before the bar has begun. */
    fun light(size: Float, scale: Float): Bitmap? {
        val grown = (size.coerceIn(0f, 1f) * STEPS).toInt()
        if (grown == 0) return null
        val w = ceil(REACH * scale).toInt().coerceIn(1, 1024)
        val h = ceil(2 * HALF * scale).toInt().coerceIn(1, 1024)
        return light(Key(grown, w, h))
    }

    /**
     * The light at [of] even steps up to its full size, each cut to what it can take up: that much of
     * [REACH] and [HALF]. For a drawing that has to grow it by itself, going from one to the next.
     */
    fun steps(of: Int, scale: Float): List<Bitmap> = (1..of).mapNotNull { n ->
        light(n / of.toFloat(), scale)?.let { b ->
            val w = ceil(b.width * n / of.toFloat()).toInt().coerceIn(1, b.width)
            val h = (ceil(b.height * n / of.toFloat() / 2f).toInt() * 2).coerceIn(1, b.height)
            Bitmap.createBitmap(b, b.width - w, (b.height - h) / 2, w, h)
        }
    }

    @Synchronized
    private fun light(key: Key): Bitmap = made[key] ?: run {
        val f = key.grown / STEPS.toFloat()
        val real = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !broken) {
            try {
                onGpu(key, f)
            } catch (t: Throwable) {
                // A phone that cannot build the shader, or a COUI-Kit that no longer has it.
                Log.w("WidgetLabMusic", "no COUI-Kit light here", t)
                broken = true
                null
            }
        } else null
        (real ?: byHand(key, f)).also { made[key] = it }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun onGpu(key: Key, f: Float): Bitmap {
        val cone = shader as? RuntimeShader ?: ConeShader.create().also { shader = it }
        cone.setFloatUniform("origin", REACH, HALF)
        cone.setFloatUniform("tint", 1f, 1f, 1f)
        cone.setFloatUniform("verticalMap", 1f, 0f)
        // Its "playing": how far it reaches, how it falls off, how it widens and how wide its tip is.
        cone.setFloatUniform("shape", 0.6f * f, 0.6f * f, 0.2f, 0.008f)
        cone.setFloatUniform("strength", 1f, 0.6f)
        cone.setFloatUniform("spotRadius", 500f)

        val node = RenderNode("music light").apply { setPosition(0, 0, key.w, key.h) }
        node.beginRecording().apply {
            scale(key.w / REACH, key.h / (2 * HALF))
            drawRect(0f, 0f, REACH, 2 * HALF, Paint().apply { shader = cone })
        }
        node.endRecording()
        val reader = ImageReader.newInstance(key.w, key.h, PixelFormat.RGBA_8888, 1)
        val gpu = HardwareRenderer()
        try {
            gpu.isOpaque = false
            gpu.setSurface(reader.surface)
            gpu.setContentRoot(node)
            gpu.createRenderRequest().setWaitForPresent(true).syncAndDraw()
            return reader.acquireNextImage()!!.use { image ->
                val plane = image.planes[0]
                // Its rows may be longer than the picture.
                val row = plane.rowStride / plane.pixelStride
                val whole = Bitmap.createBitmap(row, key.h, Bitmap.Config.ARGB_8888)
                whole.copyPixelsFromBuffer(plane.buffer)
                if (row == key.w) whole else Bitmap.createBitmap(whole, 0, 0, key.w, key.h)
            }
        } finally {
            gpu.destroy()
            reader.close()
            node.discardDisplayList()
        }
    }

    /** Before Android 13 there are no such shaders: a soft flame of the same size and colour. */
    private fun byHand(key: Key, f: Float): Bitmap {
        val bmp = Bitmap.createBitmap(key.w, key.h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(key.w / REACH, key.h / (2 * HALF))
        c.translate(REACH, HALF)
        c.scale(f, f)
        for ((long, tall, strong) in listOf(Triple(270f, 46f, 0.55f), Triple(170f, 22f, 0.75f))) {
            val flame = Path().apply {
                moveTo(-2f, 0f)
                cubicTo(-long * 0.12f, -tall * 0.2f, -long * 0.25f, -tall, -long * 0.45f, -tall)
                cubicTo(-long * 0.65f, -tall, -long * 0.85f, -tall * 0.5f, -long, 0f)
                cubicTo(-long * 0.85f, tall * 0.5f, -long * 0.65f, tall, -long * 0.45f, tall)
                cubicTo(-long * 0.25f, tall, -long * 0.12f, tall * 0.2f, -2f, 0f)
                close()
            }
            c.drawPath(flame, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    -long, 0f, 0f, 0f,
                    intArrayOf(0x00FFFFFF, ColorUtils.setAlphaComponent(Color.WHITE, (255 * strong).toInt())),
                    null, Shader.TileMode.CLAMP,
                )
                maskFilter = BlurMaskFilter(tall * 0.4f, BlurMaskFilter.Blur.NORMAL)
            })
        }
        return bmp
    }
}
