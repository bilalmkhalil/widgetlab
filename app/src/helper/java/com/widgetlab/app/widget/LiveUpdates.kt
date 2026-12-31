package com.widgetlab.app.widget

import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.widgetlab.app.engine.data.BatteryHistory
import com.widgetlab.app.engine.data.Companions
import com.widgetlab.app.R
import com.widgetlab.app.bridge.Bridge
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.render.WallpaperAccent
import com.widgetlab.app.engine.render.WallpaperPalette
import com.widgetlab.app.engine.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Keeps the widgets current without a tap. Android only tells running apps about the clock
 * ticking and the battery changing, so this small service stays running while there are
 * WidgetLab widgets on the home screen. It listens for:
 * - the minute ticking (day progress, time left, charge time),
 * - the battery changing (level, charging),
 * - the phone being unlocked, the date, time or time zone changing,
 * - the phone switching between light and dark mode,
 * - Wi-Fi, Bluetooth and the ringer being switched,
 * - earbuds or a watch connecting, disconnecting or reporting their battery.
 * This mirrors what the launcher itself does: it only takes in widget updates while the home
 * screen is showing (Android keeps just the latest one for it otherwise). So nothing is drawn
 * while the screen is off or locked, and a widget is only redrawn when something it shows has
 * changed. Idle, a tick costs a few milliseconds. Android requires a notification for such a service; its channel is the quietest
 * there is, and without the notification permission it doesn't show in the shade at all.
 */
