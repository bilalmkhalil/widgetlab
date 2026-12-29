package com.widgetlab.app.engine.data

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.Display
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.core.content.ContextCompat
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.capital
import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.trAbout
import com.widgetlab.app.engine.trCount
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * A data provider fills in `{key}` placeholders used by designs.
 * [keys] documents what it offers (for the future visual editor).
 */
interface DataProvider {
    val keys: Map<String, String>
    fun collect(context: Context, out: MutableMap<String, String>)
}

object DataRegistry {
    val providers: List<DataProvider> = listOf(TimeProvider, ProgressProvider, BatteryProvider, DeviceProvider, SystemProvider, CpuProvider, MoonProvider, WeatherProvider,
        CountdownProvider, CalendarProvider, UsageProvider, SpeedProvider, StepsProvider, WorldClockProvider, ClocksProvider, TogglesProvider, MusicProvider)

    /** All available keys with descriptions. */
    val catalog: Map<String, String> get() = providers.fold(emptyMap()) { acc, p -> acc + p.keys }

    /**
     * Called when a value arrives on its own rather than being read: the weather came in, the
     * flashlight was switched. The helper redraws the widgets on it; WidgetLab has none to redraw.
     */
    @Volatile var onChange: ((Context) -> Unit)? = null
    internal fun changed(ctx: Context) { onChange?.invoke(ctx) }

    fun collect(context: Context): Map<String, String> {
        val ctx = context.applicationContext
        val out = HashMap<String, String>()
        for (p in providers) runCatching { p.collect(ctx, out) }
        return out
    }
}

private fun timeNow(ctx: Context): String = DateFormat.getTimeFormat(ctx).format(Date())

object TimeProvider : DataProvider {
    override val keys = mapOf(
        "date.day" to "Day of month (6)",
        "date.weekday" to "Weekday (Saturday)",
        "date.weekday_short" to "Short weekday (Sat)",
        "date.month" to "Month (December)",
        "date.month_short" to "Short month (Dec)",
        "date.year" to "Year",
        "date.week" to "Week of year",
        "date.day_of_year" to "Day of year",
        "date.days_in_year" to "Days in this year",
        "date.days_in_month" to "Days in this month",
        "time.updated" to "Time of last refresh",
    )

    override fun collect(context: Context, out: MutableMap<String, String>) {
        val loc = Lang.locale
        val date = LocalDateTime.now().toLocalDate()
        out["date.day"] = date.dayOfMonth.toString()
        out["date.weekday"] = date.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, loc).capital()
        out["date.weekday_short"] = date.dayOfWeek.getDisplayName(TextStyle.SHORT_STANDALONE, loc)
        out["date.month"] = date.month.getDisplayName(TextStyle.FULL_STANDALONE, loc).capital()
        out["date.month_short"] = date.month.getDisplayName(TextStyle.SHORT_STANDALONE, loc)
        out["date.year"] = date.year.toString()
        out["date.week"] = date.get(WeekFields.of(Locale.getDefault()).weekOfWeekBasedYear()).toString()
        out["date.day_of_year"] = date.dayOfYear.toString()
        out["date.days_in_year"] = date.lengthOfYear().toString()
        out["date.days_in_month"] = date.lengthOfMonth().toString()
        out["time.updated"] = timeNow(context)
    }
}

object ProgressProvider : DataProvider {
    override val keys = mapOf(
        "progress.day" to "% of today passed",
        "progress.week" to "% of this week passed",
        "progress.month" to "% of this month passed",
        "progress.year" to "% of this year passed",
        "progress.year_days_left" to "Days left in the year",
        "progress.month_days_left" to "Days left in the month",
        "progress.month_days_word" to "The words after that number (days left)",
        "progress.day_left" to "Time left today (5h 12m)",
    )

    override fun collect(context: Context, out: MutableMap<String, String>) {
        val now = LocalDateTime.now()
        val date = now.toLocalDate()
        val dayFrac = now.toLocalTime().toSecondOfDay() / 86_400.0
        val dow = date.get(WeekFields.of(Locale.getDefault()).dayOfWeek()) // 1..7
        fun pct(v: Double) = (v * 100).toInt().coerceIn(0, 100).toString()
        out["progress.day"] = pct(dayFrac)
        out["progress.week"] = pct(((dow - 1) + dayFrac) / 7.0)
        out["progress.month"] = pct(((date.dayOfMonth - 1) + dayFrac) / date.lengthOfMonth())
        out["progress.year"] = pct(((date.dayOfYear - 1) + dayFrac) / date.lengthOfYear())
        out["progress.year_days_left"] = (date.lengthOfYear() - date.dayOfYear).toString()
        (date.lengthOfMonth() - date.dayOfMonth).let {
            out["progress.month_days_left"] = it.toString()
            out["progress.month_days_word"] = trCount(it, "day left", "days left")
        }
        out["progress.day_left"] = formatDuration(86_400L - now.toLocalTime().toSecondOfDay())
    }
}

