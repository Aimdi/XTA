package com.aimdi.xtanative.plugins.substack

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.aimdi.xtanative.networks.substack.SubstackFeedFilter
import com.aimdi.xtanative.networks.substack.SubstackHomeFeed
import com.aimdi.xtanative.networks.substack.SubstackHomeRules
import com.aimdi.xtanative.networks.substack.SubstackLibrarySection
import com.aimdi.xtanative.networks.substack.SubstackLoadedOptions
import com.aimdi.xtanative.networks.substack.SubstackNotes
import com.aimdi.xtanative.networks.substack.SubstackNotesFeed
import com.aimdi.xtanative.networks.substack.SubstackPostReads
import com.aimdi.xtanative.networks.substack.SubstackPost
import com.aimdi.xtanative.networks.substack.SubstackPublication
import com.aimdi.xtanative.ui.common.Hairline
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.swipeTabs
import com.aimdi.xtanative.ui.plugins.LocalHomeReading
import com.aimdi.xtanative.ui.plugins.LocalPluginClientBar
import com.aimdi.xtanative.ui.plugins.PluginFrame
import com.aimdi.xtanative.ui.plugins.PluginHomeTabs
import com.aimdi.xtanative.ui.plugins.PluginText
import com.aimdi.xtanative.ui.plugins.ReadingControlsBar
import com.aimdi.xtanative.ui.plugins.RefreshesOn
import com.aimdi.xtanative.ui.plugins.ShellMenuButton
import com.aimdi.xtanative.ui.plugins.pluginString
import com.aimdi.xtanative.ui.plugins.rememberKept
import kotlinx.coroutines.CoroutineScope

/** The home tab's panes, in XTA's order. */
internal enum class HomePane(val label: PluginText, val icon: ImageVector) {
    HOME(Strings.home, Icons.Outlined.Home),
    INBOX(Strings.inbox, SubstackIcons.Inbox),
    NOTES(Strings.tab_notes, SubstackIcons.Notes),
    LIBRARY(Strings.library, Icons.Outlined.Person),
}

/**
 * What the reader chose on the home tab for as long as it is open, as XTA's
 * SubstackHomeControlsStore: each feed's search and order, Home's content
 * filter, and the Library's section and search. None of it asks Substack.
 */
internal class HomeControls {
    var home by mutableStateOf(SubstackLoadedOptions())
    var inbox by mutableStateOf(SubstackLoadedOptions())
    var filter by mutableStateOf(SubstackFeedFilter.ALL)
    var inboxFilter by mutableStateOf(SubstackFeedFilter.ALL)
    var inboxPublication by mutableStateOf<String?>(null)

    /** The publication Home's feed is narrowed to from the shell's feed row; null for all followed. */
    var publication by mutableStateOf<String?>(null)
    var librarySection by mutableStateOf(SubstackLibrarySection.FOLLOWING)
    var libraryQuery by mutableStateOf("")

    fun options(pane: HomePane): SubstackLoadedOptions = if (pane == HomePane.INBOX) inbox else home

    /** Bulk actions and the list must agree on exactly which posts are in view. */
    fun visible(pane: HomePane, posts: List<SubstackPost>, followed: List<SubstackPublication>, marks: PostMarks, shell: Boolean): List<SubstackPost> =
        when (pane) {
            HomePane.INBOX -> SubstackHomeRules.inbox(posts, followed, marks.readIds, inbox, inboxPublication, inboxFilter, marks::saved)
            HomePane.HOME -> SubstackHomeRules.home(posts, followed, filter, marks.readIds, marks::saved, home, publication.takeIf { shell })
            else -> emptyList()
        }

    fun configure(pane: HomePane, options: SubstackLoadedOptions) {
        if (pane == HomePane.INBOX) inbox = options else home = options
    }

    /** [reset], and on Home the publication it is narrowed to: what an empty, filtered feed's Reset does. */
    fun clear(pane: HomePane) {
        reset(pane)
        if (pane == HomePane.HOME) publication = null
    }

    fun reset(pane: HomePane) {
        configure(pane, SubstackLoadedOptions())
        if (pane == HomePane.HOME) filter = SubstackFeedFilter.ALL
        if (pane == HomePane.INBOX) {
            inboxFilter = SubstackFeedFilter.ALL
            inboxPublication = null
        }
    }
}

