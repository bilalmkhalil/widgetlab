package com.widgetlab.app.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Scaffold
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.navigation.CouiNavigationBarAction
import com.itos.coui.navigation.CouiNavigationBarDefaults
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.navigation.NavigationBar
import com.itos.coui.search.SearchBar
import com.itos.coui.search.rememberCouiSearchBarState
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.TopAppBarSurface
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.phrase
import com.widgetlab.app.engine.render.WallpaperAccent
import com.widgetlab.app.engine.tr
import com.widgetlab.app.helper.Adding
import com.widgetlab.app.helper.HelperInstaller
import com.widgetlab.app.helper.WidgetHelper
import com.widgetlab.app.update.AppUpdate
import com.widgetlab.app.update.UpdateCheckWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val resumeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Adding.load(this)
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
                key(taken) { HomeScreen(resumeTick.intValue, speak) }
                // One at a time: the welcome on a new install or what an update brought, the helper,
                // the permissions, an update.
                val news = whatsNewSheet()
                val welcoming = welcomePage(resumeTick.intValue, speak)
                val reading = news || welcoming
                HelperGate(resumeTick.intValue, hold = reading, welcomed = welcoming) { taken++ }
                val permitting = permissionsPage(resumeTick.intValue, hold = reading)
                UpdateGate(resumeTick.intValue, hold = reading || permitting)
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
}

// ---------------------------------------------------------------- shell

private enum class Page(private val english: String) {
    WIDGETS("WidgetLab"), SETTINGS(phrase("Settings"));

    val title: String get() = tr(english)
}

/** Where the floating bar needs the content to stop, beyond the Scaffold's own bar slot. */
internal val BOTTOM_CLEARANCE = 16.dp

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
 * The app in a COUI `Scaffold`: a bar at the top with the page's name, and ColorOS's floating
 * navigation bar at the bottom. The Scaffold records the body so the bars can blur it.
 *
 * A widget's page, the slider and the wallpaper under a widget reach to the screen's top, so those
 * have no bar of their own.
 */
