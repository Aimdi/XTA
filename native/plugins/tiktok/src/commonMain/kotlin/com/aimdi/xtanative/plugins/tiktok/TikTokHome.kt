package com.aimdi.xtanative.plugins.tiktok

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.store.backup.TikTokSubscriptionRow
import com.aimdi.xtanative.store.settings.Settings
import com.aimdi.xtanative.ui.common.FeedSkeleton
import com.aimdi.xtanative.ui.common.Hairline
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.LoadingRow
import com.aimdi.xtanative.ui.common.LocalReducedMotion
import com.aimdi.xtanative.ui.common.swipeTabs
import com.aimdi.xtanative.ui.plugins.EmptyPane
import com.aimdi.xtanative.ui.plugins.LocalHomeReading
import com.aimdi.xtanative.ui.plugins.LocalPluginClientBar
import com.aimdi.xtanative.ui.plugins.NoticeHost
import com.aimdi.xtanative.ui.plugins.PartialFailureButton
import com.aimdi.xtanative.ui.plugins.PluginChipTabs
import com.aimdi.xtanative.ui.plugins.PluginFrame
import com.aimdi.xtanative.ui.plugins.PluginHomeTabs
import com.aimdi.xtanative.ui.plugins.PluginReadingColumn
import com.aimdi.xtanative.ui.plugins.PluginText
import com.aimdi.xtanative.ui.plugins.PullToReload
import com.aimdi.xtanative.ui.plugins.ReadingControlsBar
import com.aimdi.xtanative.ui.plugins.RefreshesOn
import com.aimdi.xtanative.ui.plugins.ReportsReadingScroll
import com.aimdi.xtanative.ui.plugins.RetryMessage
import com.aimdi.xtanative.ui.plugins.ScrollsToTop
import com.aimdi.xtanative.ui.plugins.ShellFeeds
import com.aimdi.xtanative.ui.plugins.ShellMenuButton
import com.aimdi.xtanative.ui.plugins.SwipeToUnfollow
import com.aimdi.xtanative.ui.plugins.WithSettings
import com.aimdi.xtanative.ui.plugins.pluginString
import com.aimdi.xtanative.ui.search.DiscoverIcons
import com.aimdi.xtanative.ui.subscriptions.GroupIcons

/** The home's tabs, in XTA's order (tiktok_screen.dart). */
internal enum class TikTokTab { FOLLOWING, ACCOUNTS }

/**
 * The home tab (tiktok_screen.dart): Following, the videos of the accounts
 * followed on this device, and Accounts, those accounts; the search and the
 * settings beside them unless the screen around it has its own.
 */
@Composable
internal fun TikTokHome(app: TikTokApp, frame: PluginFrame, ownActions: Boolean = true) = WithSettings(app.host.settings) { settings ->
    val tab by app.tab.collectAsState()
    val follows by app.follows.state.collectAsState()
    val lists = TikTokTab.entries.associateWith { rememberLazyListState() }
    val reduced = LocalReducedMotion.current
    LaunchedEffect(Unit) { app.ready() }
    // Who is followed decides what Following shows: a follow or an unfollow anywhere reads it again.
    LaunchedEffect(follows?.map { it.secUid }) { if (follows != null) app.feed.refresh() }
    RefreshesOn(frame.refresh) { app.feed.refresh(force = true) }
    ScrollsToTop(frame.toTop) { lists.getValue(tab).let { if (reduced) it.scrollToItem(0) else it.animateScrollToItem(0) } }
    ReportsReadingScroll(lists.getValue(tab))
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (LocalPluginClientBar.current != null) {
                ShellBar(app, tab) { app.tab.value = it }
            } else {
                ReadingControlsBar { TabRow(tab, onTab = { app.tab.value = it }, actions = if (ownActions) HomeActions({ app.openSearch() }, app.host::openSettings) else null) }
                Hairline()
            }
            Box(Modifier.weight(1f).swipeTabs(TikTokTab.entries, tab) { app.tab.value = it }) {
                when (tab) {
                    TikTokTab.FOLLOWING -> FollowingTab(app, follows, settings, frame.padding, lists.getValue(tab))
                    TikTokTab.ACCOUNTS -> AccountsTab(app, follows, frame.padding, lists.getValue(tab))
                }
            }
        }
        NoticeHost(app.notices, Modifier.padding(frame.padding))
    }
}

