package com.widgetlab.app.engine.render

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Color
import androidx.core.graphics.ColorUtils
import kotlin.math.abs
import kotlin.math.max

/**
 * The widgets' accent colour, taken from the wallpaper's own colours (the ones Android
 * computes for theming; reading them needs no permission and never touches the wallpaper).
 * Whatever the wallpaper, the accent comes from it: its most colourful tone, tuned so it reads
 * on a dark tile and on live blur (or, in a deeper shade, on the light tile). A colourless (grey/black/white) wallpaper gives a soft
 * neutral accent from its own tone.
 */
object WallpaperAccent {
    private const val FALLBACK = 0xFFFF5A1F.toInt()

    @Volatile private var cachedDark: Int? = null
    @Volatile private var cachedLight: Int? = null
    @Volatile private var cachedBlur: BlurLook? = null
    @Volatile private var cachedGlass: Pair<Int, BlurLook>? = null

    /** Forget the cached colours (the wallpaper changed). */
    fun invalidate() {
        cachedDark = null
        cachedLight = null
        cachedBlur = null
        cachedGlass = null
    }

    /**
     * How content on the launcher's live blur should be coloured for this wallpaper. The text is
     * always white there: the blur lifts a wallpaper towards mid grey, where dark text measures
     * as the higher contrast but reads badly against everything still moving underneath it.
     * [accent] has at least 3:1 contrast with the glass. [backdrop] is the glass colour we expect
     * behind the widget, including the glass material's own tint when there is one.
     */
    class BlurLook(val accent: Int, val backdrop: Int) {
        override fun toString() = "${Integer.toHexString(accent)} ${Integer.toHexString(backdrop)}"
    }

    /**
     * [overlay] is the glass material's tint (ARGB, 0 for none). The tint is part of what the
     * content sits on, so it decides the text tone and the accent with the backdrop: a dark
     * material gets white text even over a pale wallpaper. Only the last tint asked for is
     * cached, which is all the home screen needs — every widget wears the same one.
     */
    fun blur(ctx: Context, overlay: Int = 0): BlurLook {
        if ((overlay ushr 24) == 0) return cachedBlur ?: computeBlur(ctx, 0).also { cachedBlur = it }
        cachedGlass?.let { if (it.first == overlay) return it.second }
        return computeBlur(ctx, overlay).also { cachedGlass = overlay to it }
    }

    /**
     * The wallpaper's own colours, as Android computes them for theming (primary first). Empty
     * when the system reports none. Reading these needs no permission; the wallpaper image itself
     * does, so this is as close to it as an ordinary app gets.
     */
    fun tones(ctx: Context): List<Int> = runCatching {
        WallpaperManager.getInstance(ctx.applicationContext)
            .getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
    }.getOrNull()
        ?.let { listOfNotNull(it.primaryColor, it.secondaryColor, it.tertiaryColor).map { c -> c.toArgb() } }
        .orEmpty()

    /**
     * Whether the wallpaper reads as bright, the way the launcher decides a folder's fill.
     *
     * The launcher has `com.android.launcher.wallpaper.z0.f()`, which samples the wallpaper
     * itself; an ordinary app cannot read the image, so this goes by the themed colours Android
     * publishes instead and weighs the primary most. False when the system reports no colours,
     * which matches the launcher's darker default.
     */
    fun isBright(ctx: Context): Boolean {
        val tones = tones(ctx)
        if (tones.isEmpty()) return false
        val weights = listOf(0.6, 0.25, 0.15)
        var sum = 0.0
        var total = 0.0
        tones.forEachIndexed { i, c ->
            val w = weights.getOrElse(i) { 0.1 }
            sum += ColorUtils.calculateLuminance(c) * w
            total += w
        }
        return sum / total > 0.5
    }

    /** [base] with [overlay] composited over it; [base] when there is no tint. */
    private fun tinted(base: Int, overlay: Int) =
        if ((overlay ushr 24) == 0) base else ColorUtils.compositeColors(overlay, base)