object BatteryProvider : DataProvider {
    override val keys = mapOf(
        "battery.level" to "Battery % (0-100)",
        "battery.status" to "Charging / On battery / Fully charged",
        "battery.eta" to "Time until full, or the battery temperature",
        "battery.temp" to "Temperature (31.5°C)",
        "battery.voltage" to "Voltage (4.12 V)",
        "battery.health" to "Health (Good)",
        "battery.plug" to "Power source (USB, AC, Wireless)",
        "battery.charging" to "1 while charging or full on the charger, else 0",
        "battery.temp_short" to "Temperature, rounded (34°C)",
        "battery.time" to "Full in 1h 20m / Fully charged / Charging / On battery",
        "battery.timeline" to "The last day as minutes:%/h:on-charger per stretch",
        "battery.unplug_epoch" to "When that day's window begins, in milliseconds",
        "battery.used_pct" to "Battery spent over the window, charging not counted back",
        "battery.left" to "How long it has left at the rate it has really been running",
        "battery.left_short" to "The same, in a few letters (9h left, Full in 40m)",
        "battery.screen_on" to "Screen-on time inside the window",
        "battery.rate" to "Average drain off the charger, %/h",
        "battery.board" to "The phone's day and the earbuds and watch connected to it, for the Battery styles",
    )

