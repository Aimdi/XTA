package com.aimdi.xtanative.plugins.threads

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.networks.threads.ThreadsDiscovery
import com.aimdi.xtanative.networks.threads.ThreadsException
import com.aimdi.xtanative.networks.threads.ThreadsFailure
import com.aimdi.xtanative.networks.threads.ThreadsPost
import com.aimdi.xtanative.store.settings.ThreadsPrefs
import com.aimdi.xtanative.ui.common.Hairline
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.swipeTabs
import com.aimdi.xtanative.ui.plugins.EmptyPane
import com.aimdi.xtanative.ui.plugins.LocalHomeReading
import com.aimdi.xtanative.ui.plugins.LocalPluginClientBar
import com.aimdi.xtanative.ui.plugins.NoticeHost
import com.aimdi.xtanative.ui.plugins.PluginFeedSkeleton
import com.aimdi.xtanative.ui.plugins.PluginFrame
import com.aimdi.xtanative.ui.plugins.PluginHomeTabs
import com.aimdi.xtanative.ui.plugins.PluginReadingColumn
import com.aimdi.xtanative.ui.plugins.PluginText
import com.aimdi.xtanative.ui.plugins.ReadingControlsBar
import com.aimdi.xtanative.ui.plugins.RefreshesOn
import com.aimdi.xtanative.ui.plugins.ScrollsToTop
import com.aimdi.xtanative.ui.plugins.ShellFeeds
import com.aimdi.xtanative.ui.plugins.ShellMenuButton
import com.aimdi.xtanative.ui.plugins.currentLanguage
import com.aimdi.xtanative.ui.plugins.pluginPlural
import com.aimdi.xtanative.ui.plugins.pluginString
import com.aimdi.xtanative.ui.post.PostIcons
import com.aimdi.xtanative.ui.saved.SavedIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The Threads tab (XTA's ThreadsScreen, as it sits in Home's strip): Home,
 * every followed account merged newest first; For you, Threads' own
 * recommended feed; and Liked, the posts liked on this device; search,
 * adding an account and the settings above them. It opens on the section
 * the reader left it on. The
 * feed the reader last saw is painted first; a pull, F5 or the desktop's
 * refresh asks Meta again past the ten minutes each account is kept.
 */
@Composable
internal fun ThreadsHome(app: ThreadsApp, frame: PluginFrame) {
    val section by app.section.collectAsState()
    var searching by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var likedSearchFocused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(section) { if (section != ThreadsSection.LIKED) likedSearchFocused = false }
    LaunchedEffect(app) {
        app.restoreForYou()
        app.likes.load()
        app.topics.load()
    }
    val keyShortcuts = Modifier.onPreviewKeyEvent { event ->
        if (searching || adding || event.type != KeyEventType.KeyDown || event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) {
            return@onPreviewKeyEvent false
        }
        if (likedSearchFocused) {
            if (event.key == Key.Escape) {
                focusManager.clearFocus()
                return@onPreviewKeyEvent true
            }
            return@onPreviewKeyEvent false
        }
        when (event.key) {
            Key.One -> { app.show(ThreadsSection.HOME); true }
            Key.Two -> { app.show(ThreadsSection.FOR_YOU); true }
            Key.Three -> { app.show(ThreadsSection.LIKED); true }
            Key.Slash -> { searching = true; true }
            else -> false
        }
    }
    Box(Modifier.fillMaxSize().then(keyShortcuts)) {
        Column(Modifier.fillMaxSize()) {
            ReadingControlsBar { HomeBar(app, section, onSearch = { searching = true }, onAdd = { adding = true }) }
            Hairline()
            Box(Modifier.weight(1f).swipeTabs(section.ordinal, ThreadsSection.entries.size) { app.show(ThreadsSection.entries[it]) }) {
                // Each section's videos take turns at one player: the one seen most plays, as in Home's X feeds.
                PlaysOneVideo(app.songs) {
                    when (section) {
                        ThreadsSection.HOME -> HomePane(app, frame, onAdd = { adding = true }, onSearch = { searching = true })
                        ThreadsSection.FOR_YOU -> ThreadsForYouPane(app, frame)
                        ThreadsSection.LIKED -> LikedPane(app, frame, onSearchFocus = { likedSearchFocused = it })
                    }
                }
            }
        }
        NoticeHost(app.notices)
    }
    if (searching) ThreadsSearchSheet(app, initial = null) { searching = false }
    if (adding) AddAccountDialog(app) { adding = false }
}

