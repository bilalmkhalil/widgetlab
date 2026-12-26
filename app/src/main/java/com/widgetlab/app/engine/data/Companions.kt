package com.widgetlab.app.engine.data

import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * The earbuds and the watch connected to the phone, with their batteries. Android passes on
 * whatever level a device reports over Bluetooth: one figure for a pair of earbuds, and nothing
 * for a device that keeps it to its own app. One without a level is left out, as there would be
 * nothing to draw. Needs the Nearby devices permission; without it there simply are none.
 *
 * How long each has left is worked out here from how fast its level has been falling, since no
 * device says so itself. The readings are kept on the phone for a day and a half.
 */
object Companions {
    /** Android's own broadcast when a device reports its level. Not in the SDK, but any app may listen. */
    const val LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"

    /** Debug builds only: said to be connected in place of the real ones, where there is no Bluetooth. */
    @Volatile var pretend: List<BatteryDevice>? = null

    /** The widgets are asked about every second while one of them is live; Bluetooth is not. */
    private const val FRESH_MS = 20_000L
    private var known: List<BatteryDevice> = emptyList()
    private var readAt = 0L

    /** Something connected, disconnected or reported a level: read it all again at the next ask. */
    @Synchronized
    fun forget() { readAt = 0L }

    @Synchronized
    fun connected(ctx: Context): List<BatteryDevice> {
        pretend?.let { return it }
        val now = SystemClock.elapsedRealtime()
        if (readAt != 0L && now - readAt < FRESH_MS) return known
        known = runCatching { read(ctx.applicationContext) }.getOrDefault(emptyList())
        readAt = now
        return known
    }

    @SuppressLint("MissingPermission") // checked first
    private fun read(ctx: Context): List<BatteryDevice> {
        if (!TogglesProvider.canSwitchBluetooth(ctx)) return emptyList()
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        val found = ArrayList<BatteryDevice>()
        for (d in adapter.bondedDevices.orEmpty()) {
            val kind = kind(d) ?: continue
            if (hidden(d, "isConnected") != true) {
                asked.remove(d.address)
                continue
            }
            val level = (hidden(d, "getBatteryLevel") as? Int)?.takeIf { it in 0..100 } ?: asked[d.address]?.level
            ask(ctx, d, level)
            if (level != null) found += BatteryDevice(kind, level, left(ctx, d.address, level))
        }
        // One of each at most. With two, the one that runs out first is the one to know about.
        return found.sortedBy { it.level }.distinctBy { it.kind }.sortedBy { it.kind }
    }

    /** Both are kept out of the SDK, though every app may call them. */
    private fun hidden(d: BluetoothDevice, name: String): Any? =
        runCatching { BluetoothDevice::class.java.getMethod(name).invoke(d) }.getOrNull()

    /** What it says it is, then what it is called: some watches and earbuds do not say. */
    @SuppressLint("MissingPermission")
    private fun kind(d: BluetoothDevice): String? {
        val name = d.name.orEmpty().lowercase()
        when (d.bluetoothClass?.deviceClass) {
            BluetoothClass.Device.WEARABLE_WRIST_WATCH -> return BatteryDevice.WATCH
            BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
            BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES -> return BatteryDevice.BUDS
        }
        return when {
            WATCH.containsMatchIn(name) -> BatteryDevice.WATCH
            BUDS.containsMatchIn(name) -> BatteryDevice.BUDS
            else -> null
        }
    }

    private val WATCH = Regex("""watch|\bband\b|amazfit|\bfit\b""")
    private val BUDS = Regex("""buds|pods|\bear\b|earphone|headphone|headset|enco|\btws\b""")

    // ---------------------------------------------------------------- asking the device itself

    /** What a device answered, and when it was last asked. */
    private class Answer(val at: Long, val level: Int?)
    private val asked = ConcurrentHashMap<String, Answer>()
    private val SERVICE = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
    private val LEVEL = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")
    private const val ASK_AGAIN_MS = 15 * 60_000L
    private const val ASK_FOR_MS = 15_000L

