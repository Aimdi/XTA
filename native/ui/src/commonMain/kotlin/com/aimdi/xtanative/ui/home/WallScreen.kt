package com.aimdi.xtanative.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aimdi.xtanative.core.session.DeckColumn
import com.aimdi.xtanative.core.x.model.XThread
import com.aimdi.xtanative.data.LocalGraph
import com.aimdi.xtanative.store.settings.WallPrefs
import com.aimdi.xtanative.ui.antenna.AntennaFeedViewModel
import com.aimdi.xtanative.ui.common.ColumnTopAppBar
import com.aimdi.xtanative.ui.common.GridSkeleton
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.LocalReducedMotion
import com.aimdi.xtanative.ui.common.LocalSettingsStore
import com.aimdi.xtanative.ui.common.ProblemView
import com.aimdi.xtanative.ui.common.TopBarBack
import com.aimdi.xtanative.ui.feed.KeptWall
import com.aimdi.xtanative.ui.feed.LocalMediaWall
import com.aimdi.xtanative.ui.feed.LocalWallNarrow
import com.aimdi.xtanative.ui.feed.LocalWallToTop
import com.aimdi.xtanative.ui.feed.MediaFoot
import com.aimdi.xtanative.ui.feed.PluginWall
import com.aimdi.xtanative.ui.feed.WallGrid
import com.aimdi.xtanative.ui.feed.rememberRunningPlugins
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.home_refresh
import com.aimdi.xtanative.ui.generated.resources.home_wall_at_start
import com.aimdi.xtanative.ui.group.GroupFeedBody
import com.aimdi.xtanative.ui.group.groupFeedViewModel
import com.aimdi.xtanative.ui.plugins.RefreshesOn
import com.aimdi.xtanative.ui.plugins.currentLanguage
import com.aimdi.xtanative.ui.pluginstore.LocalPlugins
import com.aimdi.xtanative.ui.post.PostActions
import com.aimdi.xtanative.ui.saved.SavedBody
import com.aimdi.xtanative.ui.saved.SavedViewModel
import com.aimdi.xtanative.ui.saved.mediaTiles
import com.aimdi.xtanative.ui.search.Paged
import com.aimdi.xtanative.ui.search.SearchTab
import com.aimdi.xtanative.ui.search.SearchViewModel
import com.aimdi.xtanative.ui.subscriptions.GroupIcons
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** The width of the wall's list of sources. */
private val SOURCES_WIDTH = 240.dp

