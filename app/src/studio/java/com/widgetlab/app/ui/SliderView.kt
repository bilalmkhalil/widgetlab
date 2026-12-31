package com.widgetlab.app.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.util.lerp
import com.itos.coui.scroll.couiVerticalScroll
import com.widgetlab.app.engine.tr
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/**
 * The widgets one at a time, large on the wallpaper as on the Home screen, its neighbours looking in
 * from the sides. Under it every widget as a small picture to jump to, then what this one is, its
 * size and the button that adds it.
 */
@Composable
internal fun WidgetSliderPage(shown: Shown, padding: PaddingValues, doing: Doing, onFind: () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) page@{
    val ctx = LocalContext.current
    val designs = Shelf.all
    val pager = rememberPagerState { designs.size }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val settle = spring<Float>(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)
    var four by rememberSaveable { mutableStateOf(false) }
    val square = remember { sizeOf(ctx, 2, 2) }
    val wide = remember { sizeOf(ctx, 4, 2) }
    WallpaperUnderStatusBar()

    val stage = min(440.dp, maxHeight * 0.5f)
    val head = topInset()
    // As large as the stage lets it be, with the buttons above it and its neighbours beside it.
    val room = stage - head - 92.dp
    val narrow = min(240.dp, room * (square.widthDp / square.heightDp))
    val broad = min(maxWidth - 48.dp, room * (wide.widthDp / wide.heightDp))
    val slide by animateDpAsState(if (four) broad else narrow, spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow), label = "slide")
    val side = ((maxWidth - slide) / 2).coerceAtLeast(0.dp)

    Column(Modifier.fillMaxSize().couiVerticalScroll(rememberScrollState()).padding(bottom = padding.calculateBottomPadding() + BOTTOM_CLEARANCE)) {
        CompositionLocalProvider(LocalWallDrop provides WALL_DROP) {
            Box(Modifier.fillMaxWidth().height(stage).clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)).wallpaperBehind()) {
                HorizontalPager(
                    state = pager,
                    contentPadding = PaddingValues(horizontal = side),
                    beyondViewportPageCount = 1,
                    // One slide per swipe, settling on a soft spring, so a flick never skips past.
                    flingBehavior = PagerDefaults.flingBehavior(state = pager, pagerSnapDistance = PagerSnapDistance.atMost(1), snapAnimationSpec = settle),
                    key = { designs[it].id },
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxSize().padding(top = head + 52.dp, bottom = 16.dp),
                ) { index ->
                    val design = designs[index]
                    val size = if (four) wide else square
                    Box(
                        Modifier.width(slide)
                            .graphicsLayer {
                                // Signed places from the middle: size, height and fade follow the finger.
                                val d = (index - pager.currentPage) - pager.currentPageOffsetFraction
                                val away = abs(d).coerceIn(0f, 1f)
                                val s = lerp(1f, 0.8f, away)
                                scaleX = s
                                scaleY = s
                                translationX = -sign(d) * PULL * density * away
                                alpha = lerp(1f, 0.6f, away)
                            }
                            .clip(RoundedCornerShape(cornerAt(slide, size.widthDp)))
                            .tap(tr("Open {0}", design.title)) {
                                // A tap on a neighbour brings it to the middle; on the middle one, opens it.
                                if (index == pager.currentPage) doing.open(design.id) else scope.launch { pager.animateScrollToPage(index, animationSpec = settle) }
                            },
                    ) {
                        WidgetOnField(design, shown.values, size, shown.look, shown.variation, size.widthDp, cardColor().toArgb(), Modifier.fillMaxWidth(), onWallpaper = true)
                    }
                }
                RoundButton(Glyphs.Search, tr("Search widgets"), Modifier.align(Alignment.TopEnd).padding(top = head + 8.dp, end = EDGE_PAD), onClick = onFind)
            }
        }

        // Every widget there is, the one above with a ring; the row keeps it in the middle.
        val strip = rememberLazyListState()
        val across = this@page.maxWidth
        LaunchedEffect(pager.currentPage) {
            val inset = ((across.value - STRIP) / 2 * density).toInt()
            strip.animateScrollToItem(pager.currentPage, -inset + (EDGE_PAD.value * density).toInt())
        }
        LazyRow(
            Modifier.fillMaxWidth().selectableGroup().padding(top = 16.dp),
            state = strip, contentPadding = PaddingValues(horizontal = EDGE_PAD), horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            itemsIndexed(designs, key = { _, d -> d.id }) { i, d ->
                val on = i == pager.currentPage
                Ringed(
                    on, thumbCorner(STRIP.dp),
                    Modifier.clip(RoundedCornerShape(13.dp)).choice(on) { scope.launch { pager.animateScrollToPage(i, animationSpec = settle) } }
                        .semantics { contentDescription = d.title },
                ) { Thumb(d.id, STRIP.dp) }
            }
        }

        val active = designs[pager.currentPage]
        Column(Modifier.padding(start = TEXT_PAD, end = TEXT_PAD, top = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PageName(active.title, Modifier.weight(1f))
                Words(tr("{0} of {1}", pager.currentPage + 1, designs.size), 12, color = tones().sub)
            }
            Reading(briefOf(active.id))
        }
        Column(Modifier.padding(start = EDGE_PAD, end = EDGE_PAD, top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SizeSwitch(four, Modifier.fillMaxWidth()) { four = it }
            MainButton(tr("Add to Home screen")) { doing.add(active.id, if (four) 4 else 2) }
        }
    }
}

/** How far a page's wallpaper is moved up, which brings the mountain to the middle of the picture. */
internal val WALL_DROP = 190.dp
/** A small picture in the row, and how far a neighbour is drawn in towards the middle. */
private const val STRIP = 48f
private const val PULL = 10f
