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
 * as a switch is given to come round. `--ez steps true` has media go by steps alone, as on ColorOS.
 */
class PretendTogglesReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val am = context.getSystemService(AudioManager::class.java)
        if (intent.hasExtra("media")) am.setStreamVolume(AudioManager.STREAM_MUSIC, intent.getIntExtra("media", 0), 0)
        if (intent.hasExtra("ring")) am.setStreamVolume(AudioManager.STREAM_RING, intent.getIntExtra("ring", 0), 0)
        if (intent.getBooleanExtra("steps", false)) TogglesProvider::class.java.getDeclaredField("direct").run { isAccessible = true; setBoolean(TogglesProvider, false) }
        intent.getStringExtra("key")?.let { key ->
            @Suppress("UNCHECKED_CAST")
            val thrown = TogglesProvider::class.java.getDeclaredField("thrown").run { isAccessible = true; get(TogglesProvider) } as MutableMap<String, Pair<Boolean, Long>>
            thrown[key] = intent.getBooleanExtra("on", true) to SystemClock.elapsedRealtime()
        }
        ToggleViews.sync(context)
    }
}