/**
 * The wall: the reader's feeds listed down the side, and the one chosen
 * drawn as cards of its pictures and videos across the rest of the window,
 * as many side by side as fit. Following and the groups show their unread
 * counts; the source last chosen is the one shown next time. A tap on a
 * picture opens the viewer, a tap under it the post. F5 and Ctrl+R read the
 * shown source again, as the bar's button does.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WallScreen(actions: PostActions, onBack: () -> Unit) {
    val names = rememberColumnNames()
    val settings = LocalSettingsStore.current
    // Null until the settings are read: the wall waits for the source last chosen rather than open on Following first.
    val loaded by settings.state.collectAsStateWithLifecycle()
    // A choice shows at once, before the settings file has it back.
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val stored = picked ?: loaded?.get(WallPrefs.source)
    val plugins = LocalPlugins.current
    val feeds by plugins.feeds.ids.collectAsStateWithLifecycle()
    val running = rememberRunningPlugins()
    val language = currentLanguage()
    val sources = WallSources.of(names, feeds)
    // A plugin is named as its own screens name it; Home's strip may not carry it.
    val label: @Composable (DeckColumn) -> String = { source ->
        (source as? DeckColumn.Network)?.let { running[it.networkId] }?.let { runCatching { it.title(language) }.getOrNull() } ?: labelOf(source, names)
    }
    val chosen = WallSources.chosen(stored.orEmpty(), sources)
    val scope = rememberCoroutineScope()
    // Asked of one source each: another source's page, coming back, neither reads again nor scrolls up for it.
    val refreshes = rememberSaveable(saver = WallCounts.saver) { WallCounts() }
    val toTops = rememberSaveable(saver = WallCounts.saver) { WallCounts() }
    val choose: (DeckColumn) -> Unit = { source ->
        picked = source.id
        scope.launch { settings.set(WallPrefs.source, source.id) }
    }
    // The source shown picked again goes back to its top; another is chosen.
    val pick: (DeckColumn) -> Unit = { source -> if (source.id == chosen.id) toTops.bump(source.id) else choose(source) }
    // ← and → step through the sources and a digit picks one, as they turn and pick Home's tabs.
    val show: (Int?) -> Unit = { at -> at?.let(sources::getOrNull)?.let(choose) }
    val refresh = { refreshes.bump(chosen.id) }
    DesktopShortcuts(
        refresh = refresh,
        turn = { by -> show(DesktopKeys.turned(sources.indexOfFirst { it.id == chosen.id }, sources.size, by)) },
        isOpen = { false },
        close = {},
        jump = { digit -> show(DesktopKeys.pageAt(digit, sources.size)) },
    )
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            ColumnTopAppBar(
                column = Dp.Infinity,
                title = { Text(label(chosen), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { TopBarBack(onBack) },
                actions = {
                    val atStart = loaded?.get(WallPrefs.atStart) == true
                    val pin = stringResource(Res.string.home_wall_at_start)
                    IconTip(pin) {
                        IconToggleButton(checked = atStart, onCheckedChange = { on -> scope.launch { settings.set(WallPrefs.atStart, on) } }) {
                            Icon(if (atStart) GroupIcons.PushPin else GroupIcons.PushPinOutlined, pin)
                        }
                    }
                    IconTip(stringResource(Res.string.home_refresh)) {
                        IconButton(onClick = refresh) { Icon(Icons.Filled.Refresh, stringResource(Res.string.home_refresh)) }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        val places = rememberSaveableStateHolder()
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val narrow = WallLayout.narrow(maxWidth.value)
            // Each source keeps its own place on the wall, also while another is shown, and reads on its own.
            val wall: @Composable (DeckColumn) -> Unit = { source ->
                key(source.id) {
                    places.SaveableStateProvider(source.id) {
                        CompositionLocalProvider(LocalMediaWall provides true, LocalWallNarrow provides narrow, LocalWallToTop provides toTops[source.id]) {
                            WallBody(source, actions, refreshes[source.id])
                        }
                    }
                }
            }
            when {
                stored == null -> GridSkeleton(Modifier.padding(16.dp))
                narrow -> NarrowWall(sources, chosen, label, choose = choose, pick = pick, wall)
                else -> Row(Modifier.fillMaxSize()) {
                    LazyColumn(Modifier.width(SOURCES_WIDTH).fillMaxHeight(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) {
                        items(sources, key = { it.id }) { source ->
                            WallSourceRow(source, label(source), selected = source.id == chosen.id) { pick(source) }
                        }
                    }
                    VerticalDivider()
                    Box(Modifier.weight(1f).fillMaxHeight()) { wall(chosen) }
                }
            }
        }
    }
}

/**
 * The wall in a narrow window, as Folo's phone app lays out its views: the
 * sources a row of chips over the wall, and the wall itself a page each,
 * swiped through sideways, the chips following. Where the swipe settles is
 * the source chosen ([choose]), remembered as a tap on its chip ([pick])
 * is, which on the chip already chosen goes back to the top.
 */
