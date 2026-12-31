package com.widgetlab.app.widget

import android.os.SystemClock
import java.io.PrintWriter
import java.time.LocalTime

/**
 * What the helper did last and how long it took, for `adb shell dumpsys activity service` to print:
 * ColorOS drops what an app logs. Numbers of widgets and milliseconds, nothing of what they show.
 */
internal object Diary {
    private val lines = ArrayDeque<String>()

    fun note(what: String) {
        val line = "${LocalTime.now()} $what"
        synchronized(lines) {
            if (lines.size >= 400) lines.removeFirst()
            lines.addLast(line)
        }
    }

    /** Notes how long [what] took. */
    inline fun <T> timed(name: String, what: () -> T): T {
        val at = SystemClock.elapsedRealtimeNanos()
        return what().also { note("$name ${(SystemClock.elapsedRealtimeNanos() - at) / 100_000L / 10f} ms") }
    }

    fun print(to: PrintWriter) = synchronized(lines) { lines.toList() }.forEach(to::println)
}
