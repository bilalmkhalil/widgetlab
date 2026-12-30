package com.widgetlab.app.engine.data

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import android.util.Log
import com.widgetlab.app.engine.PerLanguage
import kotlinx.serialization.Serializable
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.roundToInt

/** What fills the storage, as ColorOS's own storage page has it. */
enum class StorageKind { APPS, PHOTOS, VIDEOS, MUSIC, FILES, SYSTEM }

@Serializable
data class StoragePart(val kind: StorageKind, val gb: Float)

@Serializable
data class StorageData(
    /** "154" and "GB", or "840" and "MB". */
    val free: String,
    val unit: String,
    /** As printed on the box: "512 GB". */
    val total: String,
    val totalGb: Int,
    val usedGb: Float,
    /** All six, the largest first, together [usedGb]. Empty until they were read, and without Usage access. */
    val parts: List<StoragePart> = emptyList(),
    /** Usage access has yet to be allowed, and nothing but used and free can be told without it. */
    val ask: Boolean = false,
) {
    companion object {
        val SAMPLE: StorageData by PerLanguage {
            StorageData(
                "154", "GB", "512 GB", 512, 358f,
                listOf(
                    StoragePart(StorageKind.APPS, 103f), StoragePart(StorageKind.PHOTOS, 96f), StoragePart(StorageKind.VIDEOS, 62f),
                    StoragePart(StorageKind.SYSTEM, 44f), StoragePart(StorageKind.FILES, 41f), StoragePart(StorageKind.MUSIC, 12f),
                ),
            )
        }

        fun values(d: StorageData): Map<String, String> = mapOf(StorageProvider.KEY to BoardJson.encodeToString(serializer(), d))
        val sampleValues: Map<String, String> by PerLanguage { values(SAMPLE) }
    }
}

/**
 * The storage, by kind. ColorOS's storage page takes its figures from the same places: each app's
 * code and data from Android's storage statistics, the photos, videos and music from its counts for
 * the shared storage, and the system is what is left. Android gives them to an app with Usage access.
 *
 * Going through every app takes a moment, so it is done now and then on a thread of its own, and
 * only while something shows it. Used and free are read fresh each time.
 */
object StorageProvider : DataProvider {
    const val KEY = "storage.data"
    override val keys = mapOf(KEY to "What fills the storage: apps, photos, videos, music, files and the system")

    private const val AGAIN_MS = 10 * 60_000L
    /** As much more or less in use, and it is read again without waiting for that. */
    private const val MOVED = 500_000_000L
    private const val SOON_MS = 30_000L
    private const val LOOKING_MS = 60_000L
    private const val GB = 1_000_000_000f

    /** Bytes of each kind but the system, and how much was free at the time. */
    private class Read(val bytes: Map<StorageKind, Long>, val free: Long, val at: Long)

    private var last: Read? = null
    private val busy = AtomicBoolean(false)
    @Volatile private var lookedAt = 0L

    /** Set by the helper: whether a Storage widget is on the Home screen. */
    @Volatile var wanted: (Context) -> Boolean = { false }

    /** WidgetLab is open, and shows a preview of it. */
    fun looking() { lookedAt = System.currentTimeMillis() }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("storage_kinds", Context.MODE_PRIVATE)

    override fun collect(context: Context, out: MutableMap<String, String>) {
        val stat = StatFs(Environment.getDataDirectory().path)
        val access = UsageProvider.hasAccess(context)
        val free = stat.availableBytes
        val read = if (access) recent(context, free) else null
        out[KEY] = BoardJson.encodeToString(StorageData.serializer(), of(out, stat.totalBytes, free, read?.bytes, access))
    }

    /** From the values of [DeviceProvider], so that every widget says the same. */
    internal fun of(v: Map<String, String>, total: Long, free: Long, bytes: Map<StorageKind, Long>?, access: Boolean): StorageData {
        val totalGb = DeviceProvider.storageGb(total)
        val used = (totalGb - free / GB).coerceIn(0f, totalGb.toFloat())
        // To a tenth of a GB, so that a widget is not redrawn for less than it can show.
        fun round(gb: Float) = (gb * 10).roundToInt() / 10f
        val parts = bytes?.let { b ->
            val known = b.map { (kind, n) -> StoragePart(kind, round(n / GB)) }
            // Never less than nothing: what was read a while ago can be more than is used now.
            (known + StoragePart(StorageKind.SYSTEM, round((used - known.sumOf { it.gb.toDouble() }.toFloat()).coerceAtLeast(0f)))).sortedByDescending { it.gb }
        }
        return StorageData(
            free = v["storage.free_value"].orEmpty(), unit = v["storage.free_unit"].orEmpty(), total = v["storage.total"].orEmpty(),
            totalGb = totalGb, usedGb = round(used), parts = parts.orEmpty(), ask = !access,
        )
    }

    /** What was read last, and has it read again when that is due. */
    private fun recent(ctx: Context, free: Long): Read? {
        val now = System.currentTimeMillis()
        val known = last ?: saved(ctx).also { last = it }
        val age = if (known == null) Long.MAX_VALUE else abs(now - known.at)
        val due = age > AGAIN_MS || age > SOON_MS && known != null && abs(known.free - free) > MOVED
        if (due && (now - lookedAt < LOOKING_MS || wanted(ctx)) && busy.compareAndSet(false, true)) {
            thread(name = "storage-kinds", isDaemon = true, priority = Thread.MIN_PRIORITY) {
                try {
                    val fresh = Read(read(ctx), free, now)
                    last = fresh
                    save(ctx, fresh)
                    DataRegistry.changed(ctx)
                } catch (t: Throwable) {
                    Log.w("WidgetLabStorage", "not read", t)
                } finally {
                    busy.set(false)
                }
            }
        }
        return known
    }

    private fun read(ctx: Context): Map<StorageKind, Long> {
        val stats = ctx.getSystemService(StorageStatsManager::class.java)
        val volume = StorageManager.UUID_DEFAULT
        // One by one: Android's sum for the whole phone may count the shared storage in.
        val apps = ctx.packageManager.getInstalledApplications(0).map { it.uid }.distinct().sumOf { uid ->
            runCatching { stats.queryStatsForUid(volume, uid).let { it.appBytes + it.dataBytes } }.getOrDefault(0L)
        }
        val shared = stats.queryExternalStatsForUser(volume, Process.myUserHandle())
        // What apps keep in the shared storage is in their own figures already.
        val files = shared.run { totalBytes - imageBytes - videoBytes - audioBytes - appBytes }.coerceAtLeast(0L)
        return mapOf(
            StorageKind.APPS to apps, StorageKind.PHOTOS to shared.imageBytes, StorageKind.VIDEOS to shared.videoBytes,
            StorageKind.MUSIC to shared.audioBytes, StorageKind.FILES to files,
        )
    }

    private fun save(ctx: Context, r: Read) = prefs(ctx).edit().apply {
        for ((kind, n) in r.bytes) putLong(kind.name, n)
        putLong("free", r.free)
        putLong("at", r.at)
    }.apply()

    private fun saved(ctx: Context): Read? {
        val sp = prefs(ctx)
        val at = sp.getLong("at", 0L).takeIf { it > 0L } ?: return null
        return Read(StorageKind.entries.filter { it != StorageKind.SYSTEM }.associateWith { sp.getLong(it.name, 0L) }, sp.getLong("free", 0L), at)
    }
}
