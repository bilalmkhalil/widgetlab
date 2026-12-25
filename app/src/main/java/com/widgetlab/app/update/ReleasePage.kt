package com.widgetlab.app.update

import com.widgetlab.app.BuildConfig
import java.net.HttpURLConnection
import java.net.URL

/** What both apps ask GitHub: the latest release's number, and whether it is above another. */
object ReleasePage {
    /**
     * The latest release's number, from where its page leads. GitHub answers its API only 60 times
     * an hour for everyone behind one connection, so the API is left for when there is something to
     * read. Empty when there is no release; null when the page can't say. Not for the main thread.
     */
    fun newest(): String? {
        if (BuildConfig.RELEASE_PAGE.isEmpty()) return null
        val conn = URL(BuildConfig.RELEASE_PAGE).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("User-Agent", "WidgetLab")
            conn.requestMethod = "HEAD"
            conn.instanceFollowRedirects = false
            if (conn.responseCode !in 300..399) return null
            val to = conn.getHeaderField("Location") ?: return null
            return to.substringAfter("/releases/tag/", "").removePrefix("v")
        } finally {
            conn.disconnect()
        }
    }

    /** Whether [version] is above [than]. Compared number by number: 0.7.10 is above 0.7.9, and
     *  0.7.4.1 above 0.7.4. */
    fun isNewer(version: String, than: String): Boolean {
        fun numbers(v: String): List<Int>? {
            val parts = v.substringBefore('-').split('.').map { it.toIntOrNull() }
            return parts.filterNotNull().takeIf { it.size == parts.size }
        }
        val a = numbers(version) ?: return false
        val b = numbers(than) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }
}
