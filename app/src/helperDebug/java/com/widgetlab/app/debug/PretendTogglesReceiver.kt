package com.widgetlab.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.SystemClock
import com.widgetlab.app.engine.data.TogglesProvider
import com.widgetlab.app.widget.ToggleViews

/**
 * Debug builds only: does what happens to the Toggles widget from outside, for a simulator that has
 * none of it. `--ei media 9`, `--ei ring 3`, or `--es key wifi --ez on false`, which lasts as long
 * as a switch is given to come round. `--ez all true` has all four
 * switches only pretend, and then `--es key torch --ei to 1` throws one. `--ez steps true` has media go by steps alone, as on ColorOS.
 * `--ez colorful true` and `--es accent #ff00aa00` change the colours.
 */
class PretendTogglesReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val am = context.getSystemService(AudioManager::class.java)
        if (intent.hasExtra("media")) am.setStreamVolume(AudioManager.STREAM_MUSIC, intent.getIntExtra("media", 0), 0)
        if (intent.hasExtra("ring")) am.setStreamVolume(AudioManager.STREAM_RING, intent.getIntExtra("ring", 0), 0)
        if (intent.getBooleanExtra("steps", false)) TogglesProvider::class.java.getDeclaredField("direct").run { isAccessible = true; setBoolean(TogglesProvider, false) }
        if (intent.getBooleanExtra("all", false)) TogglesProvider.pretend = java.util.concurrent.ConcurrentHashMap(mapOf("wifi" to 1, "bt" to 0, "sound" to 0, "torch" to 0))
        TogglesProvider.pretend?.let { p -> intent.getStringExtra("key")?.let { p[it] = intent.getIntExtra("to", 0) } } ?: intent.getStringExtra("key")?.let { key ->
            @Suppress("UNCHECKED_CAST")
            val thrown = TogglesProvider::class.java.getDeclaredField("thrown").run { isAccessible = true; get(TogglesProvider) } as MutableMap<String, Pair<Boolean, Long>>
            thrown[key] = intent.getBooleanExtra("on", true) to SystemClock.elapsedRealtime()
        }
        if (intent.hasExtra("colorful")) com.widgetlab.app.engine.store.BoardOptions.setToggleColorful(context, intent.getBooleanExtra("colorful", false))
        intent.getStringExtra("accent")?.let { com.widgetlab.app.engine.render.ToggleColors.pretend = it }
        if (intent.hasExtra("colorful") || intent.hasExtra("accent")) return com.widgetlab.app.engine.data.DataRegistry.changed(context)
        ToggleViews.sync(context)
    }
}
