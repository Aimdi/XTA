package com.aimdi.xtanative.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aimdi.xtanative.core.backup.FollowGroup
import com.aimdi.xtanative.core.session.DeckGroups
import com.aimdi.xtanative.data.LocalGraph
import com.aimdi.xtanative.ui.StartSteps
import com.aimdi.xtanative.ui.common.BackHandling
import com.aimdi.xtanative.ui.common.BarFirstScaffold
import com.aimdi.xtanative.ui.common.BoxWithConstraints
import com.aimdi.xtanative.ui.common.CenteredPage
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.LocalReducedMotion
import com.aimdi.xtanative.ui.common.Scaffold
import com.aimdi.xtanative.ui.common.TipText
import com.aimdi.xtanative.ui.common.rememberLiveEdges
import com.aimdi.xtanative.ui.common.rememberScreenReaderOn
import com.aimdi.xtanative.ui.feed.MediaModes
import com.aimdi.xtanative.ui.feed.ToTop
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.home_refresh
import com.aimdi.xtanative.ui.group.CustomSettingsScreen
import com.aimdi.xtanative.ui.group.FeedSettingsSheet
import com.aimdi.xtanative.ui.group.GroupFeedScreen
import com.aimdi.xtanative.ui.group.groupFeedViewModel
import com.aimdi.xtanative.ui.plugins.LocalKeptPlace
import com.aimdi.xtanative.ui.plugins.LocalPluginClientBar
import com.aimdi.xtanative.ui.plugins.PluginActions
import com.aimdi.xtanative.ui.plugins.PluginClientBar
import com.aimdi.xtanative.ui.plugins.ShellFeedRow
import com.aimdi.xtanative.ui.plugins.pluginAccent
import com.aimdi.xtanative.ui.post.PostActions
import com.aimdi.xtanative.ui.search.LoadedFeedSearchScreen
import com.aimdi.xtanative.ui.settings.AvatarSheet
import com.aimdi.xtanative.ui.settings.SettingsRoutes
import com.aimdi.xtanative.ui.settings.SettingsSection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** The sheets Home opens over itself. */
internal enum class HomeSheet { FILTER, STRIP, PICKER, NETWORKS, FOLLOWING_FILTERS, AVATAR }

/** What opens over all of Home, its bar included: the search of a timeline's loaded posts, Following's Custom rules. */
internal enum class HomeLayer { LOADED_SEARCH, FOLLOWING_CUSTOM }

/** The screens of other areas that are pages of Home's bar, as the app's navigation makes them: each without a way back. */
class HomeBarScreens(
    val subscriptions: @Composable () -> Unit,
    val trends: @Composable () -> Unit,
    val saved: @Composable () -> Unit,
)

/**
 * Home (XTA's home screen): the reader's pages on the bottom bar (Settings ›
 * Home), the Feed page's timelines (Following, X and the networks pinned
 * there), turned by a drag or picked in the timeline picker, and the account
 * menu the picker leads to. The app opens here once XTA's backup has given it
 * an account.
 */
@Composable
fun HomeScreen(actions: PostActions, routes: HomeRoutes, screens: HomeBarScreens) {
    StartSteps.reached("home")
    val graph = LocalGraph.current
    val networks = LocalHomeNetworks.current
    val vm: HomeViewModel = viewModel { HomeViewModel(graph, networks.available, networks.missing) }
    val loaded by vm.ui.collectAsStateWithLifecycle()
    val failure by vm.failure.collectAsStateWithLifecycle()
    val ui = loaded
    val failed = failure
    if (ui == null && failed != null) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { PagesFailed(failed, vm::resetPages) }
        return
    }
    if (ui == null) {
        // The settings are read in a few milliseconds; until then, the theme's background.
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        return
    }
    // In the desktop's wide frame ([WideFrame]) the column stands beside every screen, Home's look stays wide however narrow Home is.
    val frame = LocalWideFrame.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val deckFits = DeckGroups.fits(maxWidth.value, minOf(maxWidth, maxHeight).value)
        HomeShell(HomeParts(ui, vm, networks, actions, routes, screens), deckFits, frame != null || HomeWide.sidebar(maxWidth.value), frame)
    }
}

/** What Home's parts are given. */
private class HomeParts(val ui: HomeUi, val vm: HomeViewModel, val networks: HomeNetworks, val actions: PostActions, val routes: HomeRoutes, val screens: HomeBarScreens)

