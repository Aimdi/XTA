package com.aimdi.xtanative.ui.pluginstore

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aimdi.xtanative.data.LocalGraph
import com.aimdi.xtanative.data.plugins.AppPlugins
import com.aimdi.xtanative.data.plugins.PluginUse
import com.aimdi.xtanative.data.plugins.RunningPlugin
import com.aimdi.xtanative.data.plugins.hasTabOf
import com.aimdi.xtanative.data.plugins.showsPluginAsTab
import com.aimdi.xtanative.pluginhost.PluginCategory
import com.aimdi.xtanative.pluginhost.PluginFailure
import com.aimdi.xtanative.pluginhost.PluginState
import com.aimdi.xtanative.pluginhost.PluginStatus
import com.aimdi.xtanative.pluginhost.PluginStoreState
import com.aimdi.xtanative.store.settings.Settings
import com.aimdi.xtanative.ui.common.BoxWithConstraints
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.RowSkeleton
import com.aimdi.xtanative.ui.common.SearchField
import com.aimdi.xtanative.ui.common.TipText
import com.aimdi.xtanative.ui.common.WithReadingColumn
import com.aimdi.xtanative.ui.common.currentLocale
import com.aimdi.xtanative.ui.common.destructiveTextColors
import com.aimdi.xtanative.ui.common.dialogDefault
import com.aimdi.xtanative.ui.common.menuToggle
import com.aimdi.xtanative.ui.feed.ProvenanceColors
import com.aimdi.xtanative.ui.feed.brandMarkColor
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.cancel
import com.aimdi.xtanative.ui.generated.resources.home_alt_microblogging
import com.aimdi.xtanative.ui.generated.resources.home_alt_microblogging_group
import com.aimdi.xtanative.ui.generated.resources.plugin_available
import com.aimdi.xtanative.ui.generated.resources.plugin_catalogue_cached
import com.aimdi.xtanative.ui.generated.resources.plugin_catalogue_unavailable
import com.aimdi.xtanative.ui.generated.resources.plugin_category_art
import com.aimdi.xtanative.ui.generated.resources.plugin_category_bookmarks
import com.aimdi.xtanative.ui.generated.resources.plugin_category_communities
import com.aimdi.xtanative.ui.generated.resources.plugin_category_markets
import com.aimdi.xtanative.ui.generated.resources.plugin_category_media
import com.aimdi.xtanative.ui.generated.resources.plugin_category_newsletters
import com.aimdi.xtanative.ui.generated.resources.plugin_category_other
import com.aimdi.xtanative.ui.generated.resources.plugin_category_sites
import com.aimdi.xtanative.ui.generated.resources.plugin_category_social
import com.aimdi.xtanative.ui.generated.resources.plugin_downloading
import com.aimdi.xtanative.ui.generated.resources.plugin_failed_damaged
import com.aimdi.xtanative.ui.generated.resources.plugin_failed_download
import com.aimdi.xtanative.ui.generated.resources.plugin_failed_download_broke
import com.aimdi.xtanative.ui.generated.resources.plugin_failed_file
import com.aimdi.xtanative.ui.generated.resources.plugin_failed_load
import com.aimdi.xtanative.ui.generated.resources.plugin_failed_manifest
import com.aimdi.xtanative.ui.generated.resources.plugin_failed_newer_plugin
import com.aimdi.xtanative.ui.generated.resources.plugin_failed_not_offered
import com.aimdi.xtanative.ui.generated.resources.plugin_failed_signature
import com.aimdi.xtanative.ui.generated.resources.plugin_failed_storage
import com.aimdi.xtanative.ui.generated.resources.plugin_install
import com.aimdi.xtanative.ui.generated.resources.plugin_installed_count
import com.aimdi.xtanative.ui.generated.resources.plugin_installing
import com.aimdi.xtanative.ui.generated.resources.plugin_more_options
import com.aimdi.xtanative.ui.generated.resources.plugin_needs_newer_app
import com.aimdi.xtanative.ui.generated.resources.plugin_not_started
import com.aimdi.xtanative.ui.generated.resources.plugin_open
import com.aimdi.xtanative.ui.generated.resources.plugin_pin
import com.aimdi.xtanative.ui.generated.resources.plugin_storage_empty
import com.aimdi.xtanative.ui.generated.resources.plugin_storage_used
import com.aimdi.xtanative.ui.generated.resources.plugin_storage_used_one
import com.aimdi.xtanative.ui.generated.resources.plugin_store
import com.aimdi.xtanative.ui.generated.resources.plugin_store_empty
import com.aimdi.xtanative.ui.generated.resources.plugin_store_no_results
import com.aimdi.xtanative.ui.generated.resources.plugin_store_search
import com.aimdi.xtanative.ui.generated.resources.plugin_store_show_private
import com.aimdi.xtanative.ui.generated.resources.plugin_uninstall
import com.aimdi.xtanative.ui.generated.resources.plugin_uninstall_confirm
import com.aimdi.xtanative.ui.generated.resources.plugin_uninstall_confirm_detail
import com.aimdi.xtanative.ui.generated.resources.plugin_update
import com.aimdi.xtanative.ui.generated.resources.plugin_update_to
import com.aimdi.xtanative.ui.generated.resources.plugin_version
import com.aimdi.xtanative.ui.generated.resources.retry
import com.aimdi.xtanative.ui.generated.resources.saved_clear_search
import com.aimdi.xtanative.ui.generated.resources.settings
import com.aimdi.xtanative.ui.generated.resources.settings_show_as_tab
import com.aimdi.xtanative.ui.home.FindsWithKeys
import com.aimdi.xtanative.ui.home.MicroblogGroupingRow
import com.aimdi.xtanative.ui.home.isFrameRoot
import com.aimdi.xtanative.ui.home.rememberLeaveField
import com.aimdi.xtanative.ui.plugins.MessageText
import com.aimdi.xtanative.ui.plugins.PluginScaffold
import com.aimdi.xtanative.ui.plugins.currentLanguage
import com.aimdi.xtanative.ui.post.KeyedMenuRows
import com.aimdi.xtanative.ui.saved.KeepNotice
import com.aimdi.xtanative.ui.saved.KeepNotices
import com.aimdi.xtanative.ui.settings.SETTINGS_MAX_WIDTH
import com.aimdi.xtanative.ui.subscriptions.GroupIcons
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The plugin store, in XTA's shape: the plugins installed first, then what
 * the catalogue offers by category. Install, update and uninstall run in the
 * store's own engine, so leaving the screen does not stop them; a failure is
 * said in plain words on its row.
 */
