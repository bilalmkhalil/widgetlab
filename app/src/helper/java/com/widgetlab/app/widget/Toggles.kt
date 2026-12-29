package com.widgetlab.app.widget

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import com.widgetlab.app.engine.data.TogglesProvider
import com.widgetlab.app.engine.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * What a tap on each button of the Toggles widget does: it switches, at once, in [ToggleReceiver].
 * Only where the app still lacks an access it needs does [ToggleActivity] ask for it, once.
 */
object ToggleTaps {
    const val EXTRA_KEY = "toggle"

    fun intent(ctx: Context, widgetId: Int, key: String, canSilence: Boolean): PendingIntent {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val request = widgetId * 8 + KEYS.indexOf(key).coerceAtLeast(0)
        val atOnce = when (key) {
            "sound" -> canSilence
            "bt" -> TogglesProvider.canSwitchBluetooth(ctx)
            else -> true
        }
        // The action tells the buttons apart: intents that differ only in extras are one intent.
        return if (atOnce) {
            PendingIntent.getBroadcast(
                ctx, request, Intent(ctx, ToggleReceiver::class.java).setAction("switch.$key").putExtra(EXTRA_KEY, key)
                    // In front: otherwise Android holds a tap back while the phone is busy.
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
                flags,
            )
        } else {
            PendingIntent.getActivity(
                ctx, request,
                Intent(ctx, ToggleActivity::class.java).setAction("toggle.$key").putExtra(EXTRA_KEY, key)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                flags,
            )
        }
    }

    /** The same for a press the launcher draws itself: with it comes what the button was turned to (see [MusicTaps.SLID]). */
    fun press(ctx: Context, widgetId: Int, key: String, canSilence: Boolean): PendingIntent {
        val asks = when (key) {
            "sound" -> !canSilence
            "bt" -> !TogglesProvider.canSwitchBluetooth(ctx)
            else -> false
        }
        if (asks) return intent(ctx, widgetId, key, canSilence)
        return PendingIntent.getBroadcast(
            ctx, widgetId * 8 + KEYS.indexOf(key).coerceAtLeast(0),
            Intent(ctx, ToggleReceiver::class.java).setAction("press.$key").putExtra(EXTRA_KEY, key).putExtra(MusicTaps.WIDGET, widgetId).addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
    }

    /** For the sliders of widget [widgetId]: the launcher adds which, and how loud (see [MusicTaps.SLID]). */
    fun slide(ctx: Context, widgetId: Int): PendingIntent = PendingIntent.getBroadcast(
        ctx, widgetId * 8 + 7,
        Intent(ctx, ToggleReceiver::class.java).setAction("switch.loud").putExtra(EXTRA_KEY, "loud").putExtra(MusicTaps.WIDGET, widgetId).addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    private val KEYS = listOf("wifi", "bt", "sound", "torch")
}

/** Throws the switch that was tapped. */
class ToggleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getStringExtra(ToggleTaps.EXTRA_KEY) == "loud") {
            val told = intent.getStringExtra(MusicTaps.SLID)?.trim()?.toFloatOrNull()?.toInt() ?: return
            Log.d("WidgetLabToggles", "told $told")
            if (!ToggleViews.slid(context, intent.getIntExtra(MusicTaps.WIDGET, 0), told)) {
                Toast.makeText(context, tr("To ring again after Silent, allow WidgetLab Helper under Do Not Disturb access"), Toast.LENGTH_LONG).show()
            }
            return
        }
        val key = intent.getStringExtra(ToggleTaps.EXTRA_KEY)
        // What the button shows by now. Nothing with a tap on a widget that the launcher doesn't draw.
        val to = intent.getStringExtra(MusicTaps.SLID)?.trim()?.toFloatOrNull()?.toInt()
        if (key != null && to != null) ToggleViews.pressed(intent.getIntExtra(MusicTaps.WIDGET, 0), key, to)
        try {
            when (key) {
                "wifi" -> if (!TogglesProvider.flipWifi(context, to?.let { it > 0 })) refused(context, "Wi-Fi")
                "bt" -> if (!TogglesProvider.flipBluetooth(context, to?.let { it > 0 })) refused(context, "Bluetooth")
                "sound" -> TogglesProvider.nextSound(context, to)
                "torch" -> TogglesProvider.flipTorch(context, to?.let { it > 0 })
            }
        } catch (t: Exception) {
            // The camera is in use, or access was taken back since the widget was drawn. The
            // redraw below puts the button back to what is true.
            Log.w("WidgetLabToggles", "could not switch", t)
        }
        ToggleViews.sync(context)
        // Wi-Fi and Bluetooth take a moment; should they not have come round by then, it shows.
        val app = context.applicationContext
        Handler(Looper.getMainLooper()).postDelayed({ ToggleViews.sync(app) }, TogglesProvider.SETTLES + 50L)
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try { WidgetUpdater.updateAll(context, force = false) } finally { pending.finish() }
        }
    }
}

private fun refused(ctx: Context, what: String) =
    Toast.makeText(ctx, tr("{0} can't be switched right now. Is airplane mode on?", what), Toast.LENGTH_LONG).show()

/**
 * Shows nothing of its own: it asks for the access the tapped button still needs, and goes.
 * Holding a button cannot do anything: the launcher takes every long press on a widget for its
 * own menu before the widget hears of it.
 */
class ToggleActivity : Activity() {
    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        val granted = results.firstOrNull() == PackageManager.PERMISSION_GRANTED
        // The tap was meant to switch it, so it does, now that it may.
        if (granted) switchNow("bt") else {
            Toast.makeText(this, tr("Bluetooth needs the Nearby devices permission"), Toast.LENGTH_LONG).show()
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        when (val key = intent.getStringExtra(ToggleTaps.EXTRA_KEY)) {
            "bt" -> if (TogglesProvider.canSwitchBluetooth(this)) {
                switchNow(key)
                finish()
            } else requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 0)
            "sound" -> {
                Toast.makeText(this, tr("Allow WidgetLab Helper here, then the Sound button works"), Toast.LENGTH_LONG).show()
                runCatching {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                finish()
            }
            else -> {
                // A widget drawn by an older version still sends Wi-Fi here.
                if (key == "wifi") switchNow(key)
                finish()
            }
        }
    }

    private fun switchNow(key: String) =
        sendBroadcast(Intent(this, ToggleReceiver::class.java).setAction("toggle.$key").putExtra(ToggleTaps.EXTRA_KEY, key))
}
