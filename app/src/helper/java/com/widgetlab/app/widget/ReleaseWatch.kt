package com.widgetlab.app.widget

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.widgetlab.app.BuildConfig
import com.widgetlab.app.bridge.Bridge
import com.widgetlab.app.update.ReleasePage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Looks for a newer WidgetLab while WidgetLab itself is closed. ColorOS freezes that one, and cuts
 * its network, moments after it leaves the screen; the helper stays awake for the widgets anyway.
 * What it finds it hands to WidgetLab, which sends the notification, once for each release.
 */
object ReleaseWatch {
    private const val TAG = "WidgetLabRelease"
    private const val EVERY = BuildConfig.CHECK_MINUTES * 60_000L
    private const val AFTER_FAILURE = 5 * 60_000L
    /** The minute tick that brings us here can come a moment early. */
    private const val SLACK = 5_000L

    @Volatile private var next = 0L
    private val busy = AtomicBoolean()

    /** Called on every tick; does something only when a check is due. */
    fun tick(ctx: Context, scope: CoroutineScope) {
        if (SystemClock.elapsedRealtime() < next - SLACK || !busy.compareAndSet(false, true)) return
        val app = ctx.applicationContext
        scope.launch {
            var wait = EVERY
            try {
                check(app)
            } catch (e: Exception) {
                Log.w(TAG, "check failed: $e")
                wait = minOf(EVERY, AFTER_FAILURE)
            } finally {
                next = SystemClock.elapsedRealtime() + wait
                busy.set(false)
            }
        }
    }

    private fun check(ctx: Context) {
        val installed = runCatching { ctx.packageManager.getPackageInfo(Bridge.APP, 0).versionName }.getOrNull()
        if (installed == null || !Bridge.sameKey(ctx, Bridge.APP)) return
        val newest = ReleasePage.newest() ?: throw java.io.IOException("GitHub did not say")
        val news = ReleasePage.isNewer(newest, installed)
        val prefs = ctx.getSharedPreferences("release_watch", Context.MODE_PRIVATE)
        if (!news || prefs.getString("told", null) == newest) {
            Log.i(TAG, "checked: ${if (news) "$newest, already told" else "nothing newer"}")
            return
        }
        if (!ReleasePage.hasFile(newest)) {
            Log.i(TAG, "checked: $newest, its file is not there yet")
            return
        }
        // Unstable on purpose, as WidgetLab's own is: updating the one must not close the other.
        val told = ctx.contentResolver.acquireUnstableContentProviderClient(Bridge.NEWS_AUTHORITY)
            ?.use { it.call(Bridge.NEWS, newest, null) }?.getBoolean(Bridge.NEWS) == true
        Log.i(TAG, "checked: $newest, WidgetLab ${if (told) "told" else "could not say it"}")
        if (told) prefs.edit().putString("told", newest).apply()
    }
}