@Composable
fun PluginStoreScreen(onBack: () -> Unit, onOpen: (String) -> Unit, onSettings: (String) -> Unit) {
    val plugins = LocalPlugins.current
    val store by plugins.manager.state.collectAsStateWithLifecycle()
    val running by plugins.running.collectAsStateWithLifecycle()
    val pins by plugins.stripPins.collectAsStateWithLifecycle(emptyList())
    val problems by plugins.startProblems.collectAsStateWithLifecycle()
    val graph = LocalGraph.current
    val settings by graph.settings.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val language = currentLanguage()
    var confirming by remember { mutableStateOf<PluginState?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val locale = currentLocale()
    val list = rememberLazyListState()
    val matching = storeMatching(query, running, locale)
    val installed = StoreRows.ordered(store.installed.filter(matching)) { it.id }
    val slots = StoreRows.slots(installed) { it.status !is PluginStatus.Installed || problems[it.id] != null }
    val offer = store.onOffer.mapValues { (_, states) -> StoreRows.ordered(states.filter(matching)) { it.id } }.filterValues { it.isNotEmpty() }
    var pulled by remember { mutableStateOf(false) }
    var availableOpen by rememberSaveable { mutableStateOf(true) }
    if (!store.catalogue.refreshing) pulled = false
    LaunchedEffect(Unit) { plugins.manager.refresh() }
    FollowInstalls(list, store, slots)
    // Ctrl+F and / go to the search pill at the list's top, scrolled back into view.
    val searchFocus = remember { FocusRequester() }
    FindsWithKeys {
        scope.launch {
            list.scrollToItem(0)
            withFrameNanos {}
            runCatching { searchFocus.requestFocus() }
        }
    }

    PluginScaffold(
        title = stringResource(Res.string.plugin_store),
        // Beside the desktop frame's navigation, which led here, no Back of its own (Esc still goes back).
        onBack = if (isFrameRoot()) null else onBack,
        column = STORE_COLUMN,
        actions = {
            ShowPrivateMenu(store.showPrivate) { show -> scope.launch { plugins.showPrivate(show) } }
            IconTip(stringResource(Res.string.retry)) { IconButton(onClick = { scope.launch { plugins.manager.refresh() } }, enabled = !store.catalogue.refreshing) {
                Icon(Icons.Filled.Refresh, stringResource(Res.string.retry))
            } }
        },
    ) { padding ->
        val actions = StoreActions(
            open = onOpen,
            settings = onSettings,
            install = { id -> scope.launch { if (plugins.install(id)) offerPlaces(plugins, id, language) { graph.settings.state.value } } },
            update = { id -> scope.launch { plugins.manager.update(id) } },
            cancel = plugins.manager::cancel,
            uninstall = { state -> confirming = state },
            pin = { id, pinned -> scope.launch { plugins.pinOnStrip(id, pinned) } },
            tab = { id, on -> scope.launch { plugins.showAsTab(id, on) } },
        )
        val groupingWords = stringResource(Res.string.home_alt_microblogging) + " " +
            stringResource(Res.string.home_alt_microblogging_group) + " Mastodon Bluesky Threads"
        val grouping = StoreSearch.showsGrouping(query, groupingWords)
        StoreColumn(
            refreshing = pulled && store.catalogue.refreshing,
            onRefresh = {
                pulled = true
                scope.launch { plugins.manager.refresh() }
            },
            modifier = Modifier.padding(top = padding.calculateTopPadding()),
        ) {
            WithReadingColumn(PaddingValues(bottom = padding.calculateBottomPadding() + 24.dp), list) { column -> LazyColumn(state = list, contentPadding = column, modifier = Modifier.fillMaxSize()) {
                item(key = "search") { StoreSearchField(query, Modifier.focusRequester(searchFocus)) { query = it } }
                // The first read of the catalogue, nothing at hand yet: rows taking shape rather than a bar over an empty page.
                if (store.catalogue.refreshing) item(key = "refreshing") {
                    if (store.installed.isEmpty() && store.onOffer.isEmpty()) RowSkeleton(picture = RoundedCornerShape(8.dp), pictureSize = 28.dp) else LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                if (store.catalogue.unreachable && !store.catalogue.refreshing) {
                    item(key = "unreachable") { Unreachable(store.catalogue.fetchedAt != null) { scope.launch { plugins.manager.refresh() } } }
                }
                if (StoreSearch.noResults(query, installed.size, offer.values.sumOf { it.size }, grouping)) {
                    item(key = "no-results") { NoResults(stringResource(Res.string.plugin_store_no_results)) }
                }
                if (installed.isNotEmpty()) {
                    item(key = "installed") { Header(stringResource(Res.string.plugin_installed_count, installed.size)) }
                    items(slots, key = { "installed-" + it.plugins.first().id }) { slot ->
                        val shown = slot.plugins.map { state ->
                            InstalledPlugin(state, running.firstOrNull { it.plugin.id == state.id }, StoreMarks(state.id in pins, settings.tabOf(state.id)), problems[state.id])
                        }
                        if (slot.boxes) InstalledBoxes(shown, plugins, locale, actions) else InstalledRow(shown.first(), plugins, locale, actions)
                    }
                }
                // XTA's "Group microblogging services", one line under the plugins it is about, unless the search leaves it out.
                if (grouping) item(key = "group-microblogging") { MicroblogGroupingRow(detailed = false) }
                available(offer, locale, actions, availableOpen) { availableOpen = !availableOpen }
                // Only a catalogue that was read can say nothing is on offer; one whose plugins are all private leads to them.
                val read = !store.catalogue.refreshing && !store.catalogue.unreachable
                if (read && store.onOffer.isEmpty() && store.privateHidden && query.isBlank()) {
                    item(key = "private-hidden") { PrivateHidden(nothingInstalled = store.installed.isEmpty()) { scope.launch { plugins.showPrivate(true) } } }
                } else if (store.installed.isEmpty() && store.onOffer.isEmpty() && read) {
                    item(key = "empty") { MessageText(stringResource(Res.string.plugin_store_empty)) }
                }
            } }
        }
    }

    confirming?.let { state ->
        UninstallDialog(
            name = state.name(locale),
            onConfirm = {
                confirming = null
                scope.launch { plugins.uninstall(state.id) }
            },
            onDismiss = { confirming = null },
        )
    }
}

/**
 * The store's list in XTA's column (PluginStoreBody): at most
 * [STORE_COLUMN] wide and centred, so a desktop window does not stretch a
 * row's name away from its buttons, and pulled down to read the catalogue
 * again.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StoreColumn(refreshing: Boolean, onRefresh: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, modifier = Modifier.widthIn(max = STORE_COLUMN).fillMaxSize()) { content() }
    }
}

/** XTA's kSettingsContentWidth, as the app's own settings pages. */
private val STORE_COLUMN = SETTINGS_MAX_WIDTH

/** Scrolls [list] to a plugin whose install has just ended, as [StoreRows] says, among the installed plugins [shown]. */
@Composable
private fun FollowInstalls(list: LazyListState, store: PluginStoreState, shown: List<StoreSlot<PluginState>>) {
    val ids = store.installed.map { it.id }
    var seen by remember { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(ids) {
        val added = StoreRows.newlyInstalled(seen, ids)
        seen = ids
        val position = shown.indexOfFirst { slot -> slot.plugins.any { it.id == added } }.takeIf { added != null && it >= 0 } ?: return@LaunchedEffect
        list.animateScrollToItem(StoreRows.afterInstall(position, store.catalogue.refreshing, store.catalogue.unreachable && !store.catalogue.refreshing, searchField = true))
    }
}

/**
 * Which of the store's plugins [query] keeps ([StoreSearch]): by its name and
 * line in the reader's language, as the running plugin gives them, else as
 * the catalogue does, and its category's name.
 */
@Composable
private fun storeMatching(query: String, running: List<RunningPlugin>, locale: Locale): (PluginState) -> Boolean {
    val language = currentLanguage()
    val categories = PluginCategory.entries.associateWith { stringResource(categoryName(it)) }
    return { state ->
        val plugin = running.firstOrNull { it.plugin.id == state.id }?.plugin
        val title = plugin?.let { runCatching { it.title(language) }.getOrNull() } ?: state.name(locale)
        val description = plugin?.let { runCatching { it.description(language) }.getOrNull() } ?: state.description(locale)
        StoreSearch.matches(query, state.id, title, description, categories[state.category].orEmpty())
    }
}

/** XTA's "Search plugins": a pill above the list, filtering it as it is typed in, with a cross that empties it as Esc does. */
@Composable
private fun StoreSearchField(query: String, modifier: Modifier, onQuery: (String) -> Unit) {
    val leaveField = rememberLeaveField()
    SearchField(
        value = query,
        onValueChange = onQuery,
        placeholder = stringResource(Res.string.plugin_store_search),
        onSearch = leaveField,
        trailing = {
            if (query.isNotEmpty()) {
                val clear = stringResource(Res.string.saved_clear_search)
                IconTip(clear) { IconButton(onClick = { onQuery("") }) { Icon(Icons.Filled.Close, clear, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp)) } }
            }
        },
        modifier = modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
    )
}

/**
 * Once plugin [id] is installed and running, with a page for Home: a notice
 * offering what its menu here offers, so it is found again, on a tap: its
 * tab (a row of the desktop's column) and its pin beside For you, each
 * while it is not there yet. Nothing for a plugin with no page for Home.
 */
private suspend fun offerPlaces(plugins: AppPlugins, id: String, language: String, settings: () -> Settings?) {
    val running = withTimeoutOrNull(START_WAIT_MS) { plugins.running.first { list -> list.any { it.plugin.id == id } } }
        ?.firstOrNull { it.plugin.id == id } ?: return
    if (running.plugin.homeTab == null) return
    val tab = settings().tabOf(id) == false
    val pin = id !in plugins.stripPins.first()
    if (!tab && !pin) return
    val name = runCatching { running.plugin.title(language) }.getOrDefault(id)
    KeepNotices.show(
        KeepNotice.PluginInstalled(
            name,
            showAsTab = { place { plugins.showAsTab(id, true) } }.takeIf { tab },
            pin = { place { plugins.pinOnStrip(id, true) } }.takeIf { pin },
        ),
    )
}

/** How long an installed plugin is waited for to start before its notice is left out. */
private const val START_WAIT_MS = 10_000L

/** Where a notice's choice is written: it outlives the store, which the reader may have left. */
private val Placing = CoroutineScope(SupervisorJob() + Dispatchers.Main)

private fun place(write: suspend () -> Unit) {
    Placing.launch { write() }
}

/** What an installed plugin's menu ticks: its pin on Home's strip, and its tab on Home's bar (null when it has none to show). */
private class StoreMarks(val pinned: Boolean, val tab: Boolean?)

/** Whether plugin [id] shows as a tab in these settings; null for one with no tab of its own. */
private fun Settings?.tabOf(id: String): Boolean? = if (hasTabOf(id)) this?.showsPluginAsTab(id) == true else null

/** What the store's rows ask for. */
private class StoreActions(
    val open: (String) -> Unit,
    val settings: (String) -> Unit,
    val install: (String) -> Unit,
    val update: (String) -> Unit,
    val cancel: (String) -> Unit,
    val uninstall: (PluginState) -> Unit,
    /** On Home's strip or off it. */
    val pin: (String, Boolean) -> Unit,
    /** A page of Home's bottom bar, or not. */
    val tab: (String, Boolean) -> Unit,
)

/**
 * What is on offer and not installed, under Available, by category in the
 * store's order; its heading folds it away ([open]), so Installed stays the
 * first thing in view (XTA's PluginAvailableSection).
 */
private fun LazyListScope.available(offer: Map<PluginCategory, List<PluginState>>, locale: Locale, actions: StoreActions, open: Boolean, onToggle: () -> Unit) {
    if (offer.isEmpty()) return
    item(key = "available") { FoldHeader(stringResource(Res.string.plugin_available), open, onToggle) }
    if (!open) return
    PluginCategory.entries.forEach { category ->
        val plugins = offer[category].orEmpty()
        if (plugins.isEmpty()) return@forEach
        item(key = "category-" + category.key) { CategoryHeader(stringResource(categoryName(category))) }
        items(plugins, key = { "available-" + it.id }) { state -> AvailableRow(state, locale, actions) }
    }
}

/** An installed plugin as the store shows it: its state, the plugin running, what its menu ticks and why it did not start. */
private class InstalledPlugin(val state: PluginState, val running: RunningPlugin?, val marks: StoreMarks, val startProblem: String?)

/**
 * A line of installed plugins, two side by side on the page: each its mark, its
 * name and its menu, opened by a tap. Its settings, version and what it keeps
 * are in the menu, so every plugin installed fits one screen.
 */
@Composable
private fun InstalledBoxes(shown: List<InstalledPlugin>, plugins: AppPlugins, locale: Locale, actions: StoreActions) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        shown.forEach { InstalledBox(it, plugins, locale, actions, Modifier.weight(1f)) }
        repeat(StoreRows.BOXES_PER_LINE - shown.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun InstalledBox(shown: InstalledPlugin, plugins: AppPlugins, locale: Locale, actions: StoreActions, modifier: Modifier) {
    val state = shown.state
    val plugin = shown.running?.plugin
    val name = plugin?.title(currentLanguage()) ?: state.name(locale)
    val opens = plugin != null && (plugin.clientTab != null || plugin.homeTab != null)
    val use by produceState<PluginUse?>(null, state.installed?.version, shown.running) { value = plugins.use(state.id) }
    val onClick: (() -> Unit)? = if (opens) ({ actions.open(state.id) }) else if (plugin?.settings != null) ({ actions.settings(state.id) }) else null
    val info = listOfNotNull(installedStatus(state.status, null, use, locale).takeIf { it.isNotEmpty() }, use?.let { footprint(it, locale) })
    Row(
        modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = onClick != null) { onClick?.invoke() }
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StoreMark(shown.running, name)
        Spacer(Modifier.width(10.dp))
        TipText(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        val home = plugin?.homeTab != null
        InstalledMenu(
            pinned = shown.marks.pinned.takeIf { home },
            tab = shown.marks.tab.takeIf { home },
            onPin = { pin -> actions.pin(state.id, pin) },
            onTab = { on -> actions.tab(state.id, on) },
            onUninstall = { actions.uninstall(state) },
            info = info,
            onSettings = if (plugin?.settings != null) ({ actions.settings(state.id) }) else null,
        )
    }
}

@Composable
private fun InstalledRow(shown: InstalledPlugin, plugins: AppPlugins, locale: Locale, actions: StoreActions) {
    val state = shown.state
    val running = shown.running
    val marks = shown.marks
    val startProblem = shown.startProblem
    val plugin = running?.plugin
    val name = plugin?.title(currentLanguage()) ?: state.name(locale)
    val opens = plugin != null && (plugin.clientTab != null || plugin.homeTab != null)
    val use by produceState<PluginUse?>(null, state.installed?.version, running) { value = plugins.use(state.id) }
    Column(Modifier.fillMaxWidth()) {
        StoreTile(
            leading = { StoreMark(running, name) },
            title = name,
            subtitle = {
                StatusLine(installedStatus(state.status, startProblem, use, locale), failed = state.status is PluginStatus.Failed || startProblem != null)
                use?.let { Footprint(it, locale) }
            },
            onClick = if (opens) ({ actions.open(state.id) }) else if (plugin?.settings != null) ({ actions.settings(state.id) }) else null,
        ) {
            // An update that failed is offered again beside why, which ends "Try again".
            if (state.status is PluginStatus.UpdateAvailable || (state.status as? PluginStatus.Failed)?.update != null) {
                TextButton(onClick = { actions.update(state.id) }) { Text(stringResource(Res.string.plugin_update)) }
            } else if (opens) {
                TextButton(onClick = { actions.open(state.id) }) { Text(stringResource(Res.string.plugin_open)) }
            }
            if (plugin?.settings != null) {
                IconTip(stringResource(Res.string.settings)) { IconButton(onClick = { actions.settings(state.id) }) {
                    Icon(GroupIcons.Tune, stringResource(Res.string.settings), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                } }
            }
            val home = plugin?.homeTab != null
            InstalledMenu(
                pinned = marks.pinned.takeIf { home },
                tab = marks.tab.takeIf { home },
                onPin = { pin -> actions.pin(state.id, pin) },
                onTab = { on -> actions.tab(state.id, on) },
                onUninstall = { actions.uninstall(state) },
            )
        }
        Progress(state.status)
    }
}

@Composable
private fun AvailableRow(state: PluginState, locale: Locale, actions: StoreActions) {
    val name = state.name(locale)
    val status = state.status
    val installs = StoreRows.offerInstalls(status)
    Column(Modifier.fillMaxWidth()) {
        StoreTile(
            leading = { StoreMark(null, name, state.id) },
            title = name,
            subtitle = {
                state.description(locale).takeIf { it.isNotBlank() }?.let {
                    TipText(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                offerStatus(status, locale)?.let { StatusLine(it, failed = status is PluginStatus.Failed) }
            },
            onClick = if (installs) ({ actions.install(state.id) }) else null,
            inline = true,
        ) {
            when {
                status is PluginStatus.Downloading -> TextButton(onClick = { actions.cancel(state.id) }) { Text(stringResource(Res.string.cancel)) }
                installs -> TextButton(onClick = { actions.install(state.id) }) { Text(stringResource(Res.string.plugin_install)) }
            }
        }
        Progress(status)
    }
}

/**
 * One row of the store (XTA's PluginStoreTile): the plugin's mark, its name
 * and what is said under it, then its [actions]: beside them where there is
 * room, under them, at the row's end, in a narrow window or with large text
 * ([StoreRows.stacks]), so a name is never squeezed out by its buttons.
 */
@Composable
private fun StoreTile(
    leading: @Composable () -> Unit,
    title: String,
    subtitle: @Composable () -> Unit,
    onClick: (() -> Unit)?,
    inline: Boolean = false,
    actions: @Composable RowScope.() -> Unit,
) {
    val scale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth().clickable(enabled = onClick != null) { onClick?.invoke() }.padding(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 8.dp)) {
        val identity: @Composable (Modifier) -> Unit = { modifier ->
            Row(modifier, verticalAlignment = Alignment.CenterVertically) {
                leading()
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    TipText(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    subtitle()
                }
            }
        }
        if (if (inline) StoreRows.offerStacks(scale) else StoreRows.stacks(maxWidth.value, scale)) {
            Column(Modifier.fillMaxWidth()) {
                identity(Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically, content = actions)
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                identity(Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                actions()
            }
        }
    }
}

/** The line under an installed plugin's name: its version and the size of its code, or what is under way, or what went wrong. */
@Composable
private fun installedStatus(status: PluginStatus, startProblem: String?, use: PluginUse?, locale: Locale): String = when (status) {
    is PluginStatus.Downloading -> stringResource(Res.string.plugin_downloading, percent(status.fraction, locale))
    PluginStatus.Installing -> stringResource(Res.string.plugin_installing)
    is PluginStatus.UpdateAvailable -> stringResource(Res.string.plugin_update_to, status.installed, status.available)
    is PluginStatus.NeedsNewerApp -> stringResource(Res.string.plugin_needs_newer_app)
    is PluginStatus.Failed -> failureText(status.reason)
    is PluginStatus.Installed -> when {
        startProblem != null -> stringResource(Res.string.plugin_not_started)
        else -> stringResource(Res.string.plugin_version, status.version, size(use?.codeBytes ?: 0, locale))
    }
    PluginStatus.Available -> ""
}

/** The line under a plugin on offer: what is under way, what it needs, or what went wrong; null when it is simply on offer. */
@Composable
private fun offerStatus(status: PluginStatus, locale: Locale): String? = when (status) {
    is PluginStatus.Downloading -> stringResource(Res.string.plugin_downloading, percent(status.fraction, locale))
    PluginStatus.Installing -> stringResource(Res.string.plugin_installing)
    is PluginStatus.NeedsNewerApp -> stringResource(Res.string.plugin_needs_newer_app)
    is PluginStatus.Failed -> failureText(status.reason)
    else -> null
}

/** Why an install, update or uninstall did not happen, in plain words. */
@Composable
internal fun failureText(reason: PluginFailure): String = when (reason) {
    PluginFailure.NotOffered, PluginFailure.NotInstalled -> stringResource(Res.string.plugin_failed_not_offered)
    is PluginFailure.NeedsNewerApp -> stringResource(Res.string.plugin_needs_newer_app)
    is PluginFailure.NeedsNewerPlugin -> stringResource(Res.string.plugin_failed_newer_plugin)
    is PluginFailure.DownloadFailed -> reason.code?.let { stringResource(Res.string.plugin_failed_download, it) }
        ?: stringResource(Res.string.plugin_failed_download_broke)
    is PluginFailure.WrongSize, PluginFailure.WrongChecksum -> stringResource(Res.string.plugin_failed_file)
    is PluginFailure.BadSignature -> stringResource(Res.string.plugin_failed_signature)
    is PluginFailure.BadManifest -> stringResource(Res.string.plugin_failed_manifest)
    PluginFailure.Damaged -> stringResource(Res.string.plugin_failed_damaged)
    is PluginFailure.LoadFailed -> stringResource(Res.string.plugin_failed_load)
    is PluginFailure.StorageFailed -> stringResource(Res.string.plugin_failed_storage)
}

@Composable
private fun StatusLine(text: String, failed: Boolean) {
    if (text.isEmpty()) return
    TipText(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
    )
}

/** What the plugin keeps, as XTA's store says it: "12 items · 1.2 MB", or nothing yet. */
@Composable
private fun Footprint(use: PluginUse, locale: Locale) {
    Text(footprint(use, locale), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
}

/** [Footprint]'s words; one item is said in the singular ("1 item"), not "1 items". */
@Composable
private fun footprint(use: PluginUse, locale: Locale): String = when {
    use.items == 0 && use.dataBytes == 0L -> stringResource(Res.string.plugin_storage_empty)
    use.items == 1 -> stringResource(Res.string.plugin_storage_used_one, use.items, size(use.dataBytes, locale))
    else -> stringResource(Res.string.plugin_storage_used, use.items, size(use.dataBytes, locale))
}

/** The download's progress under its row. */
@Composable
private fun Progress(status: PluginStatus) {
    when (status) {
        is PluginStatus.Downloading -> LinearProgressIndicator(progress = { status.fraction }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        PluginStatus.Installing -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        else -> Unit
    }
}

/**
 * A plugin's mark (XTA's pluginBrandIcon): its own icon on a [shape] washed
 * in its colour, the colour lightened on a dark theme when it is nearly
 * black, once it runs; before that XTA's mark for the plugin named [id]
 * ([KnownMarks]), and for one XTA never had, which the catalogue gives no
 * picture of, its initial. The store draws it as XTA's does, [STORE_MARK] on
 * a rounded square.
 */
@Composable
internal fun PluginMark(running: RunningPlugin?, name: String, size: Dp, shape: Shape = CircleShape, id: String? = null) {
    val known = if (running == null) id?.let(KnownMarks::of) else null
    val icon = running?.plugin?.icon ?: known?.icon
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val brand = (running?.plugin?.brandColor?.toArgb() ?: known?.color?.toInt())?.let { Color(ProvenanceColors.brandOn(it, dark)) }
    val tile = brand?.copy(alpha = if (dark) 0.22f else 0.14f)?.compositeOver(scheme.background)
    Box(
        Modifier
            .size(size)
            .clip(shape)
            .background(tile ?: scheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null && brand != null) {
            Icon(icon, contentDescription = null, tint = if (brand == scheme.onSurface) scheme.primary else brandMarkColor(brand, tile ?: scheme.background), modifier = Modifier.size(size * 0.6f))
        } else {
            Text(name.take(1).uppercase(), style = if (size < 40.dp) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium, color = scheme.onSurfaceVariant)
        }
    }
}

/** The store's mark, as XTA's rows draw it: 28 dp, on a square with rounded corners. */
@Composable
private fun StoreMark(running: RunningPlugin?, name: String, id: String? = null) = PluginMark(running, name, STORE_MARK, RoundedCornerShape(10.dp), id)

private val STORE_MARK = 28.dp

/**
 * An installed plugin's menu: XTA's Show as a tab (its page on Home's bottom
 * bar) where it has a [tab] to show, its pin beside For you where it is
 * [pinned] or can be, and Uninstall.
 */
@Composable
private fun InstalledMenu(
    pinned: Boolean?,
    tab: Boolean?,
    onPin: (Boolean) -> Unit,
    onTab: (Boolean) -> Unit,
    onUninstall: () -> Unit,
    info: List<String> = emptyList(),
    onSettings: (() -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconTip(stringResource(Res.string.plugin_more_options)) { IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, stringResource(Res.string.plugin_more_options), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        } }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) { KeyedMenuRows {
            // A box has no room for these: its version, what it keeps and its settings are said and reached here.
            if (info.isNotEmpty()) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    info.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                HorizontalDivider()
            }
            if (onSettings != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.settings)) },
                    onClick = {
                        open = false
                        onSettings()
                    },
                )
            }
            if (tab != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.settings_show_as_tab)) },
                    onClick = {
                        open = false
                        onTab(!tab)
                    },
                    trailingIcon = { Checkbox(checked = tab, onCheckedChange = null) },
                    modifier = Modifier.menuToggle(tab),
                )
            }
            if (pinned != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.plugin_pin)) },
                    onClick = {
                        open = false
                        onPin(!pinned)
                    },
                    trailingIcon = { Checkbox(checked = pinned, onCheckedChange = null) },
                    modifier = Modifier.menuToggle(pinned),
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.plugin_uninstall)) },
                onClick = {
                    open = false
                    onUninstall()
                },
            )
        } }
    }
}

