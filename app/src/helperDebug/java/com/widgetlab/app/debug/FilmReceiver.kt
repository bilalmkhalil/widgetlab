package com.widgetlab.app.debug

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import android.view.Choreographer
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import com.widgetlab.app.R
import java.io.File
import kotlin.concurrent.thread

/**
 * Debug builds only: presses a button of the Music widget in [HomeStandInActivity] and films what
 * it does, frame by frame, into files/film_KEY.png. A screenshot from outside comes too late for
 * a movement of a third of a second. `--es key next|prev|play|out|to_12`, `--ei ms 1600`,
 * `--ei widget 0` for the size. `--ez real true` takes the frames off the screen: slower, but the
 * only way to see what the phone draws by itself, an icon that turns into another one.
 */
class FilmReceiver : BroadcastReceiver() {
    /**
     * Moves a finger along the bar at the pace of a real one and films the bar alone: [path] is
     * `ms:place` after `ms:place`, the place from 0 to 1. It comes down at the first, goes up at the last.
     */
    private fun drag(context: Context, path: String, widget: Int, every: Int, down0: Float) {
        val host = HomeStandInActivity.shown?.getChildAt(widget) as? ViewGroup ?: return
        // Or a slider of Toggles: `--ef down 0.25` is the one above, 0.75 the one below.
        val toggles = down0 > 0f
        val bar = host.findViewById<View>(if (toggles) R.id.toggles_slide else R.id.music_drag) ?: return
        val window = (host.context as Activity).window
        val steps = path.split(",").map { it.split(":").let { (t, x) -> t.toLong() to x.toFloat() } }
        val at = IntArray(2).also(bar::getLocationInWindow)
        val tall = bar.height
        if (toggles) at[0] += tall * 10 / 288
        val long = if (toggles) bar.width - tall * 30 / 288 else bar.width
        val y = at[1] + tall * if (toggles) down0 else 0.5f
        val box = if (toggles) Rect(at[0] - 60, at[1], at[0] + long + tall * 20 / 288, at[1] + tall)
            else Rect(at[0] - 100, (y - 70).toInt(), at[0] + long + 100, (y + 70).toInt())
        val frames = ArrayList<Pair<Long, Bitmap>>()
        val start = SystemClock.uptimeMillis()
        fun touch(what: Int, x: Float) = MotionEvent.obtain(start, SystemClock.uptimeMillis(), what, at[0] + x * long, y, 0).let {
            window.decorView.dispatchTouchEvent(it)
            it.recycle()
        }
        touch(MotionEvent.ACTION_DOWN, steps[0].second)
        var down = true
        var taken = -every.toLong()
        Choreographer.getInstance().postFrameCallback(object : Choreographer.FrameCallback {
            override fun doFrame(now: Long) {
                val t = SystemClock.uptimeMillis() - start
                val i = steps.indexOfLast { it.first <= t }.coerceAtLeast(0)
                if (down) {
                    if (i == steps.lastIndex) {
                        touch(MotionEvent.ACTION_UP, steps.last().second)
                        down = false
                    } else {
                        val (a, b) = steps[i] to steps[i + 1]
                        touch(MotionEvent.ACTION_MOVE, a.second + (b.second - a.second) * (t - a.first) / (b.first - a.first))
                    }
                }
                if (t - taken >= every) {
                    taken = t
                    val shot = Bitmap.createBitmap(box.width(), box.height(), Bitmap.Config.ARGB_8888)
                    PixelCopy.request(window, box, shot, { if (it == PixelCopy.SUCCESS) frames += t to shot }, host.handler)
                }
                if (t < steps.last().first + 2_500) return Choreographer.getInstance().postFrameCallback(this)
                thread { sheet(File(context.filesDir, "film_drag.png"), frames, 0, 1) }
            }
        })
    }