/** The home tab's state, kept while Home is on the back stack: the feed, the notes, and the controls. */
internal class HomeState(app: SubstackApp, scope: CoroutineScope) {
    val feed = SubstackHomeFeed(
        SubstackPostReads { publication, limit, offset ->
            app.client.posts(publication, limit, offset).items.also { posts ->
                if (offset == 0) app.sharedPages.put(publication, posts)
            }
        },
        scope,
        recall = app::recallFeed,
        remember = app::rememberFeed,
    )
    val notes = SubstackNotesFeed(SubstackNotes.of(app.client) { app.publications.value.orEmpty() }, scope, { app.publications.value.orEmpty() })
    val controls = HomeControls()
}

/**
 * Substack's home tab, as XTA's SubstackScreen: Home (every followed
 * publication's posts), Inbox (the unread ones), Notes (the public Notes
 * mix) and Library (follows, saved and liked posts), with Discover, Add
 * publication, Mark all as read and Settings in its menu ([HomeMenu]).
 * Following, likes and saves stay on this device.
 */
@Composable
internal fun SubstackHome(app: SubstackApp, frame: PluginFrame) {
    val state = rememberKept("substack-home") { scope -> HomeState(app, scope) }
    val selected by app.pane.collectAsState()
    val publications by app.publications.collectAsState()
    // A change of follows reads what it changed; a pane coming into view refreshes what is stale.
    LaunchedEffect(publications) {
        publications?.let {
            state.controls.inboxPublication = SubstackHomeRules.narrowedTo(state.controls.inboxPublication, it)
            state.feed.follow(it)
        }
    }
    LaunchedEffect(selected) {
        when (selected) {
            HomePane.HOME, HomePane.INBOX -> state.feed.refresh(force = false)
            HomePane.NOTES -> state.notes.refresh(force = false)
            HomePane.LIBRARY -> Unit
        }
    }
    RefreshesOn(frame.refresh) {
        if (selected == HomePane.NOTES) state.notes.refresh() else state.feed.refresh()
    }
    val followed = publications
    if (followed != null && LocalPluginClientBar.current != null) SubstackShellStatus(app, state, followed)
    Column(Modifier.fillMaxSize()) {
        ReadingControlsBar { HomeHeader(app, state, selected) { app.pane.value = it } }
        Hairline()
        Box(Modifier.weight(1f).swipeTabs(HomePane.entries, selected) { app.pane.value = it }) {
            when (selected) {
                HomePane.HOME -> HomeFeedPane(app, state, frame)
                HomePane.INBOX -> InboxPane(app, state, frame)
                HomePane.NOTES -> NotesPane(app, state.notes, frame)
                HomePane.LIBRARY -> LibraryPane(app, state, frame)
            }
        }
    }
}

/** XTA's chrome for the tab (PluginHomeChrome): its four panes, then the search and the menu. */
@Composable
private fun HomeHeader(app: SubstackApp, state: HomeState, selected: HomePane, onSelect: (HomePane) -> Unit) {
    PluginHomeTabs(HomePane.entries, selected, onSelect, icon = { it.icon }, label = { pluginString(it.label) }) {
        IconTip(pluginString(Strings.search)) { IconButton(onClick = app::openDiscover) { Icon(Icons.Default.Search, pluginString(Strings.search)) } }
        HomeMenu(app, state, selected)
    }
}

/**
 * Substack's entries of its one menu: Discover, Add publication, Mark all as
 * read while Home or Inbox has unread posts, and Settings where nothing
 * around them offers it.
 */
@Composable
private fun HomeMenu(app: SubstackApp, state: HomeState, selected: HomePane) {
    val feed by state.feed.state.collectAsState()
    val marks = rememberMarks(app)
    val followed by app.publications.collectAsState()
    val shell = LocalPluginClientBar.current != null
    // On Home's Feed these entries are in the plugin sheet, which has Settings already (a gear by the name, a row
    // that pins it); opened on its own or in a deck column this menu is the only way to them.
    val ownSettings = LocalHomeReading.current == null
    ShellMenuButton { close ->
        DropdownMenuItem(text = { Text(pluginString(Strings.discover)) }, onClick = { close(); app.openDiscover() })
        DropdownMenuItem(text = { Text(pluginString(Strings.add)) }, onClick = { close(); app.openAdd() })
        val posts = state.controls.visible(selected, feed.posts, followed.orEmpty(), marks, shell).filter(marks::unread)
        if (posts.isNotEmpty()) {
            DropdownMenuItem(
                text = { Text(pluginString(Strings.mark_all_read)) },
                onClick = { close(); app.launch { app.read.markRead(posts) } },
            )
        }
        if (ownSettings) DropdownMenuItem(text = { Text(pluginString(Strings.settings)) }, onClick = { close(); app.host.openSettings() })
    }
}
