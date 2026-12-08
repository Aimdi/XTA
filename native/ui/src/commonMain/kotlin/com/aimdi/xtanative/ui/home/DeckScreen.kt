package com.aimdi.xtanative.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aimdi.xtanative.core.session.DeckColumn
import com.aimdi.xtanative.core.session.DeckColumnOptions
import com.aimdi.xtanative.core.session.DeckColumns
import com.aimdi.xtanative.core.session.Session
import com.aimdi.xtanative.data.LocalGraph
import com.aimdi.xtanative.store.settings.DeckPrefs
import com.aimdi.xtanative.store.settings.DeckWidth
import com.aimdi.xtanative.store.settings.HomePrefs
import com.aimdi.xtanative.store.settings.SettingsStore
import com.aimdi.xtanative.ui.common.BoxWithConstraints
import com.aimdi.xtanative.ui.common.ColumnTopAppBar
import com.aimdi.xtanative.ui.common.EmptyState
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.KeptModelOwners
import com.aimdi.xtanative.ui.common.KeyedSheet
import com.aimdi.xtanative.ui.common.LocalOnline
import com.aimdi.xtanative.ui.common.LocalSettingsStore
import com.aimdi.xtanative.ui.common.LocalSheetCloser
import com.aimdi.xtanative.ui.common.ModelOwner
import com.aimdi.xtanative.ui.common.ModelOwners
import com.aimdi.xtanative.ui.common.ReadingColumn
import com.aimdi.xtanative.ui.common.Scaffold
import com.aimdi.xtanative.ui.common.SearchField
import com.aimdi.xtanative.ui.common.TipText
import com.aimdi.xtanative.ui.common.TopBarBack
import com.aimdi.xtanative.ui.common.labelAtStart
import com.aimdi.xtanative.ui.common.menuChoice
import com.aimdi.xtanative.ui.common.rememberSheetState
import com.aimdi.xtanative.ui.common.unscaled
import com.aimdi.xtanative.ui.common.unscaledSp
import com.aimdi.xtanative.ui.feed.FEED_STEPS_HEIGHT
import com.aimdi.xtanative.ui.feed.FeedPlace
import com.aimdi.xtanative.ui.feed.FeedStepButtons
import com.aimdi.xtanative.ui.feed.FeedTrail
import com.aimdi.xtanative.ui.feed.LocalFeedTrailOpener
import com.aimdi.xtanative.ui.feed.rememberFeedPlace
import com.aimdi.xtanative.ui.feed.rememberTrailedActions
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.back
import com.aimdi.xtanative.ui.generated.resources.cancel
import com.aimdi.xtanative.ui.generated.resources.following
import com.aimdi.xtanative.ui.generated.resources.home_column_for_you
import com.aimdi.xtanative.ui.generated.resources.home_deck
import com.aimdi.xtanative.ui.generated.resources.home_deck_add
import com.aimdi.xtanative.ui.generated.resources.home_deck_auto_refresh
import com.aimdi.xtanative.ui.generated.resources.home_deck_auto_refresh_minutes
import com.aimdi.xtanative.ui.generated.resources.home_deck_auto_refresh_off
import com.aimdi.xtanative.ui.generated.resources.home_deck_clear_all
import com.aimdi.xtanative.ui.generated.resources.home_deck_empty
import com.aimdi.xtanative.ui.generated.resources.home_deck_layout_empty
import com.aimdi.xtanative.ui.generated.resources.home_deck_layout_loaded
import com.aimdi.xtanative.ui.generated.resources.home_deck_layout_name
import com.aimdi.xtanative.ui.generated.resources.home_deck_layout_save
import com.aimdi.xtanative.ui.generated.resources.home_deck_layout_saved
import com.aimdi.xtanative.ui.generated.resources.home_deck_layout_update
import com.aimdi.xtanative.ui.generated.resources.home_deck_layouts
import com.aimdi.xtanative.ui.generated.resources.home_deck_refresh_all
import com.aimdi.xtanative.ui.generated.resources.home_deck_scroll_top_all
import com.aimdi.xtanative.ui.generated.resources.home_deck_show_in
import com.aimdi.xtanative.ui.generated.resources.home_deck_width
import com.aimdi.xtanative.ui.generated.resources.home_groups
import com.aimdi.xtanative.ui.generated.resources.home_more_options
import com.aimdi.xtanative.ui.generated.resources.home_networks
import com.aimdi.xtanative.ui.generated.resources.home_refresh
import com.aimdi.xtanative.ui.generated.resources.posts_scroll_to_top
import com.aimdi.xtanative.ui.generated.resources.search
import com.aimdi.xtanative.ui.generated.resources.settings_delete
import com.aimdi.xtanative.ui.generated.resources.settings_save
import com.aimdi.xtanative.ui.group.GroupFeedBody
import com.aimdi.xtanative.ui.group.ShapedFeed
import com.aimdi.xtanative.ui.group.groupFeedViewModel
import com.aimdi.xtanative.ui.plugins.LocalPluginClientBar
import com.aimdi.xtanative.ui.plugins.PluginActions
import com.aimdi.xtanative.ui.plugins.PluginClientBar
import com.aimdi.xtanative.ui.plugins.RefreshesOn
import com.aimdi.xtanative.ui.plugins.ShellFeedRow
import com.aimdi.xtanative.ui.plugins.pluginAccent
import com.aimdi.xtanative.ui.post.LocalMenuRowMetrics
import com.aimdi.xtanative.ui.post.LocalPostEndRoom
import com.aimdi.xtanative.ui.post.MenuRowMetrics
import com.aimdi.xtanative.ui.post.PostActions
import com.aimdi.xtanative.ui.post.PostScreen
import com.aimdi.xtanative.ui.profile.ProfileScreen
import com.aimdi.xtanative.ui.saved.KeepNotice
import com.aimdi.xtanative.ui.saved.KeepNotices
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** How many frames Add column's field waits to be laid out before it takes the keys. */
private const val FIELD_FOCUS_TRIES = 3

/** How long a column asked for from elsewhere stays lit. */
private const val LIT_MS = 1500L

/** Pause between columns during periodic auto-refresh so multi-column decks do not burst simultaneously. */
private const val AUTO_REFRESH_STAGGER_MILLIS = 2_000L

/** The narrowest the detail column gets: a post's conversation needs a page's width. */
private const val DETAIL_MIN_WIDTH = 420

