package com.widgetlab.app

import android.app.Application
import android.app.WallpaperManager
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.data.DataRegistry
import com.widgetlab.app.engine.data.MusicProvider
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.render.WallpaperAccent
import com.widgetlab.app.widget.BlurTarget
import com.widgetlab.app.widget.LiveUpdateService
import com.widgetlab.app.widget.UpdateWorker
import com.widgetlab.app.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** The widget helper: it keeps the widgets drawn and current, and has no screens of its own. */
class HelperApp : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        Lang.load(this)
        com.widgetlab.app.engine.render.PhoneFonts.start(this)
        // Debug builds only: shouts if a layout edit has put something in front of the view
        // ColorOS blurs, which would turn Live Blur off with nothing in the log.
        BlurTarget.check(this)
        DataRegistry.onChange = { com.widgetlab.app.widget.ToggleViews.sync(this); scope.launch { WidgetUpdater.updateAll(this@HelperApp, force = false) } }
        com.widgetlab.app.engine.data.CityWeather.wanted = { ctx ->
            WidgetUpdater.ids(ctx).any { com.widgetlab.app.engine.store.WidgetStore.get(ctx, it)?.designId == Presets.WEATHER_CLOCK_TWO_ID }
        }
        com.widgetlab.app.engine.data.PhonePicture.wanted = { ctx ->
            WidgetUpdater.ids(ctx).any { com.widgetlab.app.engine.store.WidgetStore.get(ctx, it)?.designId == Presets.PHONE_ID }
        }
        com.widgetlab.app.engine.data.StorageProvider.wanted = { ctx ->
            val styles = Presets.storageStyles.map { it.second.id }
            WidgetUpdater.ids(ctx).any { com.widgetlab.app.engine.store.WidgetStore.get(ctx, it)?.designId in styles }
        }
        // Several changes at once make one redraw, of the newest: this holds one at the most.
        val moves = Channel<Unit>(Channel.CONFLATED)
        MusicProvider.onMove = { moves.trySend(Unit) }
        scope.launch { for (move in moves) runCatching { WidgetUpdater.updateMusic(this@HelperApp) } }
        UpdateWorker.schedule(this)
        LiveUpdateService.start(this)
        // The phone's accent, which the Toggles widget lights up in, has been changed, or what the app
        // icons are painted in, and the widgets with them in Dynamic Color.
        for (uri in listOf(
            android.provider.Settings.Secure.getUriFor(com.widgetlab.app.engine.render.ToggleColors.SETTING),
            android.provider.Settings.System.getUriFor(com.widgetlab.app.engine.render.WallpaperPalette.SETTING),
        )) runCatching {
            contentResolver.registerContentObserver(
                uri, false,
                object : android.database.ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(self: Boolean) = DataRegistry.changed(this@HelperApp)
                },
            )
        }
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