@Composable
private fun HomeScreen(resumeTick: Int, onLanguage: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by rememberSaveable { mutableStateOf(Page.WIDGETS) }
    // The widget whose page is open, in the style picked on it.
    var openDesign by rememberSaveable { mutableStateOf<String?>(null) }
    // About, opened from Settings; the Changelog, from About; one of its releases, from there.
    var aboutOpen by rememberSaveable { mutableStateOf(false) }
    var changelogOpen by rememberSaveable { mutableStateOf(false) }
    var openRelease by rememberSaveable { mutableStateOf<String?>(null) }
    var pickingView by remember { mutableStateOf(false) }
    val viewAnchor = rememberCouiMenuAnchor()
    // List, Canvas or Slider, kept across launches: it is how you like to browse, not a passing state.
    val viewPrefs = remember { ctx.getSharedPreferences("view", Context.MODE_PRIVATE) }
    var viewMode by remember {
        mutableStateOf(runCatching { ViewMode.valueOf(viewPrefs.getString("mode", null) ?: "") }.getOrDefault(ViewMode.LIST))
    }
    val colors = pageColors()

    // The shelf the list and the canvas show, and what the search is at.
    var shelf by rememberSaveable { mutableStateOf<Shelf?>(null) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val search = rememberCouiSearchBarState(searchOpen)
    var query by rememberSaveable { mutableStateOf("") }
    var searchShelf by rememberSaveable { mutableStateOf<Shelf?>(null) }
    fun closeSearch() {
        searchOpen = false
        query = ""
        searchShelf = null
    }

    // Every widget's readings, once a second while a page shows some: a chart of the last few
    // minutes only fills in if somebody keeps asking. Only one style has the cities sent for their
    // weather, so only on its page are they asked about.
    val showing = openDesign != null || page == Page.WIDGETS
    val cities = openDesign == Presets.WEATHER_CLOCK_TWO_ID
    val values by produceState(emptyMap<String, String>(), resumeTick, showing, cities) {
        if (showing) liveValues(ctx, live = true, cities) { value = it }
    }
    val shown = remember(values, resumeTick, page) { Shown.of(ctx, values) }
    // The small pictures of what is on the Home screen keep to one reading for as long as the page is up.
    var still by remember { mutableStateOf(emptyMap<String, String>()) }
    LaunchedEffect(resumeTick, values.isEmpty()) { still = values }
    val placed by produceState<List<WidgetHelper.Placed>?>(null, resumeTick, HelperInstaller.reports, Adding.added) {
        value = withContext(Dispatchers.IO) { WidgetHelper.placed(ctx) }
    }

    val doing = remember {
        Doing(
            open = { id ->
                Recent.add(ctx, query)
                Adding.seen()
                openDesign = id
            },
            add = { id, columns ->
                Recent.add(ctx, query)
                scope.launch { Adding.add(ctx, id, columns) }
            },
        )
    }
    // Looks for the widget the launcher was asked for, and says so once it is there.
    LaunchedEffect(Adding.asked) { if (Adding.asked != null) Adding.watch(ctx) }

    BackHandler(enabled = searchOpen || openDesign != null || page != Page.WIDGETS) {
        when {
            openDesign != null -> openDesign = null
            searchShelf != null && query.isBlank() -> searchShelf = null
            searchOpen -> closeSearch()
            openRelease != null -> openRelease = null
            changelogOpen -> changelogOpen = false
            aboutOpen -> aboutOpen = false
            else -> page = Page.WIDGETS
        }
    }

    val scrolls = List(5) { rememberScrollState() }
    val listScroll = rememberLazyGridState()
    val changelogScroll = rememberLazyListState()
    // The bar's bodies are one renderer, held for the whole screen and never shared.
    val rendering = remember { if (Build.VERSION.SDK_INT >= 34) runCatching { CouiFloatingRenderer() } else null }
    val pageState = rememberSaveableStateHolder()
    val place = when {
        openDesign != null -> "widget ${Presets.stylesOf(openDesign!!)?.first()?.second?.id ?: openDesign}"
        searchOpen -> "search"
        page == Page.WIDGETS -> viewMode.name
        openRelease != null -> "release $openRelease"
        changelogOpen -> "changelog"
        aboutOpen -> "about"
        else -> page.name
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = colors.background,
        topBar = {
            when {
                openDesign != null -> Unit
                searchOpen -> TopBar {
                    // COUI's own search bar, open from the start.
                    SearchBar(
                        modifier = Modifier.padding(horizontal = EDGE_PAD),
                        state = search,
                        query = query,
                        onQueryChange = {
                            query = it
                            if (it.isNotBlank()) searchShelf = null
                        },
                        onExpandedChange = { if (!it) closeSearch() },
                        placeholder = tr("Weather, battery, steps…"),
                        cancelText = tr("Cancel"),
                        clearDescription = tr("Clear the search"),
                        onSearch = { Recent.add(ctx, query) },
                    )
                }
                page == Page.WIDGETS -> when (viewMode) {
                    ViewMode.LIST -> TopBar { TopName(Page.WIDGETS.title) { RoundButton(Glyphs.Search, tr("Search widgets")) { searchOpen = true } } }
                    ViewMode.CANVAS -> TopBar(veil = false) {
                        Row(Modifier.padding(start = EDGE_PAD), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RoundButton(Glyphs.Search, tr("Search widgets")) { searchOpen = true }
                            ShelfChips(shelf, Modifier.weight(1f), sides = 0.dp) { shelf = it }
                        }
                    }
                    ViewMode.SLIDER -> Unit
                }
                openRelease != null -> TopBar { TopName(tr("What's new"), onBack = { openRelease = null }) }
                changelogOpen -> TopBar { TopName(tr("Changelog"), onBack = { changelogOpen = false }) }
                aboutOpen -> TopBar { TopName("", onBack = { aboutOpen = false }) }
                else -> TopBar { TopName(Page.SETTINGS.title) }
            }
        },
        bottomBar = {
            // A widget's page has its own buttons at the foot instead, and the search the keyboard.
            if (openDesign != null || searchOpen) return@Scaffold
            // The anchor notes where the bar is touched, so the menu grows out of the view button.
            Box(Modifier.couiMenuAnchor(viewAnchor)) {
                BottomBar(
                    page, rendering?.getOrNull(),
                    // The view button belongs to the widgets, so it shows only there.
                    viewMode = viewMode.takeIf { page == Page.WIDGETS },
                    onToggleView = { viewAnchor.open { pickingView = true } },
                ) {
                    aboutOpen = false
                    changelogOpen = false
                    openRelease = null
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
        Box(Modifier.fillMaxSize().consumeWindowInsets(inner)) {
            pageState.SaveableStateProvider(place) {
                val design = openDesign
                val release = openRelease
                when {
                    design != null -> WidgetPage(design, { openDesign = it }, shown, resumeTick, doing) { openDesign = null }
                    searchOpen -> SearchPage(query, searchShelf, shown, inner, doing, { query = it }) {
                        query = ""
                        searchShelf = it
                    }
                    page == Page.WIDGETS -> when (viewMode) {
                        ViewMode.LIST -> HomeListPage(shown, placed, still, shelf, { shelf = it }, listScroll, inner, doing) { searchOpen = true }
                        ViewMode.CANVAS -> WidgetCanvasPage(shown, shelf, inner, doing)
                        ViewMode.SLIDER -> WidgetSliderPage(shown, inner, doing) { searchOpen = true }
                    }
                    release != null -> ReleasePage(release, scrolls[0], inner)
                    changelogOpen -> ChangelogPage(changelogScroll, inner) { openRelease = it }
                    aboutOpen -> AboutPage(scrolls[1], inner) { changelogOpen = true }
                    else -> SettingsPage(resumeTick, scrolls[2], inner, onAbout = { aboutOpen = true }, onLanguage = onLanguage)
                }
            }
        }
    }

    Adding.added?.let { new ->
        AddedPage(new, placed.orEmpty(), shown, doing, onClose = { Adding.seen() }, onAnother = {
            Adding.seen()
            openDesign = null
            closeSearch()
            page = Page.WIDGETS
        })
    }
}

/** COUI's own surface behind what stands at the top of a page, which blurs what goes under it. */
@Composable
private fun TopBar(veil: Boolean = true, content: @Composable () -> Unit) = TopAppBarSurface(bottomExtension = 8.dp) {
    // A veil of the page's own colour as well, or a name would stand on the words going under it.
    val page = pageColors().background
    val shade = remember(page) { Brush.verticalGradient(0f to page, 0.6f to page.copy(alpha = 0.85f), 1f to page.copy(alpha = 0f)) }
    Box(Modifier.fillMaxWidth().then(if (veil) Modifier.background(shade) else Modifier).windowInsetsPadding(CouiTopAppBarDefaults.windowInsets).padding(top = 8.dp, bottom = 8.dp)) { content() }
}

/** A page's name, large, with the way back over it where it was opened from another page. */
@Composable
private fun TopName(name: String, onBack: (() -> Unit)? = null, action: (@Composable () -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().padding(start = if (onBack == null) TEXT_PAD else EDGE_PAD, end = EDGE_PAD).heightIn(min = 44.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    if (onBack != null) RoundButton(Glyphs.Back, tr("Back"), onClick = onBack)
    if (name.isEmpty()) Spacer(Modifier.weight(1f)) else PageName(name, Modifier.weight(1f))
    action?.invoke()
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
            CouiNavigationItem(tr("Widgets"), grid),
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

/** The brand blue the view button wears. */
private val BrandBlue = Color(android.graphics.Color.parseColor(com.widgetlab.app.engine.model.Brand.BLUE))

/** Each view's icon, all from COUI's outlined set. */
@Composable
private fun viewIcon(mode: ViewMode) = when (mode) {
    ViewMode.LIST -> CouiIcons.Outlined.ListFilter
    ViewMode.CANVAS -> CouiIcons.Outlined.LayoutSpliced
    ViewMode.SLIDER -> CouiIcons.Outlined.SliderCustom
}