/**
 * The deck (XTA's deck screen), for a wide window or a tablet: timelines
 * side by side, each a column of its own: Following, X's For you, any
 * network's timeline, any group. Columns widen to fill the window while
 * they fit and keep their width past that, the deck scrolling sideways.
 * Each column says what it is, goes back to its top when its name is
 * tapped, reads again on its own, and moves or leaves from its menu; Add
 * column offers what is not on the deck yet. A post or a profile opened from
 * a column opens beside them ([DeckDetail]), the columns staying as they
 * were; one opened from a timeline's feed (Following, For you, a group)
 * steps on to the feed's previous and next post in its place, by its
 * buttons or ← and → while the detail is read. The desktop's F5 and Ctrl+R
 * read every column again; Escape closes what the detail column shows, one
 * page at a time, and meanwhile the reading keys move the page it shows,
 * Ctrl+← and Ctrl+→ choosing it or a column.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeckScreen(actions: PostActions, onBack: () -> Unit) {
    val graph = LocalGraph.current
    // The deck's own part of the session: a write to the rest (a follow, a read mark) redraws no column.
    val deck by remember(graph) { graph.sessions.state.map(DeckState::of).distinctUntilChanged() }
        .collectAsStateWithLifecycle(remember(graph) { DeckState.of(graph.sessions.state.value) })
    val columns = deck.columns
    val networks = LocalHomeNetworks.current
    val names = rememberColumnNames()
    val settings = LocalSettingsStore.current
    val width by remember(settings) { settings.observe(HomePrefs.deckColumnWidth) }.collectAsStateWithLifecycle(DeckWidth.MEDIUM)
    val rawPresets by remember(settings) { settings.observe(DeckPrefs.presets) }.collectAsStateWithLifecycle("")
    val autoRefreshMinutes by remember(settings) { settings.observe(DeckPrefs.autoRefreshMinutes) }.collectAsStateWithLifecycle(0)
    val presets = remember(rawPresets) { DeckPresets.decode(rawPresets) }
    val columnIds = remember(columns) { columns.map { it.id } }
    // Each column of its own read (a search, a profile) keeps its view models apart, and lets them go once taken off.
    val columnModels = viewModel { KeptModelOwners() }.owners
    LaunchedEffect(columnIds) { columnModels.retain(columnIds) }
    val scope = rememberCoroutineScope()
    val edit: (change: (List<String>) -> List<String>) -> Unit = { change -> scope.launch { graph.sessions.update { it.copy(deck = change(it.deck)) } } }
    val options = deck.options
    val activePreset = remember(presets, columnIds, options, deck.gone) { DeckPresets.matching(presets, columnIds, options, deck.gone) }
    var lastLoadedPresetId by rememberSaveable { mutableStateOf<String?>(null) }
    val updateTarget = remember(presets, activePreset, lastLoadedPresetId) {
        if (activePreset != null) null else presets.firstOrNull { it.id == lastLoadedPresetId }
    }
    var savingLayout by remember { mutableStateOf(false) }
    val setOptions: (String, DeckColumnOptions) -> Unit = { id, chosen -> scope.launch { graph.sessions.update { it.withDeckOptions(id, chosen) } } }
    val detail = remember { DeckDetail() }
    val columnActions = remember(actions, detail) { detail.actionsOver(actions) }
    val toTop = remember { mutableStateMapOf<String, Int>() }
    val autoRefreshes = remember { mutableStateMapOf<String, Int>() }
    var refreshedAll by rememberSaveable { mutableIntStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf<DeckAsk?>(null) }
    val onlineFlow = LocalOnline.current
    val online by produceState(true, onlineFlow) { onlineFlow.collect { value = it } }
    val onlineState = rememberUpdatedState(online)
    val columnIdsState = rememberUpdatedState(columnIds)
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(autoRefreshMinutes, columns.isNotEmpty(), lifecycleOwner) {
        if (autoRefreshMinutes <= 0 || columns.isEmpty()) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(autoRefreshMinutes * 60_000L)
                if (!onlineState.value) continue
                // Stagger column auto-refreshes so multi-column decks do not fire every network in one burst.
                val ids = columnIdsState.value
                ids.forEachIndexed { index, id ->
                    if (index > 0) delay(AUTO_REFRESH_STAGGER_MILLIS)
                    if (onlineState.value) autoRefreshes[id] = (autoRefreshes[id] ?: 0) + 1
                }
            }
        }
    }
    // The desktop's Add column drops down under the + (or the empty deck's button) that opened it, as Home's switcher does.
    val addAnchor = remember(scope) { SwitcherAnchor(scope) }
    val barAdd = addAnchor.button(ADD_IN_BAR)
    val openAdd: (SwitcherButton) -> Unit = { button -> addAnchor.claim(button); adding = true }
    // Ctrl+N adds a column, as the bar's + does, dropping down under it.
    CreatesWithKeys { (!adding).also { if (it) openAdd(barAdd) } }
    val desk = LocalDesktopActions.current
    val shown = detail.pages.lastOrNull()
    // A post opened from a column's feed walks on to the feed's previous and next post, in the detail's place.
    val place = (shown as? DeckPage.Post)?.let { post -> post.trail?.let { rememberFeedPlace(it, post.id) } }
    // The detail beside the columns closes first at Esc, but covers nothing: the reading keys move it, and Ctrl+→ reaches it.
    // ← and → walk its post on while it is the column read (off the desktop, a keyboard's arrows whenever it shows one).
    DesktopShortcuts(
        refresh = { refreshedAll++ },
        turn = { by -> if (desk == null || desk.readColumn() == DetailColumn) place?.step(by)?.let(detail::step) },
        isOpen = { detail.open },
        close = { detail.back() },
        readsOpen = { detail.open },
    )
    ReadColumns(columns.map { it.id } + listOfNotNull(DetailColumn.takeIf { detail.open }))
    // What the detail has just opened (a post, a profile, one back, a step) is what the reading keys move next.
    LaunchedEffect(desk, shown, detail.pages.size) { if (shown != null) desk?.readOpened(DetailColumn) }
    // A column asked for from elsewhere (Show in Deck, one just dropped here) is brought into view and chosen, lit a moment.
    val litState = remember { mutableStateOf<String?>(null) }
    var lit by litState
    // Read as the columns are drawn, so choosing a column (Ctrl+← and Ctrl+→) or lighting one redraws its line, not the columns.
    val marked: (Any) -> Boolean = remember(desk) { { id -> desk?.chosen() == id || litState.value == id } }
    val asked = DeckRequests.shown
    LaunchedEffect(asked, columns) {
        val id = asked?.takeIf { wanted -> columns.any { it.id == wanted } } ?: return@LaunchedEffect
        DeckRequests.shownDone(id)
        desk?.chooseColumn(id)
        lit = id
        delay(LIT_MS)
        lit = null
    }
    // Where each column stands in the window, for a timeline dragged here from the account menu.
    val spans = remember { HashMap<String, Pair<Float, Float>>() }
    val ordered = { columns.mapNotNull { column -> spans[column.id]?.let { (left, right) -> Triple(column.id, left, right) } } }
    val deckLeft = remember { FloatArray(1) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            // Over the empty state's column; over the columns, which run across the window, from edge to edge.
            ColumnTopAppBar(
                column = if (columns.isEmpty()) ReadingColumn.MAX_WIDTH.dp else Dp.Infinity,
                // The layouts' button stands in the title's room, before the actions: the page's name stays whole, and a
                // long layout's name (or a long word for Layouts at a large text size) is what gives way.
                title = {
                    // Material ends a title's room 4 dp short of the actions beside a Back arrow, and 4 dp into them
                    // without one: the button stays right by the actions either way.
                    val toActions = if (isFrameRoot()) (-4).dp else 4.dp
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(Res.string.home_deck), maxLines = 1, softWrap = false)
                        Box(Modifier.weight(1f).offset(x = toActions), contentAlignment = Alignment.CenterEnd) {
                            LayoutsMenu(
                                presets = presets,
                                active = activePreset,
                                updateTarget = updateTarget,
                                canSave = columns.isNotEmpty(),
                                onLoad = { preset ->
                                    lastLoadedPresetId = preset.id
                                    scope.launch {
                                        graph.sessions.update { DeckPresets.apply(it, preset) }
                                        KeepNotices.say(getString(Res.string.home_deck_layout_loaded, preset.name))
                                    }
                                },
                                onUpdate = { preset ->
                                    scope.launch {
                                        updateDeckPreset(settings, preset.id, columnIds, options)
                                        KeepNotices.say(getString(Res.string.home_deck_layout_saved, preset.name))
                                    }
                                },
                                onSaveNew = { savingLayout = true },
                                onDelete = { preset ->
                                    if (lastLoadedPresetId == preset.id) lastLoadedPresetId = null
                                    scope.launch {
                                        var before = ""
                                        var after = ""
                                        settings.update { current ->
                                            before = current[DeckPrefs.presets]
                                            after = DeckPresets.encode(DeckPresets.remove(DeckPresets.decode(before), preset.id))
                                            current.with(DeckPrefs.presets, after)
                                        }
                                        // Taken back only while the layouts are as the delete left them.
                                        KeepNotices.show(KeepNotice.ChangesSaved(undo = {
                                            var restored = false
                                            settings.update { current ->
                                                if (current[DeckPrefs.presets] == after) {
                                                    restored = true
                                                    current.with(DeckPrefs.presets, before)
                                                } else {
                                                    current
                                                }
                                            }
                                            restored
                                        }))
                                    }
                                },
                            )
                        }
                    }
                },
                navigationIcon = {
                    TopBarBack(onBack)
                },
                actions = {
                    if (columns.isNotEmpty()) {
                        IconTip(stringResource(Res.string.home_deck_scroll_top_all)) {
                            IconButton(onClick = { columns.forEach { col -> toTop[col.id] = (toTop[col.id] ?: 0) + 1 } }) {
                                Icon(Icons.Outlined.KeyboardArrowUp, stringResource(Res.string.home_deck_scroll_top_all))
                            }
                        }
                        IconTip(stringResource(Res.string.home_deck_refresh_all)) {
                            IconButton(onClick = { refreshedAll++ }) {
                                Icon(Icons.Filled.Refresh, stringResource(Res.string.home_deck_refresh_all))
                            }
                        }
                    }
                    IconTip(stringResource(Res.string.home_deck_add)) { IconButton(onClick = { openAdd(barAdd) }, modifier = Modifier.anchoring(barAdd)) { Icon(Icons.Filled.Add, stringResource(Res.string.home_deck_add)) } }
                    WidthMenu(
                        current = width,
                        autoRefreshMinutes = autoRefreshMinutes,
                        canClear = columns.isNotEmpty(),
                        onPick = { chosen -> scope.launch { settings.set(HomePrefs.deckColumnWidth, chosen) } },
                        onAutoRefresh = { mins -> scope.launch { settings.set(DeckPrefs.autoRefreshMinutes, mins) } },
                        onClearAll = {
                            val previousDeck = columnIds
                            val previousOptions = options
                            scope.launch {
                                graph.sessions.update { it.copy(deck = emptyList(), deckOptions = emptyMap()) }
                                KeepNotices.show(
                                    KeepNotice.ChangesSaved(
                                        undo = {
                                            graph.sessions.update { it.copy(deck = previousDeck, deckOptions = previousOptions) }
                                            true
                                        },
                                    ),
                                )
                            }
                        },
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding)) {
            // Read as it is drawn, so a drag over the deck redraws the line, not the columns.
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            val dropLine = {
                DeckRequests.dragged?.at?.let { at -> DeckRequests.landing(at)?.takeIf { it.first.onDeck }?.let { (_, before) -> DeckDrops.lineAt(before, ordered(), rtl) } }
            }
            BoxWithConstraints(
                Modifier.weight(1f).fillMaxHeight()
                    .onGloballyPositioned { deckLeft[0] = it.positionInWindow().x }
                    .deckDropTarget(onDeck = true) { at -> DeckDrops.before(at.x, ordered(), rtl) }
                    .deckDropLine(dropLine, { deckLeft[0] }, MaterialTheme.colorScheme.primary),
            ) {
                if (columns.isEmpty()) {
                    val emptyAdd = addAnchor.button(ADD_IN_EMPTY)
                    EmptyDeck(Modifier.anchoring(emptyAdd)) { openAdd(emptyAdd) }
                } else {
                    val tally = graph.unread
                    val widths = DeckColumns.widths(maxWidth.value, columns.map { column -> DeckLook.widthOf(options[column.id], width).dp.toFloat() })
                    val scroll = rememberScrollState()
                    // A column's header dragged with the mouse moves it, the deck scrolling at its edges and Esc putting it back.
                    val slots = rememberSlotDrag(scroll, vertical = false)
                    val shownIds: List<Any> = columns.map { it.id }
                    // A post of a column's feed opens in the detail on the feed's trail ([DeckPage.Post.trail]).
                    val trails = remember(detail) { { id: String, trail: FeedTrail -> detail.show(DeckPage.Post(id, trail)) } }
                    CompositionLocalProvider(LocalFeedTrailOpener provides trails, LocalColumnModels provides columnModels) {
                        Row(Modifier.fillMaxHeight().slotViewport(slots).horizontalScroll(scroll)) {
                            columns.forEachIndexed { index, column ->
                                key(column.id) {
                                    val handle = Modifier.slotDragHandle(slots, column.id, shownIds, mouseOnly = true) { _, to ->
                                        val beside = shownIds[to]
                                        edit { ids -> ids.indexOf(column.id).let { from -> DeckColumns.moved(ids, from, ids.indexOf(beside) - from) } }
                                    }
                                    val own = options[column.id] ?: DeckColumnOptions()
                                    // Made again only when what it does changes, so a column whose header and menu stay the same is not redrawn.
                                    val calls = remember(column, index, handle, own) {
                                        ColumnCalls(
                                            onTitle = { toTop[column.id] = (toTop[column.id] ?: 0) + 1 },
                                            onMove = { by -> edit { DeckColumns.moved(it, index, by) } },
                                            onRemove = { scope.launch { graph.sessions.update { it.withoutDeckColumn(column.id) } } },
                                            handle = handle,
                                            onMarkRead = UnreadTally.tabOf(column)?.let { tab -> { tally.markRead(tab) } },
                                            options = own,
                                            onOptions = { chosen -> setOptions(column.id, chosen) },
                                        )
                                    }
                                    DeckSlot(
                                        column, labelOf(column, names), ColumnPlace(first = index == 0, last = index == columns.lastIndex), calls,
                                        widths[index].dp, toTop, refreshedAll + (autoRefreshes[column.id] ?: 0), marked, columnActions, slots, spans,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (detail.open) {
                VerticalDivider()
                Box(Modifier.width(maxOf(width.dp, DETAIL_MIN_WIDTH).dp).fillMaxHeight().chosenMark { desk?.chosen() == DetailColumn }) {
                    ReadColumn(DetailColumn) { DetailView(detail, columnActions, place) }
                }
            }
        }
    }
    if (adding) {
        AddColumnSheet(AddColumnList.of(columns, names), networks, addAnchor, onDismiss = { adding = false }) { entry ->
            adding = false
            when (val choice = entry.choice) {
                // A column there already is shown, as Show in Deck shows it.
                // A new one is brought into view once it is there, as one dropped here is.
                is AddChoice.Column -> {
                    if (!entry.added) edit { DeckColumns.added(it, choice.column) }
                    DeckRequests.show(choice.column.id)
                }
                is AddChoice.Ask -> asking = choice.ask
            }
        }
    }
    asking?.let { ask ->
        AskColumnDialog(ask, onDismiss = { asking = null }) { column ->
            asking = null
            edit { DeckColumns.added(it, column) }
            DeckRequests.show(column.id)
        }
    }
    if (savingLayout) {
        SaveLayoutDialog(
            initial = activePreset?.name.orEmpty(),
            onDismiss = { savingLayout = false },
            onSave = { name ->
                savingLayout = false
                scope.launch {
                    saveDeckPreset(settings, name, columnIds, options)?.let { lastLoadedPresetId = it.id }
                    KeepNotices.say(getString(Res.string.home_deck_layout_saved, name.trim()))
                }
            },
        )
    }
}

/** Atomically saves [columns] and [options] under [name] in [settings] without losing concurrent edits. */
internal suspend fun saveDeckPreset(
    settings: SettingsStore,
    name: String,
    columns: List<String>,
    options: Map<String, DeckColumnOptions>,
): DeckPreset? {
    val updated = settings.update { current ->
        val latest = DeckPresets.decode(current[DeckPrefs.presets])
        val next = DeckPresets.save(latest, name, columns, options)
        current.with(DeckPrefs.presets, DeckPresets.encode(next))
    }
    val trimmed = name.trim()
    return DeckPresets.decode(updated[DeckPrefs.presets]).firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
}