/** Where Home stands: the bar's page, the timeline shown, the menu, the sheet and what is open over it. */
@Stable
private class HomeShellState(
    val drawer: DrawerState,
    val bars: HomeBarsState,
    private val barPage: MutableState<String>,
    private val shownTab: MutableState<String>,
    private val tops: MutableState<ToTop>,
    private val networkTops: MutableState<Int>,
    private val barRetaps: MutableState<Map<String, Int>>,
) {
    /** The bar's page shown, by id: it stays shown when the reader reorders the bar. */
    var barId: String
        get() = barPage.value
        set(value) {
            barPage.value = value
        }

    /** The timeline shown, by key: it stays shown when timelines come and go. */
    var shownKey: String
        get() = shownTab.value
        set(value) {
            shownTab.value = value
        }

    // The counts are kept with the rest across a recreated screen: the lists keep what they last answered (ScrollsToTop).
    var toTop by tops
    var networkTop by networkTops

    /** How often each page's place on the bar was tapped again, by the page's id. */
    var retaps by barRetaps
    var sheet by mutableStateOf<HomeSheet?>(null)
    var layer by mutableStateOf<HomeLayer?>(null)

    /** Whether the window is wide enough for the sidebar, where the menu stands beside Home and there is no drawer. */
    var wide by mutableStateOf(false)

    /** The page shown; the first when it left the bar. */
    fun page(ui: HomeUi): BarPage = ui.bar.firstOrNull { it.id == barId } ?: ui.bar.first()

    /** [page] shown, with the bars back on screen, as a page change brings them. */
    fun show(page: BarPage) {
        barId = page.id
        bars.show()
    }

    /** Where the timeline shown stands among [ui]'s: Following's place when it went, as XTA falls back to Following. */
    fun index(ui: HomeUi): Int = HomeStrip.indexOf(ui.tabs, shownKey)

    /** The timeline at [index] shown, or, when it is the one shown, back at its top. */
    fun turnTo(ui: HomeUi, index: Int) {
        val tab = ui.tabs.getOrNull(index) ?: return
        if (tab.key == ui.tabs.getOrNull(index(ui))?.key) toTop = ToTop(index, toTop.count + 1) else shownKey = tab.key
    }

    fun retapped(page: BarPage) {
        retaps = retaps + (page.id to (retaps[page.id] ?: 0) + 1)
    }
}

@Composable
private fun rememberShell(ui: HomeUi): HomeShellState {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    // A screen reader keeps the bars put, as XTA's does.
    val bars = rememberHomeBars(ui.hideOnScroll && !rememberScreenReaderOn())
    val bar = rememberSaveable { mutableStateOf(ui.bar.getOrElse(ui.initialBarIndex) { ui.bar.first() }.id) }
    val shown = rememberSaveable { mutableStateOf(ui.tabs.getOrNull(ui.initialIndex)?.key ?: HomeTab.Following.key) }
    val tops = rememberSaveable(saver = TopSavers.toTop) { mutableStateOf(ToTop(0, 0)) }
    val networkTops = rememberSaveable { mutableStateOf(0) }
    val retaps = rememberSaveable(saver = TopSavers.counts) { mutableStateOf(emptyMap<String, Int>()) }
    return remember(drawer, bars) { HomeShellState(drawer, bars, bar, shown, tops, networkTops, retaps) }
}

/** Home's to-the-top counts as a recreated screen keeps them. */
private object TopSavers {
    val toTop: Saver<MutableState<ToTop>, List<Int>> = Saver(
        save = { listOf(it.value.page, it.value.count) },
        restore = { mutableStateOf(ToTop(it[0], it[1])) },
    )
    val counts: Saver<MutableState<Map<String, Int>>, ArrayList<String>> = Saver(
        save = { state -> ArrayList(state.value.flatMap { (id, n) -> listOf(id, n.toString()) }) },
        restore = { saved -> mutableStateOf(saved.chunked(2).mapNotNull { (id, n) -> n.toIntOrNull()?.let { id to it } }.toMap()) },
    )
}

