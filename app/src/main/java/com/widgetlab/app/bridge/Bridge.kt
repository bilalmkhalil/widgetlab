package com.widgetlab.app.bridge

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Bundle

/**
 * How WidgetLab and its helper talk. The helper owns the widgets, their data and the permissions;
 * WidgetLab owns the choices. Both sides read this file, so neither can drift from the other.
 *
 * Each checks that the other is signed with its own key ([sameKey]), not a manifest permission: a
 * permission defined by an app that is installed second is not there yet when the first asks for it.
 */
object Bridge {
    const val APP = "com.widgetlab.app"
    const val HELPER = "com.heytap.quicksearchbox"
    const val AUTHORITY = "com.widgetlab.helper.bridge"

    /** Everything saved in the helper that WidgetLab takes over on its first run: a Bundle per file. */
    const val EXPORT = "export"
    /** WidgetLab's choices, a Bundle per file; the helper saves them and redraws the widgets. */
    const val APPLY = "apply"
    /** WidgetLab was left, most likely for the Home screen: send the widgets once more, now that it takes them. */
    const val LEFT = "left"
    /** With [LEFT]: a look was chosen, so the widgets are to be sent again. */
    const val AGAIN = "again"
    /** With [LEFT]: WidgetLab is off the screen, and not only behind a dialog. */
    const val GONE = "gone"
    /** The live values the widgets are drawn from, as strings. With [CITIES], the weather in the two cities too. */
    const val VALUES = "values"
    /** Whether each access that is not an ordinary permission is held, as booleans. */
    const val ACCESS = "access"
    /** The calendars the phone shows, as JSON under the same key; none without access to them. */
    const val CALENDARS = "calendars"
    /** A permission was just answered: read what it opens now rather than when next due. */
    const val GRANTED = "granted"

    /** The other way round, to WidgetLab: a newer release is out, its number as the argument. The
     *  answer, under the same key, is whether the person has been told. */
    const val NEWS = "news"
    const val NEWS_AUTHORITY = "com.widgetlab.app.news"

    const val FORCE = "force"
    /** The two-city Weather clock is on screen, so its cities may be sent for their weather. */
    const val CITIES = "cities"
    const val USAGE = "usage"
    const val SILENCE = "silence"
    const val MEDIA = "media"

    const val PIN_ACTIVITY = "com.widgetlab.app.bridge.PinActivity"
    const val ACCESS_ACTIVITY = "com.widgetlab.app.bridge.AccessActivity"
    const val PICKER_ACTIVITY = "com.widgetlab.app.ui.PickerActivity"
    const val MAIN_ACTIVITY = "com.widgetlab.app.ui.MainActivity"
    const val EXTRA_DESIGN = "design"
    /** How many columns wide the widget is to be added: 2 or 4. */
    const val EXTRA_COLUMNS = "columns"
    const val EXTRA_PERMISSION = "permission"

    /** The choices WidgetLab makes and the helper draws by, as the names of their files. */
    val CHOICES = listOf("settings", "boards")
    /** How the catalog was last browsed. Only WidgetLab's concern, but it was saved over there. */
    const val VIEW = "view"

    fun sameKey(ctx: Context, pkg: String): Boolean =
        ctx.packageManager.checkSignatures(ctx.packageName, pkg) == PackageManager.SIGNATURE_MATCH

    fun read(ctx: Context, file: String): Bundle = Bundle().apply {
        for ((k, v) in ctx.getSharedPreferences(file, Context.MODE_PRIVATE).all) when (v) {
            is String -> putString(k, v)
            is Boolean -> putBoolean(k, v)
            is Int -> putInt(k, v)
            is Long -> putLong(k, v)
            is Float -> putFloat(k, v)
        }
    }

    /** Replaces what is saved in [file] with [from]. This app has it at once, and the file a little later. */
    fun write(ctx: Context, file: String, from: Bundle) {
        val p = ctx.getSharedPreferences(file, Context.MODE_PRIVATE)
        // Mostly one of them is new and the rest is as it was; writing a file takes a while.
        @Suppress("DEPRECATION")
        if (p.all == from.keySet().associateWith { from.get(it) }) return
        val e: SharedPreferences.Editor = p.edit().clear()
        for (k in from.keySet()) @Suppress("DEPRECATION") when (val v = from.get(k)) {
            is String -> e.putString(k, v)
            is Boolean -> e.putBoolean(k, v)
            is Int -> e.putInt(k, v)
            is Long -> e.putLong(k, v)
            is Float -> e.putFloat(k, v)
        }
        e.apply()
    }
}
