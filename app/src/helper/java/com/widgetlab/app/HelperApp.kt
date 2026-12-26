package com.widgetlab.app

import android.app.Application
import android.app.WallpaperManager
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.data.DataRegistry
import com.widgetlab.app.engine.render.WallpaperAccent
import com.widgetlab.app.widget.BlurTarget
import com.widgetlab.app.widget.LiveUpdateService
import com.widgetlab.app.widget.UpdateWorker
import com.widgetlab.app.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** The widget helper: it keeps the widgets drawn and current, and has no screens of its own. */
class HelperApp : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        Lang.load(this)
        // Debug builds only: shouts if a layout edit has put something in front of the view
        // ColorOS blurs, which would turn Live Blur off with nothing in the log.
        BlurTarget.check(this)
        DataRegistry.onChange = { scope.launch { WidgetUpdater.updateAll(this@HelperApp, force = false) } }
        UpdateWorker.schedule(this)
        LiveUpdateService.start(this)
        // New wallpaper, new accent: redraw right away while the helper is running
        // (the 15-minute refresh picks it up otherwise). Only reads the wallpaper's colours.
        runCatching {
            WallpaperManager.getInstance(this).addOnColorsChangedListener({ _, which ->
                if (which and WallpaperManager.FLAG_SYSTEM != 0) {
                    WallpaperAccent.invalidate()
                    scope.launch { WidgetUpdater.updateAll(this@HelperApp) }
                }
            }, Handler(Looper.getMainLooper()))
        }
    }

    /** The phone's language may be another now, and the widgets go with it unless one was chosen. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val before = Lang.current
        Lang.load(this)
        if (Lang.current !== before) scope.launch { WidgetUpdater.updateAll(this@HelperApp) }
    }
}
