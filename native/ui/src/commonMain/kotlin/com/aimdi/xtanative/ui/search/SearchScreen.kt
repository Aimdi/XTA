package com.aimdi.xtanative.ui.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aimdi.xtanative.core.format.Formats
import com.aimdi.xtanative.core.x.model.XThread
import com.aimdi.xtanative.core.x.search.XAdvancedSearch
import com.aimdi.xtanative.data.LocalGraph
import com.aimdi.xtanative.ui.common.BoxWithConstraints
import com.aimdi.xtanative.ui.common.Hairline
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.LocalReducedMotion
import com.aimdi.xtanative.ui.common.Scaffold
import com.aimdi.xtanative.ui.common.SearchField
import com.aimdi.xtanative.ui.common.TipText
import com.aimdi.xtanative.ui.common.TopBarBack
import com.aimdi.xtanative.ui.common.WithReadingColumn
import com.aimdi.xtanative.ui.common.XtaTab
import com.aimdi.xtanative.ui.common.scrollToTop
import com.aimdi.xtanative.ui.community.CommunityRow
import com.aimdi.xtanative.ui.feed.feedThreads
import com.aimdi.xtanative.ui.feed.rememberFeedLayout
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.back
import com.aimdi.xtanative.ui.generated.resources.discover_accounts
import com.aimdi.xtanative.ui.generated.resources.discover_advanced_search
import com.aimdi.xtanative.ui.generated.resources.discover_antennas
import com.aimdi.xtanative.ui.generated.resources.discover_clear
import com.aimdi.xtanative.ui.generated.resources.discover_communities
import com.aimdi.xtanative.ui.generated.resources.discover_filter_value
import com.aimdi.xtanative.ui.generated.resources.discover_find_people
import com.aimdi.xtanative.ui.generated.resources.discover_go_to
import com.aimdi.xtanative.ui.generated.resources.discover_media
import com.aimdi.xtanative.ui.generated.resources.discover_no_results
import com.aimdi.xtanative.ui.generated.resources.discover_popular
import com.aimdi.xtanative.ui.generated.resources.discover_recent
import com.aimdi.xtanative.ui.generated.resources.discover_search
import com.aimdi.xtanative.ui.generated.resources.discover_search_x
import com.aimdi.xtanative.ui.generated.resources.problem_unable_to_load_the_next_page_of_tweets
import com.aimdi.xtanative.ui.generated.resources.saved_search_library
import com.aimdi.xtanative.ui.home.DesktopKeys
import com.aimdi.xtanative.ui.home.DesktopShortcuts
import com.aimdi.xtanative.ui.home.foundWithKeys
import com.aimdi.xtanative.ui.home.rememberLeaveField
import com.aimdi.xtanative.ui.media.SharedFeedPlayer
import com.aimdi.xtanative.ui.media.mediaGrid
import com.aimdi.xtanative.ui.media.rememberMediaGridRows
import com.aimdi.xtanative.ui.plugins.ScrollsToTop
import com.aimdi.xtanative.ui.post.PostActions
import com.aimdi.xtanative.ui.saved.SavedIcons
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import org.jetbrains.compose.resources.stringResource

/** Where the search screen leads, besides posts and profiles: communities, the antennas and the search of the reader's library. */
class SearchActions(val openCommunity: (id: String) -> Unit, val openAntennas: () -> Unit, val openLibrary: (query: String) -> Unit)

