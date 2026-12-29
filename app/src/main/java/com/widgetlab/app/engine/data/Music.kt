package com.widgetlab.app.engine.data

import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.PerLanguage
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import android.view.KeyEvent
import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import kotlin.math.min
import kotlin.math.roundToInt

/** What the Music widget shows. The pictures travel inside it, as WidgetLab draws from it too. */
@Serializable
data class MusicData(
    val ask: Ask? = null,
    val title: String = "",
    val artist: String = "",
    /** In seconds. A [length] of 0 is a stream with no end. */
    val at: Int = 0,
    val length: Int = 0,
    val playing: Boolean = false,
    /** Where it is heard: phone, phones or buds. */
    val out: String = "phone",
    /** The cover and the player's icon, as base64 pictures. */
    val cover: String = "",
    val player: String = "",
    val colors: CoverColors = CoverColors.NONE,
    /** Nothing plays and no player is open: the empty player, as ColorOS's control panel has it. */
    val idle: Boolean = false,
    /** When the song would have begun, on the phone's own clock, for a time that runs by itself; 0 where it doesn't. Below 0 for a stream that is on for longer than the phone. */
    val since: Long = 0L,
) {
    val part: Float get() = if (length <= 0) 0f else (at / length.toFloat()).coerceIn(0f, 1f)

    companion object {
        /** Made-up songs with covers of their own, for pictures of the widget. Nobody's real music. */
        val SAMPLE by lazy { sample("Last Light", "Paper Harbour", 146, 216, "phones", ::sun) }
        val SAMPLE_2 by lazy { sample("Deep End", "Blue Meridian", 96, 302, "buds", ::deep) }
        val SAMPLE_3 by lazy { sample("Green Room", "June Arcade", 119, 187, "phones", ::ring) }

        /** The words stand in the artist's place, which is the lighter of the two. */
        val IDLE by PerLanguage { MusicData(artist = tr("Not playing"), idle = true) }

        fun values(d: MusicData) = mapOf("music.data" to BoardJson.encodeToString(serializer(), d))

        private fun sample(title: String, artist: String, at: Int, length: Int, out: String, art: (Canvas) -> Unit): MusicData {
            val bmp = Bitmap.createBitmap(COVER, COVER, Bitmap.Config.ARGB_8888)
            Canvas(bmp).apply { scale(COVER / 100f, COVER / 100f); art(this) }
            return MusicData(null, title, artist, at, length, true, out, encode(bmp, false), "", CoverColors.of(bmp))
        }

        private fun ink(color: Long, stroke: Float = 0f) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color.toInt()
            if (stroke > 0f) { style = Paint.Style.STROKE; strokeWidth = stroke }
        }

        private fun fade(x: Float, vararg colors: Long) = Paint().apply {
            shader = LinearGradient(0f, 0f, x, 100f, IntArray(colors.size) { colors[it].toInt() }, null, Shader.TileMode.CLAMP)
        }

        private fun sun(c: Canvas) {
            c.drawRect(0f, 0f, 100f, 100f, fade(0f, 0xFF5A1B2E, 0xFFE8662A, 0xFFFFB45C))
            c.drawCircle(50f, 56f, 21f, ink(0xFFFFD98F))
            c.drawRect(0f, 64f, 100f, 100f, ink(0xFF7A2A1E))
            for ((x, y) in listOf(34f to 70f, 39f to 78f, 44f to 86f)) c.drawRect(x, y, 100f - x, y + 3f, ink(0xFFFFB45C))
        }

        private fun deep(c: Canvas) {
            c.drawRect(0f, 0f, 100f, 100f, fade(100f, 0xFF0A1140, 0xFF2B55F0))
            for ((r, a) in listOf(28f to 0xFF, 46f to 0xBF, 64f to 0x80, 82f to 0x4D)) c.drawCircle(100f, 100f, r, ink(a.toLong() shl 24 or 0x7FA0FF, 4f))
            c.drawCircle(27f, 27f, 8f, ink(0xFFE8EEFF))
        }

        private fun ring(c: Canvas) {
            c.drawRect(0f, 0f, 100f, 100f, fade(0f, 0xFF020604, 0xFF0E4A26, 0xFF020604))
            c.drawCircle(50f, 54f, 23f, ink(0xFF050A07))
            c.drawCircle(50f, 54f, 23f, ink(0xFF5FD04E, 6f))
            c.drawCircle(50f, 54f, 21.5f, ink(0xFFB9F59A, 1.6f))
            for (i in 0 until 24) {
                val turn = i * 2.4
                val far = 30f + i * 5 % 9
                c.drawCircle(50f + far * kotlin.math.cos(turn).toFloat(), 54f + far * kotlin.math.sin(turn).toFloat(), 0.7f + i % 4 * 0.4f, ink(0xFF7BE063))
            }
        }
    }
}

