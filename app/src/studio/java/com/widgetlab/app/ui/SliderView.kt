package com.widgetlab.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.itos.coui.layout.Item
import com.itos.coui.layout.Group
import com.itos.coui.chip.Chip
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.widgetlab.app.helper.WidgetHelper
import com.widgetlab.app.R
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.model.Brand
import com.widgetlab.app.engine.model.showsLiveData
import com.widgetlab.app.engine.store.DesignRepository
import com.widgetlab.app.widget.WidgetSizes
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import com.itos.coui.text.Text as CouiText
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.tr

/**
 * The widgets as a slider: three in view on a rounded patch of the wallpaper, the middle one the
 * active one, life size and lifted, its neighbours smaller, lower and faded on either side. Size,
 * height and fade follow the finger the whole way and settle on a spring. Three dots sit in a
 * frosted capsule at the foot of the wallpaper, and under it a card says what the active widget
 * is, the sizes it comes in, and adds it to the Home screen.
 */
@Composable
internal fun WidgetSliderPage(
    resumeTick: Int,
    content: PaddingValues,
    inner: PaddingValues,
    colors: CouiPageColors,
    query: String,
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
    // Every slide is the 2x2: one shape keeps the three in view alike, and a 4x2 would leave no
    // room either side for the neighbours.
    val square = remember { WidgetSizes.folderBox(ctx, 2, 2).let { WidgetSizes.GridSize(2, 2, it.first, it.second) } }
    val gallery = remember { WidgetSizes.gallery(ctx) }
    val pager = rememberPagerState { designs.size }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val settle = spring<Float>(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)

    Column(
        Modifier
            .fillMaxSize()
            .consumeWindowInsets(inner)
            .couiVerticalScroll(rememberScrollState())
            .padding(top = content.calculateTopPadding() + 4.dp, bottom = content.calculateBottomPadding() + BOTTOM_CLEARANCE),
    ) {
        if (designs.isEmpty()) return@Column
        // The stage: the wallpaper, pinned to the window as the glass previews read it, so each
        // widget's blur matches the picture around it.
        BoxWithConstraints(
            Modifier
                .padding(horizontal = CouiPageDefaults.horizontalMargin)
                .fillMaxWidth()
                .height(square.heightDp.dp + STAGE_EXTRA)
                .clip(CouiShape(28.dp, 3f))
                .wallpaperBehind(),
        ) {
            val side = ((maxWidth - square.widthDp.dp) / 2).coerceAtLeast(0.dp)
            val lift = SLIDE_LIFT.value * density
            val drop = SLIDE_DROP.value * density
            val pull = SIDE_PULL.value * density
            HorizontalPager(
                state = pager,
                contentPadding = PaddingValues(horizontal = side),
                beyondViewportPageCount = 1,
                // One slide per swipe, settling on a soft spring, so a flick never skips past.
                flingBehavior = PagerDefaults.flingBehavior(
                    state = pager,
                    pagerSnapDistance = PagerSnapDistance.atMost(1),
                    snapAnimationSpec = settle,
                ),
                // A search can shorten the list while the pager still asks after its old slides.
                key = { designs.getOrNull(it)?.id ?: it },
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxSize().padding(bottom = DOTS_ROOM),
            ) { index ->
                val design = designs.getOrNull(index) ?: return@HorizontalPager
                Box(
                    Modifier
                        .width(square.widthDp.dp)
                        .graphicsLayer {
                            // Signed places from the middle: 0 there, -1 / 1 one out. Size,
                            // height, fade and the pull inwards all follow it continuously.
                            val d = (index - pager.currentPage) - pager.currentPageOffsetFraction
                            val away = abs(d).coerceIn(0f, 1f)
                            val s = lerp(1f, SIDE_SCALE, away)
                            scaleX = s
                            scaleY = s
                            translationY = lerp(-lift, drop, away)
                            translationX = -sign(d) * pull * away
                            alpha = lerp(1f, SIDE_ALPHA, away)
                        }
                        .clickable(onClickLabel = tr("Open {0}", design.title)) {
                            // A tap on a neighbour brings it to the middle; on the middle one, opens it.
                            if (index == pager.currentPage) onOpen(design.id)
                            else scope.launch { pager.animateScrollToPage(index, animationSpec = settle) }
                        },
                ) {
                    WidgetOnField(
                        design, values, square, look, variation, square.widthDp, colors.card.toArgb(),
                        Modifier.fillMaxWidth(), onWallpaper = true,
                    )
                }
            }
            SliderDots(
                pager.currentPage, designs.size,
                Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
            )
        }

        val active = designs.getOrNull(pager.currentPage) ?: designs.first()
        val sizes = remember(active, gallery) { sizesFor(active, gallery) }
        val blue = remember { Color(android.graphics.Color.parseColor(Brand.BLUE)) }
        Group(colors = colors) {
            Item(
                title = {
                    CouiText(text = active.title, kind = CouiTextKind.TopBar, color = colors.title, maxLines = 1)
                },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (showsLiveData(active)) LiveMark()
                        CouiText(
                            text = tr("{0} of {1}", pager.currentPage + 1, designs.size),
                            kind = CouiTextKind.ItemValue,
                            color = colors.summary,
                        )
                    }
                },
            )
            // Two lines whatever the text, ending in an ellipsis, so the card does not jump
            // between widgets and a long description is not cut through a line.
            SummaryText(
                active.about, colors,
                minLines = 2,
                maxLines = 2,
                modifier = Modifier.padding(horizontal = CouiPageDefaults.rowPadding),
            )
            // The sizes it comes in; one opens the widget's own page, where they are shown.
            Row(
                Modifier.padding(start = CouiPageDefaults.rowPadding, end = CouiPageDefaults.rowPadding, top = 12.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (size in sizes) Chip(onClick = { onOpen(active.id) }) {
                    CouiText(text = "${size.columns}×${size.rows}", kind = CouiTextKind.Chip)
                }
            }
            GroupButton(tr("Add to Home screen"), CouiButtonStyle.Primary, CouiButtonDefaults.primaryColors(blue)) {
                if (!WidgetHelper.requestPin(ctx, active.id, square.columns)) {
                    toast(ctx, tr("Long-press your Home screen → Widgets → WidgetLab Helper"))
                }
            }
        }
    }
}