private class HomeActions(val search: () -> Unit, val settings: () -> Unit)

/**
 * TikTok in the app's shell (the unified plugin shell): its tabs as the feed
 * row, its search alone on the bar, and its settings in its menu where
 * nothing around it offers them.
 */
@Composable
private fun ShellBar(app: TikTokApp, tab: TikTokTab, onTab: (TikTokTab) -> Unit) {
    PluginHomeTabs(emptyList()) {
        IconTip(pluginString(Strings.search)) { IconButton(onClick = { app.openSearch() }) { Icon(Icons.Filled.Search, pluginString(Strings.search)) } }
        // On Home's Feed the plugin sheet has Settings already (a gear by the name, a row that pins it); opened on its
        // own or in a deck column this menu is the only way to them.
        if (LocalHomeReading.current == null) ShellMenuButton { close ->
            DropdownMenuItem(text = { Text(pluginString(Strings.settings)) }, onClick = {
                close()
                app.host.openSettings()
            })
        }
    }
    ShellFeeds(TikTokTab.entries, tab, onTab, label = { pluginString(tabLook(it).second) })
}

@Composable
private fun TabRow(tab: TikTokTab, onTab: (TikTokTab) -> Unit, actions: HomeActions?) {
    PluginChipTabs(TikTokTab.entries, tab, onTab, icon = { tabLook(it).first }, label = { pluginString(tabLook(it).second) }) {
        if (actions != null) {
            IconTip(pluginString(Strings.search)) { IconButton(onClick = actions.search) { Icon(Icons.Filled.Search, pluginString(Strings.search)) } }
            IconTip(pluginString(Strings.settings)) { IconButton(onClick = actions.settings) { Icon(Icons.Filled.Settings, pluginString(Strings.settings)) } }
        }
    }
}

private fun tabLook(tab: TikTokTab): Pair<ImageVector, PluginText> = when (tab) {
    TikTokTab.FOLLOWING -> TikTokIcons.MusicVideo to Strings.tab_following
    TikTokTab.ACCOUNTS -> GroupIcons.PeopleOutlined to Strings.tab_accounts
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FollowingTab(app: TikTokApp, follows: List<TikTokSubscriptionRow>?, settings: Settings, padding: PaddingValues, list: LazyListState) {
    val state by app.feed.state.collectAsState()
    val error = state.problem
    val failed by app.followingFailed.collectAsState()
    val likes = remember(settings) { TikTokMarks.likes(settings).toSet() }
    // The pull covers the empty pane and the failure too, as XTA's RefreshIndicator wraps them.
    PullToRefreshBox(isRefreshing = state.loading && state.items.isNotEmpty(), onRefresh = { app.feed.refresh(force = true) }, modifier = Modifier.fillMaxSize()) {
        PluginReadingColumn(padding, list) { column -> LazyColumn(state = list, contentPadding = column, modifier = Modifier.fillMaxSize()) {
            when {
                state.items.isNotEmpty() -> {
                    if (failed > 0) {
                        item(key = "failed") {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                                PartialFailureButton(pluginString(Strings.following_failed, failed), app::retryFollowing)
                            }
                        }
                    }
                    items(state.items, key = { it.id }) { post -> TikTokPostCard(app, post, post.id in likes) }
                }
                state.loading || !state.loaded || follows == null -> item(key = "loading") { FeedSkeleton() }
                error != null -> item(key = "problem") { RetryMessage(pluginString(TikTokText.error(error)), { app.feed.refresh(force = true) }) }
                else -> item(key = "empty") { NothingFollowed(app, hasAccounts = !follows.isNullOrEmpty(), PaddingValues()) }
            }
        } }
    }
}

