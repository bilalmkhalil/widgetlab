package com.widgetlab.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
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
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.text.Text as CouiText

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
    val designs = remember(all, query) {
        if (query.isBlank()) all
        else all.filter {
            it.name.contains(query, ignoreCase = true) || it.description.contains(query, ignoreCase = true)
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
            .padding(top = content.calculateTopPadding() + 4.dp, bottom = content.calculateBottomPadding() + BOTTOM_CLEARANCE)
            .padding(horizontal = CouiPageDefaults.rowPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (designs.isEmpty()) return@Column
        // The stage: the wallpaper, pinned to the window as the glass previews read it, so each
        // widget's blur matches the picture around it.
        BoxWithConstraints(
            Modifier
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
                key = { designs[it].id },
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxSize().padding(bottom = DOTS_ROOM),
            ) { index ->
                val design = designs[index]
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
                        .clickable(onClickLabel = "Open ${design.name}") {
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
        Column(
            Modifier
                .fillMaxWidth()
                .clip(CouiShape(24.dp, 3f))
                .background(colors.card)
                .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.Text(
                    active.name,
                    color = colors.title,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                )
                if (showsLiveData(active)) LiveMark()
                CouiText(
                    text = "${pager.currentPage + 1} of ${designs.size}",
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
            }
            // Two lines whatever the text, ending in an ellipsis, so the card does not jump
            // between widgets and a long description is not cut through a line.
            androidx.compose.material3.Text(
                active.description,
                color = colors.summary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                minLines = 2,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            // One line always: a chip never breaks, and a long list scrolls rather than wraps.
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (size in sizes) {
                    androidx.compose.material3.Text(
                        "${size.columns}×${size.rows}",
                        color = colors.title,
                        fontSize = 13.sp,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .clip(CouiCapsuleShape)
                            .background(colors.background)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
            CouiButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (!WidgetHelper.requestPin(ctx, active.id, square.columns)) {
                        toast(ctx, "Long-press your Home screen → Widgets → WidgetLab Helper")
                    }
                },
                style = CouiButtonStyle.Primary,
            ) {
                CouiText(text = "Add to Home screen", kind = CouiTextKind.Button)
            }
        }
    }
}

/** The blue "Live" mark, on a widget that updates every second. */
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
        androidx.compose.material3.Text("Live", color = blue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
