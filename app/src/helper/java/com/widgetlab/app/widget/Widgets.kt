package com.widgetlab.app.widget

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.os.Bundle
import android.util.SizeF
import android.util.TypedValue
import android.view.ViewGroup
import android.view.View
import android.widget.RemoteViews
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.heytap.quicksearchbox.ui.appwidgets.DesktopSearchWidgetProvider
import com.widgetlab.app.R
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.WidgetLook
import com.widgetlab.app.engine.data.BoardJson
import com.widgetlab.app.engine.data.DataRegistry
import com.widgetlab.app.engine.data.MusicProvider
import com.widgetlab.app.engine.data.TogglesData
import com.widgetlab.app.engine.data.TogglesProvider
import com.widgetlab.app.engine.model.DesignJson
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.model.SizeClass
import com.widgetlab.app.engine.model.SizedLayout
import com.widgetlab.app.engine.model.WidgetDesign
import com.widgetlab.app.engine.model.paintsOwnTile
import com.widgetlab.app.engine.model.showsLiveData
import com.widgetlab.app.engine.render.BoardPainter
import com.widgetlab.app.engine.render.LAUNCHER_BLUR_CORNER_DP
import com.widgetlab.app.engine.render.ToggleLayout
import com.widgetlab.app.engine.render.WallpaperAccent
import com.widgetlab.app.engine.render.WidgetRenderer
import com.widgetlab.app.engine.render.systemCornerRadiusDp
import com.widgetlab.app.engine.store.DesignRepository
import com.widgetlab.app.engine.store.WidgetStore
import com.widgetlab.app.engine.tr
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The home screen widget. Everything it shows is one bitmap drawn by [WidgetRenderer],
 * so any design is possible. Tapping it refreshes the data.
 * The only widget type is [DesktopSearchWidgetProvider] (see there for why).
 */