    override fun collect(context: Context, out: MutableMap<String, String>) {
        val bm = context.getSystemService(BatteryManager::class.java)
        val intent = ContextCompat.registerReceiver(
            context, null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }
            ?: intent?.let {
                val l = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val s = it.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                if (l >= 0 && s > 0) l * 100 / s else null
            } ?: 0
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING
        val full = status == BatteryManager.BATTERY_STATUS_FULL || (plugged != 0 && level >= 100)

        out["battery.level"] = level.toString()
        out["battery.charging"] = if (charging || full) "1" else "0"
        out["battery.status"] = when {
            full -> tr("Fully charged")
            charging -> tr("Charging")
            plugged != 0 -> tr("Plugged in")
            else -> tr("On battery")
        }
        val remaining = if (charging) bm.computeChargeTimeRemaining() else -1
        out["battery.eta"] = when {
            charging && remaining > 0 -> tr("Full in {0}", formatDuration(remaining / 1000))
            charging -> tr("Charging…")
            // Not charging: the battery's temperature, which only moves slowly (a clock time
            // here would change every minute and say nothing the screen doesn't).
            else -> intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                ?.takeIf { it != Int.MIN_VALUE }?.let { "${(it / 10f).roundToInt()}°C" } ?: tr("On battery")
        }
        out["battery.time"] = when {
            full -> tr("Fully charged")
            charging && remaining > 0 -> tr("Full in {0}", formatDuration(remaining / 1000))
            charging -> tr("Charging")
            plugged != 0 -> tr("Plugged in")
            else -> tr("On battery")
        }
        intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            ?.takeIf { it != Int.MIN_VALUE }
            ?.let {
                out["battery.temp"] = String.format(Lang.locale, "%.1f°C", it / 10f)
                out["battery.temp_short"] = "${(it / 10f).roundToInt()}°C"
            }
        intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)?.takeIf { it > 0 }?.let { mv ->
            val volts = if (mv > 100) mv / 1000f else mv.toFloat()
            out["battery.voltage"] = String.format(Lang.locale, "%.2f V", volts)
        }
        out["battery.health"] = when (intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> trAbout("battery", "Good")
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> trAbout("battery", "Overheat")
            BatteryManager.BATTERY_HEALTH_DEAD -> trAbout("battery", "Dead")
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> trAbout("battery", "Over voltage")
            BatteryManager.BATTERY_HEALTH_COLD -> trAbout("battery", "Cold")
            else -> trAbout("battery", "Unknown")
        }
        // Absent until the phone has been watched long enough to have a run to show; the
        // renderer draws its waiting state when it finds nothing here.
        val timeline = BatteryHistory.timeline(context)
        out["battery.board"] = BoardJson.encodeToString(
            BatteryData.serializer(),
            board(context, timeline, level, charging, full, (remaining / 60_000L).toInt().takeIf { charging && remaining > 0 }),
        )
        timeline?.let { tl ->
            out["battery.timeline"] = tl.spans.joinToString(",") {
                "${it.minutes}:" + String.format(Locale.US, "%.2f", it.rate) + if (it.charging) ":1" else ":0"
            }
            out["battery.unplug_epoch"] = tl.startMs.toString()
            out["battery.used_pct"] = tl.usedPct.toString()

            // How fast it actually went, over the stretches off the charger only.
            // Spent off the charger over time off the charger: both sides from the same stretches.
            val rate = if (tl.drainMin > 0) tl.drainPct * 60f / tl.drainMin else 0f
            out["battery.rate"] = String.format(Locale.US, "%.1f%%/h", rate)

            // The one figure people actually want off a battery widget is how long it has
            // left, so it is worked out from the rate this phone has really been running at
            // rather than from a manufacturer's number. "About" is not hedging: the estimate
            // is only as good as the last day, and saying so is more use than a false minute.
            out["battery.left"] = when {
                full -> tr("Fully charged")
                charging && remaining > 0 -> tr("Full in {0}", formatDuration(remaining / 1000))
                charging -> tr("Charging")
                // Below this the arithmetic says days and means nothing; the phone has been
                // sitting still and the first real use will change the answer completely.
                rate < 0.4f -> tr("Days left at this rate")
                else -> tr("About {0} left", formatDuration(((level / rate) * 3600f).toLong().coerceAtMost(48 * 3600L), coarse = true))
            }

            // The same answer for a quarter of a small dial's rim, in whole hours.
            fun hours(ms: Long): String {
                val min = ms / 60_000L
                return if (min >= 60) tr("{0}h", (min + 30) / 60) else tr("{0}m", min.coerceAtLeast(1))
            }
            out["battery.left_short"] = when {
                full -> trAbout("battery", "Full")
                charging && remaining > 0 -> tr("Full in {0}", hours(remaining))
                charging -> tr("Charging")
                rate < 0.4f -> tr("Days left")
                else -> tr("{0} left", hours(((level / rate) * 3_600_000f).toLong().coerceAtMost(48 * 3_600_000L)))
            }

            out["battery.screen_on"] = when {
                tl.screenOnMin >= 1 -> tr("{0} on screen", formatDuration(tl.screenOnMin * 60L))
                else -> tr("Screen barely on")
            }
        }
        out["battery.plug"] = when {
            plugged and BatteryManager.BATTERY_PLUGGED_AC != 0 -> "AC"
            plugged and BatteryManager.BATTERY_PLUGGED_USB != 0 -> "USB"
            plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS != 0 -> tr("Wireless")
            plugged != 0 -> tr("Dock")
            else -> tr("Unplugged")
        }
    }

    internal fun board(ctx: Context, tl: BatteryHistory.Timeline?, level: Int, charging: Boolean, full: Boolean, toFull: Int?): BatteryData {
        val now = LocalDateTime.now()
        val is24 = DateFormat.is24HourFormat(ctx)
        val rate = if (tl != null && tl.drainMin > 0) tl.drainPct * 60f / tl.drainMin else null
        val idle = !charging && !full && rate != null && rate < 0.4f
        return BatteryData(
            level = level, charging = charging || full, full = full,
            leftMin = when {
                full || idle -> null
                charging -> toFull
                else -> rate?.let { (level / it * 60f).toInt().coerceAtMost(48 * 60) }
            },
            idle = idle,
            screenMin = tl?.screenOnMin ?: 0,
            day = tl?.spans.orEmpty().map {
                BatteryStretch(it.minutes, (it.rate * it.minutes / 60f * (if (it.charging) 1 else -1) * 100).roundToInt() / 100f, it.charging)
            },
            levels = tl?.levels.orEmpty(),
            chargedAt = tl?.chargedMs?.takeIf { !charging && !full }?.let {
                val t = java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).plusMinutes(30)
                hourLabel(is24, t.hour)
            }.orEmpty(),
            now = now.hour * 60 + now.minute, weekday = now.dayOfWeek.value, is24 = is24,
            devices = Companions.connected(ctx),
        )
    }
}