/** The cover's side in px: what the largest of them, on a 4x2, takes up on the phone. */
private const val COVER = 192
private const val ICON = 88

private fun encode(bmp: Bitmap, icon: Boolean): String = ByteArrayOutputStream().use {
    @Suppress("DEPRECATION")
    if (icon) bmp.compress(Bitmap.CompressFormat.WEBP, 90, it) else bmp.compress(Bitmap.CompressFormat.JPEG, 90, it)
    Base64.encodeToString(it.toByteArray(), Base64.NO_WRAP)
}

/**
 * What is playing, from Android's own list of players, so any app that shows its music in the
 * notification shade shows it here. Android gives that list only to an app with notification
 * access; no notification is ever read for it (see MusicListener).
 */
object MusicProvider : DataProvider {
    override val keys = mapOf("music.data" to "The song that is playing, its cover and how far in it is")

    /** The component that holds the access, in the helper. */
    const val LISTENER = "com.widgetlab.app.widget.MusicListener"

    /** Whether something plays at this moment, which is when the widget moves by the second. */
    @Volatile var playing = false
        private set

    private val main = Handler(Looper.getMainLooper())

    private class Song(
        val title: String, val artist: String, val length: Int, val cover: String, val colors: CoverColors,
        /** When it came without a cover, and the one before stands in for it. 0 once it has its own, or none is coming. */
        val waits: Long = 0L,
    )

    /**
     * A button was pressed and the player has not answered yet, which for another song can take it
     * most of a second. Until it does, the widget already shows what was asked for.
     */
    private class Asked(
        val until: Long, val playing: Boolean, val at: Long?, val song: Song?,
        /** When, and whether nothing played then. */
        val since: Long = 0L, val stood: Boolean = false,
    ) {
        @Volatile var heard = false
    }
    @Volatile private var asked: Asked? = null

    /** How long the player takes from the press to the next song, in seconds, going by the last few. */
    @Volatile var lag = 1f
        private set
    /** Whether a player that stands still plays once it is sent to another song, as ColorOS's own does. */
    @Volatile var startsOnSkip = true
        private set

    /**
     * Called whenever the Music widget alone has something new to show: the player changed, or a
     * button was pressed. Not [DataRegistry.onChange], which reads everything there is and goes
     * through every widget, and made each press wait for all of it.
     */
    @Volatile var onMove: ((Context) -> Unit)? = null

    private var player: MediaController? = null
    private var song: Song? = null
    private var icon = "" to ""
    /** Set from the player's own thread: its song is another one now. */
    @Volatile private var stale = true
    private var watching = false
    private var last: MusicData? = null

    private fun component(ctx: Context) = ComponentName(ctx.packageName, LISTENER)

    /** How long a player may take to answer, before what it says itself is shown again. */
    private const val ANSWER = 1_500L
    private const val ANSWER_SONG = 2_500L
    /** How long the cover before stands in for one that has not come. */
    private const val COVER_WAIT = 1_500L
    /** How long a closed player's song stays. */
    private const val GONE = 1_200L

