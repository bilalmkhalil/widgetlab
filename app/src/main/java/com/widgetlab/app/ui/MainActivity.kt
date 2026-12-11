package com.widgetlab.app.ui

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.input.CouiHapticFeedback
import com.itos.coui.input.performCouiHapticFeedback
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.drawCouiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.chip.ChipTabRow
import com.itos.coui.chip.CouiChipTabItem
import androidx.compose.foundation.layout.offset
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.layout.Scaffold
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.navigation.NavigationBar
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.switch.Switch
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.theme.CouiTheme
import com.itos.coui.search.SearchBar
import com.itos.coui.search.rememberCouiSearchBarState
import com.itos.coui.topappbar.CollapsingTopAppBar
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.TopAppBarButton
import com.itos.coui.topappbar.LargeTopAppBar
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.GlassVariation
import com.widgetlab.app.engine.SystemMaterial
import com.widgetlab.app.engine.WidgetLook
import com.widgetlab.app.engine.data.DataRegistry
import com.widgetlab.app.engine.model.WidgetDesign
import com.widgetlab.app.engine.render.GlassMaterial
import com.widgetlab.app.engine.render.LAUNCHER_BLUR_CORNER_DP
import com.widgetlab.app.engine.render.WallpaperAccent
import com.widgetlab.app.engine.render.systemCornerRadiusDp
import com.widgetlab.app.engine.render.WidgetRenderer
import com.widgetlab.app.engine.store.DesignRepository
import com.widgetlab.app.engine.store.WidgetStore
import com.widgetlab.app.widget.LiveUpdateService
import com.widgetlab.app.widget.WidgetSizes
import com.widgetlab.app.widget.WidgetUpdater
import com.itos.coui.icons.CouiIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.text.Text as CouiText

class MainActivity : ComponentActivity() {
    private val resumeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { WidgetLabTheme { HomeScreen(resumeTick.intValue) } }
    }

    override fun onResume() {
        super.onResume()
        WallpaperAccent.invalidate()
        resumeTick.intValue++
        lifecycleScope.launch { WidgetUpdater.updateAll(this@MainActivity) }
        LiveUpdateService.start(this)
    }
}

// ---------------------------------------------------------------- shell

private enum class Page(val title: String) { WIDGETS("WidgetLab"), SETTINGS("Settings") }

/** Where the floating bar needs the content to stop, beyond the Scaffold's own bar slot. */
internal val BOTTOM_CLEARANCE = 16.dp

/** Item sets the text column against the trailing slot; the phone's own rows keep the control
 *  clear of the summary by this much. */
private val TRAILING_GAP = 12.dp

/**
 * Page and card surfaces, measured off this ROM's own Settings app rather than taken from COUI,
 * whose defaults are blue-tinted (#17191F dark, #EDEDF6 light) and read washed out beside a real
 * ColorOS page. The card is also what a Live Blur preview is painted on, so it has to be a real
 * surface rather than the page colour: white gives the glass and the contour glow something to
 * sit on, which is the whole point of showing the material in the app.
 */
private val INK_LIGHT = Color(0xFF191919)
private val INK_DARK = Color(0xFFE9E9E9)
private val PAGE_LIGHT = Color(0xFFF0F1F2)
private val CARD_LIGHT = Color(0xFFFFFFFF)
private val PAGE_DARK = Color(0xFF000000)
private val CARD_DARK = Color(0xFF1A1A1A)

/**
 * The app in a COUI `Scaffold`: a large title that collapses as the page scrolls, and ColorOS's
 * floating navigation bar at the bottom. The Scaffold records the body so the bars can blur it,
 * which is why neither bar gets its own insets padding here.
 *
 * Three destinations, not two: tapping a widget in the gallery opens that design's sizes over it,
 * with its own back step and its own collapsing title.
 */
