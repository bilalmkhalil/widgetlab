package com.widgetlab.app.ui

import com.itos.coui.layout.CouiPageDefaults
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.widgetlab.app.engine.phrase
import com.widgetlab.app.engine.tr
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * How the WidgetLab page lays the widgets out. [LIST] goes through them by what they are about;
 * [CANVAS] is a board you drag around in any direction and pinch to zoom, one tile per design, that
 * repeats without end; [SLIDER] shows one at a time, large on the wallpaper. The view button opens a
 * menu with all three.
 */
enum class ViewMode(private val english: String) {
    LIST(phrase("List")), CANVAS(phrase("Canvas")), SLIDER(phrase("Slider"));

    val label: String get() = tr(english)
}

/** One place on the board, [c] tiles across and [r] down from the first. */
private data class Cell(val c: Int, val r: Int)

/**
 * The widgets as an endless board. Every row goes on where the one above it is about a third of the
 * way through, so there is never a hole and never the same widget beside itself, however many there
 * are. A tap picks one out, and the card at the foot says what it is and adds it.
 */
@Composable
internal fun WidgetCanvasPage(shown: Shown, shelf: Shelf?, padding: PaddingValues, doing: Doing) {
    val ctx = LocalContext.current
    val designs = Shelf.of(shelf)
    val square = remember { sizeOf(ctx, 2, 2) }
    val stepX = square.widthDp + BOARD_GAP
    val stepY = square.heightDp + BOARD_GAP
    val shift = remember(designs) { (designs.size * 0.38f).roundToInt().coerceAtLeast(1) }
    fun at(cell: Cell) = designs[Math.floorMod(cell.c + cell.r * shift, designs.size)]

    // How far the board has been dragged, in px, and how far it is zoomed. Unbounded: it repeats in
    // every direction, so there is no edge to stop at.
    var x by remember { mutableFloatStateOf(0f) }
    var y by remember { mutableFloatStateOf(0f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var view by remember { mutableStateOf(IntSize.Zero) }
    var picked by remember { mutableStateOf(Cell(0, 0)) }
    var four by rememberSaveable { mutableStateOf(false) }
    val density = LocalDensity.current.density
    val slop = LocalViewConfiguration.current.touchSlop
    val scope = rememberCoroutineScope()
    var fling by remember { mutableStateOf<Job?>(null) }
    // The part of the page that is free: under the chips and over the card.
    val top = padding.calculateTopPadding().value * density
    val foot = (padding.calculateBottomPadding().value + CARD_ROOM) * density

    /** Where the board has to be for [cell] to sit in the middle of the free part. */
    fun middle(cell: Cell): Pair<Float, Float> {
        val k = density * zoom
        return (view.width - square.widthDp * k) / 2f - cell.c * stepX * k to
            top + ((view.height - top - foot) - square.heightDp * k) / 2f - cell.r * stepY * k
    }
    // It starts, and starts again with another shelf, on the first widget.
    LaunchedEffect(shelf, view != IntSize.Zero) {
        picked = Cell(0, 0)
        middle(picked).let { x = it.first; y = it.second }
    }

    // The tiles to draw: only those in view are composed.
    val visible by remember(designs, view, density) {
        derivedStateOf {
            val k = density * zoom
            val out = ArrayList<Cell>()
            if (view != IntSize.Zero) for (r in floor(-y / k / stepY).toInt()..floor((view.height - y) / k / stepY).toInt())
                for (c in floor(-x / k / stepX).toInt()..floor((view.width - x) / k / stepX).toInt()) out += Cell(c, r)
            out
        }
    }

    Box(
        Modifier
            .fillMaxSize()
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
                            y = c.y - (c.y - y) * (new / old)
                            zoom = new
                            x += pan.x
                            y += pan.y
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
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = zoom
                scaleY = zoom
                transformOrigin = TransformOrigin(0f, 0f)
            },
        ) {
            for (cell in visible) key(cell, designs) {
                val design = at(cell)
                val on = cell == picked
                Box(
                    Modifier
                        .offset { IntOffset((cell.c * stepX * density + x / zoom).roundToInt(), (cell.r * stepY * density + y / zoom).roundToInt()) }
                        .width(square.widthDp.dp),
                ) {
                    WidgetOnField(
                        design, shown.values, square, shown.look, shown.variation, square.widthDp, cardColor().toArgb(),
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                            .tap(if (on) tr("Open {0}", design.title) else tr("Choose {0}", design.title)) {
                                if (on) return@tap doing.open(design.id)
                                picked = cell
                                fling?.cancel()
                                // It comes to the middle, out from under the chips or the card.
                                fling = scope.launch {
                                    val (toX, toY) = middle(cell)
                                    val (fromX, fromY) = x to y
                                    Animatable(0f).animateTo(1f, spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) {
                                        x = fromX + (toX - fromX) * value
                                        y = fromY + (toY - fromY) * value
                                    }
                                }
                            }
                            .semantics { contentDescription = design.title; selected = on },
                        onWallpaper = true,
                    )
                    // Drawn over the gap round the tile, so nothing makes room for it.
                    if (on) Box(Modifier.matchParentSize().ring())
                }
            }
        }
        PickedCard(at(picked).id, four, { four = it }, doing, Modifier.align(Alignment.BottomCenter).padding(bottom = padding.calculateBottomPadding() + 8.dp))
    }
}

@Composable
private fun Modifier.ring(): Modifier {
    val out = 6.dp
    return bleedAll(out).border(3.dp, tones().blue, RoundedCornerShape(BOARD_CORNER.dp + out))
}

/** What the picked widget is, and the button that adds it at the size chosen here. */
@Composable
private fun PickedCard(id: String, four: Boolean, onFour: (Boolean) -> Unit, doing: Doing, modifier: Modifier) {
    val design = com.widgetlab.app.engine.model.Presets.find(id) ?: return
    val shape = CouiPageDefaults.shape
    Card(
        modifier.padding(horizontal = EDGE_PAD).shadow(16.dp, shape, ambientColor = Color(0x661A3050), spotColor = Color(0x661A3050)),
    ) { Column(
        Modifier.fillMaxWidth()
            // A drag that begins here is not one of the board.
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(false).consume() } }
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                PartName(design.title)
                Words(briefOf(id), 12, color = tones().sub, maxLines = 2)
            }
            RoundButton(Glyphs.Next, tr("Open {0}", design.title), fill = tones().fill) { doing.open(id) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SizeSwitch(four, Modifier.width(152.dp), onFour)
            MainButton(tr("Add"), Modifier.weight(1f)) { doing.add(id, if (four) 4 else 2) }
        }
    } }
}

private const val BOARD_GAP = 12f
private const val BOARD_CORNER = 22f
/** What the card at the foot takes of the page. */
private const val CARD_ROOM = 160f
private const val MIN_ZOOM = 0.4f
private const val MAX_ZOOM = 1.8f
