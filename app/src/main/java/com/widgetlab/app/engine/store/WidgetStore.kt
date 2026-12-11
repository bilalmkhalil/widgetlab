package com.widgetlab.app.engine.store

import android.content.Context
import com.widgetlab.app.engine.model.DesignJson
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.model.WidgetDesign
import kotlinx.serialization.Serializable

/** Per placed widget settings. */
@Serializable
data class WidgetInstance(
    val designId: String = Presets.DEFAULT_ID,
)

object WidgetStore {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun get(ctx: Context, id: Int): WidgetInstance? =
        prefs(ctx).getString("w_$id", null)?.let {
            runCatching { DesignJson.decodeFromString(WidgetInstance.serializer(), it) }.getOrNull()
        }

    fun put(ctx: Context, id: Int, instance: WidgetInstance) {
        prefs(ctx).edit().putString("w_$id", DesignJson.encodeToString(WidgetInstance.serializer(), instance)).apply()
    }

    fun registerListener(ctx: Context, l: android.content.SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs(ctx).registerOnSharedPreferenceChangeListener(l)

    fun unregisterListener(ctx: Context, l: android.content.SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs(ctx).unregisterOnSharedPreferenceChangeListener(l)

    fun remove(ctx: Context, id: Int) {
        prefs(ctx).edit().remove("w_$id").apply()
    }

    /** Design chosen in the app right before asking the launcher to pin a widget. */
    fun setPending(ctx: Context, designId: String) {
        prefs(ctx).edit().putString("pending", designId).apply()
    }

    fun peekPending(ctx: Context): String? = prefs(ctx).getString("pending", null)

    /**
     * Settings for [id]. A brand new widget takes the design picked in the app right before
     * adding it (else the default), and is saved. A design that no longer exists falls back
     * to the default.
     */
    fun resolve(ctx: Context, id: Int): WidgetInstance {
        get(ctx, id)?.let { inst ->
            if (Presets.all.any { it.id == inst.designId }) return inst
            return WidgetInstance().also { put(ctx, id, it) }
        }
        val pending = peekPending(ctx)
        prefs(ctx).edit().remove("pending").apply()
        return WidgetInstance(designId = pending ?: Presets.DEFAULT_ID).also { put(ctx, id, it) }
    }
}

/** The built-in designs. */
object DesignRepository {
    fun all(@Suppress("UNUSED_PARAMETER") ctx: Context): List<WidgetDesign> = Presets.all

    fun find(ctx: Context, id: String): WidgetDesign =
        all(ctx).firstOrNull { it.id == id } ?: Presets.all.first()
}
