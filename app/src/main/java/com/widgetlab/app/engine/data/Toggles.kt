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
import com.widgetlab.app.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Wi-Fi, Bluetooth, the ringer and the flashlight: how each is set now, and switching them. */
object TogglesProvider : DataProvider {
    override val keys = mapOf("toggles.data" to "Wi-Fi, Bluetooth, sound and flashlight, on or off")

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
                    CoroutineScope(Dispatchers.Default).launch { WidgetUpdater.updateAll(app, force = false) }
                }
            }, Handler(Looper.getMainLooper()))
        }
        return torchId
    }

    /** Silencing the ringer counts as Do Not Disturb, which Android asks the user to allow once. */
    fun canSilence(ctx: Context): Boolean =
        runCatching { ctx.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted }.getOrNull() == true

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
     * phone refused, as it does in airplane mode.
     */
    @Suppress("DEPRECATION")
    fun flipWifi(ctx: Context): Boolean =
        ctx.applicationContext.getSystemService(WifiManager::class.java)?.setWifiEnabled(!wifiOn(ctx)) == true

    /** The same for Bluetooth, which Android allows an app built for Android 12 or older. */
    @SuppressLint("MissingPermission") // asked for in ToggleActivity before this is reached
    @Suppress("DEPRECATION")
    fun flipBluetooth(ctx: Context): Boolean {
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return false
        return if (bluetoothOn(ctx)) adapter.disable() else adapter.enable()
    }

    fun canSwitchBluetooth(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    override fun collect(context: Context, out: MutableMap<String, String>) {
        val wifi = wifiOn(context)
        val bt = bluetoothOn(context)
        val ringer = when (context.getSystemService(AudioManager::class.java)?.ringerMode) {
            AudioManager.RINGER_MODE_VIBRATE -> 1
            AudioManager.RINGER_MODE_SILENT -> 2
            else -> 0
        }
        val id = torch(context)
        fun onOff(on: Boolean) = if (on) "On" else "Off"
        val data = TogglesData(
            items = listOf(
                ToggleItem("wifi", "Wi-Fi", onOff(wifi), if (wifi) 1 else 0),
                ToggleItem("bt", "Bluetooth", onOff(bt), if (bt) 1 else 0),
                ToggleItem("sound", "Sound", listOf("Ring", "Vibrate", "Silent")[ringer], ringer),
                ToggleItem("torch", "Flashlight", if (id == null) "No flash" else onOff(torchOn), if (torchOn) 1 else 0),
            ),
            names = com.widgetlab.app.engine.store.BoardOptions.toggleNames(context),
            pair = com.widgetlab.app.engine.store.BoardOptions.togglePair(context),
            canSilence = canSilence(context),
        )
        out["toggles.data"] = BoardJson.encodeToString(TogglesData.serializer(), data)
    }

    /** Ring, then vibrate, then silent, then ring again. Skips vibrate on a device that can't. */
    fun nextSound(ctx: Context) {
        val am = ctx.getSystemService(AudioManager::class.java) ?: return
        @Suppress("DEPRECATION")
        val buzzes = ctx.getSystemService(Vibrator::class.java)?.hasVibrator() == true
        am.ringerMode = when (am.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> if (buzzes) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_SILENT
            AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
            else -> AudioManager.RINGER_MODE_NORMAL
        }
    }

    fun flipTorch(ctx: Context) {
        val id = torch(ctx) ?: return
        val on = !torchOn
        ctx.getSystemService(CameraManager::class.java)?.setTorchMode(id, on)
        torchOn = on
    }
}
