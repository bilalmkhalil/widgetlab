package com.widgetlab.app.ui

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import com.widgetlab.app.bridge.Bridge
import com.widgetlab.app.engine.store.WidgetInstance
import com.widgetlab.app.engine.store.WidgetStore
import com.widgetlab.app.widget.LiveUpdateService
import com.widgetlab.app.widget.WidgetUpdater
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * What the launcher opens to set one widget up, when it is added from the launcher's own list or
 * edited from its long-press menu. The picker itself is a WidgetLab screen, so this only passes the
 * question on and saves the answer. Its name is fixed by widget_frosted_info.xml.
 */
class ConfigureActivity : Activity() {
    private var id = AppWidgetManager.INVALID_APPWIDGET_ID

    private val scope = MainScope()

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val design = data?.getStringExtra(Bridge.EXTRA_DESIGN)
        if (resultCode != RESULT_OK || design == null) finish() else save(design)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        setResult(RESULT_CANCELED, result())
        LiveUpdateService.start(this)
        if (savedInstanceState != null) return
        val new = WidgetStore.get(this, id) == null
        val current = WidgetStore.resolve(this, id).designId
        val picker = Intent().setClassName(Bridge.APP, Bridge.PICKER_ACTIVITY).putExtra(Bridge.EXTRA_DESIGN, current)
            .putExtra(Bridge.EXTRA_NEW, new)
        // Without WidgetLab there is nothing to pick with, so the widget goes up as it is.
        if (!Bridge.sameKey(this, Bridge.APP) || runCatching { startActivityForResult(picker, 0) }.isFailure) save(current)
    }

    private fun save(design: String) {
        WidgetStore.put(this, id, WidgetInstance(design))
        scope.launch {
            WidgetUpdater.update(this@ConfigureActivity, intArrayOf(id))
            setResult(RESULT_OK, result())
            finish()
        }
    }

    private fun result() = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
}
