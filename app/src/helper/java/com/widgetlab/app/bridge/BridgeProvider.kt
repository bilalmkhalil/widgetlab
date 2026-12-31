package com.widgetlab.app.bridge

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.data.CalendarProvider
import com.widgetlab.app.engine.data.MonthProvider
import com.widgetlab.app.engine.data.CityWeather
import com.widgetlab.app.engine.data.Companions
import com.widgetlab.app.engine.data.MusicProvider
import com.widgetlab.app.engine.data.StorageProvider
import com.widgetlab.app.engine.data.TogglesProvider
import com.widgetlab.app.engine.data.UsageProvider
import com.widgetlab.app.engine.data.WeatherProvider
import com.widgetlab.app.engine.render.WallpaperAccent
import com.widgetlab.app.widget.LiveUpdateService
import com.widgetlab.app.widget.Ahead
import com.widgetlab.app.widget.Diary
import com.widgetlab.app.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** The helper's end of [Bridge]. Only [call] does anything; there are no tables behind it. */
class BridgeProvider : ContentProvider() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val ctx = context!!.applicationContext
        val caller = Binder.getCallingUid()
        if (caller != Process.myUid() &&
            ctx.packageManager.checkSignatures(caller, Process.myUid()) != PackageManager.SIGNATURE_MATCH
        ) throw SecurityException("Only WidgetLab may use this")
        // From here on it is the helper asking: the permissions and the data are its own.
        val token = Binder.clearCallingIdentity()
        try {
            return when (method) {
                Bridge.EXPORT -> Bundle().apply {
                    for (f in Bridge.CHOICES + Bridge.VIEW) putBundle(f, Bridge.read(ctx, f))
                }
                Bridge.APPLY -> {
                    val spoke = Lang.choice(ctx)
                    for (f in Bridge.CHOICES) extras?.getBundle(f)?.let { Bridge.write(ctx, f, it) }
                    Lang.load(ctx)
                    val force = extras?.getBoolean(Bridge.FORCE, true) ?: true
                    WidgetUpdater.opened(now = force)
                    // The names of days are in what was drawn.
                    if (Lang.choice(ctx) != spoke) Ahead.end()
                    // Drawn before WidgetLab gets its answer: for as long as it waits the phone treats the
                    // helper as part of what is in front, and gives it the time. Left to itself it took
                    // a second, and the Home screen was back first.
                    if (force) Diary.timed("choice") { runBlocking { if (Lang.choice(ctx) == spoke) WidgetUpdater.choose(ctx) else WidgetUpdater.updateAll(ctx) } }
                    // Right away from what was read last: the next tap may be half a second off.
                    else WidgetUpdater.prepare(ctx)
                    // And what has changed besides.
                    scope.launch {
                        LiveUpdateService.start(ctx, redraw = false)
                        if (force) WallpaperAccent.invalidate()
                        WidgetUpdater.updateAll(ctx, force = false)
                        WidgetUpdater.prepare(ctx)
                    }
                    Bundle()
                }
                // What the launcher missed it is drawing by now, and anything new would only make it
                // begin again. So once, when that is over, for whatever did not come through.
                Bridge.LEFT -> Bundle().also {
                    if (extras?.getBoolean(Bridge.AGAIN, true) != false) WidgetUpdater.sendAgain(ctx, 1_500)
                    if (extras?.getBoolean(Bridge.GONE, true) != false) WidgetUpdater.closed()
                }
                Bridge.VALUES -> Bundle().apply {
                    if (extras?.getBoolean(Bridge.CITIES) == true) CityWeather.looking()
                    // Its preview is on the first page.
                    StorageProvider.looking()
                    for ((k, v) in WidgetUpdater.readAll(ctx)) putString(k, v)
                }
                Bridge.ACCESS -> Bundle().apply {
                    putBoolean(Bridge.USAGE, UsageProvider.hasAccess(ctx))
                    putBoolean(Bridge.SILENCE, TogglesProvider.canSilence(ctx))
                    putBoolean(Bridge.MEDIA, MusicProvider.hasAccess(ctx))
                }
                Bridge.CALENDARS -> Bundle().apply { putString(Bridge.CALENDARS, MonthProvider.said(MonthProvider.calendars(ctx))) }
                Bridge.GRANTED -> {
                    CalendarProvider.forget()
                    MonthProvider.forget()
                    Companions.forget()
                    WeatherProvider.refreshIfEmpty(ctx)
                    scope.launch { WidgetUpdater.updateAll(ctx) }
                    Bundle()
                }
                else -> null
            }
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}
