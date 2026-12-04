package com.aimdi.xtanative.ui.pluginstore

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aimdi.xtanative.data.LocalGraph
import com.aimdi.xtanative.data.plugins.Destination
import com.aimdi.xtanative.data.plugins.RunningPlugin
import com.aimdi.xtanative.store.search.RecentSearches
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.SearchPillShape
import com.aimdi.xtanative.ui.common.searchPillColors
import com.aimdi.xtanative.ui.feed.ProvenanceColors
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.back
import com.aimdi.xtanative.ui.generated.resources.plugin_not_running
import com.aimdi.xtanative.ui.generated.resources.search
import com.aimdi.xtanative.ui.generated.resources.settings
import com.aimdi.xtanative.ui.home.foundWithKeys
import com.aimdi.xtanative.ui.plugins.LocalMediaSave
import com.aimdi.xtanative.ui.plugins.LocalPluginClientBar
import com.aimdi.xtanative.ui.plugins.LocalPluginSurface
import com.aimdi.xtanative.ui.plugins.LocalPostNetwork
import com.aimdi.xtanative.ui.plugins.MediaItem
import com.aimdi.xtanative.ui.plugins.MessageText
import com.aimdi.xtanative.ui.plugins.PluginClientBar
import com.aimdi.xtanative.ui.plugins.PluginFrame
import com.aimdi.xtanative.ui.plugins.PluginScaffold
import com.aimdi.xtanative.ui.plugins.PluginSearch
import com.aimdi.xtanative.ui.plugins.PluginStandaloneBar
import com.aimdi.xtanative.ui.plugins.PluginSurface
import com.aimdi.xtanative.ui.plugins.XtaPlugin
import com.aimdi.xtanative.ui.plugins.currentLanguage
import com.aimdi.xtanative.ui.search.RecentSearchesBar
import com.aimdi.xtanative.ui.search.pickedFromRecent
import com.aimdi.xtanative.ui.search.rememberRecentPick
import com.aimdi.xtanative.ui.settings.SETTINGS_MAX_WIDTH
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** The running plugin [id], following installs and uninstalls; null while it is not running. */
@Composable
internal fun runningPlugin(id: String): RunningPlugin? {
    val running by LocalPlugins.current.running.collectAsStateWithLifecycle()
    return running.firstOrNull { it.plugin.id == id }
}

/**
 * [content], a plugin's, with what the shared pieces need of the app around
 * it: a long press on a photo's tile saves it through plugin [id]'s downloads
 * ([LocalMediaSave]), and a failure's sheet names the plugin and offers its
 * settings ([LocalPluginSurface]).
 * Its posts' link cards know whose posts they are ([LocalPostNetwork]).
 */
@Composable
internal fun SavesMediaOf(id: String, content: @Composable () -> Unit) {
    val plugins = LocalPlugins.current
    val save = remember(plugins, id) { { item: MediaItem -> plugins.download(id, item) } }
    CompositionLocalProvider(LocalMediaSave provides save, LocalPluginSurface provides surfaceOf(id), LocalPostNetwork provides id, content = content)
}

/** What the shared pieces know of running plugin [id]: its name, colour, mark and the way to its settings. */
@Composable
private fun surfaceOf(id: String): PluginSurface? {
    val plugin = runningPlugin(id)?.plugin ?: return null
    val plugins = LocalPlugins.current
    val language = currentLanguage()
    return remember(plugin, language, plugins) {
        val name = runCatching { plugin.title(language) }.getOrNull() ?: id
        val settings = runCatching { plugin.settings }.getOrNull()?.let { { plugins.navigator.go(Destination.PluginSettings(id)) } }
        PluginSurface(id, name, plugin.brandColor, plugin.icon, settings)
    }
}

/**
 * The colour plugin's mark is drawn in on Home (XTA's pluginMarkTint): its
 * brand, or the text colour where that is not its chrome's. A brand the
 * page would swallow (Threads' near-black on a dark theme) is lightened
 * until it reads on it, as a card's strip already is ([ProvenanceColors]).
 */
@Composable
internal fun markTint(plugin: XtaPlugin): Color {
    if (!runCatching { plugin.brandsChrome }.getOrDefault(true)) return MaterialTheme.colorScheme.onSurface
    val brand = plugin.brandColor
    val ground = MaterialTheme.colorScheme.background
    return remember(brand, ground) { Color(ProvenanceColors.accent(brand.toArgb(), ground.toArgb())) }
}

