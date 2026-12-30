package com.widgetlab.app

import android.app.Application
import android.content.res.Configuration
import com.itos.coui.material3.CouiMaterial3Style
import com.itos.coui.theme.Coui
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.update.AppUpdate
import com.widgetlab.app.update.UpdateCheckWorker

/** WidgetLab: the catalog, the options and the settings. The widgets live in the helper. */
class WidgetLabApp : Application() {
    override fun onCreate() {
        super.onCreate()
        com.widgetlab.app.engine.render.PhoneFonts.start(this)
        // COUI components take their colours from our MaterialTheme instead of ColorOS's fixed
        // palette, so the accent follows the wallpaper the way the phone's own Settings does.
        // Once per process, before any Compose UI.
        Coui.initialize(defaultStyle = CouiMaterial3Style())
        Lang.load(this)
        // Shown on its first page already, so it is there by the time its widget is looked at.
        com.widgetlab.app.engine.data.PhonePicture.wanted = { true }
        AppUpdate.load(this)
        UpdateCheckWorker.schedule(this)
    }

    /** The phone's language may be another now. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        Lang.load(this)
    }
}