@Composable
private fun HomeScreen(resumeTick: Int) {
    val ctx = LocalContext.current
    var page by rememberSaveable { mutableStateOf(Page.WIDGETS) }
    var openDesign by rememberSaveable { mutableStateOf<String?>(null) }
    // Page and card surfaces taken from this ROM's own Settings app rather than from COUI,
    // whose defaults are blue-tinted (#17191F dark, #EDEDF6 light) and read washed out next to
    // a real ColorOS page. See PAGE_* / CARD_* below.
    val colors = CouiPageDefaults.themeColors().let {
        if (isSystemInDarkTheme()) it.copy(background = PAGE_DARK, card = CARD_DARK, title = INK_DARK)
        else it.copy(background = PAGE_LIGHT, card = CARD_LIGHT, title = INK_LIGHT)
    }
    val density = LocalDensity.current

    // One scroll state per destination, so each keeps its place and its own collapsed title.
    val galleryScroll = rememberLazyGridState()
    val detailScroll = rememberLazyListState()
    val settingsScroll = rememberScrollState()
    // 17.0.0 only ships the canScroll overload; the one that binds a ScrollableState is newer.
    // The bar follows the page through the nested-scroll connection below either way.
    val galleryBar = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val detailBar = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val settingsBar = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val behavior = when {
        openDesign != null -> detailBar
        page == Page.WIDGETS -> galleryBar
        else -> settingsBar
    }
    val title = openDesign?.let { id -> remember(id) { DesignRepository.find(ctx, id).name } } ?: page.title

    // The bar's bodies are one renderer, held for the whole screen and never shared.
    val rendering = remember { if (Build.VERSION.SDK_INT >= 34) runCatching { CouiFloatingRenderer() } else null }
    val pageState = rememberSaveableStateHolder()

    // The gallery's search. The bar lives in the collapsing title, so scrolling the grid carries
    // the big title away and leaves the search bar alone at the top, as ColorOS's own pages do.
    // rememberCouiSearchBarState is CONTROLLED: a SideEffect pushes this flag straight into the
    // state's target every recomposition, so a constant pins the bar shut however often it is
    // tapped. The flag has to live here and be driven by onExpandedChange.
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val search = rememberCouiSearchBarState(searchOpen)
    var query by rememberSaveable { mutableStateOf("") }

    BackHandler(enabled = searchOpen || openDesign != null || page != Page.WIDGETS) {
        when {
            searchOpen -> {
                searchOpen = false
                query = ""
            }
            openDesign != null -> openDesign = null
            else -> page = Page.WIDGETS
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(behavior.nestedScrollConnection),
        containerColor = colors.background,
        topBar = {
            when {
                // A design's sizes: the title is the design, and the way back is a button on the
                // bar as well as the system gesture.
                openDesign != null -> LargeTopAppBar(
                    title = { Text(title, maxLines = 1) },
                    navigationIcon = { BackButton(colors) { openDesign = null } },
                    scrollBehavior = behavior,
                    colors = CouiTopAppBarDefaults.colors(titleColor = colors.title),
                )
                page == Page.WIDGETS -> CollapsingTopAppBar(
                    state = behavior.state,
                    searchState = search,
                    title = title,
                    color = colors.title,
                ) {
                    SearchBar(
                        state = search,
                        query = query,
                        onQueryChange = { query = it },
                        // Closing the bar drops the filter, so the grid is whole again.
                        onExpandedChange = {
                            searchOpen = it
                            if (!it) query = ""
                        },
                        placeholder = "Search widgets",
                        cancelText = "Cancel",
                        clearDescription = "Clear the search",
                        shadowProgress = behavior.state.collapsedFraction,
                    )
                }
                // Plain Text on purpose: the bar animates its own style into this slot as it
                // collapses, and a fixed CouiTextKind would freeze the title at one size.
                else -> LargeTopAppBar(
                    title = { Text(title, maxLines = 1) },
                    scrollBehavior = behavior,
                    colors = CouiTopAppBarDefaults.colors(titleColor = colors.title),
                )
            }
        },
        bottomBar = {
            BottomBar(page, rendering?.getOrNull()) {
                openDesign = null
                page = it
            }
        },
    ) { inner ->
        val content = remember(behavior.state, inner, density) { behavior.state.contentPadding(inner, density) }
        pageState.SaveableStateProvider(openDesign ?: page.name) {
            val design = openDesign
            when {
                design != null ->
                    DesignDetailPage(design, resumeTick, detailScroll, content, inner, colors)
                page == Page.WIDGETS ->
                    WidgetGalleryPage(resumeTick, galleryScroll, content, inner, colors, query) { openDesign = it }
                else ->
                    SettingsPage(resumeTick, settingsScroll, content, inner, colors)
            }
        }
    }
}

/** The bar's leading button on a detail page. COUI's own floating button above API 34. */
@Composable
private fun BackButton(colors: CouiPageColors, onBack: () -> Unit) {
    val icon = CouiIcons.Outlined.Back
    if (Build.VERSION.SDK_INT >= 34) {
        TopAppBarButton(onClick = onBack) {
            Icon(icon, contentDescription = "Back", tint = colors.title)
        }
    } else {
        Box(
            Modifier
                .size(40.dp)
                .clip(CouiCapsuleShape)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = "Back", tint = colors.title)
        }
    }
}