/** Atomically updates the preset with [id] in [settings] without losing concurrent edits. */
internal suspend fun updateDeckPreset(
    settings: SettingsStore,
    id: String,
    columns: List<String>,
    options: Map<String, DeckColumnOptions>,
) {
    settings.update { current ->
        val latest = DeckPresets.decode(current[DeckPrefs.presets])
        val next = DeckPresets.update(latest, id, columns, options)
        current.with(DeckPrefs.presets, DeckPresets.encode(next))
    }
}

/** Atomically removes the preset with [id] from [settings] without losing concurrent edits. */
internal suspend fun removeDeckPreset(settings: SettingsStore, id: String) {
    settings.update { current ->
        val latest = DeckPresets.decode(current[DeckPrefs.presets])
        val next = DeckPresets.remove(latest, id)
        current.with(DeckPrefs.presets, DeckPresets.encode(next))
    }
}

/**
 * The column the reading keys move once Ctrl+← or Ctrl+→ chose it
 * ([ReadColumn]), on the Deck and on Home's wide page ([HomeWide]): a line
 * in the accent colour across its top, and the page scrolled sideways to
 * bring it into view where it scrolls.
 */
@Composable
internal fun Modifier.chosenMark(chosen: Boolean): Modifier {
    val now by rememberUpdatedState(chosen)
    return chosenMark { now }
}

