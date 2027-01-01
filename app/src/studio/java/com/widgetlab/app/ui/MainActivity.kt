package com.widgetlab.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectableGroup
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.icon.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.input.CouiHapticFeedback
import com.itos.coui.input.performCouiHapticFeedback
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.layout.Scaffold
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.navigation.NavigationBar
import com.itos.coui.navigation.CouiNavigationBarAction
import com.itos.coui.switch.Switch
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.navigation.CouiNavigationBarDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.theme.CouiTheme
import com.itos.coui.search.SearchBar
import com.itos.coui.search.rememberCouiSearchBarState
import com.itos.coui.topappbar.CollapsingTopAppBar
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.TopAppBarButton
import com.itos.coui.topappbar.LargeTopAppBar
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.SystemMaterial
import com.widgetlab.app.engine.WidgetLook
import com.widgetlab.app.engine.render.WallpaperAccent
import com.widgetlab.app.engine.store.DesignRepository
import com.widgetlab.app.helper.HelperInstaller
import com.widgetlab.app.helper.HomeBehind
import com.widgetlab.app.helper.WidgetHelper
import com.widgetlab.app.bridge.Bridge
import com.widgetlab.app.update.AppUpdate
import com.widgetlab.app.update.UpdateCheckWorker
import com.itos.coui.icons.CouiIcons
import kotlinx.coroutines.launch
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.text.Text as CouiText
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.phrase
import com.widgetlab.app.engine.tr

class MainActivity : ComponentActivity() {
    private val resumeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) fromNotification(intent)
        setContent {
            WidgetLabTheme {
                // Counts up when the helper hands over the choices saved in it: every screen
                // reads its settings once, so they start again on the ones that just came.
                var taken by rememberSaveable { mutableIntStateOf(0) }
                // Another language is said by every text at once, but the widgets' readings have to be
                // asked for again, and the helper told first.
                val scope = rememberCoroutineScope()
                val speak: (String) -> Unit = { code ->
                    Lang.choose(this, code)
                    scope.launch {
                        WidgetHelper.updateAll(this@MainActivity)
                        resumeTick.intValue++
                    }
                }
                // On the first days of January there is a sky behind the page, once nothing is in front of it.
                val newYear = rememberNewYear(resumeTick.intValue)
                var inFront by remember { mutableStateOf(true) }
                NewYearPage(newYear, resumeTick.intValue, hold = inFront) {
                    key(taken) { HomeScreen(resumeTick.intValue, newYear, speak) }
                }
                // One at a time: the language on a new install or what an update brought, the helper,
                // the permissions, an update.
                val choosing = languageSheet(speak)
                val reading = whatsNewSheet() || choosing
                val adding = helperGate(resumeTick.intValue, hold = reading) { taken++ }
                val permitting = permissionsSheet(resumeTick.intValue, hold = reading)
                SideEffect { inFront = reading || adding || permitting }
                UpdateGate(resumeTick.intValue, hold = reading || permitting || newYear.show != null)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        fromNotification(intent)
    }

    private fun fromNotification(intent: Intent?) {
        if (intent?.getBooleanExtra(UpdateCheckWorker.EXTRA_UPDATE, false) == true) AppUpdate.openFromNotification(this)
    }

    override fun onResume() {
        super.onResume()
        WallpaperAccent.invalidate()
        resumeTick.intValue++
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) WidgetHelper.left(this, maybe = true)
    }

    override fun onStop() {
        super.onStop()
        HomeBehind.close()
        if (!isChangingConfigurations) WidgetHelper.left(this)
    }
}

// ---------------------------------------------------------------- shell

private enum class Page(private val english: String) {
    WIDGETS("WidgetLab"), SETTINGS(phrase("Settings"));

    val title: String get() = tr(english)
}

/** Where the floating bar needs the content to stop, beyond the Scaffold's own bar slot. */
internal val BOTTOM_CLEARANCE = 16.dp

/** Item sets the text column against the trailing slot; the phone's own rows keep the control
 *  clear of the summary by this much. */
internal val TRAILING_GAP = 12.dp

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