/** XTA's chrome for the tab (PluginHomeChrome): Home, For you and Liked, then search and the menu ([HomeMenu]). */
@Composable
private fun HomeBar(app: ThreadsApp, section: ThreadsSection, onSearch: () -> Unit, onAdd: () -> Unit) {
    // In the app's shell the feeds are its feed row, at the top (the unified plugin shell).
    val shell = LocalPluginClientBar.current != null
    if (shell) ShellFeeds(ThreadsSection.entries, section, app::show, label = { pluginString(labelOf(it)) })
    PluginHomeTabs(if (shell) emptyList() else ThreadsSection.entries, section, app::show, icon = ::iconOf, label = { pluginString(labelOf(it)) }) {
        IconTip(pluginString(Strings.search)) { IconButton(onClick = onSearch) { Icon(Icons.Filled.Search, contentDescription = pluginString(Strings.search)) } }
        HomeMenu(app, onAdd)
    }
}

private fun iconOf(section: ThreadsSection): ImageVector = when (section) {
    ThreadsSection.HOME -> Icons.Outlined.Home
    ThreadsSection.FOR_YOU -> PostIcons.Sparkle
    ThreadsSection.LIKED -> ThreadsHeart.Outlined
}

private fun labelOf(section: ThreadsSection): PluginText = when (section) {
    ThreadsSection.HOME -> Strings.home
    ThreadsSection.FOR_YOU -> Strings.for_you
    ThreadsSection.LIKED -> Strings.liked
}

/** The menu: add an account, what was saved from Threads, a signed-in reader's own places, and the settings where nothing around it offers them. */
@Composable
private fun HomeMenu(app: ThreadsApp, onAdd: () -> Unit) {
    // Hoisted outside the dropdown so closing the menu does not cancel opening "Your profile".
    val scope = rememberCoroutineScope()
    // On Home's Feed these entries are in the plugin sheet, which has Settings already (a gear by the name, a row
    // that pins it); opened on its own or in a deck column this menu is the only way to them.
    val ownSettings = LocalHomeReading.current == null
    ShellMenuButton { close ->
        MenuRow(ThreadsIcons.PersonAdd, Strings.add_account) { close(); onAdd() }
        MenuRow(SavedIcons.BookmarkBorder, Strings.saved) { close(); app.host.open(ThreadsRoutes.SAVED) }
        SignedInRows(app, scope) { close() }
        if (ownSettings) MenuRow(Icons.Filled.Settings, Strings.settings) { close(); app.host.openSettings() }
    }
}

/** What a signed-in reader is offered of their own Threads ([ThreadsSignedInRules]); nothing without a session. */
@Composable
private fun SignedInRows(app: ThreadsApp, scope: CoroutineScope, close: () -> Unit) {
    val settings by app.prefs.collectAsState()
    val offered = remember(settings) { ThreadsSignedInRules.offered(ThreadsSessions.of(settings)) }
    if (offered.isEmpty()) return
    HorizontalDivider()
    offered.forEach { place ->
        MenuRow(signedInIcon(place), ThreadsSignedInRules.label(place)) {
            close()
            when (val route = ThreadsSignedInRules.route(place)) {
                null -> scope.launch { app.ownHandle()?.let { app.host.open(ThreadsRoutes.profile(it)) } }
                else -> app.host.open(route)
            }
        }
    }
}

