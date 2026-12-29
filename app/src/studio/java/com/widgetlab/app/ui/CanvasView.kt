package com.widgetlab.app.ui

import android.os.Build
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.CouiPageColors
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.model.showsLiveData
import com.widgetlab.app.engine.phrase
import com.widgetlab.app.engine.tr
import com.widgetlab.app.engine.store.DesignRepository
import com.widgetlab.app.widget.WidgetSizes
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * How the WidgetLab page lays the widgets out. [LIST] is the scrolling grid, one size of each;
 * [CANVAS] is a board you drag around in any direction and pinch to zoom: the same tiles, one per
 * design, in a tight grid wider than the screen that repeats without end, so dragging far one way
 * brings the other side back round. [SLIDER] shows three at a time, the middle one large and
 * lifted, with three dots below. The view button opens a menu with all three.
 */
enum class ViewMode(private val english: String) {
    LIST(phrase("List")), CANVAS(phrase("Canvas")), SLIDER(phrase("Slider"));

    val label: String get() = tr(english)
}

/** The widgets as a looping, zoomable board: one tile per design, in a grid with no holes. */
@Composable
internal fun WidgetCanvasPage(
    resumeTick: Int,
    content: PaddingValues,
    inner: PaddingValues,
    colors: CouiPageColors,
    query: String,
    collapsed: () -> Float,
    onOpen: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val all = remember { DesignRepository.all(ctx) }
    val live = remember(all) { all.any { showsLiveData(it) } }
    val values by produceState(emptyMap<String, String>(), resumeTick, live) {
        liveValues(ctx, live) { value = it }
    }
    val designs = remember(all, query, Lang.current) {
        if (query.isBlank()) all
        else all.filter {
            it.matches(query)
        }
    }
    val look = remember(resumeTick) { AppSettings.look(ctx) }
    val variation = remember(resumeTick) { AppSettings.variation(ctx) }
    // The two shapes on the board: the launcher's 2x2, and a 4x2 drawn exactly two of those wide
    // plus one gap and just as tall, so every row and column lines up with nothing left over.
    // That 4x2 is a little narrower than the launcher's, whose gap is three times this one; it
    // is drawn at that size rather than squeezed, so nothing in it is distorted.
    val square = remember { WidgetSizes.folderBox(ctx, 2, 2).let { WidgetSizes.GridSize(2, 2, it.first, it.second) } }
    val wide = remember(square) { WidgetSizes.GridSize(4, 2, 2 * square.widthDp + BOARD_GAP.value, square.heightDp) }
    val board = remember(designs, square, wide) { gridBoard(designs.size, square, wide) }

    // How far the board has been dragged, in px, and how far it is zoomed. Unbounded: the board
    // repeats in every direction, so there is no edge to stop at.
    var x by remember { mutableFloatStateOf(0f) }
    var y by remember { mutableFloatStateOf(0f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var view by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current.density
    // Where the board's first row starts: below the title and search, wherever they are now.
    val top = with(LocalDensity.current) { content.calculateTopPadding().toPx() }
    // The same, for the gesture below, which is set up once and so must read it fresh.
    val topNow by rememberUpdatedState(top)
    val slop = LocalViewConfiguration.current.touchSlop
    val scope = rememberCoroutineScope()
    var fling by remember { mutableStateOf<Job?>(null) }
    // Hands vertical drags to the collapsing title first, as the list does, so dragging up folds
    // the big title away and leaves the search bar at the top.
    val toBar = remember { NestedScrollDispatcher() }

    // A search that changes the board starts it at its corner again.
    LaunchedEffect(board) {
        x = 0f
        y = 0f
    }

    // The tiles to draw: every copy of every tile that overlaps the view. Only these are
    // composed, and the set changes only as one comes into view or leaves it.
    val visible by remember(board, view, density) {
        derivedStateOf {
            val k = density * zoom
            board.visible(-x / k, -(y + top) / k, view.width / k, view.height / k)
        }
    }

    // Two recording layers for the soft band under the expanded title: the board as drawn,
    // and that board blurred.
    val sharp = rememberGraphicsLayer()
    val soft = rememberGraphicsLayer()
    val wash = colors.background

    Box(
        Modifier
            .fillMaxSize()
            .consumeWindowInsets(inner)
            .nestedScroll(remember { object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {} }, toBar)
            // The board runs under the title and search, as the list does, so the bar has something
            // to blur once you drag; it starts just below them, and moves with them as they fold.
            .clipToBounds()
            .onSizeChanged { view = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    fling?.cancel()
                    val tracker = VelocityTracker()
                    var moved = 0f
                    var active = false
                    var pinched = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        if (event.changes.none { it.pressed }) break
                        val pressed = event.changes.count { it.pressed }
                        if (pressed > 1) pinched = true
                        val pan = event.calculatePan()
                        val scaleBy = event.calculateZoom()
                        if (!active) {
                            moved += pan.getDistance()
                            // Past the slop, or a second finger down: from here it is a drag or a
                            // pinch, not a tap on a tile.
                            active = moved > slop || pinched
                        }
                        if (active) {
                            val c = event.calculateCentroid(useCurrent = true)
                            val old = zoom
                            val new = (old * scaleBy).coerceIn(MIN_ZOOM, MAX_ZOOM)
                            // Zoom about the fingers, so what is under them stays under them.
                            x = c.x - (c.x - x) * (new / old)
                            y = c.y - topNow - (c.y - y - topNow) * (new / old)
                            zoom = new
                            x += pan.x
                            var dy = pan.y
                            if (!pinched) {
                                val taken = toBar.dispatchPreScroll(Offset(0f, dy), NestedScrollSource.UserInput)
                                dy -= taken.y
                                toBar.dispatchPostScroll(Offset(0f, dy), Offset(0f, dy), NestedScrollSource.UserInput)
                            }
                            y += dy
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                        event.changes.firstOrNull { it.pressed }?.let { tracker.addPosition(it.uptimeMillis, it.position) }
                    }
                    // Let go mid-swipe and it carries on and slows, as a list does. Not after a
                    // pinch, where the last finger up should leave the board where it is.
                    if (active && !pinched) {
                        val v = tracker.calculateVelocity()
                        fling = scope.launch {
                            launch {
                                var last = 0f
                                AnimationState(0f, v.x).animateDecay(exponentialDecay()) { x += value - last; last = value }
                            }
                            launch {
                                var last = 0f
                                AnimationState(0f, v.y).animateDecay(exponentialDecay()) { y += value - last; last = value }
                            }
                        }
                    }
                }
            },
    ) {
        // One layer for the whole board, scaled from its corner: the tiles inside keep their
        // own sizes, and taps on them land where they are drawn.
        Box(
            Modifier
                .fillMaxSize()
                // The board has no edges, so it runs on up under the title and the search bar
                // from the start. COUI's bar blurs only once it starts to fold, so while the
                // title is out the board softens itself under it: a progressive blur, strongest
                // at the top and gone just below the search bar, with a light wash of the page
                // colour for the title. It fades as the bar folds and its own blur takes over.
                .drawWithContent {
                    val open = 1f - collapsed().coerceIn(0f, 1f)
                    if (open <= 0.01f || Build.VERSION.SDK_INT < 31) {
                        drawContent()
                        return@drawWithContent
                    }
                    sharp.record { this@drawWithContent.drawContent() }
                    drawLayer(sharp)
                    val band = (topNow + UNDER_BAR_FADE.toPx()).coerceAtMost(size.height)
                    if (band <= 0f) return@drawWithContent
                    val w = size.width.roundToInt()
                    val h = band.roundToInt().coerceAtLeast(1)
                    soft.renderEffect = BlurEffect(UNDER_BAR_BLUR.toPx(), UNDER_BAR_BLUR.toPx(), TileMode.Clamp)
                    soft.record(IntSize(w, h)) { drawLayer(sharp) }
                    val fadeFrom = (topNow * 0.55f) / band
                    drawContext.canvas.saveLayer(Rect(0f, 0f, size.width, band), Paint())
                    drawLayer(soft)
                    drawRect(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = open),
                            fadeFrom to Color.Black.copy(alpha = open),
                            1f to Color.Transparent,
                            endY = band,
                        ),
                        size = Size(size.width, band),
                        blendMode = BlendMode.DstIn,
                    )
                    drawContext.canvas.restore()
                    drawRect(
                        Brush.verticalGradient(
                            0f to wash.copy(alpha = 0.72f * open),
                            fadeFrom to wash.copy(alpha = 0.45f * open),
                            1f to wash.copy(alpha = 0f),
                            endY = band,
                        ),
                        size = Size(size.width, band),
                    )
                }
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    transformOrigin = TransformOrigin(0f, 0f)
                },
        ) {
            for (copy in visible) {
                val spot = board.spots[copy.index]
                val design = designs[copy.index]
                val size = if (spot.wide) wide else square
                key(copy) {
                    Box(
                        Modifier
                            .offset {
                                IntOffset(
                                    ((spot.x + copy.dx * board.width) * density + x / zoom).roundToInt(),
                                    ((spot.y + copy.dy * board.height) * density + (y + top) / zoom).roundToInt(),
                                )
                            }
                            .width(size.widthDp.dp),
                    ) {
                        GalleryTile(design, values, size, look, variation, colors) { onOpen(design.id) }
                    }
                }
            }
        }
    }
}