/**
 * A plugin opened on its own, from the store or pinned: its client, else its
 * home tab, under one bar (XTA's standalone PluginHomeChrome): back, its
 * mark, then its own tabs and actions where it draws the shared strip
 * ([PluginClientBar]), else its name with its search and settings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginClientScreen(id: String, onBack: () -> Unit, onSearch: () -> Unit, onSettings: () -> Unit) {
    val plugin = runningPlugin(id)?.plugin
    val bar = remember(id) { PluginClientBar() }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            SavesMediaOf(id) {
                PluginStandaloneBar(
                    bar,
                    title = plugin?.title(currentLanguage()) ?: id,
                    mark = { if (plugin != null) Icon(plugin.icon, contentDescription = null, tint = markTint(plugin), modifier = Modifier.size(24.dp)) },
                    back = { IconTip(stringResource(Res.string.back)) { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.back)) } } },
                    modifier = Modifier.windowInsetsPadding(TopAppBarDefaults.windowInsets),
                ) {
                    if (plugin?.search != null) IconTip(stringResource(Res.string.search)) { IconButton(onClick = onSearch) { Icon(Icons.Filled.Search, stringResource(Res.string.search)) } }
                    if (plugin?.settings != null) IconTip(stringResource(Res.string.settings)) { IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, stringResource(Res.string.settings)) } }
                }
            }
        },
    ) { padding ->
        val body = plugin?.clientTab ?: plugin?.homeTab
        Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            if (body != null) {
                CompositionLocalProvider(LocalPluginClientBar provides bar) {
                    SavesMediaOf(id) { body(PluginFrame(PaddingValues(bottom = padding.calculateBottomPadding()))) }
                }
            } else {
                NotRunning()
            }
        }
    }
}

/** A plugin's settings, under its settings' title ("Booru settings"; its name for most). */
@Composable
fun PluginSettingsScreen(id: String, onBack: () -> Unit) {
    val plugin = runningPlugin(id)?.plugin
    val language = currentLanguage()
    val title = plugin?.let { runCatching { it.settingsTitle(language) }.getOrNull() ?: it.title(language) } ?: id
    PluginScaffold(title = title, onBack = onBack) { padding ->
        val body = plugin?.settings
        // As the app's own settings pages: a readable column in a wide window, not rows across the screen.
        Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = SETTINGS_MAX_WIDTH).fillMaxSize()) {
                if (body != null) SavesMediaOf(id) { body(PluginFrame(PaddingValues(bottom = padding.calculateBottomPadding()))) } else NotRunning()
            }
        }
    }
}

/** One of a plugin's own screens: the plugin draws it whole, its bar included. */
@Composable
fun PluginRouteScreen(id: String, route: String, onBack: () -> Unit) {
    val plugin = runningPlugin(id)?.plugin
    val screen = remember(plugin, route) { plugin?.screen(route) }
    if (screen != null) {
        SavesMediaOf(id) { screen() }
    } else {
        PluginScaffold(title = plugin?.title(currentLanguage()) ?: id, onBack = onBack) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) { NotRunning() }
        }
    }
}