private fun signedInIcon(place: ThreadsSignedInPlace): ImageVector = when (place) {
    ThreadsSignedInPlace.FOLLOWING -> PostIcons.People
    ThreadsSignedInPlace.ACTIVITY -> Icons.Filled.Notifications
    ThreadsSignedInPlace.SAVED -> PostIcons.Bookmark
    ThreadsSignedInPlace.LIKED -> Icons.Filled.FavoriteBorder
    ThreadsSignedInPlace.PROFILE -> Icons.Filled.Person
}

@Composable
private fun MenuRow(icon: ImageVector, label: PluginText, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(pluginString(label)) }, leadingIcon = { Icon(icon, contentDescription = null) }, onClick = onClick)
}

/** The parked session's notice, the followed accounts and the filters, then the feed. */
@Composable
private fun HomePane(app: ThreadsApp, frame: PluginFrame, onAdd: () -> Unit, onSearch: () -> Unit) {
    val state by app.feed.state.collectAsState()
    val options by app.options.collectAsState()
    DisposableEffect(app) { onDispose(app.homeLoads.show()) }
    // Read when Home is the section shown: a reader on For you does not pay for the followed accounts' pages.
    RefreshesOn(frame.refresh) { app.feed.refresh(force = true) }
    LaunchedEffect(app) {
        app.restoreFeed()
        app.feed.refresh()
    }
    CatchesUp(app)
    Column(Modifier.fillMaxSize()) {
        if (app.direct.isSessionParked) ParkedNotice(app)
        DockRow(app, options, onAdd)
        FailedAccountsRow(app)
        Box(Modifier.weight(1f)) {
            val problem = state.problem
            when {
                state.items.isNotEmpty() -> FeedOrFiltered(app, frame, state.items, options)
                problem != null && !notConfigured(problem) ->
                    FailedRead(ThreadsFailures.feedText(problem, currentLanguage()), ThreadsFailures.retryBlockedUntil(problem), onRetry = { app.feed.refresh(force = true) })
                !state.loaded -> PluginFeedSkeleton()
                else -> Refreshable(app, frame) { item(key = "empty") { NothingYet(app, onAdd, onSearch) } }
            }
            if (state.items.isNotEmpty() && problem != null) {
                Box(Modifier.fillMaxSize().padding(bottom = frame.padding.calculateBottomPadding())) {
                    ReloadStatus(
                        false,
                        ThreadsFailures.feedText(problem, currentLanguage()),
                        onRetry = { app.feed.refresh(force = true) },
                        retryAfter = ThreadsFailures.retryBlockedUntil(problem),
                    )
                }
            }
        }
    }
}

/** The followed accounts a load could not reach yet, read on after a pause while Home is shown. */
@Composable
private fun CatchesUp(app: ThreadsApp) {
    val state by app.feed.state.collectAsState()
    var before by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(state.loading, state.loaded) {
        if (state.loading || !state.loaded || state.problem != null) return@LaunchedEffect
        val pending = app.reader.pending(ThreadsAccounts.handles(app.accounts.load()))
        val reads = ThreadsCatchUp.readsOn(before, pending)
        before = pending
        if (!reads) return@LaunchedEffect
        delay(ThreadsCatchUp.PAUSE_MILLIS)
        app.feed.refresh()
    }
}

private fun notConfigured(problem: Throwable) = (problem as? ThreadsException)?.failure == ThreadsFailure.NOT_CONFIGURED