    private fun computeBlur(ctx: Context, overlay: Int): BlurLook {
        val wc = runCatching {
            WallpaperManager.getInstance(ctx.applicationContext).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
        }.getOrNull()
        val tones = wc?.let { listOfNotNull(it.primaryColor, it.secondaryColor, it.tertiaryColor).map { c -> c.toArgb() } }
            .orEmpty()
        if (tones.isEmpty()) {
            val grey = tinted(0xFF505050.toInt(), overlay)
            return BlurLook(accent = FALLBACK, backdrop = grey)
        }

        // The wallpaper's overall colour: Android lists its colours most common first.
        val weights = floatArrayOf(0.6f, 0.25f, 0.15f).take(tones.size)
        val sum = weights.sum()
        fun channel(shift: Int) = tones.indices.sumOf { i ->
            ((tones[i] shr shift and 0xFF) * weights[i] / sum).toDouble()
        }
        // The launcher's widget glass, measured on a Reno 15 (ColorOS 17): the blurred
        // wallpaper shows at about 73% of its brightness, lifted by a grey of about 47/255.
        fun glass(v: Double) = (v * GLASS_GAIN + GLASS_LIFT).toInt().coerceIn(0, 255)
        val backdrop = tinted(Color.rgb(glass(channel(16)), glass(channel(8)), glass(channel(0))), overlay)

        // The accent: the wallpaper's most colourful tone, lightened until it stands out from
        // the glass, so it sits with the white text rather than against it.
        val hsl = FloatArray(3)
        val best = tones.maxBy { c ->
            ColorUtils.colorToHSL(c, hsl)
            hsl[1] * (1f - abs(2f * hsl[2] - 1f))
        }
        ColorUtils.colorToHSL(best, hsl)
        val colourless = hsl[1] * (1f - abs(2f * hsl[2] - 1f)) < 0.05f
        hsl[1] = if (colourless) hsl[1].coerceAtMost(0.12f) else max(hsl[1], 0.7f)
        var accent = ColorUtils.HSLToColor(hsl)
        for (l in 60..92) {
            hsl[2] = l / 100f
            accent = ColorUtils.HSLToColor(hsl)
            if (ColorUtils.calculateContrast(accent, backdrop) >= 3.0) break
        }
        return BlurLook(accent, backdrop)
    }

    private const val GLASS_GAIN = 0.73
    private const val GLASS_LIFT = 47.0
    const val DARK_TEXT = 0xFF141416.toInt()

    /** The accent for a dark tile (or live blur), or a deeper one for a light tile. */
    fun accent(ctx: Context, dark: Boolean = true): Int =
        if (dark) cachedDark ?: compute(ctx, true).also { cachedDark = it }
        else cachedLight ?: compute(ctx, false).also { cachedLight = it }

    /** Dark or white text, whichever reads better on [color]. */
    fun onColor(color: Int): Int =
        if (ColorUtils.calculateLuminance(color) > 0.42) 0xE6000000.toInt() else Color.WHITE

    private fun compute(ctx: Context, dark: Boolean): Int {
        val wc = runCatching {
            WallpaperManager.getInstance(ctx.applicationContext).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
        }.getOrNull() ?: return FALLBACK
        val tones = listOfNotNull(wc.primaryColor, wc.secondaryColor, wc.tertiaryColor).map { it.toArgb() }
        if (tones.isEmpty()) return FALLBACK
        val hsl = FloatArray(3)
        // Most colourful tone: saturation weighted by how far it is from black or white.
        val best = tones.maxBy { c ->
            ColorUtils.colorToHSL(c, hsl)
            hsl[1] * (1f - abs(2f * hsl[2] - 1f))
        }
        ColorUtils.colorToHSL(best, hsl)
        val chroma = hsl[1] * (1f - abs(2f * hsl[2] - 1f))
        if (chroma < 0.05f) {
            // A colourless wallpaper: a light neutral with a hint of its tone.
            hsl[1] = hsl[1].coerceAtMost(0.12f)
            hsl[2] = if (dark) 0.80f else 0.32f
        } else {
            hsl[1] = max(hsl[1], 0.62f)
            // Bright enough to glow on dark, deep enough to read on the light tile.
            hsl[2] = if (dark) hsl[2].coerceIn(0.55f, 0.66f) else hsl[2].coerceIn(0.38f, 0.46f)
        }
        return ColorUtils.HSLToColor(hsl)
    }
}