/**
 * A plugin's search: the app's field above; below, what the plugin finds for
 * the query sent, and until one is, what it lands on ([PluginSearch.Landing]),
 * under its recent searches where they are the app's. A plugin whose search
 * is a screen of its own ([PluginSearch.ownScreen]) gets that screen instead.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginSearchScreen(id: String, initial: String?, onBack: () -> Unit) {
    val search = runningPlugin(id)?.plugin?.search
    val own = remember(search, initial) { search?.let { ownSearchScreen(it, initial) } }
    if (own != null) return PluginRouteScreen(id, own, onBack)
    var text by rememberSaveable { mutableStateOf(initial.orEmpty()) }
    var sent by rememberSaveable { mutableStateOf(initial.orEmpty().trim()) }
    var told by rememberSaveable { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    val recents = rememberSearchRecents(id, search)
    val send: (String) -> Unit = { query ->
        keyboard?.hide()
        text = query
        sent = query.trim()
        recents.sent(sent)
    }
    LaunchedEffect(Unit) {
        if (initial.isNullOrBlank()) runCatching { focus.requestFocus() } else if (!told) recents.sent(sent)
        told = true
    }
    // The recent searches under the field, which the desktop's ↓ and ↑ highlight from it.
    val recent = recents.queries()
    val shownRecent = if (search != null && sent.isEmpty()) recent else emptyList()
    val pick = rememberRecentPick()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { SearchBar(text, search, { text = it }, { send(text) }, focus, onBack, Modifier.pickedFromRecent(pick, shownRecent, text, send)) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            val frame = PluginFrame(PaddingValues(bottom = padding.calculateBottomPadding()))
            when {
                search == null -> NotRunning()
                sent.isNotEmpty() -> SavesMediaOf(id) { search.Results(sent, frame) }
                else -> Column(Modifier.fillMaxSize()) {
                    recents.Bar(recent, send, highlighted = pick.of(recent))
                    Box(Modifier.weight(1f).fillMaxWidth()) { SavesMediaOf(id) { search.Landing(frame, send) } }
                }
            }
        }
    }
}

/** The route of [search]'s own screen for what was asked for, blank as nothing; null where the app draws the field, or the plugin failed to say. */
internal fun ownSearchScreen(search: PluginSearch, initial: String?): String? =
    runCatching { search.ownScreen(initial?.trim()?.ifEmpty { null }) }.getOrNull()?.ifBlank { null }

/**
 * The search screen's bar: back, and the field with the plugin's placeholder,
 * sending [onSend] from the keyboard; [field] adds to the field (the
 * desktop's keys through the recent searches).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchBar(
    text: String,
    search: PluginSearch?,
    onText: (String) -> Unit,
    onSend: () -> Unit,
    focus: FocusRequester,
    onBack: () -> Unit,
    field: Modifier = Modifier,
) {
    val language = currentLanguage()
    TopAppBar(
        navigationIcon = { IconTip(stringResource(Res.string.back)) { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.back)) } } },
        title = {
            TextField(
                value = text,
                onValueChange = onText,
                singleLine = true,
                placeholder = { Text(search?.let { runCatching { it.hint(language) }.getOrNull() } ?: stringResource(Res.string.search)) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSend() }),
                shape = SearchPillShape,
                colors = searchPillColors(),
                modifier = Modifier.fillMaxWidth().padding(end = 12.dp).focusRequester(focus).foundWithKeys().then(field),
            )
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

/**
 * Where a plugin's search screen keeps what is sent: the plugin's own
 * history ([PluginSearch.sent]), or the app's recent searches under its id
 * where they are the app's ([PluginSearch.sharesRecentSearches]), listed in
 * [Bar] while nothing is sent ([queries]; none where they are the plugin's).
 */
private class SearchRecents(
    private val id: String,
    private val search: PluginSearch?,
    private val shared: Boolean,
    private val recents: RecentSearches,
    private val scope: CoroutineScope,
) {
    fun sent(query: String) {
        val search = search
        if (query.isEmpty() || search == null) return
        runCatching { search.sent(query) }
        if (shared) scope.launch { recents.remember(id, query) }
    }

    /** The app's recent searches of the plugin, newest first; none where the plugin keeps its own. */
    @Composable
    fun queries(): List<String> {
        if (!shared) return emptyList()
        val recent by remember(this) { recents.of(id) }.collectAsStateWithLifecycle(emptyList())
        return recent
    }

    /** [recent] ([queries]) as chips searched again with [send], the one [highlighted] from the field's keys selected. */
    @Composable
    fun Bar(recent: List<String>, send: (String) -> Unit, highlighted: Int?) {
        if (!shared) return
        RecentSearchesBar(
            recent,
            onSelect = send,
            onRemove = { scope.launch { recents.remove(id, it) } },
            onClear = { scope.launch { recents.clear(id) } },
            highlighted = highlighted,
        )
    }
}

@Composable
private fun rememberSearchRecents(id: String, search: PluginSearch?): SearchRecents {
    val recents = LocalGraph.current.recentSearches
    val scope = rememberCoroutineScope()
    return remember(id, search, recents, scope) {
        SearchRecents(id, search, search?.let { runCatching { it.sharesRecentSearches }.getOrDefault(false) } == true, recents, scope)
    }
}

@Composable
private fun NotRunning() {
    MessageText(stringResource(Res.string.plugin_not_running))
}