@Composable
private fun NarrowWall(
    sources: List<DeckColumn>,
    chosen: DeckColumn,
    label: @Composable (DeckColumn) -> String,
    choose: (DeckColumn) -> Unit,
    pick: (DeckColumn) -> Unit,
    wall: @Composable (DeckColumn) -> Unit,
) {
    val at = sources.indexOfFirst { it.id == chosen.id }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = at) { sources.size }
    val chips = rememberLazyListState()
    val reduced = LocalReducedMotion.current
    val latest by rememberUpdatedState(sources to chosen)
    // A chip tapped, or the choice read back: the pages and the chips turn to it.
    LaunchedEffect(at) {
        if (pager.currentPage != at) if (reduced) pager.scrollToPage(at) else pager.animateScrollToPage(at)
        chips.animateScrollToItem(at)
    }
    // A swipe settled on another source: it is the one chosen now.
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { page ->
            val (now, current) = latest
            now.getOrNull(page)?.takeIf { it.id != current.id }?.let(choose)
        }
    }
    Column(Modifier.fillMaxSize()) {
        LazyRow(state = chips, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(sources, key = { it.id }) { source ->
                val (emoji, name) = ColumnTitle.of(source, label(source))
                FilterChip(
                    selected = source.id == chosen.id,
                    onClick = { pick(source) },
                    label = { Text(listOfNotNull(emoji, name).joinToString(" "), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), key = { sources.getOrNull(it)?.id ?: it }) { page ->
            sources.getOrNull(page)?.let { wall(it) }
        }
    }
}

/** A source in the wall's list: its mark, its name and, while it has one, its unread count. */
@Composable
private fun WallSourceRow(source: DeckColumn, label: String, selected: Boolean, onClick: () -> Unit) {
    val (emoji, name) = ColumnTitle.of(source, label)
    Box(contentAlignment = Alignment.CenterEnd) {
        NavRow(name, selected, onClick, icon = { if (emoji != null) Text(emoji, maxLines = 1) else ColumnMark(source) })
        Box(Modifier.padding(end = 12.dp)) { ColumnUnread(source) }
    }
}

/** [source]'s feed as a wall, read again each time [reads] grows. */
@Composable
private fun WallBody(source: DeckColumn, actions: PostActions, reads: Int) {
    val graph = LocalGraph.current
    when (source) {
        is DeckColumn.Group, DeckColumn.Following -> {
            val vm = groupFeedViewModel((source as? DeckColumn.Group)?.groupId, skipPlugins = true, mediaOnly = true)
            val state by vm.ui.collectAsStateWithLifecycle()
            RefreshesOn(reads) { vm.refresh() }
            // Its list is never on view here: Home's place in the feed is left as Home kept it.
            Column { GroupFeedBody(state, vm, actions, rememberLazyListState(), PaddingValues(), mediaOnly = true, keepsPlace = false) }
        }
        is DeckColumn.Search -> {
            val vm: SearchViewModel = viewModel(key = "deck-search:" + source.query) { SearchViewModel(graph, source.query, SearchTab.LATEST) }
            RefreshesOn(reads) { vm.retry(SearchTab.LATEST) }
            PagedWall(vm.latest.state, actions, onRetry = { vm.retry(SearchTab.LATEST) }, onMore = { vm.more(SearchTab.LATEST) })
        }
        is DeckColumn.Antenna -> {
            val vm: AntennaFeedViewModel = viewModel(key = "deck-antenna:" + source.antennaId) { AntennaFeedViewModel(graph, source.antennaId) }
            RefreshesOn(reads) { vm.retry() }
            PagedWall(vm.posts.state, actions, onRetry = vm::retry, onMore = vm::more)
        }
        is DeckColumn.Network -> PluginWall(source.networkId, reads)
        is DeckColumn.SavedFolder -> SavedFolderWall(source.folderId, actions)
        else -> Unit
    }
}

/** Posts read page by page as a wall: placeholders for the first page, why it failed, else the cards and the next page as the wall nears its end. */
@Composable
private fun PagedWall(source: StateFlow<Paged<XThread>>, actions: PostActions, onRetry: () -> Unit, onMore: () -> Unit) {
    val posts by source.collectAsStateWithLifecycle()
    val updates = remember(source) { source.map { it.items }.distinctUntilChanged() }
    val problem = posts.problem
    when {
        posts.items.isEmpty() && problem != null -> ProblemView(problem, onRetry)
        posts.items.isEmpty() && !posts.loaded -> GridSkeleton(Modifier.padding(16.dp))
        else -> WallGrid(
            posts.items,
            canLoadMore = posts.canLoadMore && posts.moreProblem == null,
            foot = MediaFoot(posts.loadingMore, posts.moreProblem, onRetry = onMore),
            actions = actions,
            contentPadding = PaddingValues(),
            onMore = onMore,
            updates = updates,
            onGalleryMore = { if (source.value.moreProblem == null) onMore() },
        )
    }
}

/** One of Saved's folders as a wall: the pictures and videos of X's posts kept in it, read from the device alone. */
@Composable
private fun SavedFolderWall(folderId: String, actions: PostActions) {
    val graph = LocalGraph.current
    val vm: SavedViewModel = viewModel(key = "wall-saved:$folderId") { SavedViewModel(graph) }
    val state by vm.ui.collectAsStateWithLifecycle()
    LaunchedEffect(folderId) { vm.select(folderId) }
    val kept = (state.body as? SavedBody.Posts)?.posts.orEmpty()
    val items = remember(kept) { kept.flatMap { mediaTiles(it.id, it.about) }.map { it.item } }
    // Until the folder is the tab read, what is read is another tab's.
    if (!state.loaded || state.view.tab != folderId) GridSkeleton(Modifier.padding(16.dp)) else KeptWall(items, actions)
}

/**
 * How many times each source has been asked something (read again, back to
 * the top), by its id: each source's page answers its own count, so one
 * coming back into view does not answer what was asked of another.
 */
internal class WallCounts(initial: Map<String, Int> = emptyMap()) {
    private val counts = mutableStateMapOf<String, Int>().apply { putAll(initial) }

    operator fun get(id: String): Int = counts[id] ?: 0

    fun bump(id: String) {
        counts[id] = get(id) + 1
    }

    companion object {
        val saver: Saver<WallCounts, Any> = mapSaver(
            save = { it.counts.toMap() },
            restore = { saved -> WallCounts(saved.mapNotNull { (id, n) -> (n as? Int)?.let { id to it } }.toMap()) },
        )
    }
}
