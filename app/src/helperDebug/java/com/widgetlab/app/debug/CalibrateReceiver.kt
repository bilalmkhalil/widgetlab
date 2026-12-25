package com.widgetlab.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.widgetlab.app.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Debug builds only. Measuring mode for the launcher's widget box:
 * `adb shell am broadcast -n com.widgetlab.app/.debug.CalibrateReceiver --ez on true`
 * makes every widget's tile fill the whole laid-out area (one layout, no size choices), so a
 * screenshot shows exactly where the launcher cuts it off. `--ez on false` goes back to normal.
 */
class CalibrateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        context.getSharedPreferences("diag", Context.MODE_PRIVATE).edit()
            .putBoolean("calibrate", intent.getBooleanExtra("on", false)).commit()
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try { WidgetUpdater.updateAll(context) } finally { pending.finish() }
        }
    }
}
