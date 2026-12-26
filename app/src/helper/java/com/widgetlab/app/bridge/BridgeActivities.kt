package com.widgetlab.app.bridge

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import android.content.pm.PackageManager
import com.widgetlab.app.engine.tr
import com.widgetlab.app.widget.WidgetUpdater
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The two things Android lets only the widgets' own app do, and only from the front of the screen:
 * ask the launcher to add a widget, and ask the user for a permission. Both show nothing of their
 * own, so what is on screen is Android's question over WidgetLab.
 */
private fun Activity.fromWidgetLab(): Boolean = callingPackage?.let { Bridge.sameKey(this, it) } == true

class PinActivity : Activity() {
    private val scope = MainScope()

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val design = intent.getStringExtra(Bridge.EXTRA_DESIGN)
        val columns = intent.getIntExtra(Bridge.EXTRA_COLUMNS, 2)
        if (savedInstanceState != null || design == null || !fromWidgetLab()) {
            finish()
            return
        }
        scope.launch {
            // Android refuses until it has noticed that this is in front, a moment after it is.
            var asked: Boolean? = null
            for (i in 0 until 20) {
                asked = try {
                    WidgetUpdater.requestPin(this@PinActivity, design, columns)
                } catch (_: IllegalStateException) {
                    delay(100)
                    continue
                }
                break
            }
            if (asked != true) Toast.makeText(
                this@PinActivity, tr("Long-press your Home screen → Widgets → WidgetLab Helper"), Toast.LENGTH_LONG,
            ).show()
            finish()
        }
    }
}

class AccessActivity : Activity() {
    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        setResult(if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) RESULT_OK else RESULT_CANCELED)
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return // Android's question is still up; its answer comes above.
        val permission = intent.getStringExtra(Bridge.EXTRA_PERMISSION)
        if (permission == null || !fromWidgetLab()) finish() else requestPermissions(arrayOf(permission), 0)
    }
}