    /**
     * Reads the standard battery service of a device Android has no level for, as most watches
     * are. It joins the connection that is already there, takes one reading and lets go, a few
     * times an hour at most.
     */
    @SuppressLint("MissingPermission")
    private fun ask(ctx: Context, d: BluetoothDevice, level: Int?) {
        val before = asked[d.address]
        if (level != null && before == null) return // Android knows it
        if (d.type == BluetoothDevice.DEVICE_TYPE_CLASSIC) return
        val now = SystemClock.elapsedRealtime()
        if (before != null && now - before.at < ASK_AGAIN_MS) return
        asked[d.address] = Answer(now, before?.level)
        val gatt = runCatching {
            d.connectGatt(ctx, false, object : BluetoothGattCallback() {
                override fun onConnectionStateChange(g: BluetoothGatt, status: Int, state: Int) {
                    if (state == BluetoothProfile.STATE_CONNECTED) g.discoverServices() else g.close()
                }

                override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                    val c = g.getService(SERVICE)?.getCharacteristic(LEVEL)
                    if (c == null || !g.readCharacteristic(c)) g.disconnect()
                }

                @Deprecated("The one Android calls below 13, and still calls above it")
                @Suppress("DEPRECATION")
                override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
                    val v = c.value?.firstOrNull()?.toInt()?.takeIf { status == BluetoothGatt.GATT_SUCCESS && it in 0..100 }
                    g.disconnect()
                    if (v == null) return
                    asked[d.address] = Answer(now, v)
                    forget()
                    DataRegistry.changed(ctx)
                }
            }, BluetoothDevice.TRANSPORT_LE)
        }.getOrNull() ?: return
        // Never left holding on, whatever the device does.
        Handler(Looper.getMainLooper()).postDelayed({
            runCatching { gatt.disconnect() }
            runCatching { gatt.close() }
        }, ASK_FOR_MS)
    }

    // ---------------------------------------------------------------- how long it has left

    /** A reading: minutes since the epoch, and the level. */
    internal class Reading(val t: Long, val level: Int)

    private const val KEEP_MIN = 36 * 60L
    /** Read further apart than this it was not connected in between, so nothing is known of that time. */
    private const val APART_MIN = 30L
    private const val EVERY_MIN = 5L

    /** Notes this reading, then says how many minutes are left by the ones so far. */
    private fun left(ctx: Context, address: String, level: Int): Int? {
        val prefs = ctx.getSharedPreferences("companions", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis() / 60_000L
        val log = prefs.getString(address, null).orEmpty().split(';').mapNotNull { r ->
            val (t, l) = r.split(',').takeIf { it.size == 2 } ?: return@mapNotNull null
            Reading(t.toLongOrNull() ?: return@mapNotNull null, l.toIntOrNull() ?: return@mapNotNull null)
        }.filter { it.t in now - KEEP_MIN..now }
        val last = log.lastOrNull()
        val all = if (last != null && last.level == level && now - last.t < EVERY_MIN) log else log + Reading(now, level)
        if (all !== log) prefs.edit().putString(address, all.joinToString(";") { "${it.t},${it.level}" }).apply()
        return estimate(all, level)
    }

    /**
     * How long [level] lasts at the rate these readings fell, or null while they say too little.
     * Earbuds report in steps of ten, so it takes one whole step to have a rate at all.
     */
    internal fun estimate(log: List<Reading>, level: Int): Int? {
        var fell = 0
        var min = 0L
        for ((a, b) in log.zipWithNext()) {
            val apart = b.t - a.t
            // A climb is the case or the charger.
            if (apart !in 1..APART_MIN || b.level > a.level) continue
            fell += a.level - b.level
            min += apart
        }
        if (fell < 5 || min < 30) return null
        return (level * min.toFloat() / fell).roundToInt()
    }
}
