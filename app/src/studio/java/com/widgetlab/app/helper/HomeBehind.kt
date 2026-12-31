package com.widgetlab.app.helper

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import java.lang.ref.WeakReference

/**
 * Has the Home screen take in the widgets while WidgetLab still covers it, so that they are drawn
 * by the time it is back. A launcher hears nothing while its screen is stopped, and what it missed
 * it draws after its return, in plain sight. It is not stopped under a window that may be seen
 * through, so for as long as this takes WidgetLab says that it is one. It draws all of its page
 * all the same: nothing shows through.
 */
object HomeBehind {
    private val main = Handler(Looper.getMainLooper())
    private var open: WeakReference<Activity>? = null
    private val close = Runnable { close() }

    /** Right before the helper is given a choice. */
    fun show(ctx: Context) {
        val a = generateSequence(ctx) { (it as? ContextWrapper)?.baseContext }.firstNotNullOfOrNull { it as? Activity } ?: return
        main.removeCallbacks(close)
        if (open?.get() !== a) {
            close()
            // Android may refuse; the widgets then change after the return, as they always did.
            if (runCatching { a.setTranslucent(true) }.isFailure) return
            open = WeakReference(a)
        }
        main.postDelayed(close, TAKES)
    }

    /** WidgetLab covers the Home screen again, which then rests. */
    fun close() {
        main.removeCallbacks(close)
        open?.get()?.takeIf { !it.isFinishing }?.let { runCatching { it.setTranslucent(false) } }
        open = null
    }

    /** The launcher starts in a tenth of a second or two, and draws the widgets within one. */
    private const val TAKES = 2_500L
}