    /**
     * Presses round button [key] of the Toggles widget for [hold] ms, and lets go [aside] px beside
     * it, and films it off the screen: files/press_MS.png for every frame.
     */
    private fun press(context: Context, key: String, widget: Int, hold: Int, aside: Int) {
        val host = HomeStandInActivity.shown?.getChildAt(widget) as? ViewGroup ?: return
        val tile = host.findViewById<View>(R.id.toggles_press) ?: return
        val data = com.widgetlab.app.engine.data.TogglesProvider.data(context)
        val high = with(com.widgetlab.app.engine.render.BoardPainter) { if (tile.height < tile.width / 2.5f && widget > 2) ONE else TWO }
        val px = tile.height / high
        val spot = com.widgetlab.app.engine.render.ToggleLayout.spots(data, tile.width / px, high).first { it.key == key }
        val window = (host.context as Activity).window
        val at = IntArray(2).also(tile::getLocationInWindow)
        val (x, y) = at[0] + spot.cx * px to at[1] + spot.cy * px
        val r = (spot.d * px * 0.62f).toInt()
        val box = Rect(x.toInt() - r, y.toInt() - r, x.toInt() + r, y.toInt() + r)
        File(context.filesDir, "press").apply { deleteRecursively(); mkdirs() }
        val frames = ArrayList<Pair<Long, Bitmap>>()
        val start = SystemClock.uptimeMillis()
        fun touch(what: Int, x: Float) = MotionEvent.obtain(start, SystemClock.uptimeMillis(), what, x, y, 0).let {
            window.decorView.dispatchTouchEvent(it)
            it.recycle()
        }
        touch(MotionEvent.ACTION_DOWN, x)
        var down = true
        Choreographer.getInstance().postFrameCallback(object : Choreographer.FrameCallback {
            override fun doFrame(now: Long) {
                val t = SystemClock.uptimeMillis() - start
                if (down && t >= hold) {
                    if (aside != 0) touch(MotionEvent.ACTION_MOVE, x + aside)
                    touch(MotionEvent.ACTION_UP, x + aside)
                    down = false
                }
                val shot = Bitmap.createBitmap(box.width(), box.height(), Bitmap.Config.ARGB_8888)
                PixelCopy.request(window, box, shot, { if (it == PixelCopy.SUCCESS) frames += t to shot }, host.handler)
                if (t < hold + 900) return Choreographer.getInstance().postFrameCallback(this)
                thread {
                    for ((ms, b) in frames.toList()) File(context.filesDir, "press/%04d.png".format(ms)).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    File(context.filesDir, "press/done").createNewFile()
                }
            }
        })
    }

    override fun onReceive(context: Context, intent: Intent) {
        intent.getStringExtra("press")?.let { return press(context, it, intent.getIntExtra("widget", 0), intent.getIntExtra("hold", 60), intent.getIntExtra("aside", 0)) }
        intent.getStringExtra("drag")?.let { return drag(context, it, intent.getIntExtra("widget", 0), intent.getIntExtra("every", 60), intent.getFloatExtra("down", 0f)) }
        val key = intent.getStringExtra("key") ?: "next"
        val ms = intent.getIntExtra("ms", 1_600)
        val host = HomeStandInActivity.shown?.getChildAt(intent.getIntExtra("widget", 0)) as? ViewGroup ?: return
        val id = R.id::class.java.getField("music_$key").getInt(null)
        val target = host.findViewById<View>(id) ?: return
        val frames = ArrayList<Pair<Long, Bitmap>>()
        val start = SystemClock.uptimeMillis()
        fun touch(what: Int) {
            val at = IntArray(2).also(target::getLocationInWindow)
            val from = IntArray(2).also(host::getLocationInWindow)
            val e = MotionEvent.obtain(start, SystemClock.uptimeMillis(), what, at[0] - from[0] + target.width / 2f, at[1] - from[1] + target.height / 2f, 0)
            host.dispatchTouchEvent(e)
            e.recycle()
        }
        touch(MotionEvent.ACTION_DOWN)
        host.postDelayed({ touch(MotionEvent.ACTION_UP) }, 90)
        val k = 0.42f
        val real = intent.getBooleanExtra("real", false)
        val film = object : Choreographer.FrameCallback {
            override fun doFrame(now: Long) {
                // This comes before the frame's own layout: views just made have no size yet, and
                // nobody ever sees them so.
                if (host.isLayoutRequested) return Choreographer.getInstance().postFrameCallback(this)
                val b = Bitmap.createBitmap((host.width * k).toInt(), (host.height * k).toInt(), Bitmap.Config.ARGB_8888)
                val t = SystemClock.uptimeMillis() - start
                if (real) {
                    val at = IntArray(2).also(host::getLocationInWindow)
                    PixelCopy.request((host.context as Activity).window, Rect(at[0], at[1], at[0] + host.width, at[1] + host.height), b, { r ->
                        if (r == PixelCopy.SUCCESS) frames += t to b
                    }, host.handler)
                } else {
                    Canvas(b).apply { scale(k, k); host.draw(this) }
                    frames += t to b
                }
                if (t < ms) return Choreographer.getInstance().postFrameCallback(this)
                thread { sheet(File(context.filesDir, "film_$key.png"), frames, intent.getIntExtra("from", 0), intent.getIntExtra("every", 38)) }
            }
        }
        Choreographer.getInstance().postFrameCallback(film)
    }

    private fun sheet(to: File, all: List<Pair<Long, Bitmap>>, from: Int, every: Int) {
        val frames = ArrayList<Pair<Long, Bitmap>>()
        for (f in all) if (f.first >= from && (frames.isEmpty() || f.first - frames.last().first >= every)) frames += f
        val (w, h) = frames[0].second.let { it.width + 4 to it.height + 4 }
        val cols = 4
        val out = Bitmap.createBitmap(cols * w, (frames.size + cols - 1) / cols * h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.BLACK)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.YELLOW; textSize = 16f }
        frames.forEachIndexed { i, (t, b) ->
            c.drawBitmap(b, (i % cols * w).toFloat(), (i / cols * h).toFloat(), null)
            c.drawText("$t ms", i % cols * w + 170f, i / cols * h + 18f, p)
        }
        File(to.path + ".part").apply { outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }; renameTo(to) }
    }
}
