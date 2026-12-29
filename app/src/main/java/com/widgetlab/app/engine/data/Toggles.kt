package com.widgetlab.app.engine.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.os.Vibrator
import androidx.core.content.ContextCompat
import com.widgetlab.app.engine.tr
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/** Wi-Fi, Bluetooth, the ringer and the flashlight: how each is set now, and switching them. */
object TogglesProvider : DataProvider {
    override val keys = mapOf("toggles.data" to "Wi-Fi, Bluetooth, sound and flashlight, on or off")

    /** Debug builds: switches that only pretend, for a simulator that has none. */
    @Volatile internal var pretend: java.util.concurrent.ConcurrentHashMap<String, Int>? = null

    @Volatile private var torchOn = false
    private var torchId: String? = null
    private var watching = false

    /**
     * The flashlight has no "is it on" to ask for; the camera service only tells whoever is
     * listening. It answers at once on registering, so this is right from then on, whichever app
     * or tile switched it.
     */
    @Synchronized
    private fun torch(ctx: Context): String? {
        if (watching) return torchId
        watching = true
        val cm = ctx.getSystemService(CameraManager::class.java) ?: return null
        torchId = runCatching {
            cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull() ?: return null
        val app = ctx.applicationContext
        runCatching {
            cm.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    if (cameraId != torchId || torchOn == enabled) return
                    torchOn = enabled
                    DataRegistry.changed(app)
                }
            }, Handler(Looper.getMainLooper()))
        }
        return torchId
    }

    /** Silencing the ringer counts as Do Not Disturb, which Android asks the user to allow once. */
    fun canSilence(ctx: Context): Boolean =
        pretend != null || runCatching { ctx.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted }.getOrNull() == true

    // On their way on count as on, so a circle fills at the tap and not a second or two later.
    private fun wifiOn(ctx: Context): Boolean = runCatching {
        ctx.applicationContext.getSystemService(WifiManager::class.java)?.wifiState in
            listOf(WifiManager.WIFI_STATE_ENABLED, WifiManager.WIFI_STATE_ENABLING)
    }.getOrDefault(false)

    @SuppressLint("MissingPermission") // only whether it is on, which needs no permission from Android 12
    private fun bluetoothOn(ctx: Context): Boolean = runCatching {
        ctx.getSystemService(BluetoothManager::class.java)?.adapter?.state in
            listOf(BluetoothAdapter.STATE_ON, BluetoothAdapter.STATE_TURNING_ON)
    }.getOrDefault(false)

    /**
     * Switches Wi-Fi, with no question asked. Android allows that only to an app built for
     * Android 9 or older, which is why targetSdk is 28 (see app/build.gradle.kts). False if the
     * phone refused, as it does in airplane mode. Goes [to] where that is given, and over otherwise.
     */
    @Suppress("DEPRECATION")
    fun flipWifi(ctx: Context, to: Boolean? = null): Boolean {
        pretend?.let { return true.also { _ -> it["wifi"] = to(to, it["wifi"]) } }
        val on = to ?: !settled("wifi", wifiOn(ctx))
        return (ctx.applicationContext.getSystemService(WifiManager::class.java)?.setWifiEnabled(on) == true).also { if (it) flipped("wifi", on) }
    }
    private fun to(to: Boolean?, was: Int?) = if (to ?: (was != 1)) 1 else 0
    private fun flipped(key: String, on: Boolean) { thrown[key] = on to android.os.SystemClock.elapsedRealtime() }

    /** The same for Bluetooth, which Android allows an app built for Android 12 or older. */
    @SuppressLint("MissingPermission") // asked for in ToggleActivity before this is reached
    @Suppress("DEPRECATION")
    fun flipBluetooth(ctx: Context, to: Boolean? = null): Boolean {
        pretend?.let { return true.also { _ -> it["bt"] = to(to, it["bt"]) } }
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return false
        val on = to ?: !settled("bt", bluetoothOn(ctx))
        if (on == bluetoothOn(ctx)) return true
        return (if (on) adapter.enable() else adapter.disable()).also { if (it) flipped("bt", on) }
    }

    fun canSwitchBluetooth(ctx: Context): Boolean = pretend != null ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    override fun collect(context: Context, out: MutableMap<String, String>) {
        out["toggles.data"] = BoardJson.encodeToString(TogglesData.serializer(), data(context))
    }

    /** How long a switch is given to come round after it was thrown, in ms. */
    const val SETTLES = 2_500L
    private val thrown = java.util.concurrent.ConcurrentHashMap<String, Pair<Boolean, Long>>()

    /** [real], or what it was just switched to while the phone is still getting there. */
    private fun settled(key: String, real: Boolean): Boolean {
        val (to, at) = thrown[key] ?: return real
        if (to != real && android.os.SystemClock.elapsedRealtime() - at < SETTLES) return to
        thrown.remove(key)
        return real
    }

    private fun loud(am: AudioManager?, stream: Int): Float {
        val most = am?.getStreamMaxVolume(stream)?.takeIf { it > 0 } ?: return 0f
        return (am.getStreamVolume(stream) / most.toFloat()).coerceIn(0f, 1f)
    }

    /** Sets how loud media or the ringtone is, from 0 to 1. False if the phone won't have it. */
    fun setLoud(ctx: Context, media: Boolean, part: Float): Boolean {
        val am = ctx.getSystemService(AudioManager::class.java) ?: return false
        val stream = if (media) AudioManager.STREAM_MUSIC else AudioManager.STREAM_RING
        // Nothing to ring with is Vibrate or Silent, and it is one of them already.
        if (!media && part == 0f && am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return true
        val to = Math.round(part * am.getStreamMaxVolume(stream)).coerceAtLeast(am.getStreamMinVolume(stream))
        if (am.getStreamVolume(stream) == to && (media || am.ringerMode == AudioManager.RINGER_MODE_NORMAL)) return true
        // Out of Silent it takes the access that Silent does.
        if (!media) return runCatching { am.setStreamVolume(stream, to, 0) }.isSuccess
        if (direct) {
            am.setStreamVolume(stream, to, 0)
            if (am.getStreamVolume(stream) == to) return true
            direct = false
        }
        goal = to
        walking.incrementAndGet()
        walker.execute { try { walk(am) } finally { walking.decrementAndGet() } }
        return true
    }

    /**
     * Whether the phone lets media be set to a place at once. ColorOS keeps that for the apps on a
     * list of its own and says nothing when it refuses; a step louder or softer it leaves to all.
     */
    @Volatile private var direct = true
    @Volatile private var goal = 0
    private val walking = AtomicInteger()
    private val walker by lazy { Executors.newSingleThreadExecutor() }

    /** Media is on its way to where it was set, and not there yet. */
    val onItsWay get() = walking.get() > 0

    /** Steps media to [goal], as near as the phone's steps come to it. The goal may move meanwhile. */
    private fun walk(am: AudioManager) {
        val most = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        var at = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        var step = 1
        // Never without an end: something else may be turning it the other way.
        repeat(2 * most + 20) {
            val to = goal
            val left = to - at
            // All the way off and all the way up are reached, however near it is.
            if (left == 0 || (to in 1 until most && abs(left) * 2 <= step)) return
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (left > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
            val now = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (now == at) return
            step = abs(now - at)
            at = now
        }
    }

    fun data(context: Context): TogglesData {
        val pretend = pretend
        val wifi = pretend?.let { it["wifi"] == 1 } ?: settled("wifi", wifiOn(context))
        val bt = pretend?.let { it["bt"] == 1 } ?: settled("bt", bluetoothOn(context))
        val torchOn = pretend?.let { it["torch"] == 1 } ?: torchOn
        val am = context.getSystemService(AudioManager::class.java)
        val ringer = pretend?.get("sound") ?: when (am?.ringerMode) {
            AudioManager.RINGER_MODE_VIBRATE -> 1
            AudioManager.RINGER_MODE_SILENT -> 2
            else -> 0
        }
        val id = if (pretend != null) "" else torch(context)
        fun onOff(on: Boolean) = if (on) tr("On") else tr("Off")
        return TogglesData(
            items = listOf(
                ToggleItem("wifi", "Wi-Fi", onOff(wifi), if (wifi) 1 else 0),
                ToggleItem("bt", "Bluetooth", onOff(bt), if (bt) 1 else 0),
                ToggleItem("sound", tr("Sound"), listOf(tr("Ring"), tr("Vibrate"), tr("Silent"))[ringer], ringer),
                ToggleItem("torch", tr("Flashlight"), if (id == null) tr("No flash") else onOff(torchOn), if (torchOn) 1 else 0),
            ),
            names = com.widgetlab.app.engine.store.BoardOptions.toggleNames(context),
            pair = com.widgetlab.app.engine.store.BoardOptions.togglePair(context),
            canSilence = canSilence(context),
            media = loud(am, AudioManager.STREAM_MUSIC),
            ring = loud(am, AudioManager.STREAM_RING),
            colorful = com.widgetlab.app.engine.store.BoardOptions.toggleColorful(context),
            accent = com.widgetlab.app.engine.render.ToggleColors.accent(context),
        )
    }

    /** Ring, then vibrate, then silent, then ring again. Skips vibrate on a device that can't. Or straight [to] one of them. */
    fun nextSound(ctx: Context, to: Int? = null) {
        pretend?.let { it["sound"] = to ?: ((it["sound"] ?: 0) + 1) % 3; return }
        val am = ctx.getSystemService(AudioManager::class.java) ?: return
        @Suppress("DEPRECATION")
        val buzzes = ctx.getSystemService(Vibrator::class.java)?.hasVibrator() == true
        am.ringerMode = if (to != null) listOf(AudioManager.RINGER_MODE_NORMAL, AudioManager.RINGER_MODE_VIBRATE, AudioManager.RINGER_MODE_SILENT)[to.coerceIn(0, 2)] else when (am.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> if (buzzes) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_SILENT
            AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
            else -> AudioManager.RINGER_MODE_NORMAL
        }
    }

    fun flipTorch(ctx: Context, to: Boolean? = null) {
        pretend?.let { it["torch"] = to(to, it["torch"]); return }
        val id = torch(ctx) ?: return
        val on = to ?: !torchOn
        ctx.getSystemService(CameraManager::class.java)?.setTorchMode(id, on)
        torchOn = on
    }
}