@Composable
private fun HomeShell(parts: HomeParts, deckFits: Boolean, wide: Boolean, frame: WideFrame?) {
    StartSteps.reached("home shell")
    val ui = parts.ui
    val shell = rememberShell(ui)
    val scope = rememberCoroutineScope()
    val graph = LocalGraph.current
    // Following's order and rules alone: its feed is read only while it is shown, as XTA mounts it.
    val following: FollowingSettingsViewModel = viewModel { FollowingSettingsViewModel(graph) }
    KeepShownTab(shell, ui, parts.vm)
    TakeRequests(shell, ui)
    val unread = unreadKeys(ui, parts.vm, parts.networks)
    val page = shell.page(ui)
    val index = shell.index(ui)
    val refresh = rememberRefresh(page, ui.tabs.getOrNull(index), parts.networks)
    // Shift+Esc: the timeline shown counts as read, as its Mark all as read does.
    MarksReadWithKeys { (page == BarPage.Feed).also { feed -> if (feed) ui.tabs.getOrNull(index)?.let(parts.vm::markRead) } }
    DesktopShortcuts(
        refresh = refresh,
        turn = { by -> if (page == BarPage.Feed) DesktopKeys.turned(index, ui.tabs.size, by)?.let { shell.turnTo(ui, it) } },
        jump = { digit -> if (page == BarPage.Feed) DesktopKeys.pageAt(digit, ui.tabs.size)?.let { shell.turnTo(ui, it) } },
        isOpen = { shell.drawer.isOpen || shell.sheet != null || shell.layer != null },
        close = {
            shell.sheet = null
            shell.layer = null
            scope.launch { shell.drawer.close() }
        },
    )
    // A window widened past the sidebar's breakpoint shows the menu beside Home: a drawer open then closes.
    shell.wide = wide
    LaunchedEffect(wide, shell.drawer.targetValue) { if (wide && shell.drawer.targetValue == DrawerValue.Open) shell.drawer.snapTo(DrawerValue.Closed) }
    val feedCalls = FeedPageCalls(
        // In a wide window the menu stands open beside Home; beside the desktop's rail, the rail opens it over the window.
        openMenu = { openMenu(shell, frame, scope) }.takeIf { PluginSwitcher.offersMenu(wide, railMenu = frame?.openMenu != null) },
        openSheet = { shell.sheet = it },
        openLayer = { shell.layer = it },
        onTab = { shell.turnTo(ui, it) },
        toTitleTop = { shell.toTop = ToTop(index, shell.toTop.count + 1) },
        onOrder = { sort ->
            following.actions.setSort(sort)
            if (FollowingBar.opensCustom(sort)) shell.layer = HomeLayer.FOLLOWING_CUSTOM
        },
    )
    if (frame != null) FollowedByFrame(frame, page) { index -> barTapped(shell, ui, index) }
    // The button that opens the timeline switcher, under which the desktop's switcher drops down.
    val anchorScope = rememberCoroutineScope()
    val anchor = remember(anchorScope) { SwitcherAnchor(anchorScope) }
    CompositionLocalProvider(LocalSwitcherAnchor provides anchor) {
        Row(Modifier.fillMaxSize()) {
            // The frame's column stands beside every screen, Home's included.
            if (wide && frame == null) {
                HomeSidebar(parts, shell, page, deckFits, unread)
                VerticalDivider()
            }
            // Clipped: the closed drawer's sheet waits just past the start edge, over the sidebar otherwise.
            Box(Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
                HomeDrawer(parts, shell, deckFits, unread) {
                    HomeBody(parts, shell, page, followingLook(following, ui, unread), unread, refresh, feedCalls, wide)
                }
                HomeLayers(parts, shell, following)
            }
        }
        HomeSheets(parts, shell, following, unread)
    }
    StartSteps.reached("home shell composed")
}

/**
 * The navigation of a wide window ([HomeWide]): the account menu standing
 * open down Home's start edge, with the bar's pages in it, the one shown
 * marked, so nothing has to be opened to move about and the pages keep the
 * window's whole height.
 */
@Composable
private fun HomeSidebar(parts: HomeParts, shell: HomeShellState, page: BarPage, deckFits: Boolean, unread: Set<String>) {
    val ui = parts.ui
    // A Surface gives the menu's text the page's content colour, as the drawer's sheet does.
    Surface(Modifier.width(HomeWide.SIDEBAR_WIDTH.dp).fillMaxHeight(), color = MaterialTheme.colorScheme.background) {
        AccountMenu(
            ui = ui,
            routes = parts.routes,
            deckFits = deckFits,
            unread = unread,
            onGo = { parts.routes.openIfExists(it) },
            onGroup = { parts.routes.openGroup(it.id) },
            onClose = null,
            onAvatar = { shell.sheet = HomeSheet.AVATAR },
            pages = {
                itemsIndexed(ui.bar, key = { _, barPage -> "page-" + barPage.id }) { index, barPage ->
                    NavRow(
                        label = barLabel(barPage, ui),
                        selected = barPage == page,
                        onClick = { barTapped(shell, ui, index) },
                        icon = { BarPageIcon(barPage, barPage == page, ui, parts.networks) },
                    )
                }
            },
        )
    }
}