/** The blue tr("Live") mark, on a widget that updates every second. */
@Composable
private fun LiveMark() {
    val blue = remember { Color(android.graphics.Color.parseColor(Brand.BLUE)) }
    Row(
        Modifier
            .clip(CouiCapsuleShape)
            .background(blue.copy(alpha = 0.12f))
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.size(6.dp).background(blue, CouiCapsuleShape))
        CouiText(text = tr("Live"), kind = CouiTextKind.GroupTitle, color = blue)
    }
}

/**
 * Three dots, however many slides, in a small frosted capsule on the wallpaper: the first lit on
 * the first slide, the last on the last, the middle one anywhere between. The lit one stretches
 * into a short bar, on a spring, so moving between them reads as one dot sliding over.
 */
@Composable
private fun SliderDots(page: Int, count: Int, modifier: Modifier = Modifier) {
    val lit = when {
        count <= 1 || page <= 0 -> 0
        page >= count - 1 -> 2
        else -> 1
    }
    Row(
        modifier
            .clip(CouiCapsuleShape)
            .background(Color.White.copy(alpha = 0.28f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(DOT_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until minOf(3, count)) {
            val on = i == lit
            val w by animateDpAsState(
                if (on) DOT_LIT_W else DOT_SIZE,
                spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                label = "dot",
            )
            val c by animateColorAsState(
                if (on) Color.White else Color.White.copy(alpha = 0.5f),
                spring(stiffness = Spring.StiffnessMediumLow),
                label = "dotColor",
            )
            Box(Modifier.size(width = w, height = DOT_SIZE).background(c, CouiCapsuleShape))
        }
    }
}

/**
 * Draws the bundled wallpaper behind this box, pinned to the window and one screen wide, the
 * same way the glass previews read it, so the picture around a widget matches the blur in it.
 */
@Composable
internal fun Modifier.wallpaperBehind(): Modifier {
    val wall = ImageBitmap.imageResource(R.drawable.live_preview_wallpaper)
    val view = LocalView.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    return this
        .onGloballyPositioned { origin = it.positionInWindow() }
        .drawBehind {
            val w = view.rootView.width.toFloat().coerceAtLeast(size.width)
            val h = w * WALL_ASPECT
            drawImage(
                wall,
                dstOffset = IntOffset(-origin.x.roundToInt(), -origin.y.roundToInt()),
                dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                filterQuality = FilterQuality.Medium,
            )
            // On a window taller than the picture it carries on mirrored, as under the glass.
            val foot = h.roundToInt() - origin.y.roundToInt()
            if (foot < size.height) scale(1f, -1f, Offset(0f, foot.toFloat())) {
                drawImage(
                    wall,
                    dstOffset = IntOffset(-origin.x.roundToInt(), -origin.y.roundToInt()),
                    dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                    filterQuality = FilterQuality.Medium,
                )
            }
        }
}

/** Room on the stage beyond the widget itself: for the lift, the neighbours' drop and the dots. */
private val STAGE_EXTRA = 118.dp
/** Kept clear at the stage's foot for the dots. */
private val DOTS_ROOM = 30.dp
/** How far the middle slide rises, and how far its neighbours sit below the centre line. */
private val SLIDE_LIFT = 10.dp
private val SLIDE_DROP = 14.dp
/** How far a neighbour is drawn in towards the middle, so less of it is cut off by the edge. */
private val SIDE_PULL = 14.dp
private const val SIDE_SCALE = 0.72f
private const val SIDE_ALPHA = 0.75f
private val DOT_SIZE = 6.dp
private val DOT_LIT_W = 18.dp
private val DOT_GAP = 6.dp