    /** Set by the debug build alone: a player to show where there is no access to switch on (APKSim). */
    @Volatile internal var pretend: MediaController? = null
    /** Likewise: as if access were given, with no player open unless there is [pretend], and what is connected. */
    @Volatile internal var pretendAccess = false
    @Volatile internal var pretendOut: String? = null

    fun hasAccess(ctx: Context): Boolean = pretend != null || pretendAccess || runCatching {
        ctx.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(component(ctx))
    }.getOrDefault(false)

    override fun collect(context: Context, out: MutableMap<String, String>) {
        val data = when {
            !hasAccess(context) -> MusicData(ask = Ask(tr("Music"), tr("Allow media in WidgetLab"))).also { forget() }
            else -> runCatching { now(context) }.fold({ it ?: closed(context) }) {
                Log.w("WidgetLabMusic", "could not read the player", it)
                last?.copy(playing = false) ?: idle(context)
            }
        }
        playing = data.playing
        out["music.data"] = BoardJson.encodeToString(MusicData.serializer(), data)
    }

    private fun idle(ctx: Context) = MusicData.IDLE.copy(out = heardOn(ctx))

    /**
     * No player is open. A moment ago there may have been one that is only starting anew, so its
     * song stays that long; then the widget is empty, as the control panel is.
     */
    @Synchronized
    private fun closed(ctx: Context): MusicData {
        val was = last ?: return idle(ctx)
        val time = SystemClock.elapsedRealtime()
        if (gone == 0L) gone = time
        if (time - gone < GONE) {
            lookAgain(GONE + 50)
            return was.copy(playing = false)
        }
        last = null
        song = null
        asked = null
        gone = 0L
        return idle(ctx)
    }

    /** Since when there is no player; 0 while there is one. */
    private var gone = 0L

    @Synchronized
    private fun forget() {
        player?.unregisterCallback(callback)
        player = null
        song = null
        last = null
        asked = null
        watching = false
    }

    // ---------------------------------------------------------------- following the player

    /** The app's own context, once there is a player to follow. */
    private var app: Context? = null

    private fun changed() {
        val ctx = app ?: return
        // Nobody sees the Home screen now, and unlocking redraws everything.
        if (ctx.getSystemService(PowerManager::class.java)?.isInteractive == false) return
        if (ctx.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true) return
        onMove?.invoke(ctx)
    }

    private val again = Runnable { changed() }

    /** Looks once more after [ms], in case the player says nothing by then. */
    private fun lookAgain(ms: Long) {
        main.removeCallbacks(again)
        main.postDelayed(again, ms)
    }