@Composable
private fun BottomBar(page: Page, renderer: CouiFloatingRenderer?, onSelect: (Page) -> Unit) {
    // CouiIcons entries are @Composable properties, so they are read here rather than in remember.
    val grid = CouiIcons.Filled.Grid
    val setting = CouiIcons.Outlined.Setting
    val settingOn = CouiIcons.Filled.Setting
    val items = remember(grid, setting, settingOn) {
        listOf(
            CouiNavigationItem(Page.WIDGETS.title, grid),
            CouiNavigationItem(Page.SETTINGS.title, setting, settingOn),
        )
    }
    // The floating bar is an API 34+ effect. Below that, or if its renderer won't compile on this
    // device's graphics backend, the same slot takes a plain bar.
    if (Build.VERSION.SDK_INT >= 34 && renderer != null) {
        NavigationBar(
            renderer = renderer,
            items = items,
            selectedIndex = page.ordinal,
            onSelection = { onSelect(Page.entries[it]) },
        )
    } else {
        PlainBottomBar(items, page.ordinal) { onSelect(Page.entries[it]) }
    }
}

/** The fallback bar: the same two destinations, drawn flat on a card. */
@Composable
private fun PlainBottomBar(items: List<CouiNavigationItem>, selected: Int, onSelect: (Int) -> Unit) {
    val dark = isSystemInDarkTheme()
    Row(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = CouiPageDefaults.rowPadding, vertical = 8.dp)
            .clip(CouiCapsuleShape)
            .background(MaterialTheme.colorScheme.surfaceBright)
            .selectableGroup(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { i, item ->
            val on = i == selected
            val tint by animateColorAsState(
                if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                label = "bar tint",
            )
            val source = remember { MutableInteractionSource() }
            Column(
                Modifier
                    .weight(1f)
                    .couiButtonFeedback(dark, source, true)
                    .selectable(on, source, null, true, Role.Tab) { onSelect(i) }
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = if (on) item.selectedIcon else item.icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.height(2.dp))
                CouiText(text = item.title, kind = CouiTextKind.GroupTitle, color = tint)
            }
        }
    }
}

/** A list row's padding: the group's ends get a little more room than the rows between them. */
private fun rowPadding(first: Boolean, last: Boolean) = PaddingValues(
    start = CouiPageDefaults.rowPadding,
    end = CouiPageDefaults.rowPadding,
    top = if (first) 14.dp else 10.dp,
    bottom = if (last) 14.dp else 10.dp,
)

/** The same for the row's height floor. */
private fun rowMinHeight(first: Boolean, last: Boolean): Dp = if (first || last) 68.dp else 64.dp

@Composable
private fun TitleText(text: String, colors: CouiPageColors, enabled: Boolean = true) =
    CouiText(text = text, kind = CouiTextKind.ItemTitle, color = if (enabled) colors.title else colors.disabled)

@Composable
private fun SummaryText(text: String, colors: CouiPageColors, color: Color = colors.summary) =
    CouiText(text = text, kind = CouiTextKind.ItemSummary, color = color)

/**
 * The blur the launcher puts behind a widget. It is set by the launcher, not by us, and nothing
 * reports it, so this is an estimate matched by eye against a pinned widget.
 */
internal val LAUNCHER_BLUR_DP = 24.dp

/**
 * The colours a preview sits on, from the wallpaper's own theme colours (base, then two tones to
 * pool light in). The wallpaper image itself needs a storage permission this app does not ask for,
 * so this is a stand-in in the right colours — not your wallpaper.
 */