object DeviceProvider : DataProvider {
    override val keys = mapOf(
        "device.model" to "Device name",
        "device.name" to "The phone's name as set in Settings (OPPO Reno15 5G)",
        "device.short_name" to "The name without the maker in front (Reno15 5G)",
        "device.brand" to "Maker (OPPO)",
        "device.model_code" to "Model number (CPH2825)",
        "device.android" to "Android version",
        "device.os" to "The maker's system and version (ColorOS 17.0), else the Android version",
        "device.patch" to "Security update (Nov 2026)",
        "device.chip" to "Processor (Qualcomm SM7750)",
        "device.cores" to "Processor cores (8 cores)",
        "device.screen" to "Screen resolution (1256 × 2760)",
        "device.refresh" to "Highest refresh rate (120 Hz)",
        "device.uptime" to "Time since last reboot",
        "storage.free" to "Free storage",
        "storage.used" to "Used storage",
        "storage.free_value" to "Free storage, the number alone (345)",
        "storage.free_unit" to "Free storage, the unit alone (GB)",
        "storage.total" to "Total storage",
        "storage.used_pct" to "Storage used %",
        "ram.free" to "Available memory",
        "ram.used" to "Memory in use",
        "ram.total" to "Total memory",
        "ram.used_pct" to "Memory used %",
        "ram.state" to "One word for how busy memory is (relaxed / busy / full)",
        "net.type" to "Wi-Fi / Mobile data / Offline",
        "net.operator" to "Mobile network name, or the connection type",
        "net.icon" to "Icon name for the connection (wifi / signal)",
    )

    override fun collect(context: Context, out: MutableMap<String, String>) {
        out["device.model"] = Settings.Global.getString(context.contentResolver, "device_name")
            ?.takeIf { it.isNotBlank() }
            ?: "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
        out["device.name"] = out["device.model"]!!
        out["device.brand"] = Build.BRAND.uppercase(Locale.ROOT).takeIf { it.length <= 4 }
            ?: Build.BRAND.replaceFirstChar { it.uppercase() }
        out["device.model_code"] = Build.MODEL
        out["device.short_name"] = out["device.name"]!!.let { name ->
            val brand = Build.BRAND
            if (name.length > brand.length + 1 && name.startsWith("$brand ", ignoreCase = true)) {
                name.substring(brand.length + 1)
            } else name
        }
        out["device.android"] = "Android ${Build.VERSION.RELEASE}"
        out["device.os"] = makerOs() ?: "Android ${Build.VERSION.RELEASE}"
        runCatching {
            val patch = LocalDate.parse(Build.VERSION.SECURITY_PATCH)
            out["device.patch"] = patch.format(DateTimeFormatter.ofPattern("LLL yyyy", Lang.locale))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && Build.SOC_MODEL.isNotBlank() && Build.SOC_MODEL != Build.UNKNOWN) {
            val maker = when (Build.SOC_MANUFACTURER.lowercase(Locale.ROOT)) {
                "qti", "qualcomm" -> "Qualcomm"
                "mediatek" -> "MediaTek"
                "google" -> "Google"
                "samsung" -> "Samsung"
                Build.UNKNOWN -> ""
                else -> Build.SOC_MANUFACTURER
            }
            out["device.chip"] = "$maker ${Build.SOC_MODEL}".trim()
        } else {
            out["device.chip"] = Build.HARDWARE
        }
        out["device.cores"] = Runtime.getRuntime().availableProcessors().let { trCount(it, "{0} core", "{0} cores") }
        context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)?.let { display ->
            val mode = display.mode
            val (a, b) = mode.physicalWidth to mode.physicalHeight
            out["device.screen"] = "${minOf(a, b)} × ${maxOf(a, b)}"
            val hz = display.supportedModes.maxOfOrNull { it.refreshRate } ?: mode.refreshRate
            out["device.refresh"] = "${hz.roundToInt()} Hz"
        }
        out["device.uptime"] = formatDuration(SystemClock.elapsedRealtime() / 1000, coarse = true)

        val stat = StatFs(Environment.getDataDirectory().path)
        val total = stat.totalBytes
        val free = stat.availableBytes
        out["storage.free"] = Formatter.formatShortFileSize(context, free)
        out["storage.used"] = Formatter.formatShortFileSize(context, total - free)
        val freeParts = out["storage.free"]!!.split(' ', '\u00A0').filter { it.isNotBlank() }
        out["storage.free_value"] = if (freeParts.size == 2) freeParts[0] else out["storage.free"]!!
        out["storage.free_unit"] = if (freeParts.size == 2) freeParts[1] else ""
        out["storage.total"] = storageSize(total)
        out["storage.used_pct"] = if (total > 0) ((total - free) * 100 / total).toString() else "0"