/** That Meta parked the session, with the way to the settings to paste a fresh one or clear it. */
@Composable
private fun ParkedNotice(app: ThreadsApp) {
    ListItem(
        leadingContent = { Icon(ThreadsIcons.PauseCircle, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        headlineContent = { Text(pluginString(Strings.session_parked)) },
        trailingContent = {
            TextButton(onClick = { app.host.openSettings() }) { Text(pluginString(Strings.settings)) }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

/** Every loaded post hidden by the reader's filters: said so, rather than looking as if Meta sent nothing. */
@Composable
private fun FeedOrFiltered(app: ThreadsApp, frame: PluginFrame, posts: List<ThreadsPost>, options: ThreadsFeedOptions) {
    val shown = remember(posts, options) { options.shown(posts).distinctBy { it.id } }
    if (shown.isEmpty()) {
        Refreshable(app, frame) {
            item(key = "filtered") {
                EmptyPane(PostIcons.Tune, pluginString(Strings.empty_filter)) {
                    if (options.resettable) {
                        TextButton(onClick = { app.setOptions(options.reset()) }) {
                            Icon(Icons.Filled.Clear, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(pluginString(Strings.reset_filters), modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        }
    } else {
        Feed(app, frame, shown, options)
    }
}

/**
 * The feed: the people it brings up who are not followed yet, after its
 * first few posts, and how many accounts are still to be read under it.
 * It opens where the reader stopped, and posts a read brings in above them
 * wait under a "N new posts" pill that goes to the top.
 */
@Composable
private fun Feed(app: ThreadsApp, frame: PluginFrame, posts: List<ThreadsPost>, options: ThreadsFeedOptions) {
    val rows by app.accounts.state.collectAsState()
    val people = remember(posts, rows) { ThreadsDiscovery.peopleToFollow(posts, { ThreadsAccounts.follows(rows, it) }) }
    val pending = remember(posts, rows) { app.reader.pending(ThreadsAccounts.handles(rows)) }
    val at = minOf(PEOPLE_AFTER, posts.size)
    val ids = remember(posts) { posts.map { it.id } }
    val list = rememberPlacedList(app.homePlace.place, ids, people.isNotEmpty())
    var lastSort by remember { mutableStateOf(options.sort) }
    LaunchedEffect(options.sort) {
        if (options.sort != lastSort) {
            lastSort = options.sort
            list.scrollToItem(0)
        }
    }
    KeepsPlace(list, app.homePlace::keep)
    Box(Modifier.fillMaxSize()) {
        Refreshable(app, frame, list) {
            items(posts.take(at), key = { "post:" + it.id }, contentType = { "post" }) { ThreadsPostCard(app, it) }
            if (people.isNotEmpty()) item(key = "people") { PeopleStrip(app, people) }
            items(posts.drop(at), key = { "post:" + it.id }, contentType = { "post" }) { ThreadsPostCard(app, it) }
            if (pending > 0) item(key = "pending") { PendingNote(pending) }
        }
        FreshPill(list, ids, frame.padding, Modifier.align(Alignment.TopCenter), resetKey = options)
    }
}

/** Home's list, opened on the post the reader stopped at when it is still there. */
@Composable
private fun rememberPlacedList(place: ThreadsPlace, ids: List<String>, people: Boolean): LazyListState {
    val index = remember { ThreadsFresh.indexOf(ids, place, people, PEOPLE_AFTER) }
    return rememberLazyListState(initialFirstVisibleItemIndex = index ?: 0, initialFirstVisibleItemScrollOffset = if (index != null) place.offset else 0)
}

/** Where the people strip sits in a feed shown in Home's strip: after this many posts. */
private const val PEOPLE_AFTER = 3

/** The tab's list, pulled to ask Meta again past each account's ten minutes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Refreshable(app: ThreadsApp, frame: PluginFrame, list: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) {
    val state by app.feed.state.collectAsState()
    ScrollsToTop(list, frame.toTop)
    PullToRefreshBox(isRefreshing = state.loading && state.loaded, onRefresh = { app.feed.refresh(force = true) }, modifier = Modifier.fillMaxSize()) {
        PluginReadingColumn(frame.padding, list) { column -> LazyColumn(state = list, modifier = Modifier.fillMaxSize(), content = content, contentPadding = column) }
    }
}

@Composable
private fun PendingNote(pending: Int) {
    NoteText(pluginPlural(Strings.accounts_pending, pending, pending), Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp))
}

/** Following no one, or no one has posted: where to start, with For you and accounts to follow in one tap. */
@Composable
private fun NothingYet(app: ThreadsApp, onAdd: () -> Unit, onSearch: () -> Unit) {
    val rows by app.accounts.state.collectAsState()
    val state by app.feed.state.collectAsState()
    val forYou by app.forYou.state.collectAsState()
    val pending = remember(rows, state.items) { app.reader.pending(ThreadsAccounts.handles(rows)) }
    val people = remember(rows, forYou.posts) { ThreadsStarters.people(forYou.posts) { ThreadsAccounts.follows(rows, it) } }
    Column(Modifier.fillMaxWidth()) {
        if (pending > 0) PendingNote(pending)
        EmptyPane(ThreadsIcons.Mark, pluginString(if (rows.isNullOrEmpty()) Strings.no_accounts else Strings.no_posts), detail = pluginString(Strings.empty_cta)) {
            Button(onClick = onAdd) {
                Icon(ThreadsIcons.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(pluginString(Strings.add_account), modifier = Modifier.padding(start = 8.dp))
            }
            TextButton(onClick = { app.show(ThreadsSection.FOR_YOU) }) {
                Icon(PostIcons.Sparkle, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(pluginString(Strings.for_you), modifier = Modifier.padding(start = 8.dp))
            }
            TextButton(onClick = onSearch) {
                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(pluginString(Strings.discover), modifier = Modifier.padding(start = 8.dp))
            }
        }
        if (people.isNotEmpty()) StarterPeople(app, people)
    }
}

/** The posts liked on this device, newest like first, with local search and media/link filters. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LikedPane(app: ThreadsApp, frame: PluginFrame, onSearchFocus: (Boolean) -> Unit = {}) {
    val settings by app.prefs.collectAsState()
    val ids by app.likes.state.collectAsState()
    // Read again only when the kept posts or the likes change, not at every setting written.
    val all = remember(settings[ThreadsPrefs.likedPosts], ids) { ThreadsLikes.liked(settings, ids).distinctBy { it.id } }
    var query by rememberSaveable { mutableStateOf("") }
    var content by rememberSaveable { mutableStateOf(ThreadsFeedContent.ALL) }
    val posts = remember(all, query, content) { ThreadsLikes.filter(all, query, content) }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    ScrollsToTop(list, frame.toTop)
    PullToRefreshBox(isRefreshing = false, onRefresh = { scope.launch { app.likes.load() } }, modifier = Modifier.fillMaxSize()) {
        PluginReadingColumn(frame.padding, list) { column -> LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = column) {
            if (all.isNotEmpty()) {
                item(key = "liked-search") {
                    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            placeholder = { Text(pluginString(Strings.search_liked_hint)) },
                            trailingIcon = if (query.isEmpty()) null else {
                                { IconTip(pluginString(Strings.clear)) { IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Clear, contentDescription = pluginString(Strings.clear)) } } }
                            },
                            keyboardOptions = ThreadsFilterKeys.options,
                            keyboardActions = ThreadsFilterKeys.actions(),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).onFocusChanged { onSearchFocus(it.isFocused) },
                        )
                        ContentFilterStrip(content) { content = it }
                    }
                }
            }
            when {
                all.isEmpty() -> item(key = "empty") { EmptyPane(ThreadsHeart.Outlined, pluginString(Strings.liked_empty)) }
                posts.isEmpty() -> item(key = "filtered") {
                    EmptyPane(PostIcons.Tune, pluginString(Strings.empty_filter)) {
                        TextButton(onClick = { query = ""; content = ThreadsFeedContent.ALL }) {
                            Icon(Icons.Filled.Clear, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(pluginString(Strings.reset_filters), modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
                else -> items(posts, key = { "liked:" + it.id }, contentType = { "post" }) { ThreadsPostCard(app, it) }
            }
        } }
    }
}