@Composable
internal fun pageColors(): CouiPageColors = CouiPageDefaults.themeColors().let {
    if (isSystemInDarkTheme()) it.copy(background = PAGE_DARK, card = CARD_DARK, title = INK_DARK)
    else it.copy(background = PAGE_LIGHT, card = CARD_LIGHT, title = INK_LIGHT)
}

/**
 * The app in a COUI `Scaffold`: a large title that collapses as the page scrolls, and ColorOS's
 * floating navigation bar at the bottom. The Scaffold records the body so the bars can blur it,
 * which is why neither bar gets its own insets padding here.
 *
 * Three destinations, not two: tapping a widget in the gallery opens that design's sizes over it,
 * with its own back step and its own collapsing title.
 */
@Composable
private fun HomeScreen(resumeTick: Int, newYear: NewYear, onLanguage: (String) -> Unit) {
    val ctx = LocalContext.current
    var page by rememberSaveable { mutableStateOf(Page.WIDGETS) }
    var openDesign by rememberSaveable { mutableStateOf<String?>(null) }
    // The About page, opened from Settings.
    var aboutOpen by rememberSaveable { mutableStateOf(false) }
    // The Changelog page, opened from About and closing back to it.
    var changelogOpen by rememberSaveable { mutableStateOf(false) }
    // Whether the view menu is open, and where it opens from: the point the button was tapped.
    var pickingView by remember { mutableStateOf(false) }
    val viewAnchor = rememberCouiMenuAnchor()
    // List, Canvas or Slider, kept across launches: it is how you like to browse, not a passing state.
    val viewPrefs = remember { ctx.getSharedPreferences("view", Context.MODE_PRIVATE) }
    var viewMode by remember {
        mutableStateOf(runCatching { ViewMode.valueOf(viewPrefs.getString("mode", null) ?: "") }.getOrDefault(ViewMode.LIST))
    }
    // Page and card surfaces taken from this ROM's own Settings app rather than from COUI,
    // whose defaults are blue-tinted (#17191F dark, #EDEDF6 light) and read washed out next to
    // a real ColorOS page. See PAGE_* / CARD_* below.
    val colors = pageColors()
    val density = LocalDensity.current

    // One scroll state per destination, so each keeps its place and its own collapsed title.
    val galleryScroll = rememberLazyGridState()
    val detailScroll = rememberLazyListState()
    val settingsScroll = rememberScrollState()
    val aboutScroll = rememberScrollState()
    val changelogScroll = rememberLazyListState()
    // The bar follows the page through the nested-scroll connection below. The widgets page also
    // tells it whether the list has left its top, so closing a search never opens the big title
    // over a scrolled list. Canvas and Slider don't use the list, so there it always may fold.
    val galleryPlace = remember(galleryScroll) {
        object : ScrollableState by galleryScroll {
            override val canScrollForward get() = viewMode != ViewMode.LIST || galleryScroll.canScrollForward
            override val canScrollBackward get() = viewMode == ViewMode.LIST && galleryScroll.canScrollBackward
        }
    }
    val galleryBar = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior(galleryPlace)
    val detailBar = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val settingsBar = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val aboutBar = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val changelogBar = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val behavior = when {
        openDesign != null -> detailBar
        changelogOpen && page == Page.SETTINGS -> changelogBar
        aboutOpen && page == Page.SETTINGS -> aboutBar
        page == Page.WIDGETS -> galleryBar
        else -> settingsBar
    }
    val title = openDesign?.let { id -> remember(id) { DesignRepository.find(ctx, id) }.title }
        ?: when {
            page != Page.SETTINGS -> page.title
            changelogOpen -> tr("Changelog")
            aboutOpen -> tr("About WidgetLab")
            else -> page.title
        }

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
    // Where the list stood when the search was opened. Left alone, the grid holds on to the first
    // result when the filter goes, and lands on that widget's row under the opening title.
    var placeIndex by rememberSaveable { mutableIntStateOf(0) }
    var placeOffset by rememberSaveable { mutableIntStateOf(0) }
    fun search(text: String) {
        if (text == query) return
        query = text
        // Results start at their top; with no filter the list goes back to where it was.
        if (text.isBlank()) galleryScroll.requestScrollToItem(placeIndex, placeOffset)
        else galleryScroll.requestScrollToItem(0)
    }
    fun openSearch(open: Boolean) {
        if (open && !searchOpen) {
            placeIndex = galleryScroll.firstVisibleItemIndex
            placeOffset = galleryScroll.firstVisibleItemScrollOffset
        }
        searchOpen = open
        // Closing the bar drops the filter, so the grid is whole again.
        if (!open) search("")
    }

    BackHandler(enabled = searchOpen || openDesign != null || page != Page.WIDGETS) {
        when {
            searchOpen -> openSearch(false)
            openDesign != null -> openDesign = null
            changelogOpen -> changelogOpen = false
            aboutOpen -> aboutOpen = false
            else -> page = Page.WIDGETS
        }
    }

    // The New Year's sky belongs to this page, and is pulled out from its very top.
    SideEffect {
        newYear.home = page == Page.WIDGETS && openDesign == null && !searchOpen && !pickingView
        newYear.atTop = { viewMode != ViewMode.LIST || (!galleryScroll.canScrollBackward && galleryBar.state.collapsedFraction == 0f) }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(behavior.nestedScrollConnection),
        containerColor = colors.background,
        topBar = {
            when {
                // A design's page: the title is the design, and the way back is a button on the
                // bar as well as the system gesture.
                openDesign != null -> LargeTopAppBar(
                    title = { Text(title, maxLines = 1) },
                    navigationIcon = { BackButton(colors) { openDesign = null } },
                    scrollBehavior = behavior,
                    colors = CouiTopAppBarDefaults.colors(titleColor = colors.title),
                )
                aboutOpen && page == Page.SETTINGS -> LargeTopAppBar(
                    title = { Text(title, maxLines = 1) },
                    navigationIcon = { BackButton(colors) { if (changelogOpen) changelogOpen = false else aboutOpen = false } },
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
                        onQueryChange = { search(it) },
                        onExpandedChange = { openSearch(it) },
                        placeholder = tr("Search widgets"),
                        cancelText = tr("Cancel"),
                        clearDescription = tr("Clear the search"),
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
            // A design's page has its own Add button at the foot instead.
            if (openDesign != null) return@Scaffold
            // The anchor notes where the bar is touched, so the menu grows out of the view button.
            Box(Modifier.staysPut(newYear).couiMenuAnchor(viewAnchor)) {
                BottomBar(
                    page, rendering?.getOrNull(),
                    // The view button belongs to the widget list, so it shows only there.
                    viewMode = viewMode.takeIf { page == Page.WIDGETS && openDesign == null },
                    onToggleView = { viewAnchor.open { pickingView = true } },
                ) {
                    openDesign = null
                    aboutOpen = false
                    changelogOpen = false
                    page = it
                }
                // The views, as COUI's own pop-up menu: an icon and a name each, the current one
                // ticked. Choosing one switches straight away and closes it.
                Menu(
                    anchor = viewAnchor,
                    expanded = pickingView,
                    onDismissRequest = { pickingView = false },
                    items = ViewMode.entries.map {
                        CouiMenuItem(value = it, text = it.label, icon = viewIcon(it), selected = it == viewMode)
                    },
                    onItemClick = {
                        pickingView = false
                        viewMode = it.value
                        viewPrefs.edit().putString("mode", it.value.name).apply()
                    },
                    showSelectionCheckmark = true,
                )
            }
        },
    ) { inner ->
        val content = remember(behavior.state, inner, density) { behavior.state.contentPadding(inner, density) }
        val place = openDesign ?: when {
            page != Page.SETTINGS -> page.name
            changelogOpen -> "changelog"
            aboutOpen -> "about"
            else -> page.name
        }
        pageState.SaveableStateProvider(place) {
            val design = openDesign
            when {
                design != null ->
                    DesignDetailPage(design, resumeTick, content, inner, colors)
                page == Page.WIDGETS && viewMode == ViewMode.SLIDER ->
                    WidgetSliderPage(resumeTick, content, inner, colors, query) { openDesign = it }
                page == Page.WIDGETS && viewMode == ViewMode.CANVAS ->
                    WidgetCanvasPage(resumeTick, content, inner, colors, query, { behavior.state.collapsedFraction }) { openDesign = it }
                page == Page.WIDGETS ->
                    WidgetGalleryPage(resumeTick, galleryScroll, content, inner, colors, query) { openDesign = it }
                changelogOpen && page == Page.SETTINGS ->
                    ChangelogPage(changelogScroll, content, inner, colors)
                aboutOpen && page == Page.SETTINGS ->
                    AboutPage(aboutScroll, content, inner, colors) { changelogOpen = true }
                else ->
                    SettingsPage(
                    resumeTick, settingsScroll, content, inner, colors, onAbout = { aboutOpen = true }, onLanguage = onLanguage,
                )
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
            Icon(imageVector = icon, contentDescription = tr("Back"), tint = colors.title)
        }
    } else {
        CouiButton(
            modifier = Modifier.size(44.dp),
            onClick = onBack,
            style = CouiButtonStyle.Transparent,
            contentPadding = PaddingValues(0.dp),
        ) {
            Icon(imageVector = icon, contentDescription = tr("Back"), tint = colors.title)
        }
    }
}

/**
 * The floating bar, with the view button as COUI's own separate round action on its right.
 * [viewMode] is null where the button has nothing to switch, and it hides; a tap opens the picker.
 */
@Composable
private fun BottomBar(
    page: Page,
    renderer: CouiFloatingRenderer?,
    viewMode: ViewMode?,
    onToggleView: () -> Unit,
    onSelect: (Page) -> Unit,
) {
    // The face is the current view's icon, from COUI's own set like the rest of the bar, on the
    // brand blue so it reads as a control of its own rather than a third destination. A tap
    // opens the view menu.
    val toggle = CouiNavigationBarAction(
        icon = viewIcon(viewMode ?: ViewMode.LIST),
        contentDescription = tr("Preview mode"),
        onClick = onToggleView,
        style = CouiNavigationBarDefaults.coloredActionStyle(BrandBlue, isSystemInDarkTheme()),
        visible = viewMode != null,
    )
    // CouiIcons entries are @Composable properties, so they are read here rather than in remember.
    val grid = CouiIcons.Filled.Grid
    val setting = CouiIcons.Outlined.Setting
    val settingOn = CouiIcons.Filled.Setting
    val items = remember(grid, setting, settingOn, Lang.current) {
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
            rightAction = toggle,
            onSelection = { onSelect(Page.entries[it]) },
        )
    } else {
        PlainBottomBar(items, page.ordinal, toggle) { onSelect(Page.entries[it]) }
    }
}

/** The fallback bar: the same two destinations on COUI's filled switch, and its button beside it. */
@Composable
private fun PlainBottomBar(
    items: List<CouiNavigationItem>,
    selected: Int,
    action: CouiNavigationBarAction,
    onSelect: (Int) -> Unit,
) = Row(
    Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = CouiPageDefaults.rowPadding, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    SegmentedControl(
        modifier = Modifier.weight(1f).height(56.dp),
        labels = items.map { it.title },
        selectedIndex = selected,
        onSelected = onSelect,
        // Solid, as pages scroll under it, so the pill needs a colour of its own to show.
        containerColor = MaterialTheme.colorScheme.surfaceBright,
        indicatorColor = BrandBlue.copy(alpha = 0.2f),
    )
    if (action.visible) CouiButton(
        modifier = Modifier.size(56.dp),
        onClick = { action.onClick?.invoke() },
        style = CouiButtonStyle.Primary,
        colors = CouiButtonDefaults.primaryColors(BrandBlue),
        contentPadding = PaddingValues(0.dp),
    ) { Icon(imageVector = action.icon, contentDescription = action.contentDescription) }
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
    onAbout: () -> Unit,
    onLanguage: (String) -> Unit,
) {
    val ctx = LocalContext.current
    Column(
        Modifier
            .fillMaxSize()
            .consumeWindowInsets(inner)
            .couiVerticalScroll(scroll)
            .padding(content),
    ) {
        val helper = remember(resumeTick, HelperInstaller.reports) { WidgetHelper.state(ctx) }
        val ready = helper == WidgetHelper.State.READY
        // First while it needs something doing, out of the way once it is fine.
        if (!ready) HelperGroup(helper, colors)
        LookSettings(resumeTick, colors)
        if (ready) HelperGroup(helper, colors)
        // About the helper's own background work, so there is nothing to say without one.
        if (ready || helper == WidgetHelper.State.OUTDATED) UpdatesGroup(resumeTick, colors)
        LanguageGroup(colors, onLanguage)
        val version = remember {
            runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
        }
        Group(title = tr("About"), colors = colors) {
            // Opens the About page: version, who made it, links and credits.
            Item(
                onClick = onAbout,
                title = { TitleText(tr("About WidgetLab"), colors) },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.width(TRAILING_GAP))
                        // A newer one waiting is said here too, where the way to it starts.
                        val newer = AppUpdate.release
                        CouiText(
                            text = if (newer == null) version else tr("{0} available", newer.version),
                            kind = CouiTextKind.ItemValue,
                            color = if (newer == null) colors.summary else brandBlue(),
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = CouiIcons.Filled.Next,
                            contentDescription = null,
                            tint = colors.summary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                },
            )
        }
        Spacer(Modifier.height(BOTTOM_CLEARANCE))
    }
}

/**
 * Live Blur, Dynamic Color or Solid: a switch per look, turning one on turns the others off. The
 * glass materials belong to Live Blur, so they unfold under its row when it is on, with a preview,
 * and the palettes under Dynamic Color's.
 */
@Composable
private fun LookSettings(resumeTick: Int, colors: CouiPageColors) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val dark = CouiTheme.isDark
    var look by remember { mutableStateOf(AppSettings.look(ctx)) }
    var variation by remember { mutableStateOf(AppSettings.variation(ctx)) }
    var palette by remember { mutableStateOf(AppSettings.palette(ctx)) }
    val blur = remember(resumeTick) { SystemMaterial.blurState(ctx) }
    val last = WidgetLook.entries.size - 1
    Group(title = tr("Widget look"), colors = colors) {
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
                        WidgetHelper.choose(ctx)
                        HomeBehind.show(ctx)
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
                    LiveBlurPanel(variation, colors) { picked ->
                        variation = picked
                        AppSettings.setVariation(ctx, picked)
                        WidgetHelper.choose(ctx)
                        HomeBehind.show(ctx)
                    }
                }
                if (on && option == WidgetLook.DYNAMIC_COLOR) PalettePanel(palette, resumeTick, colors) { picked ->
                    palette = picked
                    AppSettings.setPalette(ctx, picked)
                    WidgetHelper.choose(ctx)
                    HomeBehind.show(ctx)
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
        SystemMaterial.Reason.POWER_SAVING -> tr("Blur is paused by battery saver")
        SystemMaterial.Reason.UNSUPPORTED -> tr("This phone's launcher does not blur widgets")
        else -> tr("Blur is turned off on this phone")
    }
    val detail = when (reason) {
        SystemMaterial.Reason.POWER_SAVING ->
            tr("Your wallpaper shows sharp until battery saver ends. Tap to open it.")
        SystemMaterial.Reason.UNSUPPORTED ->
            tr("Your wallpaper shows sharp, and there is nothing to switch on. Dynamic Color or Solid " +
                "will look better here.")
        else ->
            tr("Your wallpaper shows sharp. A heavier material below covers more of it.")
    }
    Divider()
    Item(
        onClick = openBatterySaver,
        title = { TitleText(title, colors) },
        summary = { SummaryText(detail, colors) },
    )
}

