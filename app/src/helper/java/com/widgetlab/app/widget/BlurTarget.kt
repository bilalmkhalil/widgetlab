package com.widgetlab.app.widget

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import com.widgetlab.app.R

/**
 * Guards the one thing in the widget layouts that would break Live Blur without saying so.
 *
 * ColorOS blurs the view tagged [TAG] inside a widget, and clips the blur to that view's bounds.
 * It finds that view with a first-child-only walk (`CustomLauncherAppWidgetHostView
 * .getBlurTargetView`, read on 2026-12-09): at every level it takes children in order, the first
 * tagged one wins, but the first untagged ViewGroup child is descended into and **returned from**
 * — it never comes back to try that child's later siblings. So the tag has to be reachable by
 * taking the first ViewGroup at each level, which in `widget_root_frosted.xml` it is:
 *
 *     widget_frame -> widget_box -> widget_blur_bg
 *
 * Put any view before `widget_box`, or before `widget_blur_bg`, and the launcher walks into it,
 * finds nothing and gives up. No crash, nothing in the log: the widget simply shows the wallpaper
 * sharp — exactly what it looks like when the phone's own blur is off or battery saver is on, so
 * the layout would be the last thing anyone suspected.
 *
 * [check] walks our own layouts the same way at startup and complains if the answer ever changes.
 */
object BlurTarget {

    /** The tag ColorOS looks for. Its launcher uses the same string for its own card blurs. */
    const val TAG = "OplusBlurBg"

    private const val LOG = "WidgetLabBlurTarget"

    /**
     * The view ColorOS would blur inside [group], or null for none — the launcher's own walk,
     * early return and all. [group] stands for the widget host, whose only child is the inflated
     * layout root.
     */
    fun find(group: ViewGroup): View? {
        if (group.childCount < 1) return null
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i) ?: continue
            if (child.tag == TAG) return child
            // The launcher returns this, it does not keep looking at later siblings.
            if (child is ViewGroup) return find(child)
        }
        return null
    }

    /**
     * Checks both widget layouts, in light and dark, and says so loudly when one no longer does
     * what it is meant to. Debug builds only: it costs four inflations and users cannot act on it.
     */
    fun check(app: Application) {
        if (app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        val problems = inspect(app)
        if (problems.isEmpty()) {
            Log.i(LOG, "Live Blur layout OK: the launcher's walk reaches widget_blur_bg")
            return
        }
        problems.forEach { Log.e(LOG, it) }
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(app, "Live Blur layout is broken — see logcat tag $LOG", Toast.LENGTH_LONG).show()
        }
    }

    /** One line per thing that is wrong; empty when both layouts are as they should be. */
    private fun inspect(ctx: Context): List<String> = buildList {
        for (night in listOf(false, true)) {
            val mode = if (night) "dark" else "light"
            val themed = ctx.forNight(night)
            // The blur layout: the walk must land on widget_blur_bg.
            when (val found = walk(themed, R.layout.widget_root_frosted)) {
                is Walk.Failed -> add("widget_root_frosted ($mode) would not inflate: ${found.error}")
                is Walk.Found ->
                    if (found.view?.id != R.id.widget_blur_bg) {
                        add(
                            "Live Blur is broken in $mode: ColorOS's walk through widget_root_frosted " +
                                "reaches ${describe(themed, found.view)}, not widget_blur_bg. The tagged view " +
                                "must be the first child at every level — something was added in front of it.",
                        )
                    }
            }
            // The plain layout is the opposite promise: nothing tagged, so the launcher adds no blur.
            when (val found = walk(themed, R.layout.widget_root_frosted_plain)) {
                is Walk.Failed -> add("widget_root_frosted_plain ($mode) would not inflate: ${found.error}")
                is Walk.Found ->
                    found.view?.let {
                        add(
                            "widget_root_frosted_plain ($mode) now has a '$TAG' view " +
                                "(${describe(themed, it)}), so ColorOS will blur behind the solid tile.",
                        )
                    }
            }
        }
    }

    private sealed interface Walk {
        /** The walk ran; [view] is what ColorOS would blur, null for nothing. */
        class Found(val view: View?) : Walk
        class Failed(val error: String) : Walk
    }

    /** Inflates [layout] into a stand-in host and runs the launcher's walk over it. */
    private fun walk(ctx: Context, layout: Int): Walk = runCatching {
        val host = FrameLayout(ctx)
        LayoutInflater.from(ctx).inflate(layout, host, true)
        Walk.Found(find(host))
    }.getOrElse { Walk.Failed(it.toString()) }

    private fun describe(ctx: Context, view: View?): String = when {
        view == null -> "nothing"
        view.id == View.NO_ID -> "an unnamed ${view.javaClass.simpleName}"
        else -> runCatching { ctx.resources.getResourceEntryName(view.id) }.getOrDefault(view.javaClass.simpleName)
    }

    private fun Context.forNight(night: Boolean): Context {
        val config = Configuration(resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                (if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
        }
        return createConfigurationContext(config)
    }
}