open class EngineWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        LiveUpdateService.start(context, redraw = false)
        runAsync { WidgetUpdater.update(context, ids) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        runAsync { WidgetUpdater.update(context, intArrayOf(id)) }
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        ids.forEach {
            WidgetStore.remove(context, it)
            WidgetUpdater.forget(it)
        }
    }

    override fun onEnabled(context: Context) {
        UpdateWorker.schedule(context)
        LiveUpdateService.start(context)
    }

    override fun onDisabled(context: Context) {
        if (WidgetUpdater.ids(context).isEmpty()) {
            UpdateWorker.cancel(context)
            LiveUpdateService.stop(context)
        }
    }

    private fun runAsync(block: suspend () -> Unit) {
        val pending = goAsync()
        scope.launch {
            try { block() } finally { pending.finish() }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}

object WidgetUpdater {
    private fun provider(ctx: Context) = ComponentName(ctx, DesktopSearchWidgetProvider::class.java)

    fun ids(ctx: Context): IntArray = pretend?.ids ?: AppWidgetManager.getInstance(ctx).getAppWidgetIds(provider(ctx))

    /** Set by a debug check alone: a Home screen with the widgets [ids], which is handed what they are sent. */
    internal class Pretend(val ids: IntArray, val send: (Int, RemoteViews) -> Unit)
    @Volatile internal var pretend: Pretend? = null

    private var fastKey: String? = null
    private var fastDesigns = emptySet<String>()
    private var musicPlaced = false

    /**
     * Whether anything on the home screen shows a figure that moves by the second: the CPU, the
     * network, or a song while it plays. Decided by encoding the designs in use and looking for their keys, so a design of
     * your own that shows the CPU counts too. The answer is cached against the designs in use,
     * because this is asked on every tick and encoding is not free.
     */
    fun wantsFastUpdates(ctx: Context): Boolean {
        val placed = ids(ctx)
        if (placed.isEmpty()) return false
        val designIds = placed.map { WidgetStore.resolve(ctx, it).designId }.distinct().sorted()
        val key = designIds.joinToString(",")
        synchronized(this) {
            if (key != fastKey) {
                // Paused, the Music widget stands still; its player says when that changes.
                musicPlaced = Presets.MUSIC_ID in designIds
                fastDesigns = designIds.filter { it != Presets.MUSIC_ID && showsLiveData(DesignRepository.find(ctx, it)) }.toSet()
                fastKey = key
            }
            return fastDesigns.isNotEmpty() || (musicPlaced && MusicProvider.playing)
        }
    }

    /**
     * The beat of a second, for what moves by it and nothing else: every other widget is told when
     * what it shows changes. Reading everything for all of them took a fifth of a core, all day.
     */
    suspend fun tick(ctx: Context) {
        if (!wantsFastUpdates(ctx)) return
        val fast = synchronized(this) { fastDesigns }
        val mine = ids(ctx).filter { id -> WidgetStore.resolve(ctx, id).designId.let { it in fast || it == Presets.MUSIC_ID && MusicProvider.playing } }
        update(ctx, mine.toIntArray(), force = false)
    }

    suspend fun updateAll(ctx: Context, force: Boolean = true, haste: Boolean = false) = update(ctx, ids(ctx), force, haste)

    /**
     * One redraw at a time, or an older one could be sent after a newer one. Whoever comes while
     * another is at it leaves word and waits; the next in line draws for all of them, once, from
     * what is so by then.
     */
    private class Turns {
        private val turn = Mutex()
        private val asked = LinkedHashMap<Int, Boolean>()

        /** [draw] gets the widgets to see to, and whether each is to be sent whatever it shows. Not called when that was just done. */
        suspend fun take(ids: List<Int>, force: Boolean, draw: suspend (Map<Int, Boolean>) -> Unit) {
            synchronized(asked) { for (id in ids) asked[id] = force || asked[id] == true }
            turn.withLock {
                val now = synchronized(asked) { LinkedHashMap(asked).also { asked.clear() } }
                if (now.isNotEmpty()) draw(now)
            }
        }
    }
    private val musicTurns = Turns()
    private val turns = Turns()
    /** Toggles on its own: another widget is drawn a tenth of a second before it is its turn. */
    private val switchTurns = Turns()
    /** What is sent, and what it was made from, as one: two may be at it. */
    private val sending = Any()

    private val later = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var again: Job? = null
    /** What was last read of everything the widgets show, and when. */
    @Volatile private var lastRead: Pair<Long, Map<String, String>>? = null

    /** Reads everything, and keeps it for the next look. */
    fun readAll(ctx: Context): Map<String, String> {
        val at = SystemClock.elapsedRealtime()
        val all = DataRegistry.collect(ctx)
        synchronized(this) { if (lastRead.let { it == null || it.first < at }) lastRead = at to all }
        return all
    }

    /**
     * Everything as it was last read, which will do for another look: that is all that changes, and
     * reading takes ten times as long as drawing. How the switches stand is read all the same, for
     * they are told nothing they show already. Null if it was too long ago.
     */
    private fun readBefore(ctx: Context): Map<String, String>? =
        lastRead?.takeIf { SystemClock.elapsedRealtime() - it.first < 600_000L }?.let { (_, all) -> HashMap(all).also { TogglesProvider.collect(ctx, it) } }

    /**
     * Sends every widget once more after each of [ms]. ColorOS's launcher takes nothing in while it
     * is off the screen; Android hands it what it missed when it is back. It goes through that on
     * another thread than the one views belong to, and gives up without a word at the first thing
     * that minds: word that a list has changed, see [MusicFeed.can]. The widgets after it stay as
     * they were, for good. So a look chosen in WidgetLab came to some widgets and not to others.
     */
    @Synchronized
    fun sendAgain(ctx: Context, vararg ms: Long) {
        val app = ctx.applicationContext
        again?.cancel()
        again = later.launch {
            for (wait in ms) {
                delay(wait)
                // Those the launcher fetched the pictures for are up already.
                update(app, ids(app).filterNot { MusicFeed.up(it) || ToggleViews.up(it) }.toIntArray(), force = true)
            }
        }
    }

    /**
     * Redraws the Music widgets alone, from the player alone. Reading everything the other
     * widgets show and going through them first made this widget wait a third of a second.
     */
    suspend fun updateMusic(ctx: Context, ids: IntArray = ids(ctx), force: Boolean = false, haste: Boolean = false): Unit = withContext(Dispatchers.Default) {
        val app = ctx.applicationContext
        val mine = ids.filter { WidgetStore.resolve(app, it).designId == Presets.MUSIC_ID }
        if (mine.isEmpty()) return@withContext
        var drawn = emptySet<Int>()
        musicTurns.take(mine, force) { now ->
            // The player says when anything changes, so what it said last is so.
            val values = lastMusic?.takeIf { haste && SystemClock.elapsedRealtime() - it.first < 600_000L }?.second ?: readMusic(app)
            val manager = AppWidgetManager.getInstance(app)
            for ((id, whole) in now) draw(app, manager, id, values, whole)
            drawn = now.keys
        }
        // Another one did it, and sees to the rest.
        if (drawn.isEmpty()) return@withContext
        settling?.cancel()
        drawn.mapNotNull(MusicViews::due).minOrNull()?.let { ms ->
            settling = musicScope.launch {
                delay(ms)
                updateMusic(app, force = !drawn.map(MusicViews::look).any { it })
            }
        }
    }

    @Volatile private var lastMusic: Pair<Long, Map<String, String>>? = null
    private fun readMusic(app: Context): Map<String, String> {
        val at = SystemClock.elapsedRealtime()
        return HashMap<String, String>().also { MusicProvider.collect(app, it) }.also { all -> synchronized(this) { if (lastMusic.let { it == null || it.first < at }) lastMusic = at to all } }
    }

    private val musicScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var settling: Job? = null

    /** What each widget was last drawn from, so unchanged widgets aren't redrawn. */
    private val drawn = ConcurrentHashMap<Int, String>()

    /**
     * Redraws [ids]. With [force] off, a widget whose data, size and look haven't changed since
     * it was last drawn is left alone (the live updates ask every minute).
     */
    suspend fun update(ctx: Context, ids: IntArray, force: Boolean = true, /** Only the look is new, see [readBefore]. */ haste: Boolean = false) = withContext(Dispatchers.Default) {
        val app = ctx.applicationContext
        // Android goes on naming widgets that were taken off long ago, and each was drawn for nobody.
        val there = ids(app).toSet()
        val placed = ids.filter { it in there }
        if (placed.isEmpty()) return@withContext
        val designs = placed.associateWith { WidgetStore.resolve(app, it).designId }
        val music = placed.filter { designs[it] == Presets.MUSIC_ID }
        val switches = if (haste) placed.filter { designs[it] == Presets.TOGGLES_ID } else emptyList()
        val rest = placed - music.toSet() - switches.toSet()
        coroutineScope {
            if (music.isNotEmpty()) launch { updateMusic(app, music.toIntArray(), force, haste) }
            if (switches.isNotEmpty()) launch {
                turnSwitches(app, switches, force) { HashMap<String, String>().also { TogglesProvider.collect(app, it) } }
            }
            if (rest.isNotEmpty()) launch {
                // Read before it is this one's turn: whoever has only another look to draw need not wait for it.
                val quick = if (haste) readBefore(app) else null
                val read = if (quick == null && onlyFor(app, rest.toSet(), look = false) == null) readAll(app) else null
                turns.take(rest, force) { now ->
                    // Others may have asked in the meantime, and read later than this.
                    val values = quick ?: onlyFor(app, now.keys) ?: lastRead?.second ?: read ?: readAll(app)
                    val manager = AppWidgetManager.getInstance(app)
                    val (mine, others) = now.entries.partition { WidgetStore.resolve(app, it.key).designId != Presets.TOGGLES_ID }
                    for ((id, whole) in mine) draw(app, manager, id, values, whole)
                    for ((id, whole) in others) turnSwitches(app, listOf(id), whole) { values }
                }
            }
        }
    }

    private suspend fun turnSwitches(app: Context, ids: List<Int>, force: Boolean, read: () -> Map<String, String>) = switchTurns.take(ids, force) { now ->
        val manager = AppWidgetManager.getInstance(app)
        val values = read()
        for ((id, whole) in now) draw(app, manager, id, values, whole)
        ToggleViews.sync(app)
    }

    /** What the widgets that are ready have to agree on, but for what they show. */
    private fun wears(ctx: Context) = AppSettings.wears(ctx)

    /**
     * Another look was chosen. The widgets that were made in it are sent as they are, and only the
     * others drawn. What has changed since they were made is for the next [update] to see.
     */
    suspend fun choose(ctx: Context): Unit = withContext(Dispatchers.Default) {
        val app = ctx.applicationContext
        // Everything is sent now, so what was still to be sent again need not be.
        synchronized(this@WidgetUpdater) { again?.cancel() }
        val there = ids(app)
        val made = Ahead.ready(wears(app)).filter { it.id in there && WidgetStore.resolve(app, it.id).designId == it.design }
        Diary.note("chosen ${wears(app)}: ${made.size} of ${there.size} ready")
        coroutineScope {
            val others = there.filter { id -> made.none { it.id == id } }
            if (others.isNotEmpty()) launch { update(app, others.toIntArray(), haste = true) }
            val manager = AppWidgetManager.getInstance(app)
            for (r in made) launch { runCatching { send(app, manager, r.id, Built(r.views, tick = false, news = true), r.sig) } }
        }
    }

    private fun send(app: Context, manager: AppWidgetManager, id: Int, built: Built, sig: String) = synchronized(sending) {
        sent(id, built)
        // Only what moved: the launcher leaves the rest alone, a switch it has just turned too.
        val to = pretend
        if (to != null) to.send(id, built.views)
        else if (built.tick) manager.partiallyUpdateAppWidget(id, built.views) else manager.updateAppWidget(id, built.views)
        drawn[id] = sig
        Diary.note("sent $id")
    }

    private fun fast(design: String) = synchronized(this) { design in fastDesigns }

    /**
     * While WidgetLab is open: makes every widget in every look, so that the tap that chooses one
     * only has to send it. The look that is chosen comes last, for one that is changed back at once.
     * What was drawn before is not drawn again.
     */
    fun prepare(ctx: Context) {
        val app = ctx.applicationContext
        synchronized(this) {
            // Left again before it came to this.
            if (!inside) return
            Ahead.begin()
            val before = preparing
            preparing = later.launch(all) {
                before?.join()
                Diary.timed("prepared") {
                    val values = HashMap(lastRead?.second ?: readAll(app))
                    TogglesProvider.collect(app, values)
                    values += lastMusic?.second ?: readMusic(app)
                    val now = AppSettings.look(app)
                    coroutineScope { for (look in WidgetLook.entries) if (look != now) launch { make(app, look, values) } }
                    make(app, now, values)
                }
            }
            ending?.cancel()
            // Should nobody say that WidgetLab was left.
            ending = later.launch {
                delay(180_000)
                Ahead.end()
            }
        }
    }

    private suspend fun make(app: Context, look: WidgetLook, values: Map<String, String>) {
        // Those that take the longest first.
        for (id in ids(app).sortedByDescending { WidgetStore.resolve(app, it).designId.let { d -> d == Presets.TOGGLES_ID || d == Presets.MUSIC_ID } }) {
            currentCoroutineContext().ensureActive()
            runCatching {
                Ahead.wearing(look) {
                    val design = DesignRepository.find(app, WidgetStore.resolve(app, id).designId)
                    val sig = signature(app, id, design, values)
                    val built = build(app, id, design, values, sig = sig, ahead = true)
                    if (!built.nothing) Ahead.ready(wears(app), Ahead.Ready(id, design.id, sig, built.views))
                }
            }.onFailure { Diary.note("could not make $id: $it") }
        }
    }

    /** WidgetLab is open. If it has something to be drawn [now], making others waits for that. */
    fun opened(now: Boolean) = synchronized(this) {
        inside = true
        if (now) {
            all.cancelChildren()
            preparing = null
        }
    }

    /** WidgetLab was left. It is often opened again at once, so what was made is kept for a while. */
    fun closed() = synchronized(this) {
        inside = false
        ending?.cancel()
        ending = later.launch {
            delay(30_000)
            synchronized(this@WidgetUpdater) { all.cancelChildren() }
            Ahead.end()
        }
    }
    private val all = SupervisorJob()
    private var preparing: Job? = null
    private var ending: Job? = null
    private var inside = false

    /** What the widgets [ids] show, if all of them move by the second: then it is read that often, and the rest is left alone. */
    private fun onlyFor(app: Context, ids: Set<Int>, /** Or only whether they do. */ look: Boolean = true): Map<String, String>? {
        val designs = ids.map { WidgetStore.resolve(app, it).designId }.toSet()
        if (synchronized(this) { !fastDesigns.containsAll(designs) }) return null
        if (!look) return emptyMap()
        return DataRegistry.collect(app, designs.flatMapTo(HashSet()) { d -> allKeysOf(DesignRepository.find(app, d)) })
    }

    /** Every key [design] shows at any size. */
    internal fun allKeysOf(design: WidgetDesign): List<String> = keysCache.getOrPut(design.id) {
        KEY.findAll(DesignJson.encodeToString(WidgetDesign.serializer(), design)).map { it.groupValues[1] }.distinct().toList()
    }
    private val KEY = Regex("""\{([A-Za-z0-9_.]+)\}""")

    private fun draw(app: Context, manager: AppWidgetManager, id: Int, values: Map<String, String>, force: Boolean) {
        runCatching {
            val design = DesignRepository.find(app, WidgetStore.resolve(app, id).designId)
            val began = SystemClock.elapsedRealtime()
            val sig = signature(app, id, design, values)
            if (!force && drawn[id] == sig) return
            val built = build(app, id, design, values, mayTick = mayTick(id), mayRest = !force, sig = sig)
            if (built.nothing) {
                drawn[id] = sig
                return
            }
            Diary.note("built $id ${design.id} in ${SystemClock.elapsedRealtime() - began} ms, tick ${built.tick}")
            send(app, manager, id, built, sig)
            if (pretend == null && app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) app.getSharedPreferences("diag", Context.MODE_PRIVATE).edit()
                .putLong("redraws_$id", app.getSharedPreferences("diag", Context.MODE_PRIVATE).getLong("redraws_$id", 0) + 1)
                .putString("options_$id", manager.getAppWidgetOptions(id).let { o ->
                    // A debug-only dump of whatever the launcher put in, of any type, so the untyped get.
                    @Suppress("DEPRECATION")
                    o.keySet().sorted().joinToString("; ") { k -> "$k=${o.get(k)}" }
                }).apply()
        }.onFailure {
            // ColorOS drops app log lines; keep the last error where adb can read it (run-as).
            app.getSharedPreferences("diag", Context.MODE_PRIVATE).edit()
                .putString("error_$id", it.stackTraceToString().take(1500)).apply()
        }
    }

    /** When each widget was last sent whole for a reason: something new, or that it was time to. */
    private val whole = ConcurrentHashMap<Int, Long>()
    internal fun sent(id: Int, built: Built) {
        if (built.tick) return
        val now = SystemClock.elapsedRealtime()
        // Not for one sent whole only because the last was: that would go on for ever.
        if (built.news || whole[id].let { it == null || now - it > 20_000L }) whole[id] = now
    }

    /**
     * Whether widget [id] can do with only what changed. ColorOS's launcher holds updates back for
     * up to a second and a half while something moves on the Home screen, and keeps the last alone:
     * a second of the song would take the place of the word that it was stopped. So for that long
     * everything is sent whole, and now and then after it. Not while a finger is on the bar, whose
     * rows are better left alone.
     */
    internal fun mayTick(id: Int) = MusicDrag.active(id) || whole[id]?.let { SystemClock.elapsedRealtime() - it in 2_000L..20_000L } == true

    fun forget(id: Int) {
        whole.remove(id)
        drawn.remove(id)
        stillPictures.remove(id)
        MusicViews.forget(id)
        ToggleViews.forget(id)
    }

    private val keysCache = ConcurrentHashMap<String, List<String>>()

    /**
     * The data keys ({battery.level}, ...) the widget actually shows: those of the layout used
     * at its size. Values only other sizes show (a 4x4's voltage, say) don't cause a redraw.
     */
    private fun keysOf(design: WidgetDesign, size: SizeClass): List<String> = keysCache.getOrPut("${design.id}/$size") {
        val json = DesignJson.encodeToString(SizedLayout.serializer(), design.layoutFor(size))
        Regex("""\{([A-Za-z0-9_.]+)\}""").findAll(json).map { it.groupValues[1] }.distinct().sorted().toList()
    }

    private fun signature(ctx: Context, id: Int, design: WidgetDesign, values: Map<String, String>): String {
        val (w, h) = WidgetSizes.sizeDp(ctx, id)
        val toggles = if (design.id == Presets.TOGGLES_ID) ToggleViews.data(values) else null
        val data = when {
            // By the size it is drawn at, which picks the layout.
            toggles == null -> keysOf(design, WidgetSizes.box(ctx, w, h).render.let { (bw, bh) -> SizeClass.of(bw, bh) }).joinToString("|") { values[it].orEmpty() }
            // What it shows it is told as it changes, see [ToggleViews].
            ToggleViews.own -> "${ToggleViews.fixed(ctx, toggles)} ${ToggleViews.stamp(id)}"
            // How loud things are shows on the 4x2 alone.
            else -> toggles.copy(media = 0f, ring = 0f).toString()
        }
        val look = AppSettings.look(ctx)
        val looks = if (look == WidgetLook.LIVE_BLUR) {
            "${AppSettings.wears(ctx)} ${WallpaperAccent.blur(ctx)}"
        } else {
            "${AppSettings.wears(ctx)} ${WallpaperAccent.accent(ctx, true)} ${WallpaperAccent.accent(ctx, false)}"
        }
        return "${design.id} $w $h $looks $data" + if (design.id == Presets.MUSIC_ID) " ${MusicViews.stamp}" else ""
    }

    /**
     * `widget_box` holds the tile (or live blur) and the content. It fills the width the launcher
     * leaves the widget, which reaches from the first app icon to the last on every phone, and is
     * as tall and as far down as a folder of that span (see [WidgetSizes.box]).
     *
     * Glass: the box holds the view the launcher blurs; the content's colours follow the
     * wallpaper (dark or white text, whichever reads on it). Tile and Pure: the box's background
     * is the solid tile, with two content bitmaps, light and dark; the layout (layout/ or
     * layout-night/) shows the ones matching the phone's mode.
     *
     * A moon design's main moon is left out of the bitmaps: the launcher draws it, as a surface
     * that turns into place each time the widget comes into view (widget_moon_spin) under the
     * phase shadow sweeping in from full moon (widget_moon_shade), both placed over the moon's spot.
     */
    internal fun buildViews(
        ctx: Context,
        id: Int,
        design: WidgetDesign,
        values: Map<String, String>,
        /** The size the launcher reported. Named only by the debug stand-in for a Home screen. */
        reported: Pair<Float, Float> = WidgetSizes.sizeDp(ctx, id),
    ): RemoteViews = build(ctx, id, design, values, reported).views

    /** What to send: all of a widget, or with [tick] only what changed on one that is up already, which can be nothing. */
    internal class Built(private val made: RemoteViews?, val tick: Boolean, /** Something else than the second is new. */ val news: Boolean = false) {
        val nothing get() = made == null
        val views get() = made!!
    }

    internal fun build(
        ctx: Context,
        id: Int,
        design: WidgetDesign,
        values: Map<String, String>,
        reported: Pair<Float, Float> = WidgetSizes.sizeDp(ctx, id),
        /** Whether the widget is up as it was last built. */
        mayTick: Boolean = false,
        /** Whether it need not be sent at all when all it shows is up. */
        mayRest: Boolean = false,
        /** Its [signature], where what is drawn may be kept by it. */
        sig: String? = null,
        /** Only draws what it takes, to have it ready: see [Ahead]. */
        ahead: Boolean = false,
    ): Built {
        val (reportedW, reportedH) = reported
        val box = WidgetSizes.box(ctx, reportedW, reportedH)
        // Content is drawn at the size it will be shown at (the predicted box).
        val (w, h) = box.render
        val d = ctx.resources.displayMetrics.density
        val look = AppSettings.look(ctx)
        val wears = AppSettings.wears(ctx)
        // Live Blur alone shows the wallpaper: it takes the chosen glass material and colours
        // its content from what the blur will look like.
        val liveBlur = look == WidgetLook.LIVE_BLUR
        val ownTile = paintsOwnTile(design)
        val glass = AppSettings.glassSpec(ctx, look)
        // It grows with the icons, as everything of the launcher's does.
        val blurCorner = LAUNCHER_BLUR_CORNER_DP * box.corner
        // Most widgets are for reading; a few open the app that what they show belongs to.
        val tapped = OpenTaps.whole(ctx, design) ?: inertIntent(ctx, id)
        // Placing views needs Android 12; before that the moon stays in the bitmap, still.
        val spot = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) WidgetRenderer.mainMoon(ctx, design, w, h, values) else null
        // The Music widget's picture holds what stands still; the rest goes over it as views that
        // the phone moves (see MusicViews).
        val oneRow = SizeClass.of(w, h).let { it == SizeClass.MINI || it == SizeClass.STRIP }
        val song = if (design.id == Presets.MUSIC_ID) MusicViews.data(values) else null
        val live = song?.let {
            val corner = if (liveBlur) blurCorner else design.cornerRadius ?: systemCornerRadiusDp(ctx)
            val of = "$wears $glass ${WallpaperAccent.blur(ctx)} $box"
            if (ahead) return@let null.also { _ -> MusicViews.ahead(ctx, id, it, w, h, oneRow, liveBlur, corner, of) }
            MusicViews.of(ctx, id, it, w, h, oneRow, liveBlur, corner, of)
        }
        val layout = if (liveBlur) R.layout.widget_root_frosted else R.layout.widget_root_frosted_plain
        if (mayRest && live?.still == true) return Built(null, tick = true)
        if (mayTick) live?.tick?.let { return Built(RemoteViews(ctx.packageName, layout).apply(it), tick = true) }
        val toggles = if (design.id == Presets.TOGGLES_ID && ToggleViews.own) ToggleViews.data(values) else null
        if (toggles == null) ToggleViews.forget(id)
        val slides: (RemoteViews.() -> Unit)? = toggles?.let {
            fun palette(dark: Boolean) = WidgetRenderer.palette(ctx, design, dark, liveBlur, glass)
            val key = "$w $h $wears ${WallpaperAccent.blur(ctx).run { "$accent $backdrop" }} ${WallpaperAccent.accent(ctx, true)} ${WallpaperAccent.accent(ctx, false)} $box"
            val palettes = if (liveBlur) palette(true) to null else palette(false) to palette(true)
            if (ahead) {
                ToggleViews.ahead(ctx, id, it, w, h, oneRow, key, liveBlur, palettes)
                return@let { }
            }
            ToggleViews.of(ctx, id, it, w, h, oneRow, key, mayRest, liveBlur, palettes)
                ?: return Built(null, tick = true)
        }
        // The clocks' hands, which Android turns by itself (see ClockViews).
        val clock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ClockViews.kind(design) else null
        val hands = clock?.let { kind ->
            fun palette(dark: Boolean) = WidgetRenderer.palette(ctx, design, dark, liveBlur, glass)
            ClockViews.data(values)?.let { ClockViews.of(ctx, kind, it, w, h, oneRow, liveBlur, palette(liveBlur), palette(true)) }
        }
        val pass = if (spot != null || live != null || song != null || slides != null || hands != null) WidgetRenderer.Pass.BASE else WidgetRenderer.Pass.ALL
        fun pictures(): List<Pair<Int, android.graphics.Bitmap>> = if (liveBlur) {
            listOf(R.id.widget_image to WidgetRenderer.render(ctx, design, w, h, d, values, tile = false, blur = true, pass = pass, glass = glass, blurCorner = blurCorner))
        } else {
            listOf(
                R.id.widget_image to WidgetRenderer.render(ctx, design, w, h, d, values, tile = false, dark = false, pass = pass, tones = AppSettings.tones(ctx, look, false)),
                R.id.widget_image_dark to WidgetRenderer.render(ctx, design, w, h, d, values, tile = false, dark = true, pass = pass, tones = AppSettings.tones(ctx, look, true)),
            )
        }
        // One that moves by the second is another each time, and not worth keeping.
        val images = if (song == null) sig?.takeIf { !fast(design.id) }?.let { Ahead.pictures("pictures $id $it", ::pictures) } ?: pictures() else {
            // The same picture second after second: kept, and shared rather than copied each time.
            // The cover is in it on the 2x1 alone, where it is the button.
            val key = "$w $h $wears $glass ${song.player.hashCode()} ${if (oneRow) song.cover.hashCode() else 0} ${WallpaperAccent.blur(ctx)}"
            stillPictures[id]?.takeIf { it.first == key }?.second
                ?: Ahead.pictures("still $id $key") { pictures().map { (v, b) -> v to b.asShared() } }.also { if (!ahead) stillPictures[id] = key to it }
        }
        // These two are told what their views know, so they are only made when they are sent.
        if (ahead && (song != null || toggles != null)) return Built(null, tick = true)
        // Today's shadow animation (one per 1/120 of the cycle, see tools/gen_moon_shades.py).
        val shade = spot?.let { moonShadeLayout(ctx, it.phase) }
        val tiles = if (liveBlur) null else AppSettings.tileColor(ctx, look, false)!! to AppSettings.tileColor(ctx, look, true)!!

        val buttons = buttons(ctx, id, design, values, w, h, oneRow).ifEmpty {
            val at = OpenTaps.skies(design, values, w, h, oneRow, WidgetRenderer.palette(ctx, design, true, liveBlur, glass), liveBlur)
            if (at.isEmpty()) emptyList() else OpenTaps.weather(ctx)?.let { open -> at.map { Button(it, tr("Weather"), open) } }.orEmpty()
        }

        val debug = ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        fun views(boxW: Float?, boxH: Float?) = RemoteViews(ctx.packageName, layout).apply {
            if (boxW != null && boxH != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // As wide as the launcher leaves it, never a width of our own: see [WidgetSizes].
                setViewLayoutWidth(R.id.widget_box, ViewGroup.LayoutParams.MATCH_PARENT.toFloat(), TypedValue.COMPLEX_UNIT_PX)
                setViewLayoutHeight(R.id.widget_box, boxH, TypedValue.COMPLEX_UNIT_DIP)
                // Not centred in the cell: a folder sits this far below its top, and the rest of
                // the cut stays under it. widget_box's gravity is top|center_horizontal.
                setViewLayoutMargin(R.id.widget_box, RemoteViews.MARGIN_TOP, box.topPx, TypedValue.COMPLEX_UNIT_PX)
            }
            for ((view, bitmap) in images) {
                setImageViewBitmap(view, bitmap)
                // Debug builds name the size the launcher picked, for measuring (uiautomator).
                setContentDescription(view, if (debug && boxW != null) "${design.title} @${boxW}x$boxH" else design.title)
                setOnClickPendingIntent(view, tapped)
            }
            for ((i, view) in TAP_VIEWS.withIndex()) {
                val b = buttons.getOrNull(i)
                if (b == null || boxW == null) {
                    setViewVisibility(view, View.GONE)
                    continue
                }
                setViewVisibility(view, View.VISIBLE)
                setViewLayoutWidth(view, b.rect.width(), TypedValue.COMPLEX_UNIT_DIP)
                setViewLayoutHeight(view, b.rect.height(), TypedValue.COMPLEX_UNIT_DIP)
                setViewLayoutMargin(view, RemoteViews.MARGIN_LEFT, b.rect.left, TypedValue.COMPLEX_UNIT_DIP)
                setViewLayoutMargin(view, RemoteViews.MARGIN_TOP, b.rect.top, TypedValue.COMPLEX_UNIT_DIP)
                setContentDescription(view, b.label)
                setOnClickPendingIntent(view, b.tap)
            }
            if (live != null) {
                setViewVisibility(R.id.widget_music, View.VISIBLE)
                setViewLayoutWidth(R.id.widget_music, w, TypedValue.COMPLEX_UNIT_DIP)
                setViewLayoutHeight(R.id.widget_music, h, TypedValue.COMPLEX_UNIT_DIP)
                removeAllViews(R.id.widget_music)
                addStableView(R.id.widget_music, live.full(), 1)
                live.rows(this)
            } else if (slides != null) {
                setViewVisibility(R.id.widget_music, View.VISIBLE)
                setViewLayoutWidth(R.id.widget_music, w, TypedValue.COMPLEX_UNIT_DIP)
                setViewLayoutHeight(R.id.widget_music, h, TypedValue.COMPLEX_UNIT_DIP)
                slides()
            } else if (hands != null) {
                setViewVisibility(R.id.widget_music, View.VISIBLE)
                setViewLayoutWidth(R.id.widget_music, w, TypedValue.COMPLEX_UNIT_DIP)
                setViewLayoutHeight(R.id.widget_music, h, TypedValue.COMPLEX_UNIT_DIP)
                removeAllViews(R.id.widget_music)
                hands()
            } else {
                setViewVisibility(R.id.widget_music, View.GONE)
                removeAllViews(R.id.widget_music)
            }
            if (spot != null && shade != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // The bitmap is fitted (centred) into the box; the moon goes where it lands.
                val bw = boxW ?: w
                val bh = boxH ?: h
                val k = min(bw / w, bh / h)
                val left = (bw - w * k) / 2f + spot.rect.left * k
                val top = (bh - h * k) / 2f + spot.rect.top * k
                val size = spot.rect.width() * k
                for (v in intArrayOf(R.id.widget_moon_spin, R.id.widget_moon_shade)) {
                    setViewVisibility(v, View.VISIBLE)
                    setViewLayoutWidth(v, size, TypedValue.COMPLEX_UNIT_DIP)
                    setViewLayoutHeight(v, size, TypedValue.COMPLEX_UNIT_DIP)
                    setViewLayoutMargin(v, RemoteViews.MARGIN_LEFT, left, TypedValue.COMPLEX_UNIT_DIP)
                    setViewLayoutMargin(v, RemoteViews.MARGIN_TOP, top, TypedValue.COMPLEX_UNIT_DIP)
                }
                // A stable id: later updates with the same phase reuse the view, so the sweep
                // plays when the widget comes into view, not on every redraw. The launcher only
                // reuses it after removeAllViews; without that each redraw (every minute, for
                // the clock) stacked another shadow on top until the moon was all black.
                removeAllViews(R.id.widget_moon_shade)
                addStableView(R.id.widget_moon_shade, RemoteViews(ctx.packageName, shade), 1)
                // The palette's colour over both, as the still moons have it (see drawMoon).
                AppSettings.tones(ctx, look, false)?.let { day ->
                    val night = AppSettings.tones(ctx, look, true)!!
                    addStableView(R.id.widget_moon_shade, RemoteViews(ctx.packageName, R.layout.moon_veil).apply {
                        setColorStateList(R.id.moon_veil, "setImageTintList", ColorStateList.valueOf(day.veil), ColorStateList.valueOf(night.veil))
                    }, 2)
                }
                setOnClickPendingIntent(R.id.widget_moon_shade, tapped)
            } else {
                setViewVisibility(R.id.widget_moon_spin, View.GONE)
                setViewVisibility(R.id.widget_moon_shade, View.GONE)
                removeAllViews(R.id.widget_moon_shade)
            }
            // The tile colours, light and dark. A design that paints its own sky goes on no
            // tile at all, so its own anti-aliased corner is the only edge there is.
            if (!liveBlur && ownTile && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setColorStateList(
                    R.id.widget_box, "setBackgroundTintList",
                    ColorStateList.valueOf(android.graphics.Color.TRANSPARENT),
                    ColorStateList.valueOf(android.graphics.Color.TRANSPARENT),
                )
            } else if (tiles != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setColorStateList(
                    R.id.widget_box, "setBackgroundTintList",
                    ColorStateList.valueOf(tiles.first),
                    ColorStateList.valueOf(tiles.second),
                )
            }
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return Built(views(null, null), tick = false)
        // Debug measuring mode (see debug/CalibrateReceiver): the tile fills the whole layout.
        if (debug && ctx.getSharedPreferences("diag", Context.MODE_PRIVATE).getBoolean("calibrate", false)) {
            return Built(views(null, null), tick = false)
        }
        return Built(views(box.size.first, box.size.second), tick = false, news = live != null && live.tick == null && !live.still)
    }

    /** The Music widgets' still pictures, with what each was drawn from. */
    private val stillPictures = ConcurrentHashMap<Int, Pair<String, List<Pair<Int, android.graphics.Bitmap>>>>()

    private val TAP_VIEWS = intArrayOf(R.id.widget_tap_0, R.id.widget_tap_1, R.id.widget_tap_2, R.id.widget_tap_3)

    /** A button on the widget: where it is in the box, in dp, and what a tap on it does. */
    private class Button(val rect: android.graphics.RectF, val label: String, val tap: PendingIntent)

    /** The buttons of Toggles, in the same places the drawing puts them. */
    private fun buttons(
        ctx: Context, id: Int, design: WidgetDesign, values: Map<String, String>, w: Float, h: Float, oneRow: Boolean,
    ): List<Button> {
        if (design.id != Presets.TOGGLES_ID) return emptyList()
        val data = values["toggles.data"]?.let {
            runCatching { BoardJson.decodeFromString(TogglesData.serializer(), it) }.getOrNull()
        } ?: return emptyList()
        val bh = if (oneRow) BoardPainter.ONE else BoardPainter.TWO
        val k = h / bh
        return ToggleLayout.spots(data, w / k, bh).mapNotNull { s ->
            val item = data.items.firstOrNull { it.key == s.key } ?: return@mapNotNull null
            Button(
                android.graphics.RectF(s.x * k, s.y * k, (s.x + s.w) * k, (s.y + s.h) * k),
                // What it is by now isn't known to the views, where the launcher draws it.
                if (ToggleViews.own) item.label else "${item.label}, ${item.state}", ToggleTaps.intent(ctx, id, s.key, data.canSilence),
            )
        }
    }

    /** layout/moon_shade_NNN for [phase] (0 new, 0.5 full). */
    @SuppressLint("DiscouragedApi")
    private fun moonShadeLayout(ctx: Context, phase: Float): Int {
        val n = ((((phase % 1f) + 1f) % 1f) * MOON_SHADES).roundToInt() % MOON_SHADES
        return ctx.resources.getIdentifier("moon_shade_%03d".format(n), "layout", ctx.packageName)
            .takeIf { it != 0 } ?: R.layout.moon_shade_060
    }

    private const val MOON_SHADES = 120

    private fun parseTile(s: String, fallback: Int) =
        try { android.graphics.Color.parseColor(s) } catch (_: IllegalArgumentException) { fallback }

    /**
     * A tap on a widget does nothing, on purpose (the buttons of Toggles and Music are the
     * exception, and they lie on top of this, as is what [OpenTaps] opens): a widget is for reading, and a stray tap on
     * the home screen should not throw an activity up. Leaving the handler off is not enough --
     * with no PendingIntent on the view the host opens the app that owns the widget instead,
     * which is the very thing being removed. So the tap is given somewhere to go that goes
     * nowhere: a broadcast inside this package for an action nothing listens for.
     *
     * The design is still changed from the app, or through the launcher's own edit on a
     * long-press, which android:configure keeps pointed at ConfigureActivity.
     */
    private fun inertIntent(ctx: Context, id: Int): PendingIntent {
        val intent = Intent(ACTION_NOOP).setPackage(ctx.packageName)
        return PendingIntent.getBroadcast(
            ctx, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private const val ACTION_NOOP = "com.widgetlab.app.widget.TAP_GOES_NOWHERE"

    /**
     * Ask the launcher to add a widget with [designId], [columns] wide. Returns false if it can't.
     *
     * The pop-up takes its picture, and the launcher the size it adds, from how the widget is
     * declared, and one declaration covers every design. So the manifest holds one per design and
     * size, and the right one is switched on first. It stays on until [endPin]: the launcher reads
     * the size again when it places the widget, which can be a while after the pop-up is answered.
     */
    fun requestPin(ctx: Context, designId: String, columns: Int): Boolean {
        val manager = AppWidgetManager.getInstance(ctx)
        if (!manager.isRequestPinAppWidgetSupported) return false
        // Without its own (a design added since the pictures were made), the usual one still serves.
        if (!declare(ctx, "pin.$designId.$columns")) declare(ctx, null)
        WidgetStore.setPending(ctx, designId)
        val callback = Intent(ctx, PinCallbackReceiver::class.java).putExtra(PinCallbackReceiver.EXTRA_DESIGN, designId)
        val pi = PendingIntent.getBroadcast(
            ctx, designId.hashCode(), callback, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        return manager.requestPinAppWidget(provider(ctx), null, pi)
    }

    /**
     * Back to the usual declaration, so the launcher's own widget list shows that one. Android
     * resets every placed widget for an instant when it changes, so this waits for the screen to
     * be off; [requestPin] does it behind WidgetLab.
     */
    fun endPin(ctx: Context) {
        val since = System.currentTimeMillis() - pins(ctx).getLong("at", 0L)
        if (pins(ctx).contains("at") && since !in 0..PIN_MS) declare(ctx, null)
    }

    private fun pins(ctx: Context) = ctx.getSharedPreferences("pin", Context.MODE_PRIVATE)

    /** Switches the widget to the declaration under [key] in the manifest; null is the usual one. */
    private fun declare(ctx: Context, key: String?): Boolean {
        val there = key == null || ctx.packageManager
            .getReceiverInfo(provider(ctx), PackageManager.GET_META_DATA).metaData?.containsKey(key) == true
        if (!there) return false
        return runCatching {
            AppWidgetManager.getInstance(ctx).updateAppWidgetProviderInfo(provider(ctx), key)
            pins(ctx).edit().run { if (key == null) remove("at") else putLong("at", System.currentTimeMillis()) }.apply()
        }.isSuccess
    }

    /** How long an answered pop-up is given to end in a placed widget. */
    private const val PIN_MS = 5 * 60_000L
}

/** Launcher tells us the id of a widget that was pinned from inside the app. */
class PinCallbackReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val design = intent.getStringExtra(EXTRA_DESIGN) ?: return
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val current = WidgetStore.get(context, id) ?: WidgetStore.resolve(context, id)
        WidgetStore.put(context, id, current.copy(designId = design))
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try { WidgetUpdater.update(context, intArrayOf(id)) } finally { pending.finish() }
        }
    }

    companion object {
        const val EXTRA_DESIGN = "design"
    }
}

/** Refreshes every widget about every 15 minutes (the minimum WorkManager allows). */
class UpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        WallpaperAccent.invalidate() // the wallpaper may have changed while the app wasn't running
        WidgetUpdater.updateAll(applicationContext)
        LiveUpdateService.start(applicationContext) // in case the system stopped it
        return Result.success()
    }

    companion object {
        private const val NAME = "widget-refresh"

        fun schedule(ctx: Context) {
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                NAME, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<UpdateWorker>(15, TimeUnit.MINUTES).build(),
            )
        }

        fun cancel(ctx: Context) {
            WorkManager.getInstance(ctx).cancelUniqueWork(NAME)
        }
    }
}
