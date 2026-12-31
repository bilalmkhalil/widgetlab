package com.widgetlab.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.graphics.Bitmap
import android.util.Log
import com.widgetlab.app.widget.Ahead
import com.widgetlab.app.widget.Diary
import android.widget.RemoteViews
import com.widgetlab.app.R
import com.widgetlab.app.bridge.Bridge
import com.widgetlab.app.engine.data.MusicProvider
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.store.WidgetStore
import com.widgetlab.app.widget.MusicFeed
import com.widgetlab.app.widget.WidgetUpdater
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlin.concurrent.thread
import kotlin.random.Random

/**
 * Changes the look over and over, as fast as a finger does, and goes back to a Home screen that takes
 * updates as ColorOS 17's launcher does ([Host]). In the end every widget has to wear the last look.
 * Simulator only: it saves a look, and has widgets that are not there. `--ei rounds 10` is how often;
 * `--ez old true` leaves out the word that WidgetLab was left.
 */
class LookCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        val rounds = intent.getIntExtra("rounds", 10)
        val old = intent.getBooleanExtra("old", false)
        thread {
            fun call(m: String, b: Bundle? = null) = ctx.contentResolver.call(Uri.parse("content://${Bridge.AUTHORITY}"), m, null, b)
            fun say(what: String, ok: Boolean) = Log.i("LookCheck", (if (ok) "ok   " else "FAIL ") + what)
            fun player(i: Intent) = Handler(Looper.getMainLooper()).post { PretendPlayerReceiver().onReceive(ctx, i) }
            val designs = mapOf(-11 to Presets.TOGGLES_ID, -12 to Presets.MUSIC_ID, -13 to "month_dots", -14 to Presets.PHONE_ID)
            val before = call(Bridge.EXPORT)!!
            ctx.getSharedPreferences("diag", 0).edit().apply { designs.keys.forEach { remove("error_$it") } }.commit()
            runCatching {
                designs.forEach { (id, d) -> WidgetStore.put(ctx, id, WidgetStore.resolve(ctx, id).copy(designId = d)) }
                MusicProvider.pretendAccess = true
                val hosts = designs.mapValues { Host() }
                MusicFeed.tell = { id, _ -> hosts[id]?.told() }
                val sent = ConcurrentHashMap<Int, Int>()
                val sentAt = ConcurrentHashMap<Int, Long>()
                val count = AtomicInteger()
                val music = AtomicInteger()
                WidgetUpdater.pretend = WidgetUpdater.Pretend(designs.keys.toIntArray()) { id, v ->
                    // Handing it over takes Android a moment, and not always the same.
                    Thread.sleep(Random.nextLong(1, 6))
                    sent[id] = v.layoutId
                    sentAt[id] = SystemClock.elapsedRealtime()
                    count.incrementAndGet()
                    if (id == -12) music.incrementAndGet()
                    hosts.getValue(id).updateAppWidget(v)
                }
                fun apply(look: String) = call(Bridge.APPLY, Bundle().apply {
                    putBundle("settings", Bundle(before.getBundle("settings")).apply { putString("look", look) })
                    putBundle("boards", before.getBundle("boards"))
                })
                // What is drawn ahead has to be what is drawn at the tap, by the same names, or it is of no use.
                player(Intent().putExtra("do", "start"))
                Thread.sleep(2_000)
                for ((from, to) in listOf("LIVE_BLUR" to "SOLID", "SOLID" to "LIVE_BLUR", "SOLID" to "DYNAMIC_COLOR")) {
                    fun chosen(): String {
                        val at = SystemClock.elapsedRealtime()
                        sentAt.clear()
                        apply(to)
                        val all = SystemClock.elapsedRealtime() - at
                        return "$all (" + designs.entries.joinToString { (id, d) -> "$d ${sentAt[id]?.minus(at)}" } + ")"
                    }
                    Ahead.end()
                    apply(from)
                    Thread.sleep(2_500)
                    val ahead = Ahead.kept()
                    val songs = MusicFeed.drawn
                    val ready = chosen()
                    val new = MusicFeed.drawn - songs
                    apply(from)
                    Thread.sleep(2_500)
                    Ahead.end()
                    Ahead.begin()
                    val cold = chosen()
                    val asked = Ahead.kept().filterKeys { " $to " in it && !it.startsWith("bar ") }
                    val missing = asked.keys - ahead.keys
                    val other = asked.filter { (k, v) -> ahead[k]?.let { !same(it, v) } == true }.keys
                    say("$to is drawn ahead: ${asked.size} drawings, ${missing.size} missing, ${other.size} different, $new pictures of the song at the tap", asked.isNotEmpty() && missing.isEmpty() && other.isEmpty() && new == 0)
                    (missing + other).forEach { Log.i("LookCheck", "  $it".take(280)) }
                    Log.i("LookCheck", "$to took $ready ms with it, $cold ms without")
                }
                player(Intent().putExtra("do", "stop"))
                // The song's own last word has to be out before the first round, which is about the look
                // alone. The stand-in for the Home screen hears of songs in the helper's place, so it is said here.
                Thread.sleep(1_500)
                runBlocking { WidgetUpdater.updateAll(ctx, force = false) }
                Thread.sleep(1_500)
                runBlocking { WidgetUpdater.updateAll(ctx, force = false) }
                Thread.sleep(500)
                val random = Random(17)
                var late = 0
                var stale = 0
                val took = ArrayList<Long>()
                val chose = ArrayList<Long>()
                val which = HashMap<String, Int>()
                for (round in 1..rounds) {
                    Host.leave()
                    Log.i("LookCheck", "round $round")
                    val changes = random.nextInt(2, 5)
                    val last = if (round % 2 == 0) "SOLID" else "LIVE_BLUR"
                    for (c in changes downTo 1) {
                        val at = SystemClock.elapsedRealtime()
                        apply(if (c % 2 == 1) last else if (last == "SOLID") "LIVE_BLUR" else "SOLID")
                        chose += SystemClock.elapsedRealtime() - at
                        if (c > 1) Thread.sleep(random.nextLong(20, 400))
                    }
                    // Back to the Home screen, which moves in. WidgetLab says so a little later.
                    // By then all has been sent, as it had on the phone, or some of it still is.
                    Thread.sleep(if (round % 3 == 0) random.nextLong(0, 600) else random.nextLong(1_200, 1_600))
                    // Every fourth time it loses everything, for the one that is sent to be sure.
                    Host.back(none = round % 4 == 0)
                    val since = SystemClock.elapsedRealtime()
                    // Now and then it moves in such a way that it holds updates back.
                    if (round % 3 == 2) Host.moves(random.nextLong(300, 700))
                    Thread.sleep(100)
                    if (!old) call(Bridge.LEFT)
                    val right = if (last == "SOLID") R.layout.widget_root_frosted_plain else R.layout.widget_root_frosted
                    while (SystemClock.elapsedRealtime() - since < 2_400 && hosts.values.any { it.shown != right }) Thread.sleep(10)
                    took += SystemClock.elapsedRealtime() - since
                    Thread.sleep(2_400 - (SystemClock.elapsedRealtime() - since).coerceAtMost(2_400))
                    val behind = designs.filterKeys { sent[it] != right }.values
                    if (behind.isNotEmpty()) late++
                    Thread.sleep(3_400)
                    val wrong = designs.filterKeys { hosts.getValue(it).shown != right }.values
                    if (wrong.isNotEmpty()) stale++
                    (behind.map { "sent $it" } + wrong.map { "shown $it" }).forEach { which.merge(it, 1, Int::plus) }
                }
                say("the helper sent the last look last: wrong in $late of $rounds", late == 0)
                say("no word of a changed list while it was away: ${Host.words.get()}", Host.words.get() == 0)
                say("the Home screen wears the last look: wrong in $stale of $rounds", stale == 0)
                Log.i("LookCheck", "${count.get()} updates sent; $which; all new after ${took.joinToString()} ms; a choice took ${chose.joinToString()} ms")
                // A song that is paused: asked every second, as the live updates do, it stays as it is.
                player(Intent().putExtra("do", "start"))
                Thread.sleep(3_500)
                player(Intent().putExtra("do", "toggle"))
                Thread.sleep(6_000)
                // The song came and went without a word to this page, so it is shown first.
                runBlocking { WidgetUpdater.updateAll(ctx) }
                Thread.sleep(3_000)
                val playing = MusicProvider.playing
                music.set(0)
                repeat(8) {
                    runBlocking { WidgetUpdater.updateAll(ctx, force = false) }
                    Thread.sleep(1_000)
                }
                say("a paused song rests (playing: $playing): sent ${music.get()} times in 8 s", music.get() <= 1 && !playing)
                player(Intent().putExtra("do", "stop"))
            }.onFailure { Log.e("LookCheck", "FAIL", it) }
            WidgetUpdater.pretend = null
            // What went wrong in making one is only kept here.
            val diag = ctx.getSharedPreferences("diag", 0)
            designs.forEach { (id, d) -> diag.getString("error_$id", null)?.let { Log.e("LookCheck", "FAIL $d: ${it.take(700).replace('\n', ' ')}") } }
            designs.keys.forEach { WidgetStore.remove(ctx, it); WidgetUpdater.forget(it) }
            call(Bridge.APPLY, Bundle().apply { for (f in Bridge.CHOICES) putBundle(f, before.getBundle(f)) })
            java.io.StringWriter().also { w -> Diary.print(java.io.PrintWriter(w)) }.toString().lines().take(60).forEach { Log.i("LookCheck", "diary $it") }
            Log.i("LookCheck", "done")
        }
    }

    private fun same(a: Any, b: Any): Boolean {
        if (a is ByteArray && b is ByteArray) return a.contentEquals(b)
        val (x, y) = (a as List<*>) to (b as List<*>)
        return x.size == y.size && x.indices.all { ((x[it] as Pair<*, *>).second as Bitmap).sameAs((y[it] as Pair<*, *>).second as Bitmap) }
    }

    /**
     * One widget on the launcher, and when it takes in what it is sent: `updateAppWidget`,
     * `forceUpdateAppWidget`, `startUpdateAppWidget` and `notifyAnimationEnd` of ColorOS 17's
     * CustomLauncherAppWidgetHostView, as read from it. While something moves the last update is
     * held for a second and a half; all of it goes through the main thread, which has other work too.
     */
    private class Host {
        @Volatile var shown = 0
        private var held: RemoteViews? = null
        private val start = Runnable { held?.let(::force) }

        init { all.add(this) }

        /** What it was sent while the Home screen was off the screen. */
        private var missed: RemoteViews? = null

        /** Word that a list has changed came while it was. */
        private var word = false
        fun told() { synchronized(all) { if (away) { word = true; words.incrementAndGet() } } }

        fun updateAppWidget(v: RemoteViews) { synchronized(all) { if (away) missed = v else main.post { update(v) } } }

        private fun update(v: RemoteViews) {
            if (moving && shown != 0) {
                if (held == null) {
                    main.removeCallbacks(start)
                    main.postDelayed(start, 1_500)
                }
                held = v
                return
            }
            force(v)
        }

        private fun force(v: RemoteViews) {
            main.post {
                // Making the views keeps the thread.
                Thread.sleep(Random.nextLong(4, 25))
                shown = v.layoutId
                held = null
            }
        }

        private fun begins() { main.removeCallbacks(start); main.postDelayed(start, 1_500) }
        private fun ends() { held?.let(::update) }

        companion object {
            private val main = Handler(Looper.getMainLooper())
            private val all = java.util.concurrent.CopyOnWriteArrayList<Host>()
            private var moving = false
            private var away = false
            fun leave() = synchronized(all) { away = true }
            val words = AtomicInteger()
            /** It draws what it missed up to the first widget with word of a changed list, and the rest never. [none]: nothing at all. */
            fun back(none: Boolean) = synchronized(all) {
                away = false
                if (!none) all.takeWhile { !it.word }.forEach { h -> h.missed?.let { main.post { h.update(it) } } }
                all.forEach { it.missed = null; it.word = false }
            }
            fun moves(ms: Long) {
                main.post { moving = true; all.forEach { it.begins() } }
                main.postDelayed({ moving = false; all.forEach { it.ends() } }, ms)
            }
        }
    }
}