@Composable
private fun ShowPrivateMenu(showPrivate: Boolean, onChange: (Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconTip(stringResource(Res.string.plugin_more_options)) { IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, stringResource(Res.string.plugin_more_options)) } }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) { KeyedMenuRows {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.plugin_store_show_private)) },
                onClick = {
                    open = false
                    onChange(!showPrivate)
                },
                trailingIcon = { Checkbox(checked = showPrivate, onCheckedChange = null) },
                modifier = Modifier.menuToggle(showPrivate),
            )
        } }
    }
}

/**
 * Nothing else on offer while the catalogue's private plugins are hidden: the
 * store's empty line, where nothing is installed either, over the menu's own
 * Show private plugins as a button.
 */
@Composable
private fun PrivateHidden(nothingInstalled: Boolean, onShow: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = if (nothingInstalled) 0.dp else 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (nothingInstalled) MessageText(stringResource(Res.string.plugin_store_empty))
        OutlinedButton(onClick = onShow) { Text(stringResource(Res.string.plugin_store_show_private)) }
    }
}

/** XTA's confirm: what goes with the plugin, and that it can come back. */
@Composable
private fun UninstallDialog(name: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.plugin_uninstall_confirm, name)) },
        text = { Text(stringResource(Res.string.plugin_uninstall_confirm_detail)) },
        confirmButton = {
            TextButton(onClick = onConfirm, colors = destructiveTextColors()) { Text(stringResource(Res.string.plugin_uninstall)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.dialogDefault()) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** The catalogue could not be read; [cached] when the list shown is the last that arrived; [onRetry] reads it again. */
@Composable
private fun Unreachable(cached: Boolean, onRetry: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(StoreIcons.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(Res.string.plugin_catalogue_unavailable), style = MaterialTheme.typography.bodyMedium)
            if (cached) {
                Text(
                    stringResource(Res.string.plugin_catalogue_cached),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        TextButton(onClick = onRetry) { Text(stringResource(Res.string.retry)) }
    }
}

@Composable
private fun Header(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

/** A section's heading that folds it: its arrow points down while it is [open]. */
@Composable
private fun FoldHeader(text: String, open: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onToggle).semantics { stateDescription = text },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Header(text, Modifier.weight(1f).padding(bottom = 12.dp))
        Icon(
            GroupIcons.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 16.dp).rotate(if (open) 180f else 0f),
        )
    }
}

/** XTA's PluginStoreEmptyState: a search that finds nothing says so under its mark. */
@Composable
private fun NoResults(label: String) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.fillMaxWidth().padding(start = 24.dp, top = 40.dp, end = 24.dp, bottom = 24.dp).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(StoreIcons.SearchOff, contentDescription = null, tint = color, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(12.dp))
        Text(label, color = color)
    }
}

@Composable
private fun CategoryHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp),
    )
}

private fun categoryName(category: PluginCategory): StringResource = when (category) {
    PluginCategory.SOCIAL -> Res.string.plugin_category_social
    PluginCategory.COMMUNITIES -> Res.string.plugin_category_communities
    PluginCategory.NEWSLETTERS -> Res.string.plugin_category_newsletters
    PluginCategory.ART -> Res.string.plugin_category_art
    PluginCategory.MARKETS -> Res.string.plugin_category_markets
    PluginCategory.BOOKMARKS -> Res.string.plugin_category_bookmarks
    PluginCategory.MEDIA -> Res.string.plugin_category_media
    PluginCategory.SITES -> Res.string.plugin_category_sites
    PluginCategory.OTHER -> Res.string.plugin_category_other
}

/** 45 %, as [locale] writes a share. */
private fun percent(fraction: Float, locale: Locale): String = NumberFormat.getPercentInstance(locale).format(fraction.toDouble())

/** 412 KB, 1.2 MB, as [locale] writes the number. */
private fun size(bytes: Long, locale: Locale): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(locale, "%.0f KB", bytes / 1024.0)
    else -> String.format(locale, "%.1f MB", bytes / (1024.0 * 1024.0))
}
