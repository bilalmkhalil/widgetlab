package com.widgetlab.app.ui

import android.os.Build
import com.itos.coui.theme.CouiTheme
import com.itos.coui.layout.Item
import com.itos.coui.layout.Group
import com.itos.coui.layout.Divider
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.segmentbutton.SegmentedControl
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.shape.CouiShape
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.widgetlab.app.helper.WidgetHelper
import kotlinx.coroutines.launch
import kotlin.math.abs
import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.toArgb
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.text.CouiTextKind
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.GlassVariation
import com.widgetlab.app.engine.WidgetLook
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.model.showsLiveData
import com.widgetlab.app.engine.model.WidgetDesign
import com.widgetlab.app.engine.render.WallpaperPalette
import com.widgetlab.app.engine.render.WidgetRenderer
import com.widgetlab.app.engine.store.DesignRepository
import com.widgetlab.app.widget.WidgetSizes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.text.Text as CouiText
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.tr

/** The gap between tiles, and the breathing room around a widget inside its tile. */
private val GAP = 12.dp

/**
 * Down the page the gaps are wider than across it, and deliberately so. A caption belongs to the
 * preview above it, so it sits close to that one and well clear of the next -- at an equal gap
 * either side it reads as floating between the two. ROW_GAP is the clear side, CAPTION_GAP the
 * close one.
 */
private val ROW_GAP = 26.dp
private val CAPTION_GAP = 10.dp

/** Room under the search bar, which otherwise sits straight on the first row of widgets. */
private val TOP_GAP = 18.dp

/** How tall a tile's preview may get before the widget is scaled down to fit. */

/**
 * Which tiles run the full width.
 *
 * Every design here has a layout for every size class, so nothing in the data decides this. Two
 * square tiles then one wide one gives the page the rhythm of a Home screen rather than a plain
 * two-column list, and it shows each design at both shapes as you scroll.
 */
internal fun isWide(index: Int) = index % 3 == 2

/** Found by what it is called and what it says, in the language on screen or in English. */
internal fun WidgetDesign.matches(query: String) =
    listOf(title, about, name, description).any { it.contains(query, ignoreCase = true) }

/**
 * The home page: the whole gallery as tiles, each one the real widget drawn by the engine over a
 * stand-in wallpaper, at the size it would really be. Tapping a tile opens that design's sizes.
 */
/**
 * Reads every value once, then keeps reading while [live] -- a chart of the last few minutes
 * only fills in if somebody keeps asking. One second is the preview's own beat; a placed widget
 * is slower, since this only runs while the page is actually on screen.
 */
internal suspend fun liveValues(ctx: Context, live: Boolean, cities: Boolean = false, onValues: (Map<String, String>) -> Unit) {
    while (true) {
        onValues(withContext(Dispatchers.Default) { WidgetHelper.values(ctx, cities) })
        if (!live) return
        delay(1_000L)
    }
}

@Composable
internal fun WidgetGalleryPage(
    resumeTick: Int,
    scroll: LazyGridState,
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
    val sizes = remember { WidgetSizes.gallery(ctx) }
    val look = remember(resumeTick) { AppSettings.look(ctx) }
    val variation = remember(resumeTick) { AppSettings.variation(ctx) }
    val square = remember(sizes) { sizes.firstOrNull { it.columns == 2 && it.rows == 2 } ?: sizes.first() }
    val wide = remember(sizes) { sizes.filter { it.rows == 2 }.maxByOrNull { it.columns } ?: square }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize().consumeWindowInsets(inner),
        state = scroll,
        contentPadding = PaddingValues(
            start = CouiPageDefaults.rowPadding,
            end = CouiPageDefaults.rowPadding,
            top = content.calculateTopPadding() + TOP_GAP,
            bottom = content.calculateBottomPadding() + BOTTOM_CLEARANCE,
        ),
        horizontalArrangement = Arrangement.spacedBy(GAP),
        verticalArrangement = Arrangement.spacedBy(ROW_GAP),
        overscrollEffect = rememberCouiOverscrollEffect(),
    ) {
        itemsIndexed(
            designs,
            key = { _, d -> d.id },
            span = { i, _ -> GridItemSpan(if (isWide(i)) 2 else 1) },
        ) { i, design ->
            GalleryTile(
                design = design,
                values = values,
                size = if (isWide(i)) wide else square,
                look = look,
                variation = variation,
                colors = colors,
            ) { onOpen(design.id) }
        }
    }
}

