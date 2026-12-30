package com.widgetlab.app.debug

import android.app.Activity
import android.appwidget.AppWidgetHostView
import android.graphics.Color
import android.os.Bundle
import android.os.Parcel
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.ScrollView
import com.widgetlab.app.engine.store.BoardOptions
import com.widgetlab.app.engine.data.PhonePicture
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.WidgetLook
import com.widgetlab.app.engine.data.DataRegistry
import com.widgetlab.app.engine.data.MemoryData
import com.widgetlab.app.engine.data.MonthData
import com.widgetlab.app.engine.data.MusicProvider
import com.widgetlab.app.engine.data.StepsData
import com.widgetlab.app.engine.data.StorageData
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.widget.MusicFeed
import com.widgetlab.app.widget.ToggleViews
import com.widgetlab.app.widget.WidgetSizes
import com.widgetlab.app.widget.WidgetUpdater
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * Debug builds only: a stand-in for a Home screen, where there is none (APKSim). It shows
 * a widget at every size, from the very RemoteViews a launcher is sent, so their buttons can be tapped, and
 * redraws them every second, and the Music widget the moment it has something new. `--es design ID` picks one, the Toggles widget otherwise.
 */
class HomeStandInActivity : Activity() {
    private lateinit var list: LinearLayout
    @Volatile private var running = false
    private val turn = Semaphore(0)
    private var heard: android.content.BroadcastReceiver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(15, 160, 15, 24) }
        setContentView(Pages(this).apply { addView(ScrollView(context).apply { setBackgroundColor(Color.rgb(90, 110, 140)); addView(list) }) })
    }

    override fun onResume() {
        super.onResume()
        running = true
        shown = list
        MusicProvider.onMove = { turn.release() }
        if (heard == null) heard = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, i: android.content.Intent) = ToggleViews.sync(c)
        }.also { registerReceiver(it, android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION").apply { addAction("android.media.RINGER_MODE_CHANGED") }, RECEIVER_EXPORTED) }
        // Android passes it on to the launcher, and that does this.
        MusicFeed.tell = { id, view ->
            runOnUiThread {
                val list = (list.getChildAt(-100 - id) as? AppWidgetHostView)?.findViewById<android.widget.AdapterView<*>>(view)
                (list?.adapter as? android.widget.BaseAdapter)?.notifyDataSetChanged()
            }
        }
        // `--es look SOLID`, for the looks without blur.
        intent.getStringExtra("look")?.let { AppSettings.setLook(this, WidgetLook.valueOf(it)) }
        val design = Presets.find(intent.getStringExtra("design")) ?: Presets.all.last()
        com.widgetlab.app.engine.data.CityWeather.wanted = { design.id == Presets.WEATHER_CLOCK_TWO_ID }
        // `--es model CPH2825`: the Phone widget as on that phone, its picture fetched as there.
        com.widgetlab.app.engine.data.StorageProvider.wanted = { Presets.stylesOf(design.id) == Presets.storageStyles }
        com.widgetlab.app.engine.data.PhonePicture.wanted = { design.id == Presets.PHONE_ID }
        intent.getStringExtra("model")?.let { com.widgetlab.app.engine.data.PhonePicture.model = it }
        // `--es colour https://…`: as if that one had been picked in WidgetLab.
        intent.getStringExtra("colour")?.let { BoardOptions.setPhoneColour(this, PhonePicture.model, it) }
        // `--es check OPPO`: every phone of that maker in the list, looked up on its site.
        intent.getStringExtra("check")?.let { PhoneListReceiver.check(applicationContext, it) }
        // Every size it can be dragged to, the usual two first.
        // `--ez drag true`: each goes through all the sizes, one after the other, as under a finger.
        val drag = intent.getBooleanExtra("drag", false)
        // `--ez hold true`: as ColorOS's launcher has it while it believes something moves.
        val hold = intent.getBooleanExtra("hold", false)
        val alike = !intent.getBooleanExtra("aosp", false)
        // The Home screen's layout: `--ei columns 4 --ei rows 7 --ei icon 60 --ez names false` is the Find X9 Pro of issue 1,
        // `--ei icon 60 --ei name 1825` (hundredths of a dp) a OnePlus 12.
        val metrics = resources.displayMetrics
        val screen = minOf(metrics.widthPixels, metrics.heightPixels)
        val home = LauncherModel(
            screen, WidgetSizes.launcherDensity(screen, metrics.density), intent.getIntExtra("columns", 4), intent.getIntExtra("rows", 6),
            intent.getIntExtra("icon", 0).takeIf { it > 0 }?.toFloat() ?: (192 / 3.5f), if (!intent.getBooleanExtra("names", true)) 0f else intent.getIntExtra("name", 0).takeIf { it > 0 }?.let { it / 100f } ?: if (intent.getIntExtra("columns", 4) == 5) 17f else 20f,
        )
        // Each as large as the launcher shows it: what is larger is cut.
        val all = listOf(4 to 2, 2 to 2, 3 to 2, 4 to 1, 3 to 1, 2 to 1).map { (c, r) ->
            WidgetSizes.GridSize(c, r, home.shownW(c) / metrics.density, home.shownH(r) / metrics.density)
        }.take(intent.getIntExtra("only", 6)) // `--ei only 1`: a name can only run in one of them at a time.
        thread {
            // The music light has a surface of its own. Made before this page's window, it freezes that in the simulator.
            Thread.sleep(700)
            var step = 0
            while (running) {
                // Ends where it began, having been every other size.
                val turned = if (drag && step < all.size) all.size - 1 - step++ else 0
                val sizes = all.indices.map { all[(it + turned) % all.size] }
                val t0 = SystemClock.elapsedRealtimeNanos()
                // As the helper does it: the Music widget reads the player alone.
                val values = if (design.id == Presets.MUSIC_ID) HashMap<String, String>().also { MusicProvider.collect(this, it) } else DataRegistry.collect(this).let { v ->
                    // With `--es model`, the rest of that phone too: `--es name "OPPO Reno15 5G"`.
                    val name = intent.getStringExtra("name")?.trim('\'') ?: return@let v
                    val like = v + PinPictureReceiver.READINGS + mapOf(
                        "device.name" to name, "device.short_name" to name.substringAfter(' '), "device.os" to "ColorOS 17.0", "storage.total" to "512 GB",
                        "device.chip" to "Qualcomm SM7750",
                    )
                    v + (com.widgetlab.app.engine.data.PhoneProvider.KEY to com.widgetlab.app.engine.data.PhoneProvider.of(like, com.widgetlab.app.engine.data.PhonePicture.stamp(this)))
                }
                    // `--ez sample true`: the made-up readings, for what a simulator has no sensor or access for.
                    .let { v -> if (intent.getBooleanExtra("sample", false)) v + PinPictureReceiver.READINGS + StorageData.sampleValues + StepsData.sampleValues + MemoryData.sampleValues + MonthData.sampleValues + com.widgetlab.app.engine.data.ClocksData.sampleValues else v }
                val t1 = SystemClock.elapsedRealtimeNanos()
                val views = sizes.mapIndexed { i, s ->
                    s to WidgetUpdater.build(this, -100 - i, design, values, reported = home.reported(s.columns, s.rows), mayTick = made && WidgetUpdater.mayTick(-100 - i) && !(drag && step <= all.size && turned != 0), mayRest = made && !drag)
                        .also { if (!it.nothing) WidgetUpdater.sent(-100 - i, it) }
                }
                ToggleViews.sync(this)
                val t2 = SystemClock.elapsedRealtimeNanos()
                Log.i("HomeStandIn", "read in ${(t1 - t0) / 100_000 / 10f} ms, ${views.size} widgets made in ${(t2 - t1) / 100_000 / 10f} ms, the first is ${if (views[0].second.nothing) "as it was" else "${size(views[0].second.views)} KB to send"}${if (views[0].second.tick) ", a tick" else ""}")
                runOnUiThread {
                    if (running) {
                        val d = resources.displayMetrics.density
                        made = true
                        for ((i, pair) in views.withIndex()) {
                            val (s, v) = pair
                            if (v.nothing) continue
                            if (alike) once(v.views)
                            // As a launcher does it: the views stay and take in what is new, so a
                            // finger that is down on one of them is not let go of.
                            val shown = list.getChildAt(i) as? AppWidgetHostView
                            if (shown != null) {
                                if (drag) shown.layoutParams = LinearLayout.LayoutParams((s.widthDp * d).toInt(), (s.heightDp * d).toInt())
                                shown.updateAppWidget(v.views)
                                continue
                            }
                            // A real one: only in there does Android fill a widget's list.
                            val host = Held(this, hold)
                            host.setBackgroundColor(Color.rgb(82, 101, 130))
                            host.updateAppWidget(v.views)
                            list.addView(host, LinearLayout.LayoutParams((s.widthDp * d).toInt(), (s.heightDp * d).toInt()))
                        }
                    }
                }
                // `--ez once true`: sent a single time, for what the launcher moves by itself.
                if (intent.getBooleanExtra("once", false)) break
                turn.tryAcquire(1_000, TimeUnit.MILLISECONDS)
                turn.drainPermits()
            }
        }
    }

    /** As ColorOS has it: of two plain calls alike on one view the later takes the earlier one's place. */
    @Suppress("UNCHECKED_CAST")
    private fun once(v: RemoteViews) = runCatching {
        val all = RemoteViews::class.java.getDeclaredField("mActions").run { isAccessible = true; get(v) } as? ArrayList<Any> ?: return@runCatching
        val at = HashMap<String, Int>()
        val kept = ArrayList<Any>()
        for (a in all) {
            val key = if (a.javaClass.simpleName != "ReflectionAction") null
            else generateSequence<Class<*>>(a.javaClass) { it.superclass }.firstNotNullOf { c -> c.declaredMethods.firstOrNull { it.name == "getUniqueKey" } }.run { isAccessible = true; invoke(a) as String }
            val before = key?.let { at[it] }
            if (before != null) kept[before] = a else { key?.let { at[it] = kept.size }; kept.add(a) }
        }
        if (kept.size < all.size) Log.i("HomeStandIn", "${all.size - kept.size} calls alike left out, as ColorOS does")
        all.clear()
        all.addAll(kept)
    }.onFailure { Log.w("HomeStandIn", "calls alike stay in", it) }

    /** What a launcher is sent, without the pictures, which Android passes on by reference. */
    private fun size(v: RemoteViews): Int = Parcel.obtain().run { v.writeToParcel(this, 0); (dataSize() / 1024).also { recycle() } }

    override fun onPause() {
        running = false
        super.onPause()
    }

    /** Holds an update back for a second and a half and drops all but the last, as ColorOS's launcher does at times. */
    private class Held(ctx: android.content.Context, private val hold: Boolean) : AppWidgetHostView(ctx) {
        // Made off the main thread, as ColorOS's launcher has it. Android is stricter there: it takes
        // the rows of a list from the outermost views alone.
        init {
            setExecutor(java.util.concurrent.Executors.newSingleThreadExecutor())
            runCatching(::deafForAWhile).onFailure { Log.w("HomeStandIn", "hears every word, however soon", it) }
        }

        /** Takes no word from a widget within 200 ms of the last, as ColorOS's launcher does. */
        private fun deafForAWhile() {
            val handler = Class.forName("android.widget.RemoteViews\$InteractionHandler")
            val start = RemoteViews::class.java.methods.first { it.name == "startPendingIntent" }
            var last = 0L
            val proxy = java.lang.reflect.Proxy.newProxyInstance(handler.classLoader, arrayOf(handler)) { p, m, a ->
                when (m.name) {
                    "hashCode" -> System.identityHashCode(p)
                    "equals" -> p === a[0]
                    "toString" -> "deafForAWhile"
                    else -> {
                        val now = System.currentTimeMillis()
                        if (now - last <= 200) false.also { Log.i("HomeStandIn", "too soon, not heard") }
                        else {
                            last = now
                            start.invoke(null, a[0], a[1], a[2].javaClass.getMethod("getLaunchOptions", android.view.View::class.java).invoke(a[2], a[0]))
                        }
                    }
                }
            }
            AppWidgetHostView::class.java.getMethod("setInteractionHandler", handler).invoke(this, proxy)
        }

        private var kept: RemoteViews? = null
        override fun updateAppWidget(views: RemoteViews?) {
            if (!hold || childCount == 0) return timed(views)
            if (kept == null) postDelayed({ kept.also { kept = null }?.let(::timed) }, 1_500)
            kept = views
        }
        private fun timed(views: RemoteViews?) {
            val t = SystemClock.elapsedRealtime()
            super.updateAppWidget(views)
            (SystemClock.elapsedRealtime() - t).let { if (it > 30) Log.i("HomeStandIn", "an update kept the screen for $it ms") }
        }
    }

    /** Takes a sideways finger to turn the page, as a launcher does, once it went as far as Android has it for that. */
    private class Pages(ctx: android.content.Context) : FrameLayout(ctx) {
        private val slop = ViewConfiguration.get(ctx).scaledPagingTouchSlop
        private var x = 0f
        private var y = 0f
        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) { x = e.x; y = e.y }
            val turns = e.actionMasked == MotionEvent.ACTION_MOVE && abs(e.x - x) > slop && abs(e.x - x) > abs(e.y - y)
            if (turns) Log.i("HomeStandIn", "the page took the finger")
            return turns
        }
        override fun onTouchEvent(e: MotionEvent) = true
    }

    /** Whether the views have had a whole widget each, which a tick only adds to. */
    @Volatile private var made = false

    companion object {
        /** The widgets on show, for [FilmReceiver]. */
        internal var shown: LinearLayout? = null
    }
}