/**
 * [chosenMark] with [chosen] read as the line is drawn: the column's
 * content is not composed again when another column is chosen.
 */
@Composable
internal fun Modifier.chosenMark(chosen: () -> Boolean): Modifier {
    val view = remember { BringIntoViewRequester() }
    val latest by rememberUpdatedState(chosen)
    LaunchedEffect(view) { snapshotFlow { latest() }.collect { if (it) view.bringIntoView() } }
    val color = MaterialTheme.colorScheme.primary
    return then(
        remember(view, color) {
            Modifier.bringIntoViewRequester(view).drawWithContent {
                drawContent()
                if (latest()) drawRect(color, size = Size(size.width, CHOSEN_MARK.toPx()))
            }
        },
    )
}

/** How thick the chosen column's line is. */
private val CHOSEN_MARK = 3.dp

/** Where a column stands among the others: the first moves no further left, the last no further right. */
internal data class ColumnPlace(val first: Boolean, val last: Boolean)

/** The deck's columns and their own choices: all of the session the deck redraws for. */
internal data class DeckState(val columns: List<DeckColumn>, val options: Map<String, DeckColumnOptions>, val gone: Set<String> = emptySet()) {
    companion object {
        fun of(session: Session?): DeckState {
            val columns = session?.deckColumns.orEmpty()
            return DeckState(columns, session?.deckOptions.orEmpty(), session?.deck.orEmpty().toSet() - columns.map { it.id }.toSet())
        }
    }
}