@Composable
internal fun homeFieldTones(): List<Color> {
    val ctx = LocalContext.current
    val tones = remember { WallpaperAccent.tones(ctx).map { Color(it) } }
    val base = tones.firstOrNull() ?: Color(WallpaperAccent.accent(ctx, true))
    return listOf(
        lerp(base, Color.Black, 0.55f),
        tones.getOrNull(1) ?: lerp(base, Color.White, 0.2f),
        tones.getOrNull(2) ?: base,
    )
}

/**
 * Draws that field with some shape to it. A flat gradient would be pointless here: blurring one
 * gives back the same gradient, so the live blur would be invisible and the preview would lie
 * about what the widget does. Soft pools of colour blur the way a photograph does.
 */
internal fun DrawScope.drawHomeField(tones: List<Color>) {
    drawRect(tones[0])
    drawRect(
        Brush.radialGradient(
            listOf(tones[1], Color.Transparent),
            center = Offset(size.width * 0.18f, size.height * 0.12f),
            radius = size.minDimension * 1.15f,
        ),
    )
    drawRect(
        Brush.radialGradient(
            listOf(tones[2], Color.Transparent),
            center = Offset(size.width * 0.88f, size.height * 0.95f),
            radius = size.minDimension * 1.3f,
        ),
    )
    drawRect(
        Brush.radialGradient(
            listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent),
            center = Offset(size.width * 0.62f, size.height * 0.2f),
            radius = size.minDimension * 0.75f,
        ),
    )
}
// ---------------------------------------------------------------- settings page

@Composable
private fun SettingsPage(
    resumeTick: Int,
    scroll: androidx.compose.foundation.ScrollState,
    content: PaddingValues,
    inner: PaddingValues,
    colors: CouiPageColors,
) {
    val ctx = LocalContext.current
    Column(
        Modifier
            .fillMaxSize()
            .consumeWindowInsets(inner)
            .couiVerticalScroll(scroll)
            .padding(content),
    ) {
        LookSettings(resumeTick, colors)
        UpdatesGroup(resumeTick, colors)
        val version = remember {
            runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
        }
        GroupHeader("About", colors)
        Group(
            footer = "Moon imagery: NASA's Scientific Visualization Studio, from Lunar " +
                "Reconnaissance Orbiter data (public domain).",
            colors = colors,
        ) {
            Item(
                title = { TitleText("WidgetLab $version", colors) },
                summary = { SummaryText("Widgets drawn on your phone from its own data. Nothing leaves the phone.", colors) },
            )
        }
        Spacer(Modifier.height(BOTTOM_CLEARANCE))
    }
}

/**
 * A section header above a [Group].
 *
 * COUI draws `Group(title = ...)` at its `GroupTitle` kind, which is 12sp -- smaller than the 13sp
 * summary text inside the card, so the heading ended up lighter than the body it introduces. The
 * title slot takes a plain String with no style to override, so the only way up is to draw the
 * header here and leave Group's own title unset.
 *
 * Placement is measured off COUI's own, so the swap is invisible apart from the size: 16dp inside
 * the card's edge, which is 32dp from the screen, and about 9dp of air above the card.
 *
 * Group keeps a top margin of its own whether or not it draws a title, which left the header
 * stranded 26dp above the card instead of 9. The offset drops the text into that margin without
 * changing the space the header takes, which is the only way down from outside the component.
 */
@Composable
private fun GroupHeader(text: String, colors: CouiPageColors) = CouiText(
    text = text,
    kind = CouiTextKind.ItemValue,
    color = colors.summary,
    modifier = Modifier
        .padding(start = 32.dp, end = 32.dp, top = 14.dp)
        .offset(y = 8.dp),
)

/**
 * Live Blur, Dynamic Color or Solid: a switch per look, turning one on turns the others off. The
 * glass materials belong to Live Blur, so they unfold under its row when it is on, with a preview.
 */
