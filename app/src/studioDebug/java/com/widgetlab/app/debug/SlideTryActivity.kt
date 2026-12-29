package com.widgetlab.app.debug

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetHostView
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.RectF
import android.os.Bundle
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RemoteViews
import com.widgetlab.app.R
import com.widgetlab.app.engine.data.MusicData
import com.widgetlab.app.engine.render.MusicInk
import com.widgetlab.app.engine.render.MusicLayout
import com.widgetlab.app.engine.render.MusicSlide
import com.widgetlab.app.engine.render.SlideHold
import java.util.concurrent.Executors
import kotlin.math.abs

/** Debug builds only: the Music widget's bar as a launcher shows it, on a page that a sideways finger would turn. */
class SlideTryActivity : Activity() {
    private val heard = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { Log.i(TAG, "let go at ${i.getStringExtra("remotecompose_metadata")}") }
    }

    @SuppressLint("NewApi")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        registerReceiver(heard, IntentFilter("slide.try"), RECEIVER_NOT_EXPORTED)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 500, 40, 0) }
        setContentView(Pages(this).apply { setBackgroundColor(Color.rgb(24, 24, 28)); addView(list) })
        // Only once the window is up: the light is drawn with the graphics chip, and made before it the simulator's window stays as it was.
        list.postDelayed({ fill(list) }, 700)
    }

    @SuppressLint("NewApi")
    private fun fill(list: LinearLayout) {
        val tap = PendingIntent.getBroadcast(this, 1, Intent("slide.try").setPackage(packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        val part = intent.getFloatExtra("part", 0.5f)
        for (playing in listOf(true, false)) {
            val at = MusicLayout(640f, true, MusicData.SAMPLE)
            val px = 506 / 288f
            val s = MusicData.SAMPLE
            val d = s.copy(playing = playing, at = (s.length * part).toInt(), since = 0L)
            val t = System.nanoTime()
            val slop = ViewConfiguration.get(this).scaledTouchSlop.toFloat()
            val doc = MusicSlide.of(at, d, MusicInk(true, false, d.colors), px, null, playing, slop, resources.displayMetrics.density, 84 * 288 / 506f, start = d.at.toFloat(), hour = java.time.LocalTime.now().let { it.minute * 60 + it.second })
            Log.i(TAG, "a drawing of ${doc.size} bytes in ${(System.nanoTime() - t) / 1_000_000} ms")
            val host = AppWidgetHostView(this).apply { setExecutor(Executors.newSingleThreadExecutor()) }
            host.setBackgroundColor(Color.rgb(50, 54, 66))
            val zone = MusicSlide.zone(at)
            val free = MusicSlide.free(at).map { RectF((it.left - zone.left) * px, (it.top - zone.top) * px, (it.right - zone.left) * px, (it.bottom - zone.top) * px) }
            val outer = RemoteViews(packageName, R.layout.slide_try)
            outer.setViewLayoutMargin(R.id.slide_zone, RemoteViews.MARGIN_LEFT, zone.left * px, 0)
            outer.setViewLayoutMargin(R.id.slide_zone, RemoteViews.MARGIN_TOP, zone.top * px, 0)
            outer.setViewLayoutWidth(R.id.slide_zone, zone.width() * px, 0)
            outer.setViewLayoutHeight(R.id.slide_zone, zone.height() * px, 0)
            SlideHold.fill(this, outer, R.id.slide_zone, doc, null, (at.w * px).toInt(), (at.h * px).toInt(), -zone.left * px, -zone.top * px, free, MusicSlide.ACTION, tap)
            host.updateAppWidget(outer)
            list.addView(host, LinearLayout.LayoutParams((640 * px).toInt(), 506).apply { bottomMargin = 60 })
            host.postDelayed({ tree(host, 0) }, 1500)
        }
    }

    private fun tree(v: View, deep: Int) {
        val at = IntArray(2).also(v::getLocationOnScreen)
        Log.i(TAG, "  ".repeat(deep) + "${v.javaClass.simpleName} ${v.width}x${v.height} at ${at[0]},${at[1]} t ${v.translationX},${v.translationY} s ${v.scaleX} a ${v.alpha} rx ${v.rotationX} ry ${v.rotationY} r ${v.rotation} cb ${v.clipBounds} v ${v.visibility}")
        if (v is ViewGroup) for (i in 0 until v.childCount) tree(v.getChildAt(i), deep + 1)
    }

    override fun onDestroy() {
        unregisterReceiver(heard)
        super.onDestroy()
    }

    /** Takes a sideways finger to turn the page, as a launcher does. */
    private class Pages(ctx: Context) : FrameLayout(ctx) {
        private val slop = ViewConfiguration.get(ctx).scaledPagingTouchSlop
        private var x = 0f
        private var n = 0
        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked != MotionEvent.ACTION_MOVE || n++ % 12 == 0) Log.i(TAG, "finger ${MotionEvent.actionToString(e.actionMasked)} ${e.x.toInt()},${e.y.toInt()} from ${e.source.toString(16)}")
            return super.dispatchTouchEvent(e)
        }
        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) x = e.x
            val turns = e.actionMasked == MotionEvent.ACTION_MOVE && abs(e.x - x) > slop
            if (turns) Log.i(TAG, "the page took the finger")
            return turns
        }
    }

    private companion object { const val TAG = "SlideTry" }
}