@Composable
internal fun GalleryTile(
    design: WidgetDesign,
    values: Map<String, String>,
    size: WidgetSizes.GridSize,
    look: WidgetLook,
    variation: GlassVariation,
    colors: CouiPageColors,
    onOpen: () -> Unit,
) {
    Column(Modifier.clickable(onClickLabel = tr("Open {0}", design.title), onClick = onOpen)) {
        WidgetOnField(design, values, size, look, variation, size.widthDp, colors.card.toArgb(), Modifier.fillMaxWidth(), onWallpaper = true)
        Spacer(Modifier.height(CAPTION_GAP))
        Row(verticalAlignment = Alignment.CenterVertically) {
            // fill = false so a short name keeps the size tight beside it rather than pushing
            // it to the far edge; a long one still gets the whole row and ellipsises.
            CouiText(
                text = design.title,
                kind = CouiTextKind.ItemTitle,
                color = colors.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(8.dp))
            CouiText(
                text = "${size.columns}×${size.rows}",
                kind = CouiTextKind.ItemValue,
                color = colors.summary,
                maxLines = 1,
            )
        }
    }
}

/**
 * One design, in the layout of a store's item page: the widget large at the top on the wallpaper,
 * a slider through every size it comes in, a picker to try it in each widget look, and below, on a
 * card that overlaps the picture, its name, what it shows, its sizes and the Add button pinned to
 * the foot of the screen.
 *
 * The size on show is the one that is added: the launcher's pop-up pictures it and places it so.
 */