/**
 * One column on the deck, by the line before it, where the mouse drags it
 * and where it lands. What the deck changes under every column is read here,
 * by the column it concerns alone: its [toTop] count by its id, and whether
 * it is [marked] (chosen, or lit a moment), read as its line is drawn.
 */
@Composable
private fun DeckSlot(
    column: DeckColumn,
    label: String,
    place: ColumnPlace,
    calls: ColumnCalls,
    width: Dp,
    toTop: SnapshotStateMap<String, Int>,
    refreshedAll: Int,
    marked: (Any) -> Boolean,
    actions: PostActions,
    slots: SlotDrag,
    spans: HashMap<String, Pair<Float, Float>>,
) {
    val spanned = Modifier.onGloballyPositioned { spans[column.id] = it.positionInWindow().x.let { left -> left to left + it.size.width } }
    Row(Modifier.fillMaxHeight().then(spanned).dragSlot(slots, column.id, MaterialTheme.colorScheme.primary).background(MaterialTheme.colorScheme.background)) {
        if (!place.first) VerticalDivider()
        ReadColumn(column.id) {
            DeckColumnView(
                column, label, place, calls, toTop[column.id] ?: 0, refreshedAll,
                actions, Modifier.width(width).fillMaxHeight().chosenMark { marked(column.id) },
            )
        }
    }
}

/**
 * What a column's header does: its title back to the top, its menu moving it by a place or taking it off,
 * and the mouse dragging it by the header to another place ([handle]).
 * Home's own columns ([HomeWide]) follow its timelines and have no such [menu].
 */
internal class ColumnCalls(
    val onTitle: () -> Unit,
    val onMove: (by: Int) -> Unit = {},
    val onRemove: () -> Unit = {},
    val menu: Boolean = true,
    val handle: Modifier = Modifier,
    /** The column's Mark all as read; null for a network's, whose read marks are its plugin's. */
    val onMarkRead: (() -> Unit)? = null,
    /** The column's own choices ([DeckColumnOptions]), and the menu's way to change them; null where it has none. */
    val options: DeckColumnOptions = DeckColumnOptions(),
    val onOptions: ((DeckColumnOptions) -> Unit)? = null,
)

/** A column of the deck: its header over its timeline, read again on its own and with every column ([refreshedAll]). */
@Composable
internal fun DeckColumnView(
    column: DeckColumn,
    label: String,
    place: ColumnPlace,
    calls: ColumnCalls,
    toTop: Int,
    refreshedAll: Int,
    actions: PostActions,
    modifier: Modifier,
) {
    var refreshed by rememberSaveable { mutableIntStateOf(0) }
    val reads = refreshed + refreshedAll
    Column(modifier) {
        when (column) {
            is DeckColumn.Group, DeckColumn.Following -> {
                val options = calls.options
                val vm = groupFeedViewModel((column as? DeckColumn.Group)?.groupId, skipPlugins = options.mediaOnly, mediaOnly = options.mediaOnly)
                val state by vm.ui.collectAsStateWithLifecycle()
                val keep = remember(options) { options.takeIf { it.filters }?.let { chosen -> chosen::keeps } }
                // The posts the column shows, as a tap opens them: none in a column of media, whose grid opens the viewer.
                val trail = remember(vm, keep) { FeedTrail.of(vm.ui, { ui -> ShapedFeed.of(ui, keep).state.run.shown.threads }, vm::loadMoreUnseen, vm::showOnReturn) }
                val opens = if (options.mediaOnly) actions else rememberTrailedActions(actions, trail)
                RefreshesOn(reads) { vm.refresh() }
                ColumnHeader(column, label, place, calls, onRefresh = { refreshed++ })
                GroupFeedBody(state, vm, opens, rememberLazyListState(), PaddingValues(), mediaOnly = options.mediaOnly, toTop = toTop, keep = keep, keepsPlace = !options.mediaOnly)
            }
            DeckColumn.ForYou -> {
                val vm = forYouViewModel()
                val trail = remember(vm) { FeedTrail.of(vm.ui, ForYouUi::threads, vm::loadMore, vm::showOnReturn) }
                RefreshesOn(reads) { vm.refresh() }
                ColumnHeader(column, label, place, calls, onRefresh = { refreshed++ })
                ForYouPage(toTop, rememberTrailedActions(actions, trail), PaddingValues())
            }
            is DeckColumn.Network -> NetworkColumn(column.networkId, label, place, calls, toTop, reads) { refreshed++ }
            is DeckColumn.Search, is DeckColumn.Profile, is DeckColumn.Antenna, is DeckColumn.SavedFolder -> {
                ColumnHeader(column, label, place, calls, onRefresh = { refreshed++ })
                val own = LocalColumnModels.current?.of(column.id)
                if (own == null) {
                    LocalColumnBody(column, actions, reads, toTop)
                } else {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides own) { LocalColumnBody(column, actions, reads, toTop) }
                }
            }
        }
    }
}

/**
 * A network's timeline as a column: the plugin hands the column what it
 * hands Home's bar, its search and menu beside the column's name and its
 * feeds (or its sections, there being no bottom bar here) under it.
 */
@Composable
private fun NetworkColumn(id: String, label: String, place: ColumnPlace, calls: ColumnCalls, toTop: Int, reads: Int, onRefresh: () -> Unit) {
    val networks = LocalHomeNetworks.current
    val client = remember(id) { PluginClientBar() }
    RefreshesOn(reads) { networks.refresh(id) }
    ColumnHeader(DeckColumn.Network(id), label, place, calls, onRefresh) { PluginActions(client) }
    val rows = ShellRows.of(client.feeds?.feeds, client.content?.tabs?.value.orEmpty(), onBar = false)
    val accent = pluginAccent(client.content?.accent?.value)
    // Under the header and as wide: the plugin's tabs start where its name does.
    rows.sections?.let { ShellFeedRow(it, null, accent, Modifier.headerWidth()) }
    rows.feeds?.let { ShellFeedRow(it, client.feeds?.filter, accent, Modifier.headerWidth()) }
    CompositionLocalProvider(LocalPluginClientBar provides client) {
        networks.Page(id, PaddingValues(), toTop)
    }
}