@Composable
private fun LookSettings(resumeTick: Int, colors: CouiPageColors) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val dark = CouiTheme.isDark
    var look by remember { mutableStateOf(AppSettings.look(ctx)) }
    var variation by remember { mutableStateOf(AppSettings.variation(ctx)) }
    val blur = remember(resumeTick) { SystemMaterial.blurState(ctx) }
    val last = WidgetLook.entries.size - 1
    GroupHeader("Widget look", colors)
    Group(colors = colors) {
        Column(Modifier.selectableGroup().animateContentSize(tween(220))) {
            for ((i, option) in WidgetLook.entries.withIndex()) {
                if (i > 0) Divider()
                val on = option == look
                val source = remember(option) { MutableInteractionSource() }
                val select = {
                    if (!on) {
                        view.performCouiHapticFeedback(CouiHapticFeedback.Switch)
                        look = option
                        AppSettings.setLook(ctx, option)
                        scope.launch { WidgetUpdater.updateAll(ctx) }
                    }
                }
                Item(
                    modifier = Modifier
                        .defaultMinSize(minHeight = rowMinHeight(first = i == 0, last = i == last))
                        .couiButtonFeedback(dark, source, true, list = true)
                        .toggleable(on, source, null, true, Role.Switch) { select() },
                    contentPadding = rowPadding(first = i == 0, last = i == last),
                    title = { TitleText(option.title, colors) },
                    summary = { SummaryText(option.summary, colors) },
                    trailing = {
                        // Item sets the text column against the trailing slot; the phone's own
                        // rows keep the control clear of the summary.
                        Spacer(Modifier.width(TRAILING_GAP))
                        Switch(
                            checked = on,
                            onCheckedChange = null,
                            onDragCheckedChange = { select() },
                            interactionSource = source,
                        )
                    },
                )
                if (on && option == WidgetLook.LIVE_BLUR) {
                    if (blur != SystemMaterial.Reason.ON) BlurOffNotice(blur, colors)
                    GlassSection(variation, colors) { picked ->
                        variation = picked
                        AppSettings.setVariation(ctx, picked)
                        scope.launch { WidgetUpdater.updateAll(ctx) }
                    }
                }
            }
        }
    }
}

/**
 * Said under Live Blur when the phone is not drawing its material blur. The blur is the
 * launcher's, so without it a widget still shows the wallpaper — just not blurred, which looks
 * like a bug unless we say so.
 */
@Composable
private fun BlurOffNotice(reason: SystemMaterial.Reason, colors: CouiPageColors) {
    val ctx = LocalContext.current
    val saving = reason == SystemMaterial.Reason.POWER_SAVING
    val openBatterySaver: (() -> Unit)? = if (saving) {
        { runCatching { ctx.startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) } }
    } else {
        null
    }
    val title = when (reason) {
        SystemMaterial.Reason.POWER_SAVING -> "Blur is paused by battery saver"
        SystemMaterial.Reason.UNSUPPORTED -> "This phone's launcher does not blur widgets"
        else -> "Blur is turned off on this phone"
    }
    val detail = when (reason) {
        SystemMaterial.Reason.POWER_SAVING ->
            "Widgets show your wallpaper sharp instead of blurred until battery saver ends. Tap to open it."
        SystemMaterial.Reason.UNSUPPORTED ->
            "Its build turns widget background blur off, so there is nothing to switch on. Widgets " +
                "show your wallpaper sharp; Dynamic Color or Solid will look better here."
        else ->
            "Your phone's material blur is off, so widgets show your wallpaper sharp instead of " +
                "blurred. A heavier material below covers more of it."
    }
    Divider()
    Item(
        onClick = openBatterySaver,
        title = { TitleText(title, colors) },
        summary = { SummaryText(detail, colors, color = MaterialTheme.colorScheme.error) },
    )
}

/** The eight glass materials Live Blur can wear, and a preview of the chosen one. */
@Composable
private fun GlassSection(selected: GlassVariation, colors: CouiPageColors, onPick: (GlassVariation) -> Unit) {
    val backdrop = glassBackdrop()
    Divider()
    Column(Modifier.padding(top = 14.dp, bottom = 14.dp)) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = CouiPageDefaults.rowPadding),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(GlassVariation.entries.toList(), key = { it.name }) { v ->
                GlassSwatch(v, v == selected, backdrop, colors) { onPick(v) }
            }
        }
        Spacer(Modifier.height(16.dp))
        GlassPreview(selected, backdrop)
        Spacer(Modifier.height(10.dp))
        CouiText(
            modifier = Modifier.padding(horizontal = CouiPageDefaults.rowPadding),
            text = "On the Home screen the launcher blurs your wallpaper behind this and draws the " +
                "edge itself, so a material is its tint and glow, with no outline of its own.",
            kind = CouiTextKind.ItemSummary,
            color = colors.summary,
        )
    }
}

