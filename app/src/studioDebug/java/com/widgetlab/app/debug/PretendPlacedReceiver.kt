package com.widgetlab.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.widgetlab.app.helper.WidgetHelper

/**
 * Debug builds only: says these widgets are on the Home screen, for a simulator that has none.
 * `--es list battery_zones:2,toggles:4`; an empty list is an empty Home screen, no list the real one.
 */
class PretendPlacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WidgetHelper.pretendPlaced = intent.getStringExtra("list")?.split(',')?.filter { ':' in it }?.mapIndexed { i, s ->
            WidgetHelper.Placed(i + 1, s.substringBefore(':'), s.substringAfter(':').toInt())
        }
    }
}