/**
 * A column's first row, as Home's bar leads with the timeline's mark: the
 * column's mark ([ColumnMark]) and its name (back to the top), [extra] (a
 * network's own search and menu), Refresh, and its menu. In a column wider
 * than the posts' reading column it stands over the posts, as wide as they
 * are, not across the whole window.
 */
@Composable
private fun ColumnHeader(column: DeckColumn, label: String, place: ColumnPlace, calls: ColumnCalls, onRefresh: () -> Unit, extra: @Composable RowScope.() -> Unit = {}) {
    // A group's emoji stands in the mark's place, ahead of its bare name.
    val (emoji, name) = ColumnTitle.of(column, label)
    Column(Modifier.headerWidth()) {
        Row(Modifier.fillMaxWidth().then(calls.handle).heightIn(min = 48.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                Row(
                    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp))
                        .clickable(onClickLabel = stringResource(Res.string.posts_scroll_to_top), role = Role.Button, onClick = calls.onTitle)
                        .semantics { heading() }
                        .padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        if (emoji != null) Text(emoji, fontSize = 20.dp.unscaledSp(), style = LocalTextStyle.current.unscaled(), maxLines = 1) else ColumnMark(column)
                    }
                    TipText(
                        name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (calls.options.unreadCount) ColumnUnread(column)
                }
            }
            extra()
            IconTip(stringResource(Res.string.home_refresh)) { IconButton(onClick = onRefresh) { Icon(Icons.Filled.Refresh, stringResource(Res.string.home_refresh)) } }
            if (calls.menu) ColumnMenu(column, place, calls)
        }
        HorizontalDivider()
    }
}

/** A column's header width: the column's, in a column wider than the posts' reading column as wide as they are, centred. */
private fun Modifier.headerWidth(): Modifier = fillMaxWidth().wrapContentWidth().widthIn(max = ReadingColumn.MAX_WIDTH.dp)

/** A column's name as its head shows it. */
internal object ColumnTitle {
    /** [column]'s [label] as its head shows it: a group's emoji apart from its name ([split]); any other column's label whole. */
    fun of(column: DeckColumn, label: String): Pair<String?, String> = if (column is DeckColumn.Group) split(label) else null to label

    /** A group's label ([HomeStrip.groupLabel]) as its emoji, null without one, and its name. */
    fun split(label: String): Pair<String?, String> {
        val first = label.substringBefore(' ')
        val rest = label.substringAfter(' ', "")
        return if (rest.isNotBlank() && first.none { it.isLetterOrDigit() }) first to rest else null to label
    }
}

/** A column's mark, as Home's bar draws its timeline's: Following's stacked posts, X's own mark, a network's, a group's people. */
@Composable
internal fun ColumnMark(column: DeckColumn) {
    when (column) {
        DeckColumn.Following -> TimelineMark(HomeTab.Following, LocalHomeNetworks.current, 24.dp)
        DeckColumn.ForYou -> TimelineMark(HomeTab.ForYou, LocalHomeNetworks.current, 24.dp)
        is DeckColumn.Network -> LocalHomeNetworks.current.Mark(column.networkId, 24.dp)
        is DeckColumn.Group -> Icon(HomeIcons.PeopleOutlined, contentDescription = null, modifier = Modifier.size(24.dp))
        else -> DeckMarks.of(column)?.let { Icon(it, contentDescription = null, modifier = Modifier.size(24.dp)) }
    }
}

/** Deck workspace layouts dropdown in the top bar: switch, save, update, or delete saved column sets. */
@Composable
private fun LayoutsMenu(
    presets: List<DeckPreset>,
    active: DeckPreset?,
    updateTarget: DeckPreset?,
    canSave: Boolean,
    onLoad: (DeckPreset) -> Unit,
    onUpdate: (DeckPreset) -> Unit,
    onSaveNew: () -> Unit,
    onDelete: (DeckPreset) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Text(active?.name ?: stringResource(Res.string.home_deck_layouts), Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (presets.isEmpty()) {
                Text(
                    stringResource(Res.string.home_deck_layout_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            } else {
                presets.forEach { preset ->
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(preset.name, Modifier.weight(1f).labelAtStart(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (preset.id == active?.id) {
                                    Spacer(Modifier.width(8.dp))
                                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            }
                        },
                        trailingIcon = {
                            IconTip(stringResource(Res.string.settings_delete)) {
                                IconButton(
                                    onClick = { onDelete(preset) },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(Icons.Outlined.Delete, stringResource(Res.string.settings_delete), modifier = Modifier.size(16.dp))
                                }
                            }
                        },
                        onClick = { open = false; onLoad(preset) },
                        modifier = Modifier.menuChoice(preset.id == active?.id),
                    )
                }
            }
            if (canSave) {
                HorizontalDivider()
                if (updateTarget != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.home_deck_layout_update, updateTarget.name)) },
                        onClick = { open = false; onUpdate(updateTarget) },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.home_deck_layout_save)) },
                    leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { open = false; onSaveNew() },
                )
            }
        }
    }
}

@Composable
private fun SaveLayoutDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val valid = name.trim().isNotEmpty()
    // The name is what the dialog asks for: typed at once, and Enter saves, as the other naming dialogs.
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.home_deck_layout_save)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(Res.string.home_deck_layout_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (valid) onSave(name) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
        confirmButton = { TextButton(onClick = { onSave(name) }, enabled = valid) { Text(stringResource(Res.string.settings_save)) } },
    )
}

/** The top bar's ⋮: column width, auto-refresh cadence, and Clear all columns. */
@Composable
private fun WidthMenu(
    current: DeckWidth,
    autoRefreshMinutes: Int,
    canClear: Boolean,
    onPick: (DeckWidth) -> Unit,
    onAutoRefresh: (Int) -> Unit,
    onClearAll: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconTip(stringResource(Res.string.home_more_options)) { IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, stringResource(Res.string.home_more_options)) } }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(
                stringResource(Res.string.home_deck_width),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            DeckWidth.entries.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(stringResource(widthName(choice))) },
                    trailingIcon = { if (choice == current) Icon(Icons.Filled.Check, contentDescription = null) },
                    onClick = { open = false; onPick(choice) },
                    modifier = Modifier.menuChoice(choice == current),
                )
            }
            HorizontalDivider()
            Text(
                stringResource(Res.string.home_deck_auto_refresh),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            DeckPresets.AUTO_REFRESH_MINUTES.forEach { minutes ->
                val label = if (minutes == 0) {
                    stringResource(Res.string.home_deck_auto_refresh_off)
                } else {
                    pluralStringResource(Res.plurals.home_deck_auto_refresh_minutes, minutes, minutes)
                }
                DropdownMenuItem(
                    text = { Text(label) },
                    trailingIcon = { if (minutes == autoRefreshMinutes) Icon(Icons.Filled.Check, contentDescription = null) },
                    onClick = { open = false; onAutoRefresh(minutes) },
                    modifier = Modifier.menuChoice(minutes == autoRefreshMinutes),
                )
            }
            if (canClear) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.home_deck_clear_all), color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp)) },
                    onClick = { open = false; onClearAll() },
                )
            }
        }
    }
}