    /** Headphones came or went: the icon of where it plays is another one. */
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = follow(300, 1_500)
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = follow(300, 1_500)
    }

    /** Looks again after each of [ms]: the sound itself moves over a little later than Android says so. */
    private fun follow(vararg ms: Long) = ms.forEach { main.postDelayed({ changed() }, it) }

    /**
     * Android's panel was opened, where the sound can be sent elsewhere with nothing connected or
     * taken off, of which no app hears. While a song plays every second looks anyway.
     */
    fun choosing() = follow(2_000, 4_000, 7_000, 12_000, 20_000)

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) { stale = true; changed() }
        override fun onPlaybackStateChanged(state: PlaybackState?) = changed()
        override fun onSessionDestroyed() = changed()
    }

    private val sessions = MediaSessionManager.OnActiveSessionsChangedListener { changed() }

    private fun PlaybackState?.runs() = when (this?.state) {
        PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_FAST_FORWARDING,
        PlaybackState.STATE_REWINDING, PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS -> true
        else -> false
    }

    /** Every player there is, and word from now on when one comes or goes. */
    private fun players(ctx: Context): List<MediaController> {
        val manager = ctx.getSystemService(MediaSessionManager::class.java)
        if (!watching) {
            runCatching { manager.removeOnActiveSessionsChangedListener(sessions) }
            manager.addOnActiveSessionsChangedListener(sessions, component(ctx), main)
            ctx.getSystemService(AudioManager::class.java)?.run {
                unregisterAudioDeviceCallback(devices)
                registerAudioDeviceCallback(devices, main)
            }
            watching = true
        }
        return manager.getActiveSessions(component(ctx))
    }

    /** The player to show: one that plays, else the one Android lists first, the last used. */
    private fun pick(ctx: Context): MediaController? {
        app = ctx.applicationContext
        val all = pretend?.let(::listOf) ?: if (pretendAccess) emptyList() else players(ctx)
        val now = player
        // The one shown already keeps its place while it plays, whatever else starts beside it.
        val same = all.firstOrNull { it.sessionToken == now?.sessionToken }
        val next = when {
            same != null && same.playbackState.runs() -> same
            else -> all.firstOrNull { it.playbackState.runs() && named(it) } ?: same ?: all.firstOrNull(::named)
        }
        if (next?.sessionToken == now?.sessionToken) return now
        now?.unregisterCallback(callback)
        next?.registerCallback(callback, main)
        player = next
        stale = true
        return next
    }

    /** A call or a sound effect has a session too, but nothing to name. */
    private fun named(c: MediaController) = c.metadata?.let { title(it).isNotEmpty() } == true

    private fun title(m: MediaMetadata) =
        (m.getText(MediaMetadata.METADATA_KEY_TITLE) ?: m.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE))?.toString()?.trim().orEmpty()

    @Synchronized
    private fun now(ctx: Context): MusicData? {
        val c = pick(ctx) ?: return null
        val overdue = song?.let { it.waits > 0L && SystemClock.elapsedRealtime() - it.waits > COVER_WAIT } == true
        if (stale || song == null || overdue) {
            stale = false
            val m = c.metadata
            // Between two songs a player may name none for a moment; the one before stays up.
            if (m != null && title(m).isNotEmpty()) song = read(ctx, m, song, overdue)
        }
        val s = song ?: return null
        val state = c.playbackState
        var plays = state.runs()
        var at = state?.position ?: 0L
        // A player says where it is only now and then, and how fast it goes from there.
        if (state?.state == PlaybackState.STATE_PLAYING && state.lastPositionUpdateTime > 0) {
            at += ((SystemClock.elapsedRealtime() - state.lastPositionUpdateTime) * state.playbackSpeed).toLong()
        }
        asked?.let { a ->
            val time = SystemClock.elapsedRealtime()
            val answered = when {
                time > a.until -> true
                // Another song: it is there. The same one: it stands where it was asked to.
                a.song != null -> s.title != a.song.title || s.artist != a.song.artist
                a.at != null -> kotlin.math.abs(at - a.at) < 2_500
                else -> plays == a.playing
            }
            if (answered && a.song != null && a.since > 0L && !a.heard && time < a.until) {
                a.heard = true
                lag = (lag * 0.6f + (time - a.since) / 1000f * 0.4f).coerceIn(0f, 2f)
            }
            if (!answered) {
                plays = a.playing
                a.at?.let { at = it }
            } else if (a.song != null && time < a.until) {
                // A player stops and starts between two songs. Shown, that would be a flicker.
                plays = a.playing
            } else {
                if (a.stood && a.heard) startsOnSkip = plays
                asked = null
            }
        }
        val since = if (asked?.heard != false && held == null && state?.state == PlaybackState.STATE_PLAYING && state.playbackSpeed == 1f && state.lastPositionUpdateTime > 0) {
            (state.lastPositionUpdateTime - state.position).let { if (it == 0L) 1L else it }
        } else 0L
        held?.let { if (s.length > 0) at = (it * s.length * 1000).toLong() }
        val seconds = (at / 1000).toInt().coerceAtLeast(0).let { if (s.length > 0) min(it, s.length) else it }
        return MusicData(
            null, s.title, s.artist, seconds, s.length, plays, heardOn(ctx), s.cover, icon(ctx, c.packageName), s.colors,
            // At its end the time stands still, whatever the player says.
            since = if (s.length in 1..seconds) 0L else since,
        ).also { last = it; gone = 0L }
    }

    private fun read(ctx: Context, m: MediaMetadata, before: Song?, overdue: Boolean): Song {
        val title = title(m)
        val artist = (m.getText(MediaMetadata.METADATA_KEY_ARTIST) ?: m.getText(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: m.getText(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE))?.toString()?.trim().orEmpty()
        val length = (m.getLong(MediaMetadata.METADATA_KEY_DURATION) / 1000).toInt().coerceAtLeast(0)
        val art = cover(ctx, m)
        if (art == null && !overdue && before != null && before.cover.isNotEmpty()) {
            // Players name a song first and hand its cover over a moment later.
            lookAgain(COVER_WAIT + 50)
            return Song(title, artist, length, before.cover, before.colors, before.waits.takeIf { it > 0L } ?: SystemClock.elapsedRealtime())
        }
        val packed = art?.let { encode(it, false) }.orEmpty()
        // The same picture again, as when only the length was added: its colours are known.
        val colors = if (before != null && packed == before.cover) before.colors else art?.let(CoverColors::of) ?: CoverColors.NONE
        return Song(title, artist, length, packed, colors)
    }

    /** The middle square of the cover, small. A cover kept on the web is not fetched. */
    private fun cover(ctx: Context, m: MediaMetadata): Bitmap? {
        val whole = listOf(MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            .firstNotNullOfOrNull { m.getBitmap(it) }
            ?: listOf(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
                .firstNotNullOfOrNull { key ->
                    val uri = m.getString(key)?.let(Uri::parse)?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
                    uri?.let { runCatching { ctx.contentResolver.openInputStream(it)?.use(BitmapFactory::decodeStream) }.getOrNull() }
                }
            ?: return null
        val soft = if (whole.config == Bitmap.Config.HARDWARE) whole.copy(Bitmap.Config.ARGB_8888, false) else whole
        val side = min(soft.width, soft.height)
        if (side <= 0) return null
        val out = Bitmap.createBitmap(COVER, COVER, Bitmap.Config.ARGB_8888)
        val k = COVER / side.toFloat()
        // Halved down first, or a large cover comes out jagged.
        var from = soft
        while (min(from.width, from.height) > COVER * 2) from = Bitmap.createScaledBitmap(from, from.width / 2, from.height / 2, true)
        val fit = k * side / min(from.width, from.height)
        Canvas(out).apply {
            drawColor(Color.BLACK)
            translate((COVER - from.width * fit) / 2f, (COVER - from.height * fit) / 2f)
            scale(fit, fit)
            drawBitmap(from, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return out
    }

    /** The player's own icon, out to its square's edges: the widget rounds it. */
    private fun icon(ctx: Context, pkg: String): String {
        if (icon.first == pkg) return icon.second
        val made = runCatching {
            // Straight from the player itself: asked for the usual way, ColorOS hands over the icon
            // in the colours of the phone's icon theme.
            val pm = ctx.packageManager
            val d = runCatching { pm.getResourcesForApplication(pkg).getDrawable(pm.getApplicationInfo(pkg, 0).icon, null) }.getOrNull()
                ?: pm.getApplicationIcon(pkg)
            val bmp = Bitmap.createBitmap(ICON, ICON, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            if (d is AdaptiveIconDrawable) {
                // Its layers are half as large again as what shows of them.
                val over = (ICON * 0.25f).roundToInt()
                for (layer in listOf(d.background, d.foreground)) layer?.apply { setBounds(-over, -over, ICON + over, ICON + over); draw(c) }
            } else d.apply { setBounds(0, 0, ICON, ICON); draw(c) }
            encode(bmp, true)
        }.getOrDefault("")
        icon = pkg to made
        return made
    }

    // ---------------------------------------------------------------- where it is heard

    private fun heardOn(ctx: Context): String {
        pretendOut?.let { return it }
        val am = ctx.getSystemService(AudioManager::class.java) ?: return "phone"
        val types = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val music = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            am.getAudioDevicesForAttributes(music).map { it.type }
        } else am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }
        return when {
            types.any { it == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it == AudioDeviceInfo.TYPE_BLE_HEADSET } -> "buds"
            types.any {
                it == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it == AudioDeviceInfo.TYPE_WIRED_HEADSET || it == AudioDeviceInfo.TYPE_USB_HEADSET
            } -> "phones"
            else -> "phone"
        }
    }

    // ---------------------------------------------------------------- the buttons

    /** The app whose song is shown, for Android's panel of where its sound can go. */
    fun playerApp(ctx: Context): String? {
        val kept = ctx.getSharedPreferences("music", Context.MODE_PRIVATE)
        if (hasAccess(ctx)) runCatching { synchronized(this) { pick(ctx) }?.packageName }.getOrNull()?.let {
            if (it != lastApp) kept.edit().putString("player", it).apply()
            lastApp = it
        }
        // After a restart, or before the first song: the player before, else the phone's own.
        return lastApp ?: (kept.getString("player", null) ?: runCatching {
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC).resolveActivity(ctx.packageManager)?.packageName
        }.getOrNull())?.also { lastApp = it }
    }
    /** Closed, the player still has its icon there, and the icon still opens it. */
    @Volatile private var lastApp: String? = null

    /** Where on the bar a finger holds the song, from 0 to 1. Shown in place of where it is. */
    @Volatile private var held: Float? = null

    fun hold(ctx: Context, part: Float) {
        held = part
        onMove?.invoke(ctx.applicationContext)
    }

    /** The bar is let go of without going anywhere. */
    fun letGo() { held = null }

    /** Goes to [part] of the song, from 0 to 1; [exactly] there also where it is next to the start. */
    fun seek(ctx: Context, part: Float, exactly: Boolean = false) {
        val c = if (hasAccess(ctx)) runCatching { synchronized(this) { pick(ctx) } }.getOrNull() else null
        val length = song?.length?.takeIf { it > 0 }
        if (c != null && length != null && (c.playbackState?.actions ?: 0L) and PlaybackState.ACTION_SEEK_TO != 0L) {
            val now = SystemClock.elapsedRealtime()
            // The very start is easily meant and hard to hit; under a finger the bar ends in a dot.
            val to = if (part < 0.025f && !exactly) 0L else (part * length * 1000).toLong()
            asked = Asked(now + ANSWER, playing = asked?.takeIf { now < it.until }?.playing ?: c.playbackState.runs(), at = to, song = null)
            c.transportControls.seekTo(to)
            lookAgain(ANSWER + 50)
        }
        held = null
        onMove?.invoke(ctx.applicationContext)
    }

    /**
     * Does what the button [key] says: play (or pause; [on] is which, where that is known), next or
     * prev. The widget shows it at once, without waiting for the player.
     */
    fun press(ctx: Context, key: String, on: Boolean? = null) {
        val c = if (hasAccess(ctx)) runCatching { synchronized(this) { pick(ctx) } }.getOrNull() else null
        if (c != null) {
            val t = c.transportControls
            val now = SystemClock.elapsedRealtime()
            // Pressed twice in a row, the second press goes by what the first one asked for.
            val plays = asked?.takeIf { now < it.until }?.playing ?: c.playbackState.runs()
            when {
                key == "next" || key == "prev" -> {
                    asked = Asked(now + ANSWER_SONG, playing = plays || startsOnSkip, at = 0L, song = song, since = now, stood = !plays)
                    if (key == "next") t.skipToNext() else t.skipToPrevious()
                    lookAgain(ANSWER_SONG + 50)
                }
                else -> {
                    val play = on ?: !plays
                    asked = Asked(now + ANSWER, playing = play, at = null, song = null)
                    if (play) t.play() else t.pause()
                    lookAgain(ANSWER + 50)
                }
            }
            onMove?.invoke(ctx.applicationContext)
            return
        }
        // The player was closed. Android passes a headset's button on to the last one that played.
        val code = when (key) {
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> KeyEvent.KEYCODE_MEDIA_PLAY
        }
        val am = ctx.getSystemService(AudioManager::class.java) ?: return
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }
}