        val mi = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(mi)
        out["ram.free"] = Formatter.formatShortFileSize(context, mi.availMem)
        out["ram.used"] = Formatter.formatShortFileSize(context, mi.totalMem - mi.availMem)
        out["ram.total"] = ramSize(mi)
        val ramPct = if (mi.totalMem > 0) ((mi.totalMem - mi.availMem) * 100 / mi.totalMem).toInt() else 0
        out["ram.used_pct"] = ramPct.toString()
        out["ram.state"] = when {
            mi.lowMemory || ramPct >= 90 -> trAbout("memory", "full")
            ramPct >= 70 -> trAbout("memory", "busy")
            ramPct >= 45 -> trAbout("memory", "steady")
            else -> trAbout("memory", "relaxed")
        }

        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        out["net.type"] = when {
            caps == null -> tr("Offline")
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> tr("Mobile data")
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> tr("Online")
        }
        val operator = runCatching {
            context.getSystemService(TelephonyManager::class.java)?.networkOperatorName
        }.getOrNull()?.takeIf { it.isNotBlank() }
        out["net.operator"] = if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) "Wi-Fi" else operator ?: out["net.type"]!!
        out["net.icon"] = if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) "wifi" else "signal"
    }

    /** "ColorOS 17.0" and the like, from the maker's version property; null elsewhere. */
    private fun makerOs(): String? {
        val known = listOf(
            "ro.build.version.oplusrom.display" to "ColorOS",
            "ro.build.version.opporom" to "ColorOS",
            "ro.miui.ui.version.name" to "HyperOS",
            "ro.build.version.oneui" to "One UI",
        )
        for ((prop, name) in known) {
            val v = systemProperty(prop)?.removePrefix("V")?.takeIf { it.isNotBlank() } ?: continue
            return if (name == "One UI" && v.length >= 5) {
                "One UI ${v.toInt() / 10000}.${v.toInt() / 100 % 100}"
            } else "$name $v"
        }
        return null
    }

    /**
     * Storage as printed on the box: usable space is less (the system takes its share), so
     * round up to the next power of two (238 GB usable -> 256 GB, 0.95 TB -> 1 TB).
     */
    private fun storageSize(bytes: Long): String {
        val gb = bytes / 1_000_000_000.0
        if (gb < 1) return "${(bytes / 1_000_000)} MB"
        val boxed = 2.0.pow(ceil(ln(gb) / ln(2.0))).toLong()
        return if (boxed >= 1024) "${boxed / 1024} TB" else "$boxed GB"
    }

    /**
     * RAM as printed on the box: what's usable (the kernel keeps some, 11.8 GB on a 12 GB
     * phone) rounded up to the nearest size phones are sold with; RAM isn't always a power of
     * two (6, 12, 24 GB). Android 14+ also offers advertisedMem, but makers fill it in loosely
     * (ColorOS says 16 GB on a 12 GB Reno 15, counting part of its "RAM expansion" swap), so
     * it's only used when it is close to the real memory.
     */
    private fun ramSize(mi: ActivityManager.MemoryInfo): String {
        val sizes = listOf(0.5, 1.0, 1.5, 2.0, 3.0, 4.0, 6.0, 8.0, 10.0, 12.0, 16.0, 18.0, 20.0, 24.0, 32.0, 48.0, 64.0)
        val usable = mi.totalMem / 1_073_741_824.0
        val physical = sizes.firstOrNull { it >= usable } ?: ceil(usable)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && mi.advertisedMem > 0) {
            // In GiB or GB, depending on the maker; either way next to one of the usual sizes.
            val said = sizes.minBy { kotlin.math.abs(it - mi.advertisedMem / 1_073_741_824.0) }
            if (said >= usable && said <= physical) return gbLabel(said)
        }
        return gbLabel(physical)
    }

    private fun gbLabel(gb: Double): String =
        if (gb == Math.floor(gb)) "${gb.toLong()} GB" else String.format(Lang.locale, "%.1f GB", gb)
}

/**
 * The CPU's cores, read from sysfs.
 *
 * Per-core *utilisation* is not available to an ordinary app on current Android -- both
 * /proc/stat and /proc/loadavg are refused to our sandbox, which was checked on this phone -- but
 * every core's present clock is readable, and so are the floor and ceiling it is allowed to run
 * between. So a bar here means "how far up its own range is this core clocked": empty when the
 * core is parked at its floor, full when it is flat out.
 *
 * Each core is scaled against its own range rather than against the fastest core on the chip.
 * Phones have had mixed clusters for years -- this one runs three cores to 1.84 GHz, four to
 * 2.40 and one to 2.80 -- and against a shared ceiling a little core would read as half busy
 * when it was in fact at full tilt.
 */
