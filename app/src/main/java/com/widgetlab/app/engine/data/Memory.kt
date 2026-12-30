package com.widgetlab.app.engine.data

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.PerLanguage
import com.widgetlab.app.engine.trAbout
import kotlinx.serialization.Serializable
import java.io.File
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

@Serializable
data class MemoryData(
    /** As printed on the box, in GB. */
    val total: Float,
    val free: Float,
    /** What the running apps hold, or null where the phone does not tell it from the rest of what is used. */
    val apps: Float? = null,
    val pct: Int,
    /** One word for it: relaxed, steady, busy or full. */
    val word: String,
    val full: Boolean = false,
) {
    val used get() = total - free

    companion object {
        val SAMPLE: MemoryData by PerLanguage { MemoryData(12f, 2.9f, 6.3f, 76, trAbout("memory", "busy")) }
        fun values(d: MemoryData): Map<String, String> = mapOf(MemoryProvider.KEY to BoardJson.encodeToString(serializer(), d))
        val sampleValues: Map<String, String> by PerLanguage { values(SAMPLE) }
    }
}

/**
 * The phone's memory. Used is what is on the box less what is free, so the two always make the
 * whole and what the system keeps for itself from the start counts as used.
 *
 * Android tells an app the memory of no other app. The kernel's own table has the pages all running
 * programs hold together, which is what is shown as the apps' part; the rest of what is used is the
 * system's: the kernel, graphics and what was never handed out. Where a phone keeps that table to
 * itself, only used and free are known.
 */
object MemoryProvider : DataProvider {
    const val KEY = "memory.data"
    override val keys = mapOf(
        "ram.free" to "Available memory",
        "ram.used" to "Memory in use",
        "ram.total" to "Total memory",
        "ram.used_pct" to "Memory used %",
        "ram.state" to "One word for how busy memory is (relaxed / steady / busy / full)",
        KEY to "Memory: what the apps and the system hold, and what is free",
    )

    private const val GB = 1_073_741_824.0

    override fun collect(context: Context, out: MutableMap<String, String>) {
        val mi = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(mi)
        val d = of(size(mi), mi.availMem / GB, held(runCatching { File("/proc/meminfo").readLines() }.getOrDefault(emptyList())), mi.lowMemory)
        out["ram.free"] = amount(d.free)
        out["ram.used"] = amount(d.used)
        out["ram.total"] = label(d.total)
        out["ram.used_pct"] = d.pct.toString()
        out["ram.state"] = d.word
        out[KEY] = BoardJson.encodeToString(MemoryData.serializer(), d)
    }

    internal fun of(total: Double, free: Double, apps: Double?, low: Boolean): MemoryData {
        // To a tenth of a GB, so that a widget is not redrawn for less than it can show.
        fun round(gb: Double) = (gb * 10).roundToInt() / 10f
        val left = round(free.coerceIn(0.0, total))
        val pct = ((total - free) / total * 100).roundToInt().coerceIn(0, 100)
        val full = low || pct >= 90
        return MemoryData(
            // More than is in use at all cannot be right, and is as good as not knowing.
            total = total.toFloat(), free = left, apps = apps?.let(::round)?.takeIf { it < total - left }, pct = pct,
            word = when {
                full -> trAbout("memory", "full")
                pct >= 70 -> trAbout("memory", "busy")
                pct >= 45 -> trAbout("memory", "steady")
                else -> trAbout("memory", "relaxed")
            },
            full = full,
        )
    }

    /** From the lines of /proc/meminfo, what all running programs hold, in GB. */
    internal fun held(lines: List<String>): Double? =
        lines.firstOrNull { it.startsWith("AnonPages:") }?.filter { it.isDigit() }?.toLongOrNull()?.takeIf { it > 0 }?.let { it * 1024 / GB }

    /** "12 GB", "1.5 GB". */
    fun label(gb: Float) = if (gb == floor(gb)) "${gb.toInt()} GB" else amount(gb)

    private fun amount(gb: Float) = String.format(Lang.locale, "%.1f GB", gb)

    /**
     * RAM as printed on the box: what's usable (the kernel keeps some, 11.8 GB on a 12 GB
     * phone) rounded up to the nearest size phones are sold with; RAM isn't always a power of
     * two (6, 12, 24 GB). Android 14+ also offers advertisedMem, but makers fill it in loosely
     * (ColorOS says 16 GB on a 12 GB Reno 15, counting part of its "RAM expansion" swap), so
     * it's only used when it is close to the real memory.
     */
    private fun size(mi: ActivityManager.MemoryInfo): Double {
        val sizes = listOf(0.5, 1.0, 1.5, 2.0, 3.0, 4.0, 6.0, 8.0, 10.0, 12.0, 16.0, 18.0, 20.0, 24.0, 32.0, 48.0, 64.0)
        val usable = mi.totalMem / GB
        val physical = sizes.firstOrNull { it >= usable } ?: ceil(usable)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && mi.advertisedMem > 0) {
            // In GiB or GB, depending on the maker; either way next to one of the usual sizes.
            val said = sizes.minBy { abs(it - mi.advertisedMem / GB) }
            if (said >= usable && said <= physical) return said
        }
        return physical
    }
}
