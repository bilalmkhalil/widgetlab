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
import com.widgetlab.app.engine.data.DataRegistry
import com.widgetlab.app.engine.data.MusicProvider
import com.widgetlab.app.engine.data.StorageProvider
import com.widgetlab.app.engine.data.TogglesProvider
import com.widgetlab.app.engine.data.UsageProvider
import com.widgetlab.app.engine.data.WeatherProvider
import com.widgetlab.app.engine.render.WallpaperAccent
import com.widgetlab.app.widget.LiveUpdateService
import com.widgetlab.app.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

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
                    for (f in Bridge.CHOICES) extras?.getBundle(f)?.let { Bridge.write(ctx, f, it) }
                    Lang.load(ctx)
                    val force = extras?.getBoolean(Bridge.FORCE, true) ?: true
                    if (force) WallpaperAccent.invalidate()
                    LiveUpdateService.start(ctx)
                    scope.launch { WidgetUpdater.updateAll(ctx, force) }
                    Bundle()
                }
                Bridge.VALUES -> Bundle().apply {
                    if (extras?.getBoolean(Bridge.CITIES) == true) CityWeather.looking()
                    // Its preview is on the first page.
                    StorageProvider.looking()
                    for ((k, v) in DataRegistry.collect(ctx)) putString(k, v)
                }
                Bridge.ACCESS -> Bundle().apply {
                    putBoolean(Bridge.USAGE, UsageProvider.hasAccess(ctx))
                    putBoolean(Bridge.SILENCE, TogglesProvider.canSilence(ctx))
                    putBoolean(Bridge.MEDIA, MusicProvider.hasAccess(ctx))
                }
                Bridge.PLACED -> Bundle().apply {
                    val ids = WidgetUpdater.placed(ctx)
                    putIntArray(Bridge.IDS, ids.map { it.id }.toIntArray())
                    putStringArray(Bridge.DESIGNS, ids.map { it.design }.toTypedArray())
                    putIntArray(Bridge.COLUMNS, ids.map { it.columns }.toIntArray())
                }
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