/** No columns yet: what the deck is for, and Add column. */
@Composable
private fun EmptyDeck(button: Modifier, onAdd: () -> Unit) {
    EmptyState(HomeIcons.ViewColumnOutlined, stringResource(Res.string.home_deck_empty)) {
        Button(onClick = onAdd, modifier = button) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(Res.string.home_deck_add), modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** A column's name: Following, For you (X's), the network's, the group's with its emoji, the search, the account, the antenna's or the folder's. */
@Composable
internal fun labelOf(column: DeckColumn, names: ColumnNames): String = when (column) {
    DeckColumn.Following -> stringResource(Res.string.following)
    // Named as X names that timeline, the X mark beside it: an X mark beside "X" read as a close button.
    DeckColumn.ForYou -> stringResource(Res.string.home_column_for_you)
    is DeckColumn.Network -> names.available.firstOrNull { it.id == column.networkId }?.title ?: column.networkId
    is DeckColumn.Group -> names.groups.firstOrNull { it.id == column.groupId }?.let(HomeStrip::groupLabel) ?: column.groupId
    else -> names.of(column)
}

/** The Add column buttons, by the part of the deck they stand in: the top bar's +, and the empty deck's. */
private const val ADD_IN_BAR = "bar"
private const val ADD_IN_EMPTY = "empty"

/** [button]'s place followed, and its focus, for the drop-down it opens ([SwitcherButton]). */
private fun Modifier.anchoring(button: SwitcherButton): Modifier =
    onGloballyPositioned { button.bounds = it.boundsInWindow() }.focusRequester(button.focus)

/**
 * Add column's choices ([AddColumnList]): in the desktop's wide frame a
 * drop-down under the button that opened it ([SwitcherPopover]), its rows a
 * pointer menu's; elsewhere (a phone, a narrow window) the sheet. Home's
 * timelines lead, then the networks and the groups under their names, then
 * the rest; the columns there already are ticked. A long list starts with a
 * field: what is typed keeps the rows whose name holds it, and Enter adds
 * the first of them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddColumnSheet(entries: List<AddEntry>, networks: HomeNetworks, anchor: SwitcherAnchor, onDismiss: () -> Unit, onPick: (AddEntry) -> Unit) {
    val frame = LocalWideFrame.current
    // Taken once, whether or not it drops down, as the switcher takes its button.
    val button = remember { anchor.take()?.takeIf { frame != null && it.bounds != null } }
    val names = rememberColumnNames(networks)
    var query by remember { mutableStateOf("") }
    val labels = entries.associate { it.key to entryLabel(it, names) }
    val shown = AddColumnList.matching(entries, query) { labels[it.key].orEmpty() }
    val filters = AddColumnList.filters(entries)
    if (button != null) {
        // The bar's + stands at its end: the list opens back across the page, its end under the +.
        SwitcherPopover(anchor, button, onDismiss = onDismiss, atEnd = button === anchor.button(ADD_IN_BAR)) {
            AddColumnTitle(pointer = true)
            if (filters) AddColumnFilter(query, shown, onQuery = { query = it }, onPick = onPick)
            shown.forEachIndexed { index, entry ->
                key(entry.key) {
                    AddSectionHead(entry, shown.getOrNull(index - 1))
                    AddColumnRow(entry, labels[entry.key].orEmpty(), onPick)
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        return
    }
    KeyedSheet(sheetState = rememberSheetState(), onDismissRequest = onDismiss) {
        AddColumnTitle(pointer = false)
        if (filters) AddColumnFilter(query, shown, onQuery = { query = it }, onPick = onPick)
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(), state = rememberSheetList()) {
            itemsIndexed(shown, key = { _, entry -> entry.key }) { index, entry ->
                Column {
                    AddSectionHead(entry, shown.getOrNull(index - 1))
                    AddColumnRow(entry, labels[entry.key].orEmpty(), onPick)
                }
            }
        }
    }
}

@Composable
private fun AddColumnTitle(pointer: Boolean) {
    Text(
        stringResource(Res.string.home_deck_add),
        style = if (pointer) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium,
        color = if (pointer) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        modifier = if (pointer) Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp) else Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
    )
}

/** The field that narrows Add column's rows to [query]; Enter adds the first column left ([AddColumnList.first]). */
@Composable
private fun AddColumnFilter(query: String, shown: List<AddEntry>, onQuery: (String) -> Unit, onPick: (AddEntry) -> Unit) {
    val closer = LocalSheetCloser.current
    // Typing goes into it at once, however the list was opened.
    val focus = remember { FocusRequester() }
    LaunchedEffect(focus) {
        repeat(FIELD_FOCUS_TRIES) {
            withFrameNanos {}
            if (runCatching { focus.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    SearchField(
        value = query,
        onValueChange = onQuery,
        placeholder = stringResource(Res.string.search),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).focusRequester(focus),
        onSearch = { AddColumnList.first(shown)?.let { first -> closer.close { onPick(first) } } },
    )
}

/** The name over a section's first row (the networks, the groups), a line over the rest; none over the first row or within a section. */
@Composable
private fun AddSectionHead(entry: AddEntry, before: AddEntry?) {
    if (before?.section == entry.section) return
    val title = when (entry.section) {
        AddSection.NETWORKS -> Res.string.home_networks
        AddSection.GROUPS -> Res.string.home_groups
        AddSection.TIMELINES, AddSection.MORE -> null
    }
    if (title == null) {
        if (before != null) HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
        return
    }
    Text(
        stringResource(title),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp),
    )
}

/** What a row of Add column is called: its column's name, or the column it asks the reader to name. */
@Composable
private fun entryLabel(entry: AddEntry, names: ColumnNames): String = when (val choice = entry.choice) {
    is AddChoice.Column -> labelOf(choice.column, names)
    is AddChoice.Ask -> stringResource(choice.ask.title)
}

/**
 * One of Add column's choices, led by the mark its column's head will show:
 * a group's emoji, else its people; a tick at its end where it is on the
 * deck already. Denser in a pointer's menu.
 */
@Composable
private fun AddColumnRow(entry: AddEntry, label: String, onPick: (AddEntry) -> Unit) {
    val closer = LocalSheetCloser.current
    val metrics = LocalMenuRowMetrics.current
    val pointer = metrics == MenuRowMetrics.Pointer
    val choice = entry.choice
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (pointer) metrics.minHeight else 56.dp)
            .clickable(role = Role.Button) { closer.close { onPick(entry) } }
            .padding(horizontal = if (pointer) metrics.padding else 24.dp, vertical = metrics.verticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (pointer) metrics.gap else 16.dp),
    ) {
        val (emoji, name) = when (choice) {
            is AddChoice.Column -> ColumnTitle.of(choice.column, label)
            is AddChoice.Ask -> null to label
        }
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            when {
                emoji != null -> Text(emoji, fontSize = 18.dp.unscaledSp(), style = LocalTextStyle.current.unscaled(), maxLines = 1)
                choice is AddChoice.Column -> ColumnMark(choice.column)
                choice is AddChoice.Ask -> Icon(choice.ask.icon, contentDescription = null, modifier = Modifier.size(24.dp))
            }
        }
        TipText(
            name,
            style = if (pointer) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).labelAtStart(),
        )
        if (entry.added) Icon(Icons.Filled.Check, stringResource(Res.string.home_deck_show_in), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
    }
}