/** The account menu (XTA's home drawer) around Home, opened from the timeline picker. */
@Composable
private fun HomeDrawer(parts: HomeParts, shell: HomeShellState, deckFits: Boolean, unread: Set<String>, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    fun go(route: String) {
        scope.launch { shell.drawer.snapTo(DrawerValue.Closed) }
        parts.routes.openIfExists(route)
    }
    LaunchedEffect(shell.drawer.isOpen) { if (shell.drawer.isOpen) parts.vm.reloadUnread() }
    // The menu is first made when the drawer is first asked to open. Closed, it was composed and measured
    // at every start of the app, in the frame the reader waits for (native/PERF.md).
    // The answer is a plain value the sheet's content takes, so the content is drawn again the moment it turns.
    val menuMade = remember { booleanArrayOf(false) }
    val showsMenu = DrawerMenu.makes(menuMade[0], shell.drawer.targetValue == DrawerValue.Open, shell.drawer.isOpen, shell.drawer.isAnimationRunning)
    if (showsMenu) menuMade[0] = true
    ModalNavigationDrawer(
        drawerState = shell.drawer,
        // Swipes belong to the timelines: the drawer opens from the picker or a drag from the edge, and closes with a swipe too.
        gesturesEnabled = shell.drawer.isOpen,
        drawerContent = {
            // Made afresh at a new interface size (Ctrl+Alt with + −): the sheet keeps its width in pixels for the
            // scale it grows by when dragged, so a closed one would otherwise peek in by the difference.
            key(LocalDensity.current.density) {
                // Closed, the sheet still stands beside the window, out of sight: Tab passes it by, as it shows nothing.
                val shut = Modifier.focusProperties { onEnter = { if (shell.drawer.shut()) cancelFocusChange() } }.focusGroup()
                ModalDrawerSheet(shut, drawerContainerColor = MaterialTheme.colorScheme.background) {
                    if (showsMenu) AccountMenu(
                        ui = parts.ui,
                        routes = parts.routes,
                        deckFits = deckFits,
                        unread = unread,
                        onGo = ::go,
                        onGroup = { group -> openGroup(group, parts.routes, shell.drawer, scope) },
                        onClose = { scope.launch { shell.drawer.close() } },
                        onAvatar = { shell.sheet = HomeSheet.AVATAR },
                    )
                }
            }
        },
        content = { Box(Modifier.fillMaxSize().then(if (shell.wide) Modifier else Modifier.drawerEdge(shell.drawer))) { content() } },
    )
}

/** Closed and staying so: not on its way open, when the keys may go in. */
private fun DrawerState.shut(): Boolean = isClosed && targetValue == DrawerValue.Closed

/**
 * The account menu opened from Home (the timeline picker, its sheet): its
 * drawer; in a wide window none, as the menu stands open beside Home, but
 * beside the desktop's rail the whole menu over the window ([WideFrame.openMenu]).
 */
private fun openMenu(shell: HomeShellState, frame: WideFrame?, scope: CoroutineScope) {
    if (!shell.wide) scope.launch { shell.drawer.open() } else frame?.openMenu?.invoke()
}