/** Nothing on Following: no account followed yet, or none of them posted; a search, or a read again. */
@Composable
private fun NothingFollowed(app: TikTokApp, hasAccounts: Boolean, padding: PaddingValues) {
    EmptyPane(
        TikTokIcons.MusicVideo,
        pluginString(if (hasAccounts) Strings.no_posts else Strings.no_accounts),
        Modifier.padding(padding),
        detail = pluginString(Strings.empty_cta),
    ) {
        Button(onClick = { if (hasAccounts) app.feed.refresh(force = true) else app.openSearch() }) {
            Icon(if (hasAccounts) Icons.Filled.Refresh else Icons.Filled.Search, contentDescription = null)
            Text(pluginString(if (hasAccounts) Strings.retry else Strings.search), Modifier.padding(start = 8.dp))
        }
        if (hasAccounts) {
            TextButton(onClick = { app.openSearch() }) {
                Icon(Icons.Filled.Search, contentDescription = null)
                Text(pluginString(Strings.search), Modifier.padding(start = 8.dp))
            }
        }
    }
}

/**
 * The accounts followed here, the newest first: one opens its profile, its
 * menu puts it in the app's groups; swiped away or from its menu, it is
 * unfollowed once confirmed.
 */
@Composable
private fun AccountsTab(app: TikTokApp, follows: List<TikTokSubscriptionRow>?, padding: PaddingValues, list: LazyListState) {
    var unfollowing by remember { mutableStateOf<String?>(null) }
    // A pull reads the accounts kept here again, over the list and over its empty pane, as XTA's RefreshIndicator does.
    PullToReload(reload = { app.follows.reload() }) {
        PluginReadingColumn(padding, list) { column -> LazyColumn(state = list, contentPadding = column, modifier = Modifier.fillMaxSize()) {
            when {
                follows == null -> item(key = "loading") { LoadingRow() }
                follows.isEmpty() -> item(key = "empty") { NothingFollowed(app, hasAccounts = false, PaddingValues()) }
                else -> {
                    item(key = "title") { AccountsTitle(app) }
                    items(follows, key = { it.id }) { follow -> AccountRow(app, follow) { unfollowing = follow.id } }
                }
            }
        } }
    }
    unfollowing?.let { handle ->
        UnfollowDialog(handle, onDismiss = { unfollowing = null }) {
            unfollowing = null
            app.launch { app.unfollow(handle) }
        }
    }
}

/** "Accounts" over the list, with the way to find another (tiktok_screen.dart). */
@Composable
private fun AccountsTitle(app: TikTokApp) {
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp)) {
        Text(pluginString(Strings.tab_accounts), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        TextButton(onClick = { app.openSearch() }, modifier = Modifier.padding(top = 8.dp)) {
            Icon(DiscoverIcons.PersonSearch, contentDescription = null)
            Text(pluginString(Strings.search), Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun AccountRow(app: TikTokApp, follow: TikTokSubscriptionRow, onUnfollow: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    SwipeToUnfollow(onUnfollow) {
        ListItem(
            leadingContent = { TikTokAvatar(follow.avatarUrl, follow.name, follow.id, 48.dp) },
            headlineContent = { Text(follow.name, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            supportingContent = { Text("@${follow.id}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingContent = {
                Box {
                    IconTip(pluginString(Strings.more_options)) { IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, pluginString(Strings.more_options)) } }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(pluginString(Strings.add_to_group)) }, onClick = { menu = false; app.addToGroup(follow) })
                        DropdownMenuItem(text = { Text(pluginString(Strings.unfollow)) }, onClick = { menu = false; onUnfollow() })
                    }
                }
            },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
            modifier = Modifier.clickable { app.openProfile(follow.id) },
        )
    }
}

@Composable
internal fun UnfollowDialog(handle: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(pluginString(Strings.unfollow_confirm, handle)) },
        confirmButton = { Button(onClick = onConfirm) { Text(pluginString(Strings.unfollow)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(pluginString(Strings.cancel)) } },
    )
}