/**
 * How hard each CPU core is working, and the recent history of that.
 *
 * Android does not let an app read /proc/stat on this phone, so the usual "busy %" is out of
 * reach. The kernel does expose, per core, how long that core has spent in each of its idle
 * states: /sys/devices/system/cpu/cpuN/cpuidle/stateS/time, in microseconds and only ever
 * climbing. Sampling that twice and comparing the rise against the wall clock gives the real
 * figure -- a core that spent none of the gap idle was busy the whole time.
 *
 * Readings are kept in a short history so a widget can draw the shape of the last few minutes
 * rather than a single instant. Nothing here is written anywhere a widget cannot already see.
 */
object CpuProvider : DataProvider {
    private const val CPU_BASE = "/sys/devices/system/cpu"

    /** Readings kept per series. At one every [HISTORY_STEP_MS] this is about five minutes. */
    private const val HISTORY = 56
    /**
     * The chart takes one reading per step even though the figures are read every second (the
     * Home screen's beat and the app's): a reading a second would squeeze the line to the last
     * minute. A little under five seconds, so a tick that lands late does not skip a step.
     */
    private const val HISTORY_STEP_MS = 4_500L

    /** Below this the counters are too coarse to divide; above it the gap is its own average. */
    private const val MIN_GAP_MS = 250L
    private const val MAX_GAP_MS = 10 * 60_000L

    override val keys: Map<String, String> = buildMap {
        put("cpu.avg", "How busy the whole chip is now, %")
        put("cpu.busiest", "How busy the hardest-working core is now, %")
        put("cpu.core_pct", "How busy each core is now, % per core, comma separated")
        put("cpu.hist_avg", "The chip's recent load, oldest reading first")
        put("cpu.hist_busiest", "The busiest core's recent load, oldest reading first")
        put("cpu.clock", "Average clock across the cores (1.24 GHz)")
        put("cpu.clock_top", "The fastest core's ceiling (2.8 GHz)")
        put("cpu.core_count", "Number of cores")
        put("cpu.clusters", "Cores per cluster, slowest first (3 + 4 + 1)")
        for (i in 0 until MAX_CORES) {
            put("cpu.core$i", "How busy core $i is now, %")
            put("cpu.cap$i", "Core $i's top speed (2.40)")
            put("cpu.hist$i", "Core $i's recent load, oldest reading first")
        }
    }

    /** Only ever used to name keys; the real core count comes from the phone. */
    private const val MAX_CORES = 8

    private class Snapshot(val atMs: Long, val idleUs: LongArray)

    /** The cores the kernel currently has running, from a list like "0-3,6-7". */
    private fun onlineCores(count: Int): BooleanArray {
        val online = BooleanArray(count)
        val text = runCatching { File("$CPU_BASE/online").readText().trim() }.getOrNull()
        if (text.isNullOrEmpty()) return BooleanArray(count) { true }
        for (part in text.split(',')) {
            val range = part.split('-')
            val from = range.firstOrNull()?.trim()?.toIntOrNull() ?: continue
            val to = range.getOrNull(1)?.trim()?.toIntOrNull() ?: from
            for (i in from..to) if (i in 0 until count) online[i] = true
        }
        return online
    }

    private val lock = Any()
    private var previous: Snapshot? = null
    private var latest: IntArray = IntArray(0)
    private val history = ArrayList<IntArray>()
    private var lastSavedMs = 0L
    private var lastHistoryMs = 0L
    private var restored = false

    override fun collect(context: Context, out: MutableMap<String, String>) {
        val count = coreCount()
        if (count <= 0) return
        // Kept per core rather than collected as they come: a core whose file will not read
        // would otherwise shift every core after it, and the 4x4 labels each core by index.
        val clocks = arrayOfNulls<Long>(count)
        val ceilings = arrayOfNulls<Long>(count)
        for (i in 0 until count) {
            val max = readLong("$CPU_BASE/cpu$i/cpufreq/cpuinfo_max_freq") ?: continue
            if (max <= 0L) continue
            ceilings[i] = max
            clocks[i] = readLong("$CPU_BASE/cpu$i/cpufreq/scaling_cur_freq")
                ?: readLong("$CPU_BASE/cpu$i/cpufreq/cpuinfo_min_freq") ?: 0L
        }
        val knownClocks = clocks.filterNotNull()
        val knownCeilings = ceilings.filterNotNull()

        if (knownClocks.isNotEmpty()) out["cpu.clock"] = ghzLabel(knownClocks.average())
        if (knownCeilings.isNotEmpty()) {
            out["cpu.clock_top"] = ghzLabel((knownCeilings.maxOrNull() ?: 0L).toDouble())
            out["cpu.clusters"] = knownCeilings.groupBy { it }.entries
                .sortedBy { it.key }
                .joinToString(" + ") { it.value.size.toString() }
            for (i in 0 until count) {
                val cap = ceilings[i] ?: continue
                out["cpu.cap$i"] = String.format(Lang.locale, "%.2f", cap / 1_000_000.0)
            }
        }

        val busy = synchronized(lock) {
            if (!restored) {
                restored = true
                restore(context, count)
            }
            sample(context, count)
        }
        // Until two readings exist there is no busy figure to give; the clock above still stands.
        if (busy.isEmpty()) return

        out["cpu.core_pct"] = busy.joinToString(",")
        out["cpu.core_count"] = busy.size.toString()
        out["cpu.avg"] = (busy.average().roundToInt()).toString()
        out["cpu.busiest"] = (busy.maxOrNull() ?: 0).toString()

        val past = synchronized(lock) { history.toList() }
        out["cpu.hist_avg"] = past.joinToString(",") { it.average().roundToInt().toString() }
        out["cpu.hist_busiest"] = past.joinToString(",") { (it.maxOrNull() ?: 0).toString() }
        for (i in busy.indices) {
            out["cpu.core$i"] = busy[i].toString()
            out["cpu.hist$i"] = past.joinToString(",") { it.getOrElse(i) { 0 }.toString() }
        }
    }