@Composable
internal fun DesignDetailPage(
    designId: String,
    resumeTick: Int,
    content: PaddingValues,
    inner: PaddingValues,
    colors: CouiPageColors,
) {
    val ctx = LocalContext.current
    // Some come in styles, each drawn by a design of its own; every other widget is just itself.
    var chosen by rememberSaveable(designId) { mutableStateOf(designId) }
    val design = remember(chosen) { DesignRepository.find(ctx, chosen) }
    // Always re-read here, as on the home page (which always has a live design on it): the
    // CPU test alone left System, memory and the rest frozen on their first reading.
    val live = true
    // Only this style has the cities sent for their weather, so only on its page are they asked about.
    val cities = chosen == Presets.WEATHER_CLOCK_TWO_ID
    val values by produceState(emptyMap<String, String>(), resumeTick, designId, live, cities) {
        liveValues(ctx, live, cities) { value = it }
    }
    val sizes = remember { WidgetSizes.gallery(ctx) }
    val own = remember(design, sizes) { sizesFor(design, sizes) }
    val saved = remember(resumeTick) { AppSettings.look(ctx) }
    // The look tried on this page: starts at the one in Settings, and changes only the preview,
    // never the saved choice.
    var look by rememberSaveable(saved) { mutableStateOf(saved) }
    val variation = remember(resumeTick) { AppSettings.variation(ctx) }
    // Opens on the 2x2, the shape the gallery shows.
    val start = remember(own) { own.indexOfFirst { it.columns == 2 && it.rows == 2 }.coerceAtLeast(0) }
    val pager = rememberPagerState(initialPage = start) { own.size }
    val scope = rememberCoroutineScope()
    val blue = remember { Color(android.graphics.Color.parseColor(com.widgetlab.app.engine.model.Brand.BLUE)) }
    val settle = spring<Float>(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)
    val heroBackdrop = rememberCouiBackdrop()
    // Its own renderer: COUI renderers are never shared between surfaces.
    val switchRenderer = remember { if (Build.VERSION.SDK_INT >= 34) runCatching { CouiFloatingRenderer.standalone() }.getOrNull() else null }

    // Today's weather needs the phone's approximate location; asked for here, on its own page,
    // where it is plain what it is for.
    val wantsLocation = design.id in WANTS_LOCATION
    var located by remember(resumeTick) { mutableStateOf(WidgetHelper.holds(ctx, Manifest.permission.ACCESS_COARSE_LOCATION)) }
    val askLocation = rememberLauncherForActivityResult(WidgetHelper.Ask()) { granted ->
        located = granted
        if (granted) scope.launch { WidgetHelper.granted(ctx) }
    }

    fun add() {
        if (!WidgetHelper.requestPin(ctx, design.id, own[pager.currentPage].columns)) {
            toast(ctx, tr("Long-press your Home screen → Widgets → WidgetLab Helper"))
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .consumeWindowInsets(inner)
                .couiVerticalScroll(rememberScrollState())
                .padding(top = content.calculateTopPadding() + 4.dp),
        ) {
            // The picture, under the page's own header: the widget on the wallpaper, one size
            // per slide, on a rounded panel like the slider's.
            Box(
                Modifier
                    .padding(horizontal = CouiPageDefaults.horizontalMargin)
                    .fillMaxWidth()
                    .height(HERO_HEIGHT)
                    .clip(CouiShape(28.dp, 3f)),
            ) {
                // The wallpaper on its own layer, recorded so the look switch over it can blur
                // and refract what lies under it.
                Box(Modifier.matchParentSize().couiBackdrop(heroBackdrop).wallpaperBehind())
                HorizontalPager(
                    state = pager,
                    flingBehavior = PagerDefaults.flingBehavior(
                        state = pager,
                        pagerSnapDistance = PagerSnapDistance.atMost(1),
                        snapAnimationSpec = settle,
                    ),
                    key = { "${own[it].columns}x${own[it].rows}" },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 20.dp, bottom = 76.dp),
                ) { index ->
                    val size = own[index]
                    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        // Life size where it fits; a wide one on a narrow screen shrinks to the margins.
                        val fit = minOf(1f, (maxWidth.value - 32f) / size.widthDp, maxHeight.value / size.heightDp)
                        Box(
                            Modifier
                                .width((size.widthDp * fit).dp)
                                .graphicsLayer {
                                    // The slide out shrinks and fades a little as the next comes in.
                                    val away = abs((index - pager.currentPage) - pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                                    val k = 1f - 0.12f * away
                                    scaleX = k
                                    scaleY = k
                                    alpha = 1f - 0.5f * away
                                }
                                .clickable(onClickLabel = tr("Add {0}", design.title)) { add() },
                        ) {
                            WidgetOnField(
                                design, values, size, look, variation, size.widthDp, colors.card.toArgb(),
                                Modifier.fillMaxWidth(),
                                onWallpaper = true,
                            )
                        }
                    }
                }
                // Try it in each widget look, on the wallpaper as on the Home screen.
                // COUI's segmented switch, as glass on the wallpaper; filled below Android 14 or if
                // the glass renderer could not start, in its light colours to read on the picture.
                val glass = Build.VERSION.SDK_INT >= 34 && switchRenderer != null
                SegmentedControl(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 16.dp).fillMaxWidth(),
                    // "Dynamic Color" in full does not fit a third of the picture.
                    labels = WidgetLook.entries.map { it.short },
                    selectedIndex = look.ordinal,
                    onSelected = { look = WidgetLook.entries[it] },
                    backdrop = if (glass) heroBackdrop else null,
                    renderer = if (glass) switchRenderer else null,
                    dark = glass && CouiTheme.isDark,
                    containerColor = Color.White.copy(alpha = 0.6f),
                )
            }

            // The card: what it shows and the sizes it comes in. Its name is the page's title.
            Group(colors = colors) {
                Description(design.about, colors)
                // The sizes, in step with the slider: pick one to slide to it.
                if (own.size > 1) SegmentedControl(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = CouiPageDefaults.rowPadding, end = CouiPageDefaults.rowPadding, top = 6.dp, bottom = 16.dp),
                    labels = own.map { "${it.columns}×${it.rows}" },
                    selectedIndex = pager.currentPage.coerceIn(own.indices),
                    onSelected = { i -> scope.launch { pager.animateScrollToPage(i, animationSpec = settle) } },
                ) else {
                    Divider()
                    Item(title = { TitleText(tr("Size"), colors) }, trailing = {
                        CouiText(text = "${own[0].columns}×${own[0].rows}", kind = CouiTextKind.ItemValue, color = colors.summary)
                    })
                }
                if (wantsLocation && !located) {
                    Divider()
                    Note(
                        when (design.id) {
                            "hours" -> tr("The forecast needs your location")
                            "day_arc" -> tr("The weather and sunrise need your location")
                            // The sizes on this page have none.
                            "clock_roman" -> tr("At 4×1 it shows the weather, which needs your location")
                            else -> tr("The weather needs your location")
                        },
                        tr("It is rounded to about a kilometre and sent to Open-Meteo, a free weather service, about " +
                            "every five minutes while the screen is on.") + " " +
                            if (design.id == Presets.WEATHER_CLOCK_TWO_ID) tr("The two cities are sent too, and nothing else.") else tr("Nothing else is sent."),
                        colors,
                    )
                    GroupButton(tr("Allow approximate location")) { WidgetHelper.ask(ctx, askLocation, Manifest.permission.ACCESS_COARSE_LOCATION) }
                }
                if (design.id == "day_arc") {
                    Divider()
                    LinkRow(tr("Design inspired by"), tr("@visualexplr on X"), colors) {
                        runCatching {
                            ctx.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(TODAY_CREDIT_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }
                }
            }
            Presets.stylesOf(designId)?.let { StyleCard(it, chosen, own[start], colors) { id -> chosen = id } }
            BoardOptionsCard(chosen, resumeTick, colors)
            // Room under the card for the Add button, which floats over the page.
            Spacer(Modifier.height(inner.calculateBottomPadding() + 92.dp))
        }

        // Add, pinned to the foot of the screen. COUI's own button, which leans after the finger
        // that holds it. No shadow: one set from here would stay behind while the button moves.
        CouiButton(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = inner.calculateBottomPadding() + 20.dp)
                .height(56.dp),
            onClick = { add() },
            style = CouiButtonStyle.Primary,
            colors = CouiButtonDefaults.primaryColors(blue),
            contentPadding = PaddingValues(horizontal = 30.dp),
        ) {
            Icon(imageVector = CouiIcons.Filled.AddCircle, contentDescription = null, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            CouiText(text = tr("Add to Home screen"), kind = CouiTextKind.Button)
        }
    }
}

