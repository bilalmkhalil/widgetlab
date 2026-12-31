package com.widgetlab.app.widget

import android.graphics.Bitmap
import android.widget.RemoteViews
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.WidgetLook

/**
 * What the widgets are drawn from in the looks that are not chosen, made while WidgetLab is open.
 * A look can be chosen and the Home screen be back within half a second, and drawing takes most of
 * that; so it is done before, and what is left to do at the tap is to send it. Kept by all it was
 * drawn from, and thrown away soon after WidgetLab is left.
 */
internal object Ahead {
    /** About what a dozen large widgets take in three looks. */
    private const val MOST = 64L * 1024 * 1024

    private val made = LinkedHashMap<String, Any>(32, 0.75f, true)
    private val weights = HashMap<String, Long>()
    private var size = 0L
    /** Whether what is drawn is kept: only while WidgetLab is open. */
    @Volatile var open = false
        private set

    fun begin() { open = true }

    /** A widget as it is to be sent in a look that is not chosen yet: [sig] is what it was made from. */
    class Ready(val id: Int, val design: String, val sig: String, val views: RemoteViews)
    private val ready = HashMap<String, Map<Int, Ready>>()

    /** The widgets that only need sending when [look] is chosen, and are not drawn even then. */
    @Synchronized fun ready(look: String): Collection<Ready> = ready[look]?.values.orEmpty()
    @Synchronized fun ready(look: String, r: Ready) { if (open) ready[look] = ready[look].orEmpty() + (r.id to r) }

    /** Keeps [what], which is [weight] bytes large, for [kept] to give back. */
    fun <T : Any> keep(key: String, weight: Long, what: T) { of(key, { what }) { weight } }
    @Suppress("UNCHECKED_CAST")
    @Synchronized fun <T : Any> kept(key: String): T? = made[key] as T?

    @Synchronized
    fun end() {
        open = false
        ready.clear()
        made.clear()
        weights.clear()
        size = 0L
    }

    /** For the check that what is drawn ahead is what would be drawn at the tap. */
    @Synchronized fun kept(): Map<String, Any> = HashMap(made)

    /** What was made for [key], or [make] it. */
    fun bytes(key: String, make: () -> ByteArray): ByteArray = of(key, make) { it.size.toLong() }

    fun pictures(key: String, make: () -> List<Pair<Int, Bitmap>>): List<Pair<Int, Bitmap>> =
        // Shared: then they are handed over as they are, not copied.
        of(key, { make().let { l -> if (open) l.map { (v, b) -> v to b.asShared() } else l } }) { l -> l.sumOf { it.second.allocationByteCount.toLong() } }

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> of(key: String, make: () -> T, weigh: (T) -> Long): T {
        if (!open) return make()
        synchronized(this) { made[key] }?.let { return it as T }
        val new = make()
        synchronized(this) {
            if (open && made.put(key, new) == null) size += weigh(new).also { weights[key] = it }
            val old = made.entries.iterator()
            while (size > MOST && old.hasNext()) {
                val e = old.next()
                if (e.key == key) continue
                size -= weights.remove(e.key) ?: 0L
                old.remove()
            }
        }
        return new
    }

    /** Runs [what] as if [look] were chosen, on this thread alone. */
    inline fun wearing(look: WidgetLook, what: () -> Unit) {
        AppSettings.trying.set(look)
        try { what() } finally { AppSettings.trying.remove() }
    }
}