    /**
     * Reads the idle counters and works out how busy each core has been since the last call.
     * Returns the last known figures unchanged when called again too soon to divide safely.
     * Callers hold [lock].
     */
    private fun sample(context: Context, count: Int): IntArray {
        val now = SystemClock.elapsedRealtime()
        val idle = LongArray(count) { idleUsFor(it) }
        val online = onlineCores(count)
        val was = previous
        previous = Snapshot(now, idle)

        val gap = if (was == null) 0L else now - was.atMs
        if (was == null || was.idleUs.size != count || gap < MIN_GAP_MS || gap > MAX_GAP_MS) {
            return latest
        }

        val gapUs = gap * 1000.0
        val busy = IntArray(count) { i ->
            // An idle counter that has not moved means one of two opposite things: the core was
            // parked, or it was pegged and never got to idle at all. Only the online list tells
            // them apart, and guessing picks exactly the wrong one under load.
            if (!online[i]) 0
            else {
                // A core that went idle before the window opened and woke after it closed can be
                // credited more idle than the window holds, so the share is clamped at both ends.
                val rise = idle[i] - was.idleUs[i]
                ((1.0 - rise / gapUs) * 100.0).roundToInt().coerceIn(0, 100)
            }
        }

        latest = busy
        if (now - lastHistoryMs >= HISTORY_STEP_MS) {
            lastHistoryMs = now
            history += busy
            while (history.size > HISTORY) history.removeAt(0)
        }
        if (now - lastSavedMs > 60_000L) {
            lastSavedMs = now
            save(context)
        }
        return busy
    }

    /** Microseconds core [i] has spent in any of its idle states, 0 if the kernel will not say. */
    private fun idleUsFor(i: Int): Long {
        val dir = File("$CPU_BASE/cpu$i/cpuidle")
        val states = dir.listFiles { f -> f.isDirectory && f.name.startsWith("state") } ?: return 0L
        var total = 0L
        for (s in states) total += readLong(File(s, "time").path) ?: 0L
        return total
    }

    private fun coreCount(): Int {
        val listed = File(CPU_BASE).listFiles { f -> f.name.matches(Regex("cpu\\d+")) }?.size ?: 0
        return if (listed > 0) listed else Runtime.getRuntime().availableProcessors()
    }

    // The history is worth a little disk so a fresh process does not start with an empty chart,
    // but not a write every sample: once a minute keeps it close enough without the churn.
    private fun store(context: Context) =
        context.getSharedPreferences("cpu_history", Context.MODE_PRIVATE)

    private fun save(context: Context) {
        val text = history.joinToString(";") { it.joinToString(",") }
        store(context).edit().putString("history", text).putLong("at", System.currentTimeMillis()).apply()
    }

    private fun restore(context: Context, count: Int) {
        val prefs = store(context)
        // Readings from before the phone was last awake for a while describe a different moment.
        if (System.currentTimeMillis() - prefs.getLong("at", 0L) > MAX_GAP_MS) return
        val text = prefs.getString("history", null) ?: return
        for (row in text.split(';')) {
            val vals = row.split(',').mapNotNull { it.trim().toIntOrNull() }
            if (vals.size == count) history += vals.toIntArray()
        }
        while (history.size > HISTORY) history.removeAt(0)
        history.lastOrNull()?.let { latest = it }
    }

    private fun readLong(path: String): Long? =
        runCatching { File(path).readText().trim().toLong() }.getOrNull()