/** The bar's page shown, above the bar, which slips away as the page is scrolled down. */
@Composable
private fun HomeBody(parts: HomeParts, shell: HomeShellState, page: BarPage, following: FollowingLook, unread: Set<String>, refresh: () -> Unit, feedCalls: FeedPageCalls, wide: Boolean) {
    StartSteps.reached("home body")
    val ui = parts.ui
    val takeover = remember { NetworkBarTakeover() }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            StartSteps.reached("bottom bar")
            HomeBottomBar(
                ui,
                ui.bar.indexOf(page),
                shell.bars,
                parts.networks,
                onPage = { index -> barTapped(shell, ui, index) },
                onNetworks = { shell.sheet = HomeSheet.NETWORKS },
                onHoldHome = { shell.sheet = HomeSheet.PICKER },
                sections = takeover.onBar(page),
                hidden = takeover.hidesBar(page),
                beside = wide,
            )
        },
    ) { padding ->
        StartSteps.reached("page")
        // The bottom bar's height changes at every frame of its slide: the pages are measured with it, not composed again.
        val bottom = rememberLiveEdges(padding).second
        CompositionLocalProvider(LocalNetworkBarTakeover provides takeover) {
        Column(Modifier.fillMaxSize().padding(bottom).consumeWindowInsets(bottom)) {
        if (page !is BarPage.Network && page != BarPage.Saved) {
            XReadNoticeBar(onAccounts = { if (parts.routes.exists(HomeDestination.SETTINGS.route)) parts.routes.open(SettingsRoutes.of(SettingsSection.ACCOUNT)) })
        }
        Box(Modifier.weight(1f).fillMaxWidth().nestedScroll(shell.bars.connection)) {
            BarPageHost(page, shell.retaps) { shown ->
                when (shown) {
                    BarPage.Feed -> HomeFeedPage(
                        ui,
                        parts.vm,
                        TimelinesState(shell.index(ui), shell.toTop, unread),
                        following,
                        parts.networks,
                        parts.actions,
                        parts.routes,
                        refresh,
                        feedCalls,
                    )
                    BarPage.Subscriptions -> parts.screens.subscriptions()
                    BarPage.Trending -> CenteredPage { parts.screens.trends() }
                    BarPage.Saved -> parts.screens.saved()
                    is BarPage.Network -> if (shown.id in ui.missing) {
                        MissingPage(onChoose = { if (parts.routes.exists(HomeDestination.SETTINGS.route)) parts.routes.open(SettingsRoutes.of(SettingsSection.HOME)) })
                    } else {
                        NetworkPage(shown.id, ui, parts.networks, shell.networkTop, refresh, parts.vm::setTopBarPins, takeover, parts.routes)
                    }
                    is BarPage.Group -> GroupFeedScreen(shown.groupId, parts.actions, onBack = null)
                }
            }
        }
        }
        }
    }
}

/**
 * A page of the bar, its state kept while another is shown, as XTA keeps its
 * pages alive; it fades in, at once while motion is reduced. Only the page
 * shown is composed: the one left goes at once rather than fading out, so two
 * timelines are never laid out and drawn together. Each is told how often its
 * place on the bar was tapped again ([LocalBarRetap]).
 */
@Composable
private fun BarPageHost(page: BarPage, retaps: Map<String, Int>, content: @Composable (BarPage) -> Unit) {
    val holder = rememberSaveableStateHolder()
    val reduced = LocalReducedMotion.current
    val last = remember { arrayOf(page.id) }
    val from = BarPageFade.from(last[0], page.id, reduced)
    SideEffect { last[0] = page.id }
    key(page.id) {
        val fade = remember { Animatable(from) }
        LaunchedEffect(Unit) { if (fade.value < 1f) fade.animateTo(1f, tween(PAGE_FADE_MS)) }
        Box(Modifier.graphicsLayer { alpha = fade.value }) {
            holder.SaveableStateProvider(page.id) {
                CompositionLocalProvider(LocalBarRetap provides (retaps[page.id] ?: 0)) { content(page) }
            }
        }
    }
}

/** How a page of the bar comes in ([BarPageHost]). */
internal object BarPageFade {
    /** The opacity page [shown] starts at after [previous]: faded in when it is another page and motion is not reduced. */
    fun from(previous: String, shown: String, reduced: Boolean): Float = if (previous != shown && !reduced) 0f else 1f
}

private const val PAGE_FADE_MS = 150

/**
 * The bar tapped (_onBarDestination): another page is shown at once, and
 * Discover reached from a network's page searches that network; its own
 * page again goes back to the top of what it shows, and Discover, already
 * there, puts the cursor in its search.
 */
private fun barTapped(shell: HomeShellState, ui: HomeUi, index: Int) {
    val tapped = ui.bar.getOrNull(index) ?: return
    shell.bars.show()
    val from = shell.page(ui)
    if (tapped != from) {
        if (tapped == BarPage.Trending && from is BarPage.Network) HomeRequests.searchIn(from.id)
        shell.show(tapped)
        return
    }
    when (tapped) {
        BarPage.Feed -> shell.toTop = ToTop(shell.index(ui), shell.toTop.count + 1)
        is BarPage.Network -> shell.networkTop++
        else -> shell.retapped(tapped)
    }
}

