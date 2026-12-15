package com.widgetlab.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.widgetlab.app.engine.data.WeatherProvider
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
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
import com.widgetlab.app.engine.data.DataRegistry
import com.widgetlab.app.engine.model.showsLiveData
import com.widgetlab.app.engine.model.WidgetDesign
import com.widgetlab.app.engine.render.WidgetRenderer
import com.widgetlab.app.engine.store.DesignRepository
import com.widgetlab.app.widget.WidgetSizes
import com.widgetlab.app.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.text.Text as CouiText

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
private fun isWide(index: Int) = index % 3 == 2

/**
 * The home page: the whole gallery as tiles, each one the real widget drawn by the engine over a
 * stand-in wallpaper, at the size it would really be. Tapping a tile opens that design's sizes.
 */
/**
 * Reads every value once, then keeps reading while [live] -- a chart of the last few minutes
 * only fills in if somebody keeps asking. One second is the preview's own beat; a placed widget
 * is slower, since this only runs while the page is actually on screen.
 */
private suspend fun liveValues(ctx: Context, live: Boolean, onValues: (Map<String, String>) -> Unit) {
    while (true) {
        onValues(withContext(Dispatchers.Default) { DataRegistry.collect(ctx) })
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
    val designs = remember(all, query) {
        if (query.isBlank()) all
        else all.filter {
            it.name.contains(query, ignoreCase = true) || it.description.contains(query, ignoreCase = true)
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
private fun GalleryTile(
    design: WidgetDesign,
    values: Map<String, String>,
    size: WidgetSizes.GridSize,
    look: WidgetLook,
    variation: GlassVariation,
    colors: CouiPageColors,
    onOpen: () -> Unit,
) {
    Column(Modifier.clickable(onClickLabel = "Open ${design.name}", onClick = onOpen)) {
        WidgetOnField(design, values, size, look, variation, size.widthDp, colors.card.toArgb(), Modifier.fillMaxWidth(), onWallpaper = true)
        Spacer(Modifier.height(CAPTION_GAP))
        Row(verticalAlignment = Alignment.CenterVertically) {
            // fill = false so a short name keeps the size tight beside it rather than pushing
            // it to the far edge; a long one still gets the whole row and ellipsises.
            CouiText(
                text = design.name,
                kind = CouiTextKind.ItemTitle,
                color = colors.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(8.dp))
            CouiText(
                text = "${size.columns} × ${size.rows}",
                kind = CouiTextKind.ItemSummary,
                color = colors.summary,
                maxLines = 1,
            )
        }
    }
}

/**
 * One design at every size it can be put at -- what you get after tapping a tile.
 *
 * The launcher, not the app, decides how big a pinned widget lands, so these are previews rather
 * than choices: they show what the design does with each shape before you add it.
 */
@Composable
internal fun DesignDetailPage(
    designId: String,
    resumeTick: Int,
    scroll: LazyListState,
    content: PaddingValues,
    inner: PaddingValues,
    colors: CouiPageColors,
) {
    val ctx = LocalContext.current
    val design = remember(designId) { DesignRepository.find(ctx, designId) }
    // Always re-read here, as on the home page (which always has a live design on it): the
    // CPU test alone left System, memory and the rest frozen on their first reading.
    val live = true
    val values by produceState(emptyMap<String, String>(), resumeTick, designId, live) {
        liveValues(ctx, live) { value = it }
    }
    val sizes = remember { WidgetSizes.gallery(ctx) }
    val own = remember(design, sizes) {
        when (design.id) {
            // Too small for the moon.
            "moon_phase" -> sizes.filter { it.rows > 1 || it.columns > 2 }
            // The battery ribbon is built for two rows, which is also as tall as the launcher
            // will let a widget be resized. Offering a 4x3 here would be offering a size you
            // could pick and never place.
            "battery_zones" -> sizes.filter { it.rows <= 2 }
            // The sky dial is drawn for one and two rows; taller, the band would float in space.
            "day_arc" -> sizes.filter { it.rows <= 2 }
            // Drawn up to 4x2 and no further.
            "system_stats" -> sizes.filter { it.rows <= 2 }
            else -> sizes
        }
    }
    val look = remember(resumeTick) { AppSettings.look(ctx) }
    val variation = remember(resumeTick) { AppSettings.variation(ctx) }
    // The widest size this design offers sets the ruler for the whole page.
    val widest = remember(own) { own.maxOf { it.widthDp } }

    // Today's weather needs the phone's approximate location; asked for here, on its own page,
    // where it is plain what it is for.
    val wantsLocation = design.id == "day_arc"
    var located by remember(resumeTick) { mutableStateOf(WeatherProvider.hasPermission(ctx)) }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        located = granted
        if (granted) WeatherProvider.refreshIfEmpty(ctx)
    }

    fun add() {
        if (!WidgetUpdater.requestPin(ctx, design.id)) {
            toast(ctx, "Long-press your Home screen → Widgets → WidgetLab")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().consumeWindowInsets(inner),
        state = scroll,
        contentPadding = PaddingValues(
            start = CouiPageDefaults.rowPadding,
            end = CouiPageDefaults.rowPadding,
            top = content.calculateTopPadding() + TOP_GAP,
            bottom = content.calculateBottomPadding() + BOTTOM_CLEARANCE,
        ),
        verticalArrangement = Arrangement.spacedBy(ROW_GAP),
        overscrollEffect = rememberCouiOverscrollEffect(),
    ) {
        item(key = "about") {
            Column {
                CouiText(text = design.description, kind = CouiTextKind.ItemSummary, color = colors.summary)
                Spacer(Modifier.height(CAPTION_GAP + 8.dp))
                CouiButton(
                    modifier = Modifier.fillMaxWidth(),
                    text = "Add to Home screen",
                    onClick = { add() },
                    style = CouiButtonStyle.Primary,
                )
            }
        }
        if (wantsLocation && !located) {
            item(key = "location") {
                Column {
                    CouiText(
                        text = "The weather, humidity, air quality and real sunrise and sunset need your " +
                            "approximate location. It goes to Open-Meteo, a free weather service, about " +
                            "every half hour, rounded to about a kilometre. Nothing else is sent.",
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                    Spacer(Modifier.height(CAPTION_GAP + 8.dp))
                    CouiButton(
                        modifier = Modifier.fillMaxWidth(),
                        text = "Allow approximate location",
                        onClick = { askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION) },
                        style = CouiButtonStyle.Secondary,
                    )
                }
            }
        }
        items(own, key = { "${it.columns}x${it.rows}" }) { size ->
            Column(Modifier.clickable(onClickLabel = "Add ${design.name}") { add() }) {
                WidgetOnField(design, values, size, look, variation, widest, colors.card.toArgb(), Modifier.fillMaxWidth(), onWallpaper = true)
                Spacer(Modifier.height(CAPTION_GAP))
                CouiText(
                    text = "${size.columns} × ${size.rows}",
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
            }
        }
        if (design.id == "day_arc") {
            item(key = "credit") {
                // Titled like the sizes above it; the link alone is the tap target, in the
                // brand blue so it reads as one.
                Column {
                    CouiText(text = "Credit", kind = CouiTextKind.ItemTitle, color = colors.title)
                    Spacer(Modifier.height(CAPTION_GAP))
                    CouiText(
                        text = "Design inspired by a post from @visualexplr on X.",
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                    CouiText(
                        text = TODAY_CREDIT_URL.removePrefix("https://"),
                        kind = CouiTextKind.ItemSummary,
                        color = androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(com.widgetlab.app.engine.model.Brand.BLUE)),
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .clickable(onClickLabel = "Open the post on X") {
                                runCatching {
                                    ctx.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(TODAY_CREDIT_URL))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            },
                    )
                }
            }
        }
    }
}

/**
 * A widget at life size, on the page's own background.
 *
 * With [onWallpaper] (the home page and a design's own page) a Live Blur widget sits on the
 * bundled wallpaper, blurred under the glass, the same picture the Settings preview uses, so it
 * shows what the material does over a real picture. Without it the tint and glow sit on the page
 * colour.
 */
@Composable
private fun WidgetOnField(
    design: WidgetDesign,
    values: Map<String, String>,
    size: WidgetSizes.GridSize,
    look: WidgetLook,
    variation: GlassVariation,
    flushWidthDp: Float,
    cardColor: Int,
    modifier: Modifier = Modifier,
    onWallpaper: Boolean = false,
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current.density
    val dark = isSystemInDarkTheme()
    val seeThrough = look == WidgetLook.LIVE_BLUR
    // On Live Blur the card is painted INSIDE the bitmap, under the glass, rather than behind
    // the composable: the widget's outline is ColorOS's smooth corner, not a circular arc, so a
    // Compose shape behind it would not meet the same edge. Step 1 of the renderer fills this,
    // step 1b lays the glass over it, and the final clip rounds both at once.
    val tile = remember(look, dark, cardColor) {
        if (look == WidgetLook.LIVE_BLUR) cardColor else AppSettings.tileColor(ctx, look, dark)
    }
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
        val bmp by produceState<ImageBitmap?>(null, design, values, size, dark, tile, glass, scale, wallpaper) {
            value = withContext(Dispatchers.Default) {
                WidgetRenderer.render(
                    ctx, design, size.widthDp, size.heightDp, density * scale, values,
                    tile = !wallpaper, dark = dark, blur = seeThrough, tileColor = tile, glass = glass,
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
