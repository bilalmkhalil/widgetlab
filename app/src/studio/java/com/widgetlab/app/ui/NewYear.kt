package com.widgetlab.app.ui

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.core.view.WindowCompat
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.tr
import com.widgetlab.app.helper.WidgetHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month
import kotlin.math.min
import kotlin.math.roundToInt

/** The moment of the show that makes the best picture. */
internal const val SHOW_STILL = 4.8f

/** Where the show waits while the page is being pulled down: the old year is up, and the moon has not set off. */
private const val WAITING = 0.8f

/** How long the sky stays open when WidgetLab opens, where animations are off. */
private const val OPEN_FOR = 6f

/** The page's corners while the sky is behind it, and how far its title moves up, on top of the room the status bar had. */
internal const val PAGE_CORNER = 30f
private const val PAGE_LIFT = 28f

/**
 * The first and second of January. When WidgetLab first opens on such a day, the page slips down and the old year turns
 * into the new one in the sky behind it, which then runs on to the hour it is, and the page comes back.
 * For the rest of both days it is there for whoever pulls the page down: it plays again and stays at the hour
 * until the page is pushed back up. A tap on the sky sends up a firework.
 *
 * Distances are in the units of [NewYearSky], [unit] pixels each.
 */
internal class NewYear(val day: LocalDate) {
    /** The first two days of the year, and none after them. */
    val on = day.month == Month.JANUARY && day.dayOfMonth <= 2

    /** How far the page has slipped down. */
    var open by mutableFloatStateOf(0f)
        private set

    /** Seconds into the show, or null when it is not on. */
    var show by mutableStateOf<Float?>(null)
        private set

    /** Whether the page is out of its place, and whether the show is on: for a composable, which reading [open] or [show] would redo every frame. */
    val out by derivedStateOf { open > 0f }
    val playing by derivedStateOf { show != null }

    /** The sky outside, once read, and the one the show is on its way to. */
    var hour by mutableStateOf<HourSky?>(null)
    private var ending = HourSky.by(LocalTime.NOON)

    /** What is behind the page now. */
    val frame get() = show?.let { SkyFrame.at(it, ending, pulled) } ?: SkyFrame.of(hour ?: HourSky.by(NewYearDay.now().toLocalTime()))
    var unit by mutableFloatStateOf(0f)
    var width by mutableFloatStateOf(0f)

    /** What the status bar takes of the sky. */
    var top by mutableFloatStateOf(0f)

    /** Who draws the sky, and so knows where the year stands in it. */
    var sky: NewYearSky? = null

    /** Whether the home page is in front, which is where all of this happens, and whether it is at its top. */
    var home by mutableStateOf(false)
    var atTop: () -> Boolean = { false }

    /** Fireworks that were asked for. */
    var sent by mutableStateOf<List<Firework>>(emptyList())
        private set

    /** Goes up by itself while anything moves. */
    var clock by mutableFloatStateOf(0f)
        private set

    /** What the fireworks go by: where nothing moves, they stand as they were caught. */
    val sentClock get() = if (still) 0f else clock
    var moving by mutableStateOf(false)
        private set

    private val still get() = !ValueAnimator.areAnimatorsEnabled()
    private var move: Move? = null
    private var shutAt = Float.MAX_VALUE

    // The finger: where the page was when it came down, and how far it has asked the page to go.
    private var held = false
    private var fresh = true
    private var raw = 0f

    /** The user has taken hold of the page, so the show no longer moves it, and the sky stays until it is pushed back. */
    private var taken = false

    /** Pulled out by hand: the old year is there from the start, rather than fading in. */
    private var pulled = false

    /** The page is still on its way down under the finger, and the show waits for it. */
    private var waits = false
    private var taps = 0

    private class Move(val from: Float, val to: Float, val at: Float)

    fun play() {
        open = 0f
        sent = emptyList()
        move = null
        shutAt = Float.MAX_VALUE
        taken = false
        pulled = false
        waits = false
        hour?.let { ending = it }
        if (still) {
            // Nothing moves then: the new year stands over the sky of the hour for a while.
            open = SKY_OPEN
            sent = greeting()
            shutAt = clock + OPEN_FOR
        } else show = 0f
        moving = true
    }

    // Asked for when they are sent: the status bar's height comes after the sky is first laid out.
    private fun greeting() = sky?.let { Firework.greeting(width, it.headTop(top)) }.orEmpty()

