package com.widgetlab.app.engine.render

import android.content.Context
import android.graphics.Color
import android.provider.Settings
import androidx.core.graphics.ColorUtils
import com.widgetlab.app.engine.data.TogglesData

/**
 * What colour the toggles light up in: all of them in the phone's own accent, or each in the one it
 * has in ColorOS's control center.
 */
internal class ToggleColors(private val each: Boolean = false, private val accent: Int = 0) {
    constructor(d: TogglesData) : this(d.colorful, d.accent)

    /**
     * Whether [key] is lit when set to [value]. In the control center the way the phone rings is a
     * choice of three, and the one chosen is lit, the bell too; in one colour ringing is Sound's off.
     */
    fun lit(key: String, value: Int) = value > 0 || each && key == "sound"

    /** The colour of [key] when lit, to go with white; [plain] where the phone names no accent. [dark] is what it stands on. */
    fun of(key: String, plain: Int, dark: Boolean): Int = when {
        each -> when (key) {
            "sound" -> RED
            "torch" -> VIOLET
            else -> BLUE
        }
        accent != 0 -> readable(accent, dark)
        else -> plain
    }

    companion object {
        // ColorOS's own, off its control center.
        private const val BLUE = 0xFF0066FF.toInt()
        private const val VIOLET = 0xFF5A47FF.toInt()
        private const val RED = 0xFFD9372C.toInt()

        /** Where ColorOS writes down the accent chosen in its settings, as #ff0066ff. */
        const val SETTING = "sysui_type_accent_color"

        /** Debug builds: an accent for a simulator that has none, as the phone would write it down. */
        @Volatile var pretend: String? = null

        /** The phone's accent: ColorOS's, or on another phone the one Android takes from the wallpaper. 0 if there is none. */
        fun accent(ctx: Context): Int {
            val own = (pretend ?: runCatching { Settings.Secure.getString(ctx.contentResolver, SETTING) }.getOrNull())
                ?.let { runCatching { Color.parseColor(it.trim()) }.getOrNull() }
            val c = own ?: runCatching { ctx.getColor(android.R.color.system_accent1_600) }.getOrNull() ?: return 0
            return c or (0xFF shl 24)
        }

        /** [c] as light or dark as it has to be: it goes with white, and on a [dark] tile it must not sink into the black. */
        fun readable(c: Int, dark: Boolean): Int {
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(c, hsl)
            var now = c
            while (ColorUtils.calculateContrast(Color.WHITE, now) < 3.0 && hsl[2] > 0f) {
                hsl[2] -= 0.01f
                now = ColorUtils.HSLToColor(hsl)
            }
            while (dark && ColorUtils.calculateContrast(now, Color.BLACK) < 2.5 && hsl[2] < 1f) {
                hsl[2] += 0.01f
                now = ColorUtils.HSLToColor(hsl)
            }
            return now
        }
    }
}