/** Whether the widget helper is on the phone, what it is for, and the way to install it. */
@Composable
private fun HelperGroup(state: WidgetHelper.State, colors: CouiPageColors) {
    val ctx = LocalContext.current
    val ready = state == WidgetHelper.State.READY
    val version = remember(state) {
        runCatching { ctx.packageManager.getPackageInfo(Bridge.HELPER, 0).versionName }.getOrNull()
    }
    val fixable = state == WidgetHelper.State.MISSING || state == WidgetHelper.State.OUTDATED
    Group(title = tr("Widget helper"), colors = colors) {
        Item(
            // The same pop-up as on the first run, which walks through the install.
            onClick = if (fixable) ({ HelperInstaller.nudge() }) else null,
            title = { TitleText("WidgetLab Helper", colors) },
            summary = {
                SummaryText(
                    when (state) {
                        WidgetHelper.State.READY ->
                            tr(
                                "Version {0}. Draws your widgets and keeps them up to date. " +
                                    "Removing it removes them too.",
                                version.orEmpty(),
                            )
                        WidgetHelper.State.MISSING ->
                            tr("Needed to add widgets. Without it you can only look around. Tap to install.")
                        WidgetHelper.State.OUTDATED ->
                            tr(
                                "Version {0} is too old for this WidgetLab. Your widgets stay, but you can't add " +
                                    "more or change their look. Tap to update.",
                                version.orEmpty(),
                            )
                        WidgetHelper.State.FOREIGN ->
                            tr("Another app uses the helper's name, so it can't be installed. You can look around, " +
                                "but not add widgets.")
                    },
                    colors,
                )
            },
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(TRAILING_GAP))
                    CouiText(
                        text = when (state) {
                            WidgetHelper.State.READY -> tr("Installed")
                            WidgetHelper.State.OUTDATED -> tr("Update")
                            else -> tr("Not installed")
                        },
                        kind = CouiTextKind.ItemValue,
                        color = if (ready) colors.summary else MaterialTheme.colorScheme.error,
                    )
                    if (fixable) {
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = CouiIcons.Filled.Next,
                            contentDescription = null,
                            tint = colors.summary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            },
        )
        if (ready) {
            Divider()
            Item(
                onClick = { Permissions.open() },
                title = { TitleText(tr("Permissions"), colors) },
                summary = { SummaryText(tr("What WidgetLab and its widgets may use"), colors) },
                trailing = {
                    Spacer(Modifier.width(TRAILING_GAP))
                    Icon(
                        imageVector = CouiIcons.Filled.Next,
                        contentDescription = null,
                        tint = colors.summary,
                        modifier = Modifier.size(16.dp),
                    )
                },
            )
        }
    }
}