    /** One frame, [dt] seconds after the last. */
    fun step(dt: Float) {
        clock += dt
        val still = still
        var busy = false
        show?.takeIf { !waits }?.let { before ->
            busy = true
            val t = before + dt
            show = t
            val closes = SkyFrame.closes(ending)
            if (!taken) open = SKY_OPEN * if (t < 4f) spring(part(t, 0.35f, 1.3f)) else 1f - inOut(part(t, closes, closes + 0.6f))
            // Pulled out by hand, it stays at the hour it has come to.
            if (t >= if (taken) closes else closes + 0.7f) show = null
        }
        move?.let { m ->
            busy = true
            val u = if (still) 1f else part(clock, m.at, m.at + 0.5f)
            open = m.from + (m.to - m.from) * if (m.to > 0f) spring(u) else inOut(u)
            if (u >= 1f) {
                move = null
                if (m.to == 0f) {
                    show = null
                    waits = false
                }
            }
        }
        if (shutAt < Float.MAX_VALUE) {
            busy = true
            if (clock > shutAt && !held) shut()
        }
        if (sent.isNotEmpty()) {
            // Without animations they stand in the sky for as long as it is open.
            sent = if (still) sent.takeIf { open > 0f }.orEmpty() else sent.filter { clock < it.at + Firework.LIFE }
            busy = busy || sent.isNotEmpty()
        }
        moving = busy || held
    }

    fun shut() {
        shutAt = Float.MAX_VALUE
        if (open <= 0f) {
            show = null
            return
        }
        taken = true
        move = Move(open, 0f, clock)
        moving = true
    }

    /** Whether a finger on the page moves the page, rather than what is on it. */
    fun takes(dy: Float) = on && home && unit > 0f && (open > 0f || (dy > 0f && atTop()))

    fun grab() {
        held = true
        fresh = open < SKY_OPEN / 2f
        raw = open
        taken = true
        move = null
        shutAt = Float.MAX_VALUE
        moving = true
        // Each time the page is pulled down it all begins again.
        if (fresh && !still) {
            hour?.let { ending = it }
            pulled = true
            waits = true
            sent = emptyList()
            show = WAITING
        }
    }

    fun drag(pixels: Float) {
        if (!held) grab()
        raw = (raw + pixels / unit * 0.7f).coerceAtLeast(0f)
        open = if (raw > SKY_OPEN) SKY_OPEN + (raw - SKY_OPEN) * 0.25f else raw
    }

    fun letGo() {
        if (!held) return
        held = false
        val opens = open > SKY_OPEN * if (fresh) 0.3f else 0.8f
        if (!opens) return shut()
        move = Move(open, SKY_OPEN, clock)
        waits = false
        if (fresh && still) sent = greeting()
        moving = true
    }

    /** A firework where the sky was touched, or over the year when that is not known. */
    fun send(at: Offset?) {
        if (open < SKY_OPEN * 0.8f || still) return
        taps++
        val size = floatArrayOf(44f, 36f, 50f)[taps % 3]
        sent = sent + Firework(at?.let { it.x / unit } ?: (width / 2f), at?.let { it.y / unit } ?: 64f, size, clock)
        moving = true
    }
}

/** The day and the hour. The test build can set another, as there is only one day in the year to try this on. */
internal object NewYearDay {
    var pretend: LocalDateTime? = null
    fun now(): LocalDateTime = pretend ?: LocalDateTime.now()
}

/** Today's, and told apart from yesterday's whenever WidgetLab comes back to the front. */
@Composable
internal fun rememberNewYear(resumeTick: Int): NewYear {
    val today = remember(resumeTick) { NewYearDay.now().toLocalDate() }
    return remember(today) { NewYear(today) }
}

// The last day it came by itself.
private fun seen(ctx: Context) = ctx.getSharedPreferences("new_year", Context.MODE_PRIVATE)

/**
 * [content] is the whole app's page, with the New Year's sky behind it on the first two days of January and
 * nothing at all around it on any other day. [hold] keeps the show back while something is in front.
 */