/** One tile's place on a single copy of the board, in dp from its top-left corner. */
private class Spot(val x: Float, val y: Float, val w: Float, val h: Float, val wide: Boolean)

/** One copy of tile [index], [dx] boards across and [dy] down from the first. */
private data class Copy(val index: Int, val dx: Int, val dy: Int)

/** The board: where each tile sits, and the size after which it repeats. */
private class Board(val spots: List<Spot>, val width: Float, val height: Float) {
    /** Every copy of every tile that overlaps a view of [vw] by [vh] dp whose corner is at [left],[top]. */
    fun visible(left: Float, top: Float, vw: Float, vh: Float): List<Copy> {
        if (spots.isEmpty() || width <= 0f || height <= 0f) return emptyList()
        val out = ArrayList<Copy>()
        for ((i, s) in spots.withIndex()) {
            val dx0 = floor((left - s.x - s.w) / width).toInt() + 1
            val dx1 = floor((left + vw - s.x) / width).toInt()
            val dy0 = floor((top - s.y - s.h) / height).toInt() + 1
            val dy1 = floor((top + vh - s.y) / height).toInt()
            for (dx in dx0..dx1) for (dy in dy0..dy1) out += Copy(i, dx, dy)
        }
        return out
    }
}

/**
 * Lays [count] tiles out as a grid with no holes: [BOARD_COLUMNS] squares across, a wide tile
 * taking two. The list's shapes are kept where they fit; where a row would end with a hole, the
 * next square moves up into it, and if the tiles do not fill the last row exactly, squares near
 * the end widen until they do. The same gap runs between every tile and across the seam where the
 * board repeats, so the seam cannot be told from any other gap.
 */