@Composable
private fun UpdatesGroup(resumeTick: Int, colors: CouiPageColors) {
    val ctx = LocalContext.current
    val unrestricted = remember(resumeTick) {
        ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(Bridge.HELPER)
    }
    Group(title = tr("Updates"), colors = colors) {
        Item(
            onClick = {
                // ColorOS keeps "Allow background activity" and "Allow auto launch" under
                // App info → Battery usage.
                // A phone (or simulator) with no App info screen gets nothing rather than a crash.
                runCatching {
                    ctx.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${Bridge.HELPER}")),
                    )
                }
            },
            title = { TitleText(tr("Background updates"), colors) },
            summary = {
                SummaryText(
                    if (unrestricted) tr("Widgets refresh on time")
                    else tr("ColorOS may pause them. In App\u00A0info, open Battery\u00A0usage and allow background activity and auto launch."),
                    colors,
                )
            },
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(TRAILING_GAP))
                    CouiText(
                        text = if (unrestricted) tr("On") else tr("Off"),
                        kind = CouiTextKind.ItemValue,
                        color = if (unrestricted) colors.summary else MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = CouiIcons.Filled.Next,
                        contentDescription = null,
                        tint = colors.summary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            },
        )
    }
}

/** The brand blue the view button wears. */
private val BrandBlue = Color(android.graphics.Color.parseColor(com.widgetlab.app.engine.model.Brand.BLUE))

/** Each view's icon, all from COUI's outlined set. */
@Composable
private fun viewIcon(mode: ViewMode) = when (mode) {
    ViewMode.LIST -> CouiIcons.Outlined.ListFilter
    ViewMode.CANVAS -> CouiIcons.Outlined.LayoutSpliced
    ViewMode.SLIDER -> CouiIcons.Outlined.SliderCustom
}