@Composable
internal fun NewYearPage(newYear: NewYear, resumeTick: Int, hold: Boolean, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val page = pageColors().background
    val lift = WindowInsets.statusBars.getTop(LocalDensity.current)

    if (newYear.on) {
        LaunchedEffect(newYear, newYear.home, hold, newYear.unit > 0f, newYear.hour != null) {
            if (hold || !newYear.home || newYear.unit == 0f || newYear.hour == null || newYear.playing) return@LaunchedEffect
            if (seen(ctx).getLong("day", 0L) == newYear.day.toEpochDay()) return@LaunchedEffect
            // A list that was left further down is not moved from under the reader.
            snapshotFlow { newYear.atTop() }.first { it }
            seen(ctx).edit().putLong("day", newYear.day.toEpochDay()).apply()
            newYear.play()
        }
        // Another page, or something in front: the sky is put away.
        LaunchedEffect(newYear, newYear.home) { if (!newYear.home) newYear.shut() }
        LaunchedEffect(newYear, resumeTick, newYear.out) {
            val now = NewYearDay.now().toLocalTime()
            val outside = if (NewYearDay.pretend == null) HourSky.of(withContext(Dispatchers.Default) { WidgetHelper.values(ctx) }, now) else null
            newYear.hour = outside ?: HourSky.by(now)
        }
        LaunchedEffect(newYear, newYear.moving) {
            var last = 0L
            while (newYear.moving) withFrameNanos { now ->
                // Short steps only, so that it waits rather than jumps when the app was away.
                newYear.step(if (last == 0L) 0f else min((now - last) / 1e9f, 0.05f))
                last = now
            }
        }
        BackHandler(enabled = newYear.home && newYear.out) { newYear.shut() }
        StatusBarOverSky(newYear)
    }

    val scroll = remember(newYear) { PagePull(newYear) }
    Box(
        Modifier.fillMaxSize().onSizeChanged {
            // As on a phone of the usual width, and never more than half of a screen that is wide and low.
            newYear.unit = min(it.width / 390f, it.height * 0.45f / SKY_OPEN)
            newYear.width = if (newYear.unit > 0f) it.width / newYear.unit else 0f
            newYear.top = if (newYear.unit > 0f) lift / newYear.unit else 0f
        },
    ) {
        if (newYear.on) SkyBehind(newYear)
        Box(
            if (!newYear.on) Modifier.fillMaxSize() else Modifier
                .fillMaxSize()
                .offset { IntOffset(0, (newYear.open * newYear.unit).roundToInt()) }
                .graphicsLayer {
                    val corner = PAGE_CORNER * newYear.unit * (newYear.open / SKY_OPEN * 3f).coerceIn(0f, 1f)
                    shape = RoundedCornerShape(topStart = corner, topEnd = corner, bottomEnd = 0f, bottomStart = 0f)
                    clip = corner > 0f
                }
                .background(page)
                .nestedScroll(scroll)
                .draggable(
                    rememberDraggableState { if (newYear.takes(it)) newYear.drag(it) },
                    Orientation.Vertical,
                    onDragStopped = { newYear.letGo() },
                ),
        ) {
            Box(if (!newYear.on) Modifier else Modifier.offset { IntOffset(0, -newYear.lifted(lift)) }) { content() }
        }
    }
}

private fun NewYear.lifted(room: Int) = ((PAGE_LIFT * unit + room) * (open / SKY_OPEN).coerceIn(0f, 1f)).roundToInt()

/** For the floating bar, which stays where it is while the page slips away under it. */
@Composable
internal fun Modifier.staysPut(newYear: NewYear): Modifier {
    if (!newYear.on) return this
    val lift = WindowInsets.statusBars.getTop(LocalDensity.current)
    return offset { IntOffset(0, newYear.lifted(lift) - (newYear.open * newYear.unit).roundToInt()) }
}

/** The list hands over what it has no use for: a pull that began at its top, and everything while the sky is open. */
private class PagePull(private val newYear: NewYear) : NestedScrollConnection {
    private var begun = false
    private var fromTop = false

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        if (!begun) {
            begun = true
            fromTop = newYear.atTop()
        }
        if (newYear.open <= 0f || !newYear.takes(available.y)) return Offset.Zero
        newYear.drag(available.y)
        return Offset(0f, available.y)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || !fromTop || available.y <= 0f || !newYear.takes(available.y)) return Offset.Zero
        newYear.drag(available.y)
        return Offset(0f, available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        begun = false
        if (newYear.open <= 0f) return Velocity.Zero
        newYear.letGo()
        return available
    }
}

@Composable
private fun SkyBehind(newYear: NewYear) {
    val painter = rememberSky(newYear.day)
    SideEffect { newYear.sky = painter }
    // Nothing is drawn, and nothing is there for a finger or TalkBack, until the page moves.
    if (!newYear.out) return
    val said = tr("Happy\nNew Year").replace('\n', ' ') + ", ${newYear.day.year}"
    val label = tr("Send up a firework")
    Box(
        Modifier
            .fillMaxSize()
            .semantics {
                contentDescription = said
                onClick(label) { newYear.send(null); true }
            }
            .pointerInput(newYear) { detectTapGestures { newYear.send(it) } }
            .drawBehind {
                drawIntoCanvas {
                    painter.draw(
                        it.nativeCanvas, newYear.unit, newYear.width, SKY_OPEN + PAGE_CORNER + 40f, newYear.top,
                        newYear.frame, newYear.sent, newYear.sentClock,
                    )
                }
            },
    )
}

@Composable
internal fun rememberSky(day: LocalDate): NewYearSky {
    val words = tr("Happy\nNew Year")
    return remember(day, words, Lang.current) { NewYearSky(day, words) }
}

/** White status bar icons while they are on the sky. */
@Composable
private fun StatusBarOverSky(newYear: NewYear) {
    val view = LocalView.current
    val dark = isSystemInDarkTheme()
    val over by remember(newYear) { derivedStateOf { newYear.open > 24f } }
    DisposableEffect(over, dark) {
        val window = (view.context as? Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        bars?.isAppearanceLightStatusBars = !dark && !over
        onDispose { bars?.isAppearanceLightStatusBars = !dark }
    }
}