/** One material, drawn by the engine itself over the sample backdrop. */
@Composable
private fun GlassSwatch(
    v: GlassVariation,
    selected: Boolean,
    backdrop: Brush,
    colors: CouiPageColors,
    onPick: () -> Unit,
) {
    val ring by animateColorAsState(if (selected) colors.accent else Color.Transparent, tween(180), label = "ring")
    val ctx = LocalContext.current
    Column(Modifier.width(66.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // The ring sits outside the tile, so the material's own edge stays visible.
        Box(
            Modifier
                .size(66.dp)
                .clip(RoundedCornerShape(21.dp))
                .background(ring)
                .padding(3.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(backdrop)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onPick),
        ) {
            Canvas(Modifier.matchParentSize()) {
                drawIntoCanvas { c ->
                    GlassMaterial.draw(c.nativeCanvas, RectF(0f, 0f, size.width, size.height), 18.dp.toPx(), v.specFor(ctx), density)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        CouiText(
            text = v.title,
            kind = CouiTextKind.ItemValue,
            color = if (selected) colors.accent else colors.summary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private const val GLASS_PREVIEW_W = 170f
private const val GLASS_PREVIEW_H = 84f

/** A real widget, rendered by the engine in the chosen material, over the sample backdrop. */
@Composable
private fun GlassPreview(variation: GlassVariation, backdrop: Brush) {
    val ctx = LocalContext.current
    val density = LocalDensity.current.density
    val design = remember { DesignRepository.find(ctx, "day_arc") }
    val values by produceState(emptyMap<String, String>()) {
        value = withContext(Dispatchers.Default) { DataRegistry.collect(ctx) }
    }
    val bmp = remember(variation, values) {
        WidgetRenderer.render(
            ctx, design, GLASS_PREVIEW_W, GLASS_PREVIEW_H, density, values,
            tile = false, blur = true, glass = variation.specFor(ctx),
        ).asImageBitmap()
    }
    Box(
        Modifier
            .padding(horizontal = CouiPageDefaults.rowPadding)
            .fillMaxWidth()
            .height(136.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(backdrop),
        contentAlignment = Alignment.Center,
    ) {
        WidgetImage(bmp, GLASS_PREVIEW_W, GLASS_PREVIEW_H)
    }
}

/**
 * What the glass is shown over in the app: a bright band above a dark one, so a material's
 * transparency and tint read honestly both ways. The bright band is the wallpaper's own accent,
 * which keeps the samples in the same family as the Home screen without copying the wallpaper.
 */
@Composable
private fun glassBackdrop(): Brush {
    val ctx = LocalContext.current
    val warm = Color(WallpaperAccent.accent(ctx, true))
    val dark = Color(0xFF14141A)
    return Brush.verticalGradient(
        0f to lerp(warm, Color.White, 0.22f),
        0.5f to warm,
        0.502f to dark,
        1f to lerp(dark, Color.Black, 0.6f),
    )
}

@Composable
private fun UpdatesGroup(resumeTick: Int, colors: CouiPageColors) {
    val ctx = LocalContext.current
    val unrestricted = remember(resumeTick) {
        ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
    }
    GroupHeader("Updates", colors)
    Group(colors = colors) {
        Item(
            onClick = {
                // ColorOS keeps "Allow background activity" and "Allow auto launch" under
                // App info → Battery usage.
                ctx.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")),
                )
            },
            title = { TitleText("Background updates", colors) },
            summary = {
                SummaryText(
                    if (unrestricted) "Unrestricted: widgets refresh on time"
                    else "ColorOS may pause them. App info → Battery usage → allow background activity and auto launch",
                    colors,
                    color = if (unrestricted) colors.summary else MaterialTheme.colorScheme.error,
                )
            },
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(TRAILING_GAP))
                    CouiText(
                        text = if (unrestricted) "On" else "Off",
                        kind = CouiTextKind.ItemValue,
                        color = if (unrestricted) colors.summary else MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        CouiIcons.Filled.Next,
                        contentDescription = null,
                        tint = colors.summary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            },
        )
    }
}