/** A network as a page of the bar: its name and options over its timeline. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NetworkPage(id: String, ui: HomeUi, networks: HomeNetworks, toTop: Int, refresh: () -> Unit, onPins: (String, List<String>) -> Unit, takeover: NetworkBarTakeover, routes: HomeRoutes) {
    // A plugin hands its sections and feeds to Home's bars rather than drawing its own strip.
    val client = remember(id) { PluginClientBar() }
    val owner = NetworkBarRules.owner(BarPage.Network(id))!!
    DisposableEffect(takeover, id, client) {
        takeover.show(owner, id, client)
        onDispose { takeover.show(owner, null, null) }
    }
    // On the desktop Tab walks the bar before the timeline under it, as the eye reads them.
    BarFirstScaffold(
        barFirst = LocalDesktopActions.current != null,
        topBar = {
            val extras = takeover.on(BarPage.Network(id))?.split?.more.orEmpty()
            Column {
                TopAppBar(
                    title = { TipText(ui.networks.firstOrNull { it.id == id }?.title ?: id, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    actions = {
                        // Off Home's Feed there is no plugin sheet: the plugin's own entries stay its ⋮ ([ShellMenuButton]).
                        PluginActions(client)
                        key(id) { NetworkActions(id, ui, networks, onPins, routes, extras) }
                        if (LocalDesktopActions.current != null) IconTip(stringResource(Res.string.home_refresh)) { IconButton(onClick = refresh) { Icon(Icons.Filled.Refresh, stringResource(Res.string.home_refresh)) } }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
                // The plugin's feeds, or sections that do not make the bottom bar, run as its feed row, as on Home's Feed.
                val handed = client.feeds
                val tabs = client.content?.tabs?.value.orEmpty()
                val rows = ShellRows.of(handed?.feeds, tabs, onBar = takeover.on(BarPage.Network(id)) != null)
                val accent = pluginAccent(client.content?.accent?.value)
                rows.sections?.let { ShellFeedRow(it, null, accent) }
                rows.feeds?.let { ShellFeedRow(it, handed?.filter, accent) }
            }
        },
    ) { padding ->
        val (top, bottom) = rememberLiveEdges(padding)
        Box(Modifier.fillMaxSize().padding(top)) {
            // Its own values, apart from the same plugin pinned on Home's Feed: a section picked here stays here.
            CompositionLocalProvider(LocalPluginClientBar provides client, LocalKeptPlace provides owner) {
                networks.Page(id, bottom, toTop)
            }
        }
    }
}

/** What Following's bar shows. */
@Composable
private fun followingLook(following: FollowingSettingsViewModel, ui: HomeUi, unread: Set<String>): FollowingLook {
    val feed by following.ui.collectAsStateWithLifecycle()
    val media by MediaModes.keys.collectAsStateWithLifecycle()
    return FollowingLook(
        feed = feed,
        mediaOnly = FollowingBar.MEDIA_KEY in media,
        unread = ui.tabs.any { it !is HomeTab.Group &&  it.key in unread },
        accountsOff = HomeFilter.turnedOff(ui.filter, ui.session.accounts, ui.session.groups),
    )
}

/**
 * The timeline shown stays shown as timelines come and go (a network pinned
 * before it); one that went gives way to Following, as XTA's Home does. A
 * timeline shown is remembered, and the unread marks are read again.
 */
@Composable
private fun KeepShownTab(shell: HomeShellState, ui: HomeUi, vm: HomeViewModel) {
    LaunchedEffect(ui.tabs) {
        if (ui.tabs.none { it.key == shell.shownKey }) shell.shownKey = HomeTab.Following.key
    }
    LaunchedEffect(shell.shownKey) {
        ui.tabs.firstOrNull { it.key == shell.shownKey }?.let(vm::opened)
        vm.reloadUnread()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.reloadUnread() }
}