/**
 * XTA's search of X: the field (with the advanced search behind its filter
 * button), Popular, Recent, Media, Accounts and Communities; recent searches
 * until something is searched, and the filters set as chips above the results.
 * The field takes the keyboard when nothing is searched yet, or with
 * [focusOnOpen] (a profile's search, its query ready to add to).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(initial: String?, initialTab: SearchTab, actions: PostActions, searchActions: SearchActions, onBack: () -> Unit, focusOnOpen: Boolean = false) {
    val graph = LocalGraph.current
    val vm: SearchViewModel = viewModel { SearchViewModel(graph, initial, initialTab) }
    val state by vm.ui.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    var field by remember { mutableStateOf(TextFieldValue(state.text, TextRange(state.text.length))) }
    LaunchedEffect(state.textSet) {
        if (field.text != state.text) field = TextFieldValue(state.text, TextRange(state.text.length))
    }
    val focus = remember { FocusRequester() }
    val leaveField = rememberLeaveField()
    // The recent searches under the field, which the desktop's ↓ and ↑ highlight from it.
    val shownRecent = if (state.view.hasQuery) emptyList() else recent
    val pick = rememberRecentPick()
    val searchRecent = { query: String ->
        vm.searchAgain(query)
        leaveField()
    }
    // The field takes the keyboard as the screen opens, not again when the reader comes back to it from a result.
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!opened && (initial.isNullOrBlank() || focusOnOpen)) focus.requestFocus()
        opened = true
    }
    // The shown tab picked again takes its results back to the top, as Home's timelines do.
    var retaps by rememberSaveable { mutableIntStateOf(0) }
    val pickTab: (SearchTab) -> Unit = { tab -> if (tab == state.tab) retaps++ else vm.select(tab) }
    // F5 and Ctrl+R read the shown tab again; ← → and Ctrl+Tab turn the tabs, as on Home.
    DesktopShortcuts(
        refresh = { if (state.view.hasQuery) vm.retry(state.tab) },
        turn = { by -> DesktopKeys.turned(state.tab.ordinal, SearchTab.entries.size, by)?.let { vm.select(SearchTab.entries[it]) } },
        jump = { digit -> DesktopKeys.pageAt(digit, SearchTab.entries.size)?.let { pickTab(SearchTab.entries[it]) } },
        isOpen = { state.editing != null },
        close = vm::closeAdvanced,
    )
    val searchField = @Composable { modifier: Modifier ->
        XSearchField(
            value = field,
            onValueChange = {
                field = it
                vm.type(it.text)
            },
            filters = state.view.advanced.activeFilters.size,
            onSearch = {
                vm.submit()
                leaveField()
            },
            onClear = {
                vm.clear()
                focus.requestFocus()
            },
            onAdvanced = vm::openAdvanced,
            modifier = modifier.focusRequester(focus).foundWithKeys().pickedFromRecent(pick, shownRecent, field.text, searchRecent),
        )
    }

    // The bar stands in the page's column rather than in the scaffold's top bar: Tab goes from the field and the
    // tabs on to the recent searches under them, rather than past them (a scaffold's body comes first to Tab).
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(Modifier.fillMaxSize()) {
            SearchHeader(
                hasQuery = state.view.hasQuery,
                query = state.view.query,
                tab = state.tab,
                onTab = pickTab,
                searchActions = searchActions,
                onBack = onBack,
                field = searchField,
            )
            Formats.handleOf(field.text)?.let { handle -> GoToRow(handle) { actions.openProfile(handle) } }
            if (!state.view.hasQuery) {
                RecentSearchesBar(
                    recent,
                    onSelect = searchRecent,
                    onRemove = vm::removeRecent,
                    onClear = vm::clearRecent,
                    highlighted = pick.of(recent),
                )
                StartState(state.tab)
            } else {
                FilterStrip(SearchFilters.chips(state.view.advanced)) { filter ->
                    vm.clearFilter(filter)
                    leaveField()
                }
                Results(vm, state.tab, retaps, actions, searchActions, PaddingValues(bottom = padding.calculateBottomPadding()))
            }
        }
    }
    state.editing?.let { filters ->
        AdvancedSearchDialog(
            filters = filters,
            onChange = vm::edit,
            onApply = {
                vm.applyAdvanced()
                leaveField()
            },
            onDismiss = vm::closeAdvanced,
        )
    }
}

/**
 * The bar: on a narrow screen or at large text, "Search X" over the field,
 * as XTA lays it out; wider, the field in the title. The tabs under it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchHeader(
    hasQuery: Boolean,
    query: String,
    tab: SearchTab,
    onTab: (SearchTab) -> Unit,
    searchActions: SearchActions,
    onBack: () -> Unit,
    field: @Composable (Modifier) -> Unit,
) {
    BoxWithConstraints {
        val separate = maxWidth < 600.dp || LocalDensity.current.fontScale >= 1.3f
        Column {
            TopAppBar(
                navigationIcon = {
                    TopBarBack(onBack)
                },
                title = {
                    if (separate) {
                        TipText(stringResource(Res.string.discover_search_x), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else {
                        field(Modifier.fillMaxWidth().padding(end = 8.dp))
                    }
                },
                actions = {
                    IconTip(stringResource(Res.string.saved_search_library)) { IconButton(onClick = { searchActions.openLibrary(query) }) { Icon(SavedIcons.ManageSearch, stringResource(Res.string.saved_search_library)) } }
                    IconTip(stringResource(Res.string.discover_antennas)) { IconButton(onClick = searchActions.openAntennas) { Icon(DiscoverIcons.Sensors, stringResource(Res.string.discover_antennas)) } }
                    if (hasQuery) FollowMenu(FollowTarget.Search(query))
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
            if (separate) field(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
            SearchTabs(tab, onTab)
        }
    }
}

@Composable
private fun XSearchField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    filters: Int,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    onAdvanced: () -> Unit,
    modifier: Modifier,
) {
    SearchField(
        value = value,
        onValueChange = onValueChange,
        placeholder = stringResource(Res.string.discover_search),
        onSearch = onSearch,
        trailing = {
            if (value.text.isNotEmpty()) {
                IconTip(stringResource(Res.string.discover_clear)) { IconButton(onClick = onClear) { Icon(Icons.Filled.Close, stringResource(Res.string.discover_clear)) } }
            }
            AdvancedButton(filters, onAdvanced)
        },
        modifier = modifier,
        onEscapeClear = onClear,
    )
}

/** The advanced search, with how many filters are set on it. */
@Composable
private fun AdvancedButton(filters: Int, onClick: () -> Unit) {
    val label = stringResource(Res.string.discover_advanced_search)
    IconTip(label) { IconButton(onClick = onClick) {
        if (filters > 0) {
            BadgedBox(badge = { Badge { Text(filters.toString()) } }) {
                Icon(DiscoverIcons.Tune, contentDescription = label, tint = MaterialTheme.colorScheme.primary)
            }
        } else {
            Icon(DiscoverIcons.Tune, contentDescription = label)
        }
    } }
}