/** The widgets that show the weather where the phone is. */
private val WANTS_LOCATION = setOf(
    "day_arc", "hours", "clock_weather", "clock_marks", "clock_roman", "weather_clock", Presets.WEATHER_CLOCK_TWO_ID, "weather_clock_sky",
)

/** The picture panel's height. */
private val HERO_HEIGHT = 340.dp

/**
 * A widget at life size, on the page's own background.
 *
 * With [onWallpaper] (the home page and a design's own page) a Live Blur widget sits on the
 * bundled wallpaper, blurred under the glass, the same picture the Settings preview uses, so it
 * shows what the material does over a real picture. Without it the tint and glow sit on the page
 * colour.
 */
@Composable
internal fun WidgetOnField(
    design: WidgetDesign,
    values: Map<String, String>,
    size: WidgetSizes.GridSize,
    look: WidgetLook,
    variation: GlassVariation,
    flushWidthDp: Float,
    cardColor: Int,
    modifier: Modifier = Modifier,
    onWallpaper: Boolean = false,
    palette: WallpaperPalette = AppSettings.palette(LocalContext.current),
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current.density
    val dark = isSystemInDarkTheme()
    val seeThrough = look == WidgetLook.LIVE_BLUR
    // On Live Blur the card is painted INSIDE the bitmap, under the glass, rather than behind
    // the composable: the widget's outline is ColorOS's smooth corner, not a circular arc, so a
    // Compose shape behind it would not meet the same edge. Step 1 of the renderer fills this,
    // step 1b lays the glass over it, and the final clip rounds both at once.
    val tile = remember(look, dark, cardColor, palette) {
        if (look == WidgetLook.LIVE_BLUR) cardColor else AppSettings.tones(ctx, look, dark, palette)?.tile ?: AppSettings.tileColor(ctx, look, dark)
    }
    val tones = AppSettings.tones(ctx, look, dark, palette)
    val glass = if (seeThrough) variation.specFor(ctx) else null
    // On the home page a Live Blur preview sits on the same wallpaper as the Settings preview,
    // blurred under the glass, instead of on the card's colour.
    val wallpaper = onWallpaper && seeThrough
    BoxWithConstraints(modifier) {
        // One scale per page, set by the caller: whichever width it names is the one that reaches
        // the page margins exactly, and every other size is drawn against that same ruler. On the
        // grid that is this tile's own widget, so previews sit flush left and right with no slack
        // around them; on a design's page it is the widest size, so the rest stay honestly smaller.
        val scale = maxWidth.value / flushWidthDp
        // Drawn off the main thread: a full-width preview is a big bitmap.
        val mask = remember(size, scale, wallpaper, density) {
            if (!wallpaper) null else glassMask(
                (size.widthDp * density * scale).roundToInt(),
                (size.heightDp * density * scale).roundToInt(),
                com.widgetlab.app.engine.render.LAUNCHER_BLUR_CORNER_DP * density * scale,
            )
        }
        val bmp by produceState<ImageBitmap?>(null, design, values, size, dark, tile, tones, glass, scale, wallpaper) {
            value = withContext(Dispatchers.Default) {
                WidgetRenderer.render(
                    ctx, design, size.widthDp, size.heightDp, density * scale, values,
                    tile = !wallpaper, dark = dark, blur = seeThrough, tileColor = tile, glass = glass, tones = tones,
                    // The preview card is white in light mode, so blurred content has to ink
                    // itself dark or it vanishes into it. On the wallpaper it inks as it does
                    // on the Home screen.
                    onLight = !dark && !wallpaper,
                ).asImageBitmap()
            }
        }
        Box(
            Modifier.fillMaxWidth().height((size.heightDp * scale).dp),
            contentAlignment = Alignment.Center,
        ) {
            // The lit edge is in the bitmap (see ContourGlow), on the same corner the launcher
            // clips the blur to, so the preview needs nothing of its own.
            if (mask != null) {
                WallpaperUnderGlass(mask, Modifier.size((size.widthDp * scale).dp, (size.heightDp * scale).dp))
            }
            bmp?.let { WidgetImage(it, size.widthDp, size.heightDp, scale) }
        }
    }
}

/** Where the Today widget's sky-dial design came from, credited at the foot of its page. */
private const val TODAY_CREDIT_URL = "https://x.com/visualexplr/status/2130292268028641687"

/** The sizes a design is shown at: every size there is, less any it has no drawing for. */
internal fun sizesFor(design: WidgetDesign, sizes: List<WidgetSizes.GridSize>): List<WidgetSizes.GridSize> =
    when (design.id) {
        // Too small for the moon.
        "moon_phase" -> sizes.filter { it.rows > 1 || it.columns > 2 }
        else -> sizes
    }