    private fun ghzLabel(khz: Double): String =
        String.format(Lang.locale, "%.2f GHz", khz / 1_000_000.0)
}

/**
 * How busy the phone is. CPU use comes from /proc/stat where Android lets apps read it (many
 * phones don't); the heat level always comes from Android's own thermal status.
 */
object SystemProvider : DataProvider {
    override val keys = mapOf(
        "cpu.usage" to "CPU in use, % (only where the phone allows reading it)",
        "thermal.status" to "How warm the phone runs: Cool / Warm / Hot / Very hot",
        "thermal.pct" to "Heat as a share of where the phone starts slowing down, %",
        "system.load" to "CPU in use where readable, else the heat %",
        "system.load_name" to "CPU or Heat, whichever system.load is",
        "system.load_icon" to "Icon name for system.load (cpu / thermo)",
    )

    private var lastStat: LongArray? = null
    private var lastStatAt = 0L

    override fun collect(context: Context, out: MutableMap<String, String>) {
        val cpu = cpuUsage()
        cpu?.let { out["cpu.usage"] = it.toString() }

        val pm = context.getSystemService(PowerManager::class.java)
        val status = pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
        out["thermal.status"] = when (status) {
            PowerManager.THERMAL_STATUS_NONE -> trAbout("phone", "Cool")
            PowerManager.THERMAL_STATUS_LIGHT, PowerManager.THERMAL_STATUS_MODERATE -> trAbout("phone", "Warm")
            PowerManager.THERMAL_STATUS_SEVERE -> trAbout("phone", "Hot")
            else -> trAbout("phone", "Very hot")
        }
        // 1.0 = where Android starts slowing the phone down. NaN when not supported or asked
        // too often; then fall back to the battery temperature (25°C -> 0%, 45°C -> 100%).
        val headroom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { pm?.getThermalHeadroom(0) }.getOrNull()?.takeIf { !it.isNaN() && it > 0f }
        } else null
        val heat = headroom?.let { (it * 100).roundToInt() } ?: run {
            val t = out["battery.temp"]?.removeSuffix("°C")?.replace(',', '.')?.toFloatOrNull()
            t?.let { ((it - 25f) / 20f * 100f).roundToInt() }
        }
        heat?.let { out["thermal.pct"] = it.coerceIn(0, 100).toString() }
        if (cpu != null) {
            out["system.load"] = cpu.toString()
            out["system.load_name"] = "CPU"
            out["system.load_icon"] = "cpu"
        } else {
            out["system.load"] = out["thermal.pct"] ?: "0"
            out["system.load_name"] = tr("Heat")
            out["system.load_icon"] = "thermo"
        }
    }

    /** % of CPU time not idle since the last reading (or over a short sample), or null. */
    @Synchronized
    private fun cpuUsage(): Int? {
        fun read(): LongArray? = runCatching {
            val line = File("/proc/stat").bufferedReader().use { it.readLine() } ?: return null
            if (!line.startsWith("cpu ")) return null
            line.substring(4).trim().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }.toLongArray()
        }.getOrNull()?.takeIf { it.size >= 4 }

        var before = lastStat
        if (before == null || SystemClock.elapsedRealtime() - lastStatAt < 1_000) {
            before = read() ?: return null
            Thread.sleep(400)
        }
        val now = read() ?: return null
        lastStat = now
        lastStatAt = SystemClock.elapsedRealtime()
        fun idle(a: LongArray) = a[3] + (a.getOrNull(4) ?: 0L)
        val total = now.sum() - before.sum()
        val busy = total - (idle(now) - idle(before))
        if (total <= 0) return null
        return (busy * 100 / total).toInt().coerceIn(0, 100)
    }
}

/** A system property, read through Android's hidden accessor; null if unavailable. */
@android.annotation.SuppressLint("PrivateApi")
private fun systemProperty(name: String): String? = runCatching {
    Class.forName("android.os.SystemProperties")
        .getMethod("get", String::class.java)
        .invoke(null, name) as? String
}.getOrNull()?.takeIf { it.isNotBlank() }

fun formatDuration(totalSeconds: Long, coarse: Boolean = false): String {
    val d = totalSeconds / 86_400
    val h = (totalSeconds % 86_400) / 3_600
    val m = (totalSeconds % 3_600) / 60
    return when {
        d > 0 -> if (coarse) tr("{0}d {1}h", d, h) else tr("{0}d {1}h {2}m", d, h, m)
        h > 0 -> tr("{0}h {1}m", h, m)
        else -> tr("{0}m", m)
    }
}