/** A timeline another screen asked for (a group's title menu): the Feed page, on that timeline. */
@Composable
private fun TakeRequests(shell: HomeShellState, ui: HomeUi) {
    val asked by HomeRequests.tab.collectAsStateWithLifecycle()
    LaunchedEffect(asked, ui.tabs) {
        val key = asked ?: return@LaunchedEffect
        HomeRequests.taken(key)
        if (BarPage.Feed in ui.bar) shell.show(BarPage.Feed)
        if (ui.tabs.any { it.key == key }) shell.shownKey = key
    }
    // A page of the bar picked in the wide frame's column while another screen was shown.
    val askedPage by HomeRequests.page.collectAsStateWithLifecycle()
    LaunchedEffect(askedPage, ui.bar) {
        val id = askedPage ?: return@LaunchedEffect
        HomeRequests.pageTaken(id)
        ui.bar.firstOrNull { it.id == id }?.let(shell::show)
    }
    // Alt+Home: the page Home starts on (Settings › Home's first page), not the one last picked on the bar or sidebar.
    val toStart by HomeRequests.start.collectAsStateWithLifecycle()
    LaunchedEffect(toStart) {
        if (!HomeRequests.startTaken()) return@LaunchedEffect
        shell.sheet = null
        shell.layer = null
        shell.show(HomeBar.startPage(ui.bar, ui.initialBarIndex))
    }
}

/** What opens over all of Home: the search of the shown timeline's loaded posts, and Following's Custom rules. */
@Composable
private fun HomeLayers(parts: HomeParts, shell: HomeShellState, following: FollowingSettingsViewModel) {
    when (shell.layer) {
        HomeLayer.LOADED_SEARCH -> LoadedPostsSearch(parts.ui.tabs.getOrNull(shell.index(parts.ui)), parts.actions) { shell.layer = null }
        HomeLayer.FOLLOWING_CUSTOM -> {
            val feed by following.ui.collectAsStateWithLifecycle()
            BackHandling(enabled = true) { shell.layer = null }
            CustomSettingsScreen(feed, following.actions, onBack = { shell.layer = null })
        }
        null -> Unit
    }
}

/** The search of what [tab]'s feed has loaded (XTA's LoadedSearchButton): Following's or X's. */
@Composable
private fun LoadedPostsSearch(tab: HomeTab?, actions: PostActions, onClose: () -> Unit) {
    if (tab == HomeTab.Following) {
        val vm = groupFeedViewModel(null)
        val threads = vm.ui.collectAsStateWithLifecycle().value.run.shown.threads
        LoadedFeedSearchScreen(threads, actions, onClose, posts = vm.plugin.collectAsStateWithLifecycle().value.shown)
        return
    }
    val threads = when (tab) {
        HomeTab.ForYou -> forYouViewModel().ui.collectAsStateWithLifecycle().value.threads
        HomeTab.Following, is HomeTab.Network, is HomeTab.Group, null -> emptyList()
    }
    LoadedFeedSearchScreen(threads, actions, onClose)
}

/** The sheets over Home: Home feed accounts, the plugin timelines, the timeline picker, the bar's networks and Following's filters. */
@Composable
private fun HomeSheets(parts: HomeParts, shell: HomeShellState, following: FollowingSettingsViewModel, unread: Set<String>) {
    val ui = parts.ui
    val frame = LocalWideFrame.current
    val scope = rememberCoroutineScope()
    val close = { shell.sheet = null }
    LaunchedEffect(shell.sheet) { if (shell.sheet == HomeSheet.PICKER) parts.vm.reloadUnread() }
    when (shell.sheet) {
        HomeSheet.FILTER -> HomeFilterSheet(ui, onApply = { draft ->
            parts.vm.apply(draft)
            close()
        }, onDismiss = close)
        HomeSheet.STRIP -> StripSheet(
            ui,
            parts.networks,
            parts.routes,
            onOpen = { id ->
                close()
                showTimeline(shell, ui, HomeTab.Network(id).key)
            },
            onPin = parts.vm::pin,
            onUnpin = parts.vm::unpin,
            onMove = parts.vm::move,
            onStep = parts.vm::step,
            onDismiss = close,
        )
        HomeSheet.PICKER -> PluginSwitcherSheet(
            ui,
            parts.networks,
            shown = ui.tabs.firstOrNull { it.key == shell.shownKey },
            unread = unread,
            calls = SwitcherCalls(
                onTimeline = { tab ->
                    close()
                    showTimeline(shell, ui, tab.key)
                },
                onGroup = { group ->
                    close()
                    openGroup(group, parts.routes, shell.drawer, scope)
                },
                onNetwork = { id ->
                    close()
                    showTimeline(shell, ui, HomeTab.Network(id).key)
                },
                onAdd = { shell.sheet = HomeSheet.STRIP },
                onMenu = {
                    close()
                    openMenu(shell, frame, scope)
                }.takeIf { PluginSwitcher.offersMenu(shell.wide, railMenu = frame?.openMenu != null) },
                onManage = {
                    close()
                    parts.routes.openIfExists(HomeDestination.PLUGINS.route)
                },
                onSettings = {
                    close()
                    parts.routes.openIfExists(HomeDestination.SETTINGS.route)
                },
                onDismiss = close,
                onAvatar = { shell.sheet = HomeSheet.AVATAR },
                onSubscriptions = subscriptionsOpener(parts.routes, close),
            ),
        )
        HomeSheet.NETWORKS -> NetworksSheet(
            ui,
            parts.networks,
            current = (shell.page(ui) as? BarPage.Network)?.id,
            onPick = { id ->
                close()
                parts.vm.touched(id)
                ui.bar.indexOf(BarPage.Network(id)).takeIf { it >= 0 }?.let { barTapped(shell, ui, it) }
            },
            onAdd = { shell.sheet = HomeSheet.STRIP },
            onDismiss = close,
        )
        HomeSheet.FOLLOWING_FILTERS -> {
            val feed by following.ui.collectAsStateWithLifecycle()
            FeedSettingsSheet(feed, following.actions, onCustom = {
                close()
                shell.layer = HomeLayer.FOLLOWING_CUSTOM
            }, onDismiss = close, following = true)
        }
        HomeSheet.AVATAR -> AvatarSheet(onDismiss = close)
        null -> Unit
    }
}