class LiveUpdateService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pending: Job? = null
    private var ticker: Job? = null
    private var lastNight: Int = -1

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Every one of these is a moment worth a battery reading, the minute tick most of
            // all. The call is cheap and usually writes nothing; it decides that for itself.
            BatteryHistory.record(context)
            ReleaseWatch.tick(context, scope)
            when (intent.action) {
                // Unlocked, screen on, clock changed: bring everything up to date.
                Intent.ACTION_USER_PRESENT, Intent.ACTION_SCREEN_ON, Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_DATE_CHANGED -> refresh(force = true, delayMs = 0)
                // The battery reports often (temperature, voltage); gather those into one redraw.
                Intent.ACTION_BATTERY_CHANGED -> refresh(force = false, delayMs = 1500)
                Intent.ACTION_SCREEN_OFF -> WidgetUpdater.endPin(context)
                else -> refresh(force = false, delayMs = 0)
            }
        }
    }

    private val switchReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // How loud things are shows on the 4x2 Toggles alone, which is told right away.
            ToggleViews.sync(context)
            if (intent.action != VOLUME_CHANGED) refresh(force = false, delayMs = 150)
        }
    }

    /** For the Battery widget, which takes in whatever is connected and lets it go again. */
    private val deviceReceiver = object : BroadcastReceiver() {
        private var later: Job? = null
        override fun onReceive(context: Context, intent: Intent) {
            Companions.forget()
            refresh(force = false, delayMs = 150)
            // Android takes a moment to settle who is connected, and a device to say its level.
            later?.cancel()
            later = scope.launch {
                delay(3_000)
                Companions.forget()
                refresh(force = false, delayMs = 0)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        lastNight = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        goForeground()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
            // Not for redrawing -- nothing redraws with the screen off -- but so the history
            // has the moment the screen went off. That is where a stretch of use ends and a
            // stretch of standby begins, and the ribbon is cut on exactly those edges.
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
            // For the Alarm style of Clock.
            addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED)
        }
        // System broadcasts only; nothing outside the system can send these.
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        // For the Toggles widget. Exported, because Android's Bluetooth sends its own under a
        // uid that is not the system's; all four are broadcasts only Android itself may send.
        val switches = IntentFilter().apply {
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(VOLUME_CHANGED)
            addAction(NotificationManager.ACTION_NOTIFICATION_POLICY_ACCESS_GRANTED_CHANGED)
        }
        ContextCompat.registerReceiver(this, switchReceiver, switches, ContextCompat.RECEIVER_EXPORTED)
        // Exported for the same reason, and just as closed: Android alone may send these. They only
        // arrive once Nearby devices is allowed, with no need to register again.
        val devices = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(Companions.LEVEL_CHANGED)
        }
        ContextCompat.registerReceiver(this, deviceReceiver, devices, ContextCompat.RECEIVER_EXPORTED)
        startTicker()
    }

    /**
     * The minute tick is enough for a clock or a battery, but not for a line of how busy the CPU
     * is. So while a widget that shows one is on the home screen, this samples every second
     * instead. It asks for an unforced redraw, which leaves every other widget alone: they only
     * cost a signature check, and the CPU reading has to be taken on this beat anyway to keep
     * the history even. Nothing runs while the screen is off or the lock screen is up.
     */
    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                delay(FAST_TICK_MS)
                val power = getSystemService(PowerManager::class.java)
                if (power?.isInteractive == false) continue
                if (getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true) continue
                val ids = WidgetUpdater.ids(this@LiveUpdateService)
                if (ids.isEmpty()) {
                    stopSelf()
                    return@launch
                }
                WidgetUpdater.tick(this@LiveUpdateService)
            }
        }
    }

    override fun dump(fd: java.io.FileDescriptor?, writer: java.io.PrintWriter, args: Array<out String>?) {
        writer.println("wears ${AppSettings.wears(this)}, icon colours ${if (WallpaperPalette.iconsKnown(this)) "read" else "not there"}")
        Diary.print(writer)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        if (WidgetUpdater.ids(this).isEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }
        startTicker()
        if (intent?.getBooleanExtra(REDRAW, true) != false) refresh(force = true, delayMs = 0)
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val night = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (night != lastNight) {
            lastNight = night
            // The widget swaps to its other bitmap by itself; redraw anyway so the in-app
            // previews and anything mode-dependent catch up.
            WallpaperAccent.invalidate()
        }
        refresh(force = true, delayMs = 300)
    }

    private fun refresh(force: Boolean, delayMs: Long) {
        if (!force && pending?.isActive == true) return
        pending?.cancel()
        pending = scope.launch {
            if (delayMs > 0) delay(delayMs)
            // Nobody can see the home screen while the screen is off or the lock screen is up;
            // the next unlock redraws whatever changed in the meantime.
            val power = getSystemService(PowerManager::class.java)
            if (power?.isInteractive == false) return@launch
            if (getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true) return@launch
            val ids = WidgetUpdater.ids(this@LiveUpdateService)
            if (ids.isEmpty()) {
                stopSelf()
                return@launch
            }
            WidgetUpdater.update(this@LiveUpdateService, ids, force)
        }
    }

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, tr("Live widget updates"), NotificationManager.IMPORTANCE_MIN).apply {
                    description = tr("Shown while WidgetLab keeps your widgets up to date")
                    setShowBadge(false)
                },
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent().setClassName(Bridge.APP, Bridge.MAIN_ACTIVITY), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_widgets)
            .setContentTitle(tr("Keeping widgets up to date"))
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(receiver) }
        runCatching { unregisterReceiver(switchReceiver) }
        runCatching { unregisterReceiver(deviceReceiver) }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL = "live_updates"
        private const val NOTIFICATION_ID = 1
        /** Android's own, though it has no public name. */
        private const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"

        /**
         * How often a live widget (Cores, System) is redrawn while it is on the Home screen, so
         * its figures move while you watch. A second is still a long window for the CPU reading:
         * the idle counters are microseconds, so it spans a million of them, and CpuProvider
         * refuses any gap under 250 ms, where the sampling itself would start to show. The
         * chart takes only every fifth or so of these readings (HISTORY_STEP_MS) so it keeps
         * covering five minutes.
         */
        private const val FAST_TICK_MS = 1_000L

        /**
         * Starts the service if there are widgets. Android only lets an app start it from the
         * foreground, at boot, or right after a widget tap; elsewhere this quietly does nothing.
         */
        private const val REDRAW = "redraw"

        /** Without [redraw] where whoever starts it draws the widgets anyway: both would send each of them twice. */
        fun start(ctx: Context, redraw: Boolean = true) {
            if (WidgetUpdater.ids(ctx).isEmpty()) return
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, LiveUpdateService::class.java).putExtra(REDRAW, redraw)) }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, LiveUpdateService::class.java))
        }
    }
}

/** Starts the live updates after the phone restarts or the app is updated. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> LiveUpdateService.start(context)
        }
    }
}
