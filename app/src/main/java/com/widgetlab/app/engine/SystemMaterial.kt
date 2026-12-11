package com.widgetlab.app.engine

import android.content.Context
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * Whether ColorOS is drawing its material blur at all.
 *
 * Live Blur is the launcher's blur, not ours, so the phone can switch it off underneath us. When
 * it is off the launcher still shows the wallpaper through a widget — it just stops blurring it,
 * so a widget turns into a sharp see-through window. Verified on a Reno 15 (ColorOS 17) on
 * 2026-12-08 by flipping the key and watching the Home screen: the widgets went clear and the
 * closed folder beside them lost its plate completely.
 *
 * The keys are ColorOS's own, found in COUI-Kit's `CouiMaterialSettings`. They are plain
 * `Settings.System` / `Settings.Global` values, readable without a permission, and absent on
 * phones that aren't ColorOS — which is why every read defaults to "blur is on". We only ever
 * tell the user something is off when the phone positively says so.
 */
object SystemMaterial {

    /** ColorOS's own switch for material blur. */
    private const val BLUR_ENABLE = "system_material_blur_enable"

    /** ColorOS's own switch for material outlines. Read for completeness; nothing uses it yet. */
    private const val STROKE_ENABLE = "system_material_stroke_enable"

    /** ColorOS's extreme power saving. */
    private const val SUPER_POWER_SAVE = "super_powersave_mode_state"

    /**
     * The launcher's own build flag for widget background blur. `CustomLauncherAppWidgetHostView`
     * checks `AppFeatureUtils.isDisableWidgetBlurBackground()` before it looks for the blur target
     * at all, so where this is set no widget gets blurred, whatever the user's settings say.
     */
    private const val FEATURE_DISABLE_WIDGET_BLUR = "com.android.launcher.DISABLE_WIDGET_BLUR_BACKGROUND"

    /** ColorOS's app-feature table. Absent everywhere else, which is read as "not disabled". */
    private val FEATURE_URI: Uri = Uri.parse(
        "content://com.oplus.customize.coreapp.configmanager.configprovider.AppFeatureProvider/app_feature",
    )

    /** Why the launcher's blur is not being drawn, or [Reason.ON] when it is. */
    enum class Reason { ON, TURNED_OFF, POWER_SAVING, UNSUPPORTED }

    /**
     * Why Live Blur would not look blurred right now. [Reason.UNSUPPORTED] comes first because it
     * is the phone's build, not a setting, so nothing the user does will bring the blur back.
     * Power saving is reported separately from a plain switch-off because it is temporary and the
     * user did not choose it for the widgets.
     */
    fun blurState(ctx: Context): Reason = when {
        blurDisabledByBuild(ctx) -> Reason.UNSUPPORTED
        powerSaving(ctx) -> Reason.POWER_SAVING
        system(ctx, BLUR_ENABLE, 1) != 1 -> Reason.TURNED_OFF
        else -> Reason.ON
    }

    @Volatile private var disabledByBuild: Boolean? = null

    /**
     * Whether this phone's launcher is built without widget blur at all. Read once: an app-feature
     * is fixed for the build, and this is a provider query, not a settings lookup.
     *
     * Follows `AppFeatureProviderUtils.isFeatureSupport`: no row means not set; a row with no
     * parameters means set; otherwise the `boolean:` parameter decides.
     */
    private fun blurDisabledByBuild(ctx: Context): Boolean {
        disabledByBuild?.let { return it }
        val value = runCatching {
            ctx.contentResolver.query(
                FEATURE_URI, null, "featurename=?", arrayOf(FEATURE_DISABLE_WIDGET_BLUR), null,
            )?.use { c ->
                if (!c.moveToFirst()) return@use null
                val params = c.getString(c.getColumnIndexOrThrow("parameters"))
                if (params.isNullOrEmpty()) {
                    ""
                } else {
                    params.split(";").firstOrNull { it.startsWith("boolean:") }?.removePrefix("boolean:")
                }
            }
        }.getOrNull()
        // Boolean.parseBoolean's rule, which is what the launcher ends up applying.
        val disabled = when (value) {
            null -> false
            "" -> true
            else -> value.equals("true", ignoreCase = true)
        }
        disabledByBuild = disabled
        return disabled
    }

    fun blurEnabled(ctx: Context): Boolean = blurState(ctx) == Reason.ON

    /** Whether ColorOS is drawing material outlines. */
    fun strokeEnabled(ctx: Context): Boolean =
        !powerSaving(ctx) && system(ctx, STROKE_ENABLE, 1) == 1

    /**
     * Ordinary battery saver through [PowerManager] (the public reading of what COUI-Kit gets
     * from the hidden `low_power` global), or ColorOS's own extreme mode.
     */
    private fun powerSaving(ctx: Context): Boolean {
        val saver = runCatching {
            ctx.getSystemService(PowerManager::class.java).isPowerSaveMode
        }.getOrDefault(false)
        return saver || system(ctx, SUPER_POWER_SAVE, 0) == 1
    }

    private fun system(ctx: Context, key: String, fallback: Int): Int =
        runCatching { Settings.System.getInt(ctx.contentResolver, key, fallback) }.getOrDefault(fallback)
}