private fun gridBoard(count: Int, square: WidgetSizes.GridSize, wide: WidgetSizes.GridSize): Board {
    if (count == 0) return Board(emptyList(), 0f, 0f)
    val gap = BOARD_GAP.value
    val cell = square.widthDp + gap
    // Each tile's width in squares: the list's shape first.
    val units = IntArray(count) { if (isWide(it)) 2 else 1 }
    // Widen squares from the end until the total fills whole rows.
    var short = (BOARD_COLUMNS - units.sum() % BOARD_COLUMNS) % BOARD_COLUMNS
    for (i in count - 1 downTo 0) {
        if (short == 0) break
        if (units[i] == 1) { units[i] = 2; short-- }
    }
    // Fill each row exactly, pulling a later square forward when a wide tile would overhang.
    val order = (0 until count).toMutableList()
    val rows = ArrayList<List<Int>>()
    while (order.isNotEmpty()) {
        val row = ArrayList<Int>()
        var used = 0
        while (used < BOARD_COLUMNS && order.isNotEmpty()) {
            val pick = order.indexOfFirst { used + units[it] <= BOARD_COLUMNS }
            if (pick < 0) break
            val i = order.removeAt(pick)
            row += i
            used += units[i]
        }
        rows += row
    }
    val tileH = { u: Int -> if (u == 2) wide.heightDp else square.heightDp }
    val rowH = max(square.heightDp, wide.heightDp) + BOARD_CAPTION_H + BOARD_ROW_GAP.value
    val spots = arrayOfNulls<Spot>(count)
    for ((r, row) in rows.withIndex()) {
        var col = 0
        for (i in row) {
            val w = if (units[i] == 2) wide.widthDp else square.widthDp
            spots[i] = Spot(col * cell, r * rowH, w, tileH(units[i]) + BOARD_CAPTION_H, units[i] == 2)
            col += units[i]
        }
    }
    return Board(spots.map { it!! }, BOARD_COLUMNS * cell, ceil(rows.size * rowH))
}

/** Squares across one copy of the board: about two screens' worth. */
private const val BOARD_COLUMNS = 4
/** Between a row's captions and the next row's tiles, as on the list. */
private val BOARD_ROW_GAP = 26.dp
/** Between tiles across, as on the list. */
private val BOARD_GAP = 12.dp
/** A tile's name and size under the widget: the gap above them and one line of text. */
private const val BOARD_CAPTION_H = 34f
private const val MIN_ZOOM = 0.4f
private const val MAX_ZOOM = 1.8f

/** How far below the search bar the soft band fades out, and how soft it is at the top. */
private val UNDER_BAR_FADE = 28.dp
private val UNDER_BAR_BLUR = 22.dp
