package com.widgetlab.app

import android.app.Application
import android.app.WallpaperManager
import android.os.Handler
import android.os.Looper
import com.itos.coui.material3.CouiMaterial3Style
import com.itos.coui.theme.Coui
import com.widgetlab.app.engine.render.WallpaperAccent
import com.widgetlab.app.widget.BlurTarget
import com.widgetlab.app.widget.LiveUpdateService
import com.widgetlab.app.widget.UpdateWorker
import com.widgetlab.app.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class WidgetLabApp : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // COUI components take their colours from our MaterialTheme instead of ColorOS's fixed
        // palette, so the accent follows the wallpaper the way the phone's own Settings does.
        // Once per process, before any Compose UI.
        Coui.initialize(defaultStyle = CouiMaterial3Style())
        // Debug builds only: shouts if a layout edit has put something in front of the view
        // ColorOS blurs, which would turn Live Blur off with nothing in the log.
        BlurTarget.check(this)
        UpdateWorker.schedule(this)
        LiveUpdateService.start(this)
        // New wallpaper, new accent: redraw right away while the app is running
        // (the 15-minute refresh picks it up otherwise). Only reads the wallpaper's colours.
        runCatching {
            WallpaperManager.getInstance(this).addOnColorsChangedListener({ _, which ->
                if (which and WallpaperManager.FLAG_SYSTEM != 0) {
                    WallpaperAccent.invalidate()
                    scope.launch { WidgetUpdater.updateAll(this@WidgetLabApp) }
                }
            }, Handler(Looper.getMainLooper()))
        }
    }
}
