package com.widgetlab.app.debug

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import com.widgetlab.app.engine.data.DataRegistry
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.widget.WidgetSizes
import com.widgetlab.app.widget.WidgetUpdater
import kotlin.concurrent.thread

/**
 * Debug builds only: a stand-in for a Home screen, where there is none (APKSim). It shows
 * a widget at every size, from the very RemoteViews a launcher is sent, so their buttons can be tapped, and
 * redraws them every second. `--es design ID` picks one, the Toggles widget otherwise.
 */
class HomeStandInActivity : Activity() {
    private lateinit var list: LinearLayout
    @Volatile private var running = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 160, 24, 24) }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.rgb(90, 110, 140)); addView(list) })
    }

    override fun onResume() {
        super.onResume()
        running = true
        val design = Presets.find(intent.getStringExtra("design")) ?: Presets.all.last()
        // Every size it can be dragged to, the usual two first.
        val sizes = listOf(4 to 2, 2 to 2, 3 to 2, 4 to 1, 3 to 1, 2 to 1).map { (c, r) ->
            val (w, h, _) = WidgetSizes.folderBox(this, c, r)
            WidgetSizes.GridSize(c, r, w, h)
        }
        thread {
            while (running) {
                val values = DataRegistry.collect(this)
                val views = sizes.mapIndexed { i, s ->
                    s to WidgetUpdater.buildViews(this, -100 - i, design, values, reported = s.widthDp to s.heightDp + 30f)
                }
                runOnUiThread {
                    if (running) {
                        list.removeAllViews()
                        for ((s, v) in views) {
                            val d = resources.displayMetrics.density
                            val host = FrameLayout(this)
                            host.addView(v.apply(applicationContext, host))
                            val image = host.findViewById<android.widget.ImageView>(com.widgetlab.app.R.id.widget_image)
                            val bmp = (image?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                            android.util.Log.i("StandIn", "image ${bmp?.width}x${bmp?.height} ${bmp?.config} px=${bmp?.takeIf { it.config != android.graphics.Bitmap.Config.HARDWARE }?.getPixel(bmp.width / 4, bmp.height / 2)} alpha=${image?.imageAlpha} filter=${image?.colorFilter}")
                            list.addView(host, LinearLayout.LayoutParams((s.widthDp * d).toInt(), (s.heightDp * d).toInt() + 40))
                        }
                    }
                }
                Thread.sleep(1_000)
            }
        }
    }

    override fun onPause() {
        running = false
        super.onPause()
    }
}
