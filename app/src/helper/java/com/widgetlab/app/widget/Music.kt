package com.widgetlab.app.widget

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.widget.RemoteViews
import com.widgetlab.app.engine.data.DataRegistry
import com.widgetlab.app.engine.data.MusicProvider
import com.widgetlab.app.engine.render.MusicSlide

/**
 * Holds the access to what is playing. Android ties the two together: only an app that may read
 * notifications may ask which players there are. WidgetLab wants the players alone, so as soon as
 * Android connects this, it disconnects again, and no notification is ever handed to it. The
 * access itself stays.
 */
class MusicListener : NotificationListenerService() {
    override fun onListenerConnected() {
        requestUnbind()
        // Just allowed, most likely: show what is playing.
        DataRegistry.onChange?.invoke(applicationContext)
    }
}

/** The Music widget's buttons and its bar, each acting at once in [MusicReceiver]. */
object MusicTaps {
    val KEYS = listOf("play", "prev", "next", "out", "at")
    /** For "at": where on the bar it was tapped, from 0 to 1. */
    const val PLACE = "place"

    /** Whose bar it is. */
    const val WIDGET = "widget"
    /** Where the launcher's own bar was let go of, in ten thousandths; Android's name for it. */
    const val SLID = "remotecompose_metadata"

    fun intent(ctx: Context, widgetId: Int, key: String): PendingIntent = PendingIntent.getBroadcast(
        // The action tells the buttons apart: intents that differ only in extras are one intent.
        ctx, widgetId * 32 + KEYS.indexOf(key).coerceAtLeast(0),
        // In front: otherwise Android holds a tap back while the phone is busy, a few tenths of a second at times.
        Intent(ctx, MusicReceiver::class.java).setAction("music.$key").putExtra(WIDGET, widgetId).addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
        // The launcher adds where the bar was tapped, and which way the switch went.
        PendingIntent.FLAG_UPDATE_CURRENT or if (key == "at" || key == "play") PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE,
    )

    /** Opens the app that plays, as its icon on the Home screen does. */
    fun open(ctx: Context, widgetId: Int, player: String): PendingIntent? =
        ctx.packageManager.getLaunchIntentForPackage(player)?.let {
            PendingIntent.getActivity(ctx, widgetId * 32 + 31, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
}

/** Presses the player's own button. The widget shows it at once (see [MusicProvider.press]). */
class MusicReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.action.orEmpty().removePrefix("music.")
        when (key) {
            "at" -> intent.getStringExtra(MusicTaps.SLID)?.let { slid ->
                val id = intent.getIntExtra(MusicTaps.WIDGET, 0)
                val told = slid.trim().toFloatOrNull()?.toInt() ?: return
                // The drawing shows it already. Should nothing come of it, that is put right by itself a moment later.
                when (told) {
                    MusicSlide.PLAY, MusicSlide.PAUSE -> {
                        MusicViews.turned(id, told == MusicSlide.PLAY)
                        return MusicProvider.press(context, "play", told == MusicSlide.PLAY)
                    }
                    MusicSlide.PREV, MusicSlide.NEXT -> {
                        MusicViews.skipped(id)
                        return MusicProvider.press(context, if (told == MusicSlide.NEXT) "next" else "prev")
                    }
                }
                if (told !in 0..10_000) return
                val part = told / 10_000f
                MusicViews.placed(id, part)
                return MusicProvider.seek(context, part, exactly = true)
            } ?: return MusicProvider.seek(context, intent.getFloatExtra(MusicTaps.PLACE, -1f).takeIf { it in 0f..1f } ?: return)
            "play" -> {
                // The launcher has turned the switch over already; have it told how things are, unless that is known.
                val on = if (intent.hasExtra(RemoteViews.EXTRA_CHECKED)) intent.getBooleanExtra(RemoteViews.EXTRA_CHECKED, false) else null
                val known = MusicFeed.works && on != null
                if (known) MusicViews.switched(intent.getIntExtra(MusicTaps.WIDGET, 0), on!!) else MusicViews.unsure()
                MusicProvider.press(context, key, on)
                // And once more, in case nothing came of it: a player that is gone, say.
                val app = context.applicationContext
                Handler(Looper.getMainLooper()).postDelayed({
                    if (!known) MusicViews.unsure()
                    MusicProvider.onMove?.invoke(app)
                }, 1_600)
                return
            }
            "prev", "next" -> return MusicProvider.press(context, key)
        }
        // Android's own panel of where this player's sound can go. The name matters: the same
        // request with SYSTEM in it is for the phone's own apps alone, and Android refuses ours.
        val player = MusicProvider.playerApp(context) ?: return
        MusicProvider.choosing()
        runCatching {
            context.sendBroadcast(
                Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG").setPackage("com.android.systemui")
                    .putExtra("package_name", player),
            )
        }
    }
}