/** The deck's columns' own view models ([ModelOwners]), by column; null off the deck (Home's columns share Home's). */
private val LocalColumnModels = staticCompositionLocalOf<ModelOwners?> { null }

/** The detail column's key among the deck's columns ([ReadColumn]), apart from every column's id. */
private object DetailColumn

/** What the detail column shows: a post's conversation or a profile. */
internal sealed interface DeckPage {
    /** Post [id]'s conversation; [trail], the feed of the column it was opened from, which it walks on through. */
    data class Post(val id: String, val trail: FeedTrail? = null) : DeckPage

    data class Profile(val screenName: String, val userId: String?) : DeckPage
}

/**
 * The deck's detail column: the posts and profiles opened from the columns,
 * the last one shown; back (its arrow, Escape) goes to the one before, and
 * past the first closes the column. A post opened from a column's feed
 * steps on to the feed's previous or next post in its own place ([step]).
 */
@Stable
internal class DeckDetail {
    val pages = mutableStateListOf<DeckPage>()

    val open: Boolean get() = pages.isNotEmpty()

    fun show(page: DeckPage) {
        if (pages.lastOrNull() != page) pages.add(page)
    }

    fun back() {
        pages.removeLastOrNull()
    }

    /**
     * The post shown walked on to [to] on its feed's trail: [to] takes its
     * place rather than going over it, so back still leads to what was open
     * before, and the feed is told ([FeedTrail.reached]) so its column shows
     * it. Nothing while what is shown came from no feed.
     */
    fun step(to: String) {
        val shown = pages.lastOrNull() as? DeckPage.Post ?: return
        val trail = shown.trail ?: return
        if (shown.id == to) return
        pages[pages.lastIndex] = DeckPage.Post(to, trail)
        trail.reached(to)
    }

    /** [base] with the posts and profiles it opens shown here instead of over the deck. */
    fun actionsOver(base: PostActions): PostActions = PostActions(
        openPost = { show(DeckPage.Post(it)) },
        openProfile = { show(DeckPage.Profile(it, null)) },
        openMedia = base.openMedia,
        search = base.search,
        keep = base.keep,
        openQuotes = base.openQuotes,
        openReposters = base.openReposters,
        openArticle = base.openArticle,
        openFollows = base.openFollows,
        openLink = base.openLink,
        openInBrowser = base.openInBrowser,
        openImage = base.openImage,
        openUser = { screenName, userId -> show(DeckPage.Profile(screenName, userId)) },
    )
}

/**
 * The page on top of [detail], each keeping its place while another is shown
 * over it; a post at its [place] in the feed it came from has the feed's
 * previous and next at its end ([FeedStepButtons]).
 */
@Composable
private fun DetailView(detail: DeckDetail, actions: PostActions, place: FeedPlace?) {
    val page = detail.pages.lastOrNull() ?: return
    val holder = rememberSaveableStateHolder()
    val depth = detail.pages.size
    val key = "$depth:$page"
    // Each page its own view models (a post's conversation), which the deck's entry would otherwise keep until it closes.
    val owners = remember { mutableMapOf<String, ModelOwner>() }
    val owner = owners.getOrPut(key) { ModelOwner() }
    // A page replaced where it stood (a step along the feed, one opened where another was gone back from), or gone back
    // from, lets its kept state and its view models go.
    val shownAt = remember { mutableMapOf<Int, String>() }
    SideEffect {
        val gone = DetailPages.gone(shownAt, depth, key)
        shownAt.keys.removeAll { it > depth }
        shownAt[depth] = key
        gone.forEach { old ->
            holder.removeState(old)
            owners.remove(old)?.viewModelStore?.clear()
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            owners.values.forEach { it.viewModelStore.clear() }
            owners.clear()
        }
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { holder.SaveableStateProvider(key) {
        when (page) {
            is DeckPage.Post -> Box(Modifier.fillMaxSize()) {
                // The steps float over the replies' end: the list keeps room under its last reply for them.
                CompositionLocalProvider(LocalPostEndRoom provides if (place != null) FEED_STEPS_HEIGHT else 0.dp) {
                    PostScreen(page.id, actions, onBack = detail::back)
                }
                if (place != null) FeedStepButtons(place, detail::step, Modifier.align(Alignment.BottomEnd))
            }
            is DeckPage.Profile -> ProfileScreen(page.screenName, actions, onBack = detail::back, userId = page.userId, ownKeys = false)
        }
    } }
}

/** Which of the detail's pages are gone for good once [key] shows at [depth]. */
internal object DetailPages {
    /**
     * The keys [shownAt] (each depth's page last shown) holds that are gone:
     * the one [key] replaced at [depth], and those above [depth], gone back
     * from. The pages below stay, to be gone back to.
     */
    fun gone(shownAt: Map<Int, String>, depth: Int, key: String): List<String> =
        shownAt.filter { (at, shown) -> at > depth || (at == depth && shown != key) }.values.toList()
}
