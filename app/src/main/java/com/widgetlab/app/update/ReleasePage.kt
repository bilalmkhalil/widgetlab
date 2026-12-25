package com.widgetlab.app.update

import com.widgetlab.app.BuildConfig
import org.json.JSONObject
import java.io.IOException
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

    /**
     * Whether the APK of [version] is there to download. A release can be put up before its file
     * is, and until then there is nothing to announce. This does ask the API, so only for a
     * release that is news.
     */
    fun hasFile(version: String): Boolean {
        val conn = URL(BuildConfig.RELEASE_FEED).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("User-Agent", "WidgetLab")
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
            val release = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            if (release.optString("tag_name").removePrefix("v") != version) return false
            val files = release.optJSONArray("assets") ?: return false
            return (0 until files.length()).any { files.getJSONObject(it).optString("name").endsWith(".apk", ignoreCase = true) }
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
