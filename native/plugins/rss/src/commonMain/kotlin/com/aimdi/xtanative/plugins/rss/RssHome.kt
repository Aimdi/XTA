package com.aimdi.xtanative.plugins.rss

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.networks.rss.RssFeed
import com.aimdi.xtanative.networks.rss.RssTimelineRules
import com.aimdi.xtanative.ui.common.Hairline
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.swipeTabs
import com.aimdi.xtanative.ui.plugins.LocalHomeReading
import com.aimdi.xtanative.ui.plugins.LocalPluginClientBar
import com.aimdi.xtanative.ui.plugins.PluginFeedSkeleton
import com.aimdi.xtanative.ui.plugins.PluginFrame
import com.aimdi.xtanative.ui.plugins.PluginHomeTabs
import com.aimdi.xtanative.ui.plugins.PluginText
import com.aimdi.xtanative.ui.plugins.ReadingControlsBar
import com.aimdi.xtanative.ui.plugins.RefreshesOn
import com.aimdi.xtanative.ui.plugins.ShellMenuButton
import com.aimdi.xtanative.ui.plugins.ShellUnread
import com.aimdi.xtanative.ui.plugins.pluginString
import kotlinx.coroutines.launch

/** The RSS tab's panes, in XTA's order. */
internal enum class RssPane(val label: PluginText, val icon: ImageVector) {
    HOME(Strings.home, Icons.Outlined.Home),
    FEEDS(Strings.feeds, RssIcons.Feed),
}

/**
 * RSS's home tab, as XTA's RssScreen: Home (every followed feed's items,
 * filtered by unread and by tag) and Feeds (the feeds followed, each with
 * its tags), with Add feed, Mark all as read and Settings beside them.
 * Follows, read marks and tags stay on this device.
 */
@Composable
internal fun RssHome(app: RssApp, frame: PluginFrame) {
    val selected by app.pane.collectAsState()
    val feeds by app.feeds.collectAsState()
    // XTA reads its feeds, then the timeline once the tab is up, unless it is fresh; other follows read it again.
    LaunchedEffect(feeds) { if (feeds != null) app.timeline.refresh() }
    // Not before the feeds are known: with none yet, a read would settle on an empty timeline and skip the kept one.
    RefreshesOn(frame.refresh) { if (app.feeds.value != null) app.timeline.refresh(force = true) }
    val timeline by app.timeline.state.collectAsState()
    val read by app.read.collectAsState()
    ShellUnread(RssTimelineRules.unread(timeline.items, read))
    val undo = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val unfollowed = pluginString(Strings.unfollowed)
    val undoLabel = pluginString(Strings.undo)
    val unfollow: (RssFeed) -> Unit = { feed -> scope.launch { app.unfollowWithUndo(feed.id) { undo.offerUndo(unfollowed, undoLabel) } } }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ReadingControlsBar { Header(app, selected) { app.pane.value = it } }
            Hairline()
            Box(Modifier.weight(1f).swipeTabs(RssPane.entries, selected) { app.pane.value = it }) {
                val followed = feeds
                when {
                    followed == null -> PluginFeedSkeleton()
                    selected == RssPane.HOME -> RssHomePane(app, followed, frame)
                    else -> RssFeedsPane(app, followed, frame, unfollow)
                }
            }
        }
        SnackbarHost(undo, Modifier.padding(frame.padding).align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 8.dp))
    }
}

/**
 * [text] with [undo] at the foot of the screen, in place of what it showed,
 * as the app offers its own undos; answers whether Undo was pressed.
 */
internal suspend fun SnackbarHostState.offerUndo(text: String, undo: String): Boolean {
    currentSnackbarData?.dismiss()
    return showSnackbar(text, undo, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed
}

/** XTA's chrome for the tab (PluginHomeChrome): Home and Feeds, then Add feed and the menu. */
@Composable
private fun Header(app: RssApp, selected: RssPane, onSelect: (RssPane) -> Unit) {
    PluginHomeTabs(RssPane.entries, selected, onSelect, icon = { it.icon }, label = { pluginString(it.label) }) {
        // In the app's shell Add is in the plugin sheet ([HomeMenu]), and the bar keeps nothing else.
        if (LocalPluginClientBar.current == null) IconTip(pluginString(Strings.add)) { IconButton(onClick = app::openAdd) { Icon(Icons.Default.Add, pluginString(Strings.add)) } }
        HomeMenu(app, selected)
    }
}

/**
 * RSS's entries of its one menu: Add feed in the app's shell, Mark all as
 * read while Home has unread items, and Settings where nothing around them
 * offers it.
 */
@Composable
private fun HomeMenu(app: RssApp, selected: RssPane) {
    val timeline by app.timeline.state.collectAsState()
    val read by app.read.collectAsState()
    val shell = LocalPluginClientBar.current != null
    // On Home's Feed these entries are in the plugin sheet, which has Settings already (a gear by the name, a row
    // that pins it); opened on its own or in a deck column this menu is the only way to them.
    val ownSettings = LocalHomeReading.current == null
    ShellMenuButton { close ->
        if (shell) DropdownMenuItem(text = { Text(pluginString(Strings.add)) }, leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) }, onClick = { close(); app.openAdd() })
        if (selected == RssPane.HOME && RssTimelineRules.anyUnread(timeline.items, read)) {
            DropdownMenuItem(text = { Text(pluginString(Strings.mark_all_read)) }, onClick = { close(); app.launch { app.markRead(timeline.items.map { it.id }) } })
        }
        if (ownSettings) DropdownMenuItem(text = { Text(pluginString(Strings.settings)) }, onClick = { close(); app.host.openSettings() })
    }
}