/** The Feed page on the timeline [key]: back to its top when it is shown; a network just pinned is shown once it is on Home. */
private fun showTimeline(shell: HomeShellState, ui: HomeUi, key: String) {
    if (BarPage.Feed in ui.bar) shell.show(BarPage.Feed)
    val index = ui.tabs.indexOfFirst { it.key == key }
    if (index >= 0) shell.turnTo(ui, index) else shell.shownKey = key
}

/** A group picked in the menu or the picker: its own screen, as XTA opens it. */
private fun openGroup(group: FollowGroup, routes: HomeRoutes, drawer: DrawerState, scope: CoroutineScope) {
    // Closed at once: an animation cut short by leaving would come back open.
    scope.launch { drawer.snapTo(DrawerValue.Closed) }
    routes.openGroup(group.id)
}

/**
 * The feeds with the unread dot: Following, X and the groups by their read
 * marks, as XTA's unread store reads them; networks answer for themselves.
 */
@Composable
internal fun unreadKeys(ui: HomeUi, vm: HomeViewModel, networks: HomeNetworks): Set<String> {
    val feeds by vm.unread.collectAsStateWithLifecycle()
    val lit = ui.tabs.filterIsInstance<HomeTab.Network>().filter { tab -> key(tab.id) { networks.unread(tab.id) } }
    return if (lit.isEmpty()) feeds else feeds + lit.map { it.key }
}

/** What refreshing the page shown does: its timeline read again, the desktop's button and F5. */
@Composable
private fun rememberRefresh(page: BarPage, tab: HomeTab?, networks: HomeNetworks): () -> Unit = key(page.id, tab?.key) {
    when (page) {
        BarPage.Feed -> rememberTabRefresh(tab, networks)
        is BarPage.Network -> remember(page.id) { { networks.refresh(page.id) } }
        is BarPage.Group -> {
            val vm = groupFeedViewModel(page.groupId)
            remember(vm) { { vm.refresh() } }
        }
        BarPage.Subscriptions, BarPage.Trending, BarPage.Saved -> remember { {} }
    }
}

@Composable
private fun rememberTabRefresh(tab: HomeTab?, networks: HomeNetworks): () -> Unit = when (tab) {
    HomeTab.Following -> {
        val vm = groupFeedViewModel(null)
        remember(vm) { { vm.refresh() } }
    }
    HomeTab.ForYou -> {
        val vm = forYouViewModel()
        remember(vm) { { vm.refresh() } }
    }
    is HomeTab.Network -> remember(tab.id) { { networks.refresh(tab.id) } }
    is HomeTab.Group, null -> remember { {} }
}

/** When the account menu inside the drawer is made. */
internal object DrawerMenu {
    /**
     * Whether the menu is composed: once it has been ([made]), and from the
     * moment the drawer is asked to open, is open or is moving. A drawer
     * that was never opened holds an empty sheet of its own width.
     */
    fun makes(made: Boolean, opening: Boolean, open: Boolean, moving: Boolean): Boolean = made || opening || open || moving
}