/** The tabs across the whole column where they fit side by side, as a community's are; narrower, a strip that scrolls over the column's full-width divider. */
@Composable
private fun SearchTabs(selected: SearchTab, onSelect: (SearchTab) -> Unit) {
    val tabs: @Composable () -> Unit = {
        SearchTab.entries.forEach { tab ->
            XtaTab(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                text = { Text(stringResource(tabName(tab)), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                selectedContentColor = MaterialTheme.colorScheme.onBackground,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= TABS_FILL_FROM) {
            TabRow(selectedTabIndex = selected.ordinal, containerColor = MaterialTheme.colorScheme.background, divider = { Hairline() }, tabs = tabs)
        } else {
            // The strip's own divider stops at its last tab; the column's runs on to its edge, as the wide row's does.
            // Under the strip (clear over it), so the picked tab's line is drawn over it as the wide row's is.
            Hairline(Modifier.align(Alignment.BottomStart).fillMaxWidth())
            ScrollableTabRow(selectedTabIndex = selected.ordinal, edgePadding = 8.dp, containerColor = Color.Transparent, divider = {}, tabs = tabs)
        }
    }
}

/** From this width on the search's five tabs share the column evenly, room enough for their longest names. */
private val TABS_FILL_FROM = 560.dp

private fun tabName(tab: SearchTab) = when (tab) {
    SearchTab.TOP -> Res.string.discover_popular
    SearchTab.LATEST -> Res.string.discover_recent
    SearchTab.MEDIA -> Res.string.discover_media
    SearchTab.PEOPLE -> Res.string.discover_accounts
    SearchTab.COMMUNITIES -> Res.string.discover_communities
}

/**
 * The tabs' results, swiped between as XTA's tabs are; each reads the search
 * when it is first shown. [retaps] grows when the shown tab is picked again,
 * which takes its results back to the top.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Results(vm: SearchViewModel, tab: SearchTab, retaps: Int, actions: PostActions, searchActions: SearchActions, padding: PaddingValues) {
    // Each tab keeps its place while another is shown.
    val lists = SearchTab.entries.associateWith { rememberLazyListState() }
    val reduced = LocalReducedMotion.current
    ScrollsToTop(retaps) { lists.getValue(tab).scrollToTop(reduced) }
    val pager = rememberPagerState(initialPage = tab.ordinal) { SearchTab.entries.size }
    // A tab picked (a click, Ctrl+Tab) slides the pager there; a tab picked on the way, before it arrives, slides it on
    // from where it is. Only where the pager comes to rest by itself (a swipe) does it pick the tab ([PagerTurns]).
    val turns = remember(pager) { PagerTurns() }
    var slidesEnded by remember(pager) { mutableIntStateOf(0) }
    LaunchedEffect(tab) {
        if (pager.currentPage == tab.ordinal && pager.currentPageOffsetFraction == 0f && !pager.isScrollInProgress) {
            // Already there (a slide away cut short by picking this tab again): nothing slides.
            turns.ended()
            return@LaunchedEffect
        }
        turns.started(tab.ordinal)
        var arrived = false
        try {
            pager.animateScrollToPage(tab.ordinal)
            arrived = true
        } finally {
            // Arrived, or stopped by a drag: the pager's own rest counts again, even a rest on the page it
            // already rested on before (the flow below says it again). Not when a newer tab took over.
            if (isActive) {
                turns.ended()
                // Only a slide a drag stopped: an arrival's rest comes through the flow by itself, and the pager may
                // not have laid out its last page yet to say it at once.
                if (!arrived) slidesEnded++
            }
        }
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage to slidesEnded }.collect { (page, _) -> if (turns.picks(page)) vm.select(SearchTab.entries[page]) }
    }
    HorizontalPager(state = pager, key = { SearchTab.entries[it].name }, modifier = Modifier.fillMaxSize()) { page ->
        val shown = SearchTab.entries[page]
        val list = lists.getValue(shown)
        val retry = { vm.retry(shown) }
        val more = { vm.more(shown) }
        // A pull asks again, as F5 does on the desktop; the list's own placeholders show the read under way.
        PullToRefreshBox(isRefreshing = false, onRefresh = retry, modifier = Modifier.fillMaxSize()) {
            when (shown) {
                SearchTab.TOP -> PostResults(vm.top, list, actions, retry, more, padding)
                SearchTab.LATEST -> PostResults(vm.latest, list, actions, retry, more, padding)
                SearchTab.MEDIA -> MediaResults(vm, list, actions, retry, more, padding)
                SearchTab.PEOPLE -> PeopleResults(vm, list, actions, retry, more, padding)
                SearchTab.COMMUNITIES -> CommunityResults(vm, list, searchActions, retry, more, padding)
            }
        }
    }
}

@Composable
private fun PostResults(read: PagedRead<XThread, String>, list: LazyListState, actions: PostActions, onRetry: () -> Unit, onMore: () -> Unit, padding: PaddingValues) {
    val paged by read.state.collectAsStateWithLifecycle()
    LoadMoreNearEnd(list, paged, onMore)
    LaunchedEffect(paged.loading) { if (paged.loading) list.scrollToItem(0) }
    val layout = rememberFeedLayout(paged.items)
    SharedFeedPlayer {
        WithReadingColumn(padding, list) { column ->
            LazyColumn(state = list, contentPadding = column, modifier = Modifier.fillMaxSize()) {
                feedThreads(paged.items, layout, actions)
                pageStatus(paged, Res.string.discover_no_results, onRetry, onMore, moreFailed = Res.string.problem_unable_to_load_the_next_page_of_tweets, rows = PageRows.POSTS)
            }
        }
    }
}

@Composable
private fun MediaResults(vm: SearchViewModel, list: LazyListState, actions: PostActions, onRetry: () -> Unit, onMore: () -> Unit, padding: PaddingValues) {
    val paged by vm.media.state.collectAsStateWithLifecycle()
    val updates = remember(vm) { vm.media.state.map { it.items }.distinctUntilChanged() }
    val grid = rememberMediaGridRows(paged.items, actions, updates, onMore)
    LoadMoreNearEnd(list, paged, onMore)
    LaunchedEffect(paged.loading) { if (paged.loading) list.scrollToItem(0) }
    WithReadingColumn(padding, list) { column -> LazyColumn(state = list, contentPadding = column, modifier = Modifier.fillMaxSize()) {
        mediaGrid(grid)
        pageStatus(paged, Res.string.discover_no_results, onRetry, onMore, moreFailed = Res.string.problem_unable_to_load_the_next_page_of_tweets, rows = PageRows.MEDIA)
    } }
}

@Composable
private fun PeopleResults(vm: SearchViewModel, list: LazyListState, actions: PostActions, onRetry: () -> Unit, onMore: () -> Unit, padding: PaddingValues) {
    val paged by vm.people.state.collectAsStateWithLifecycle()
    LaunchedEffect(paged.loading) { if (paged.loading) list.scrollToItem(0) }
    WithReadingColumn(padding, list) { column -> LazyColumn(state = list, contentPadding = column, modifier = Modifier.fillMaxSize()) {
        itemsIndexed(paged.items, key = { _, user -> user.id }, contentType = { _, _ -> "person" }) { index, user ->
            PersonRow(user, onOpen = { actions.openUser(user.screenName, user.id) })
            if (index < paged.items.lastIndex) PersonDivider()
        }
        pageStatus(paged, Res.string.discover_no_results, onRetry, onMore, icon = DiscoverIcons.PersonSearch)
    } }
}

@Composable
private fun CommunityResults(vm: SearchViewModel, list: LazyListState, searchActions: SearchActions, onRetry: () -> Unit, onMore: () -> Unit, padding: PaddingValues) {
    val paged by vm.communities.state.collectAsStateWithLifecycle()
    LoadMoreNearEnd(list, paged, onMore)
    LaunchedEffect(paged.loading) { if (paged.loading) list.scrollToItem(0) }
    WithReadingColumn(padding, list) { column -> LazyColumn(state = list, contentPadding = column, modifier = Modifier.fillMaxSize()) {
        items(paged.items, key = { it.id }, contentType = { "community" }) { community ->
            CommunityRow(community) { searchActions.openCommunity(community.id) }
        }
        pageStatus(paged, Res.string.discover_no_results, onRetry, onMore, icon = DiscoverIcons.Groups, rows = PageRows.COMMUNITIES)
    } }
}

/** The filters set, as chips above the results: a tap takes one away and searches again without it. */
@Composable
private fun FilterStrip(chips: List<FilterChip>, onRemove: (XAdvancedSearch.Filter) -> Unit) {
    AnimatedVisibility(visible = chips.isNotEmpty()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(chips, key = { it.filter.name }) { chip ->
                InputChip(
                    selected = false,
                    onClick = { onRemove(chip.filter) },
                    label = { TipText(chipText(chip), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 240.dp)) },
                    trailingIcon = { Icon(Icons.Filled.Close, contentDescription = stringResource(Res.string.discover_clear), modifier = Modifier.size(18.dp)) },
                )
            }
        }
    }
}

@Composable
private fun chipText(chip: FilterChip): String {
    val label = filterLabel(chip.label)
    return if (chip.value.isEmpty()) label else stringResource(Res.string.discover_filter_value, label, chip.value)
}

/** Nothing searched yet: what the tab shown finds, people on Accounts (Discover's "Find people"), else posts on X. */
@Composable
private fun StartState(tab: SearchTab) {
    val people = SearchStart.findsPeople(tab)
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(if (people) DiscoverIcons.PersonSearch else Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
        Text(
            stringResource(if (people) Res.string.discover_find_people else Res.string.discover_search_x),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

/** A profile by its handle: it opens without a search, which needs an X account. */
@Composable
private fun GoToRow(handle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Person, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(Res.string.discover_go_to, handle), modifier = Modifier.padding(start = 16.dp))
    }
}
